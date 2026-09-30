package com.tanos.inami.remote.server.routes

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.*
import io.ktor.server.application.ApplicationCall
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes remote mutations; the local player and repositories remain authoritative. */
class RemoteHostCommandHandler(private val server: RemoteHostServer) {
    private val mutex = Mutex()
    private val queueBuilds = RemoteQueueStager()
    private var rows = emptyList<RemoteQueueItemDto>()
    private var playOrder = emptyList<Int>()
    private var pending: Pair<List<String>, List<RemoteQueueItemDto>>? = null
    /** How long a queue edit of the given size may take to reach the player before the client hears busy. */
    internal var queueWaitMs: (Int) -> Long = ::queueApplyBudgetMs
    val gateway: RemoteHostCommandGateway
        get() = (server.backend as? RemoteHostCommandBackend)?.commands
            ?: throw RemoteServerException(RemoteErrorCode.ITEM_UNAVAILABLE)

    private class Guard(val call: ApplicationCall, val route: RemoteRoute) :
        kotlin.coroutines.AbstractCoroutineContextElement(Key) {
        val targets = linkedSetOf<Pair<RemoteEntityType, String>>()
        companion object Key : kotlin.coroutines.CoroutineContext.Key<Guard>
    }

    suspend fun <T> action(call: ApplicationCall, route: RemoteRoute,
        block: suspend (RemoteEffectiveAccess) -> T): T = mutex.withLock {
        val access = server.authorize(call, route)
        withContext(Guard(call, route) + RemoteMutationAuthorization { recheck() }) {
            val result = block(access)
            server.authorize(call, route)
            result
        }
    }

    /** Authorization is re-read after request bodies and target/ID resolution suspend. */
    suspend fun recheck(): RemoteEffectiveAccess {
        val guard = checkNotNull(currentCoroutineContext()[Guard])
        val access = server.authorize(guard.call, guard.route)
        val state = server.backend.playback.state.value
        for ((entity, id) in guard.targets.toList()) checkTarget(guard.route, access, entity, id)
        val fresh = server.authorize(guard.call, guard.route)
        if (fresh != access) throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        if (server.backend.playback.state.value != state) throw RemoteServerException(RemoteErrorCode.CONFLICT)
        return fresh
    }

    /** Also called by the event hub when local UI changes the queue. */
    @Synchronized fun queueSnapshot(): RemoteQueueSnapshot {
        val state = server.backend.playback.state.value
        val ids = state.queue.map { it.id.toString() }
        val waiting = pending
        if (waiting != null && ids == waiting.second.map { it.songId }) {
            rows = waiting.second
            pending = null
            server.advanceQueueRevision()

        }
        if (pending == null && ids != rows.map { it.songId }) {
            // Preserve each known occurrence across inserts/removes; new occurrences get new IDs.
            val available = rows.groupBy { it.songId }.mapValues { ArrayDeque(it.value) }
            rows = ids.map { id -> available[id]?.removeFirstOrNull() ?: newItem(id) }
            server.advanceQueueRevision()
        }
        val order = state.playOrder.takeIf { it.size == ids.size && it.toSet() == ids.indices.toSet() }
            ?: ids.indices.toList()
        if (playOrder != order) {
            playOrder = order.toList()
            server.advanceQueueRevision()
        }
        return RemoteQueueSnapshot(server.queueRevision.value, state.currentIndex, rows, playOrder)
    }

    suspend fun playerCommand(block: () -> Unit): RemotePlaybackSnapshot {
        withContext(gateway.playerDispatcher) { recheck(); block() }
        server.advancePlaybackRevision()
        return server.playbackSnapshot()
    }

    suspend fun checkTarget(route: RemoteRoute, access: RemoteEffectiveAccess,
        entity: RemoteEntityType, id: String) {
        validId(id)
        currentCoroutineContext()[Guard]?.takeIf { it.route == route }?.targets?.add(entity to id)
        if (!route.libraryScoped || access.allows(RemoteRight.BROWSE_LIBRARY)) return
        val state = server.backend.playback.state.value
        val visibleSongs = (state.queue + listOfNotNull(state.currentSong)).distinctBy { it.id }
        val visible = when (entity) {
            RemoteEntityType.SONG -> visibleSongs.any { it.id.toString() == id }
            RemoteEntityType.ALBUM, RemoteEntityType.ARTIST -> {
                val ids = visibleSongs.map { it.id.toString() }
                ids.chunked(500).any { part ->
                    server.backend.library.songsByIds(part).any { song ->
                        if (entity == RemoteEntityType.ALBUM) song.album?.id == id else song.artists.any { it.id == id }
                    }
                }
            }
            RemoteEntityType.PLAYLIST -> access.allows(RemoteRight.BROWSE_PLAYLISTS)
            else -> false
        } || (access.allows(RemoteRight.BROWSE_PLAYLISTS) && gateway.isInAccessiblePlaylist(entity, id))
        if (!RemoteRoutePermissions.canTarget(route, access, visible)) throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        if (server.backend.playback.state.value != state) throw RemoteServerException(RemoteErrorCode.CONFLICT)
    }

    suspend fun resolve(ids: List<String>): List<MediaItemSpec> {
        require(ids.isNotEmpty() && ids.size <= 500)
        ids.forEach(::validId)
        val result = gateway.resolveSongs(ids)
        if (result.map { it.id } != ids || result.any { it.uri.isBlank() })
            throw RemoteServerException(RemoteErrorCode.ITEM_UNAVAILABLE)
        return result
    }

    suspend fun playItem(request: com.tanos.inami.remote.transport.RemotePlayItemRequest,
        access: RemoteEffectiveAccess): RemotePlaybackSnapshot {
        val queue = queueSnapshot()
        request.expectedQueueRevision?.let { requireRevision(it, queue.revision) }
        if (request.queueItemId != null) {
            requireNotNull(request.expectedQueueRevision)
            val index = queue.items.indexOfFirst { it.itemId == request.queueItemId }
            if (index < 0) throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
            return playerCommand {
                val current = queueSnapshot()
                requireRevision(request.expectedQueueRevision, current.revision)
                val currentIndex = current.items.indexOfFirst { it.itemId == request.queueItemId }
                if (currentIndex < 0) throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
                server.backend.playback.seekToIndex(currentIndex)
                server.backend.playback.play()
            }
        }
        val ids = if (request.stage == null) request.songIds else {
            val fresh = recheck()
            if (!fresh.capabilities.stagedQueue) throw RemoteServerException(RemoteErrorCode.ITEM_UNAVAILABLE)
            val guard = checkNotNull(currentCoroutineContext()[Guard])
            val record = server.client(guard.call)
            queueBuilds.append(record.client.id + ":" + record.tokenHash, request, queue.revision)
                ?: return server.playbackSnapshot()
        }
        val fresh = recheck()
        ids.forEach { checkTarget(RemoteRoute.PLAYER_PLAY_ITEM, fresh, RemoteEntityType.SONG, it) }
        val resolved = ids.chunked(500).flatMap { resolve(it) }
        mutateQueue(queue.revision, ids.map(::newItem)) {
            server.backend.playback.setQueue(resolved, request.startIndex)
        }
        return server.playbackSnapshot()
    }

    suspend fun addQueue(ids: List<String>, expected: Long, playNext: Boolean,
        access: RemoteEffectiveAccess): RemoteQueueSnapshot {
        val route = if (playNext) RemoteRoute.QUEUE_PLAY_NEXT else RemoteRoute.QUEUE_ADD
        ids.forEach { checkTarget(route, access, RemoteEntityType.SONG, it) }
        val queue = queueSnapshot()
        requireRevision(expected, queue.revision)
        val resolved = resolve(ids)
        val desired = queue.items.toMutableList()
        desired.addAll(if (playNext) (queue.currentIndex + 1).coerceIn(0, desired.size) else desired.size, ids.map(::newItem))
        return mutateQueue(expected, desired) {
            if (playNext) resolved.asReversed().forEach(server.backend.playback::playNext)
            else resolved.forEach(server.backend.playback::enqueueResolved)
        }
    }

    suspend fun removeQueue(ids: List<String>, expected: Long): RemoteQueueSnapshot {
        val queue = queueSnapshot()
        requireRevision(expected, queue.revision)
        require(ids.distinct().size == ids.size)
        val indices = ids.map { id -> queue.items.indexOfFirst { it.itemId == id }.also {
            if (it < 0) throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
        } }
        return mutateQueue(expected, queue.items.filter { it.itemId !in ids }) {
            indices.sortedDescending().forEach(server.backend.playback::removeQueueItem)
        }
    }

    suspend fun moveQueue(id: String, to: Int, expected: Long): RemoteQueueSnapshot {
        val queue = queueSnapshot()
        requireRevision(expected, queue.revision)
        val from = queue.items.indexOfFirst { it.itemId == id }
        if (from < 0) throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
        require(to in queue.items.indices)
        val desired = queue.items.toMutableList().apply { add(to, removeAt(from)) }
        return mutateQueue(expected, desired) { server.backend.playback.moveQueueItem(from, to) }
    }

    private suspend fun mutateQueue(expected: Long, desired: List<RemoteQueueItemDto>, command: () -> Unit): RemoteQueueSnapshot {
        val old = queueSnapshot()
        requireRevision(expected, old.revision)
        try {
            withContext(gateway.playerDispatcher) {
                // Recheck after resolving IDs/dispatching: local edits during either must cause conflict.
                recheck()
                val current = queueSnapshot()
                requireRevision(expected, current.revision)
                synchronized(this@RemoteHostCommandHandler) { pending = current.items.map { it.songId } to desired }
                command()
            }
            withTimeout(queueWaitMs(desired.size)) {
                server.backend.playback.state.first { it.queue.map { song -> song.id.toString() } == desired.map { row -> row.songId } }
            }
            return queueSnapshot()
        } catch (timeout: TimeoutCancellationException) {
            // The edit may land just as the wait ends; while it is still pending the snapshot adopts it.
            val landed = queueSnapshot()
            synchronized(this) { pending = null }
            if (landed.items.map { it.songId } == desired.map { it.songId }) return landed
            queueSnapshot()
            throw RemoteServerException(RemoteErrorCode.SERVER_BUSY)
        } catch (failure: Throwable) {
            synchronized(this) { pending = null }
            queueSnapshot()
            throw failure
        }
    }

    companion object {
        fun validId(id: String) {
            require(id.isNotBlank() && id.length <= 256 && id.none { it == '/' || it == '\\' || it.isISOControl() })
        }
        fun requireRevision(expected: Long, actual: Long) {
            require(expected >= 0)
            if (expected != actual) throw RemoteServerException(RemoteErrorCode.CONFLICT)
        }
        private fun newItem(id: String) = RemoteQueueItemDto(UUID.randomUUID().toString(), id)
        /** Large replacements take the player longer; the cap keeps a stuck player from holding the request. */
        fun queueApplyBudgetMs(size: Int): Long = (2_000L + size.coerceAtLeast(0) * 2L).coerceAtMost(15_000L)
    }
}
