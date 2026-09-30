package com.tanos.inami.remote.server

import com.tanos.inami.remote.protocol.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonElement

/** Each journal entry has its own revision, so a page never skips entries sharing a cursor. */
class RemoteChangeTracker(initialRevision: Long = System.currentTimeMillis(), private val capacity: Int = 2048) {
    init { require(initialRevision >= 0 && capacity > 0) }
    private val current = MutableStateFlow(initialRevision)
    val revision: StateFlow<Long> = current.asStateFlow()
    private var floor = initialRevision
    private var epochFloor = initialRevision
    private val lastChange = mutableMapOf<RemoteEntityType, Long>()

    /** Page stability depends on its own collection, while deltas retain one global checkpoint. */
    @Synchronized fun validateSnapshot(expected: Long, entity: RemoteEntityType) {
        val changed = lastChange[entity] ?: epochFloor
        if (expected < epochFloor || expected > current.value || expected < changed)
            throw RemoteServerException(RemoteErrorCode.FULL_RESYNC_REQUIRED)
    }
    private val journal = ArrayDeque<RemoteChange>()

    @Synchronized fun record(entity: RemoteEntityType, operation: RemoteChangeOperation, id: String, payload: JsonElement? = null): Long {
        val next = current.value + 1
        journal.addLast(RemoteChange(next, entity, operation, id, payload))
        lastChange[entity] = next
        while (journal.size > capacity) floor = journal.removeFirst().revision
        current.value = next
        return next
    }

    /** A host table invalidation or restart with no retained journal requires a fresh snapshot. */
    @Synchronized fun invalidate(): Long {
        journal.clear()
        current.value += 1
        floor = current.value
        epochFloor = current.value
        lastChange.clear()
        return current.value
    }

    /**
     * The revision a client stores for [entity]'s collection: the last change in its sync area, so an
     * unrelated change elsewhere never forces a re-download. Library catalogs share the global journal
     * position because their delta sync resumes from it.
     */
    @Synchronized fun areaRevision(entity: RemoteEntityType): Long {
        val area = areaOf(entity) ?: return current.value
        return area.mapNotNull { lastChange[it] }.maxOrNull() ?: epochFloor
    }

    @Synchronized fun changes(after: Long, limit: Int): RemoteChanges {
        require(limit in 1..500 && after >= 0)
        if (after < floor || after > current.value) throw RemoteServerException(RemoteErrorCode.FULL_RESYNC_REQUIRED)
        val pending = journal.filter { it.revision > after }
        val page = pending.take(limit)
        val more = page.size < pending.size
        val end = if (more) page.last().revision else current.value
        return RemoteChanges(after, end, page, nextCursor = if (more) end.toString() else null)
    }

    companion object {
        private val AREAS = listOf(
            setOf(RemoteEntityType.PLAYLIST, RemoteEntityType.PLAYLIST_ITEM),
            setOf(RemoteEntityType.FAVORITE),
            setOf(RemoteEntityType.HISTORY, RemoteEntityType.STATS),
            setOf(RemoteEntityType.PROVIDER),
        )

        /** The collections that sync together, or null for library catalogs and per-item data. */
        fun areaOf(entity: RemoteEntityType): Set<RemoteEntityType>? = AREAS.firstOrNull { entity in it }
    }
}

class RemoteServerException(
    val code: RemoteErrorCode,
    val status: Int? = null,
    val retryAfterSeconds: Int? = null,
    /** Named in the error so the client can say which audio permission is missing. */
    val right: String? = null,
) : IllegalStateException(code.name)
