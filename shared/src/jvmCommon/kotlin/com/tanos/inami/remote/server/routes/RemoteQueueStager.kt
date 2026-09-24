package com.tanos.inami.remote.server.routes

import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.server.RemoteServerException
import com.tanos.inami.remote.transport.RemotePlayItemRequest

/** Called under the command mutex. Stores bounded IDs only; final resolution precedes one mutation. */
class RemoteQueueStager(
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 },
    private val ttlMs: Long = 120_000,
    private val capacity: Int = 4,
) {
    init { require(ttlMs > 0 && capacity > 0) }
    private data class Key(val client: String, val id: String)
    private data class Build(
        val created: Long, val revision: Long, val total: Int, val start: Int,
        val ids: MutableList<String> = mutableListOf(),
    )
    private val builds = mutableMapOf<Key, Build>()

    /** Null means staged, never permission to change playback yet. */
    fun append(client: String, request: RemotePlayItemRequest, currentRevision: Long): List<String>? {
        val stage = requireNotNull(request.stage)
        val now = clockMs()
        builds.entries.removeAll { now - it.value.created >= ttlMs }
        val key = Key(client, stage.id)
        if (request.expectedQueueRevision != currentRevision) {
            builds.remove(key)
            throw RemoteServerException(RemoteErrorCode.CONFLICT)
        }
        request.songIds.forEach(RemoteHostCommandHandler::validId)
        val existing = builds[key]
        val build = if (existing != null) existing else {
            if (stage.offset != 0) throw RemoteServerException(RemoteErrorCode.CONFLICT)
            // One in-flight build per credential: a fresh build replaces this client's abandoned one.
            builds.keys.removeAll { it.client == client }
            if (builds.size >= capacity) throw RemoteServerException(RemoteErrorCode.SERVER_BUSY)
            Build(now, currentRevision, stage.total, request.startIndex).also { builds[key] = it }
        }
        if (build.revision != currentRevision || stage.offset != build.ids.size ||
            stage.total != build.total || request.startIndex != build.start) {
            builds.remove(key)
            throw RemoteServerException(RemoteErrorCode.CONFLICT)
        }
        build.ids.addAll(request.songIds)
        if (build.ids.size < build.total) return null
        builds.remove(key)
        return build.ids.toList()
    }
}
