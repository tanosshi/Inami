package com.tanos.inami.remote.server.events

import com.tanos.inami.remote.diagnostics.RemoteLog
import com.tanos.inami.model.Lyrics
import com.tanos.inami.remote.auth.PairedClientRecord
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.*
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** Application-owned event work. Each socket owns a bounded outbox and an independent writer. */
class RemoteHostEventHub(private val server: RemoteHostServer, parent: CoroutineScope) {
    private val owner = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + owner)
    private val clients = ConcurrentHashMap<Long, Client>()
    private val sequence = AtomicLong()
    private val membership = Any()
    private val count = MutableStateFlow(0)
    val clientCount: StateFlow<Int> = count.asStateFlow()
    private val connectedIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedClientIds: StateFlow<Set<String>> = connectedIds.asStateFlow()
    private fun updateMembership() = synchronized(membership) {
        val live = if (stopped) emptyList() else clients.values.filter { liveRecord(it) != null }
        count.value = live.size
        connectedIds.value = live.mapTo(mutableSetOf()) { it.original.client.id }
    }
    private val tickCount = AtomicLong()
    internal val positionTickCount: Long get() = tickCount.get()
    @Volatile private var stopped = false
    @Volatile private var currentLyrics: Pair<Long, Lyrics>? = null

    private class Client(val original: PairedClientRecord, val socket: DefaultWebSocketServerSession) {
        val outbox = HostEventOutbox()
        val finished = CompletableDeferred<Unit>()
        @Volatile var access: RemoteEffectiveAccess? = null
    }

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            server.tokens.clientSnapshots.collect { refreshAccess() }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            combine(server.backend.sharing, server.backend.platformCapabilities) { sharing, platform -> sharing to platform }
                .drop(1).collect {
                    // Clear old journal data before telling clients to fetch their new grants.
                    server.tracker.invalidate()
                    refreshAccess(force = true)
                }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            server.backend.playback.state.drop(1).collect {
                server.commandHandler.queueSnapshot()
                server.advancePlaybackRevision()
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var previous: RemotePlaybackSnapshot? = null
            server.playbackRevision.collect {
                try {
                    val snapshot = server.playbackSnapshot()
                    val payload = RemoteProtocol.json.encodeToJsonElement(snapshot)
                    broadcast(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_STATE, snapshot.revision, payload))
                    if (previous != null && snapshot.currentQueueItemId != previous?.currentQueueItemId ||
                        previous != null && snapshot.currentMediaId != previous?.currentMediaId)
                    {
                        broadcast(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_TRACK_CHANGED, snapshot.revision, payload))
                        broadcast(RemoteEventEnvelope(RemoteEventTypes.THEME_CHANGED, snapshot.revision))
                    }
                    if (previous != null && snapshot.buffering != previous?.buffering)
                        broadcast(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_BUFFERING, snapshot.revision, payload))
                    previous = snapshot
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { broadcast(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED)) }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            server.queueRevision.drop(1).collect {
                broadcast(RemoteEventEnvelope(RemoteEventTypes.QUEUE_CHANGED, it))
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var after = server.tracker.revision.value
            server.tracker.revision.drop(1).collect {
                delay(50) // Coalesce catalog invalidation bursts; journal remains authoritative.
                try {
                    val changes = mutableListOf<RemoteChange>()
                    do {
                        val page = server.tracker.changes(after, 500)
                        changes += page.changes
                        after = page.toRevision
                    } while (page.nextCursor != null && changes.size <= 2048)
                    if (changes.size > 2048) broadcast(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED, after))
                    else publishChanges(changes, after)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: RemoteServerException) {
                    after = server.tracker.revision.value
                    broadcast(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED, after))
                }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            combine(count, server.backend.playback.state) { n, state -> if (n > 0) state.currentSong?.id else null }
                .distinctUntilChanged().collectLatest { id ->
                    currentLyrics = null
                    if (id != null) {
                        try { server.backend.lyrics.observeLyrics(id).collect { currentLyrics = id to it } }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { currentLyrics = null }
                    }
                }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            combine(count, server.backend.playback.state) { n, state -> n > 0 && state.isPlaying }
                .distinctUntilChanged().collectLatest { ticking ->
                    if (ticking) while (currentCoroutineContext().isActive) {
                        delay(250)
                        positionTick()
                    }
                }
        }
    }

    private fun liveRecord(client: Client): PairedClientRecord? =
        server.tokens.clients().firstOrNull { it.client.id == client.original.client.id &&
            it.tokenHash == client.original.tokenHash && !it.revoked && !it.client.isLegacy }

    private fun refreshAccess(force: Boolean = false) {
        clients.values.forEach { client ->
            val record = liveRecord(client)
            if (record == null) {
                client.outbox.offer(RemoteEventEnvelope(RemoteEventTypes.AUTH_REVOKED))
            } else {
                val access = server.access(record)
                if (force || client.access != access) {
                    client.access = access
                    // Audio sessions end as soon as their right does, not at their next read.
                    server.audioSessions.revokeWhere { session ->
                        session.clientId == record.client.id &&
                            !access.allows(com.tanos.inami.remote.server.routes.remoteAudioRight(session.mode))
                    }
                    client.outbox.offer(RemoteEventEnvelope(RemoteEventTypes.PERMISSIONS_CHANGED, server.tracker.revision.value))
                }
            }
        }
        updateMembership()
    }

    suspend fun serve(record: PairedClientRecord, socket: DefaultWebSocketServerSession) = coroutineScope {
        if (stopped) { socket.close(CloseReason(CloseReason.Codes.GOING_AWAY, "Server stopped")); return@coroutineScope }
        val client = Client(record, socket)
        client.access = server.access(record)
        val id = synchronized(membership) {
            if (stopped) null else sequence.incrementAndGet().also {
                clients[it] = client
                updateMembership()
            }
        }
        if (id == null) { socket.close(CloseReason(CloseReason.Codes.GOING_AWAY, "Server stopped")); return@coroutineScope }
        try {
            if (liveRecord(client) == null) client.outbox.offer(RemoteEventEnvelope(RemoteEventTypes.AUTH_REVOKED))
            else {
                RemoteLog.host("client-connected", record.client.id)
                server.tokens.markConnected(record.client.id)
                client.outbox.offer(RemoteEventEnvelope(RemoteEventTypes.CONNECTION_READY, server.tracker.revision.value))
            }
            val writer = launch {
                while (isActive) {
                    val event = client.outbox.receive()
                    val outgoing = render(event, client) ?: continue
                    var wire = RemoteProtocol.json.encodeToString(outgoing)
                    if (wire.toByteArray(Charsets.UTF_8).size > 256 * 1024)
                        wire = RemoteProtocol.json.encodeToString(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED))
                    withTimeout(5_000) { socket.send(Frame.Text(wire)) }
                    if (outgoing.type in TERMINAL) {
                        withTimeoutOrNull(1_000) { socket.flush(); socket.close(CloseReason(CloseReason.Codes.NORMAL, outgoing.type)) }
                        break
                    }
                }
            }
            val reader = launch {
                for (frame in socket.incoming) {
                    if (frame is Frame.Text || frame is Frame.Binary) {
                        socket.close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Client commands use HTTP"))
                        break
                    }
                }
            }
            writer.invokeOnCompletion { reader.cancel() }
            reader.invokeOnCompletion { writer.cancel() }
            writer.join()
            reader.cancelAndJoin()
        } finally {
            synchronized(membership) {
                clients.remove(id)
                updateMembership()
            }
            RemoteLog.host("client-disconnected", record.client.id)
            client.finished.complete(Unit)
        }
    }

    /** Re-check grants at send time so queued data cannot survive a permission downgrade. */
    private suspend fun render(event: RemoteEventEnvelope, client: Client): RemoteEventEnvelope? {
        val record = liveRecord(client) ?: return RemoteEventEnvelope(RemoteEventTypes.AUTH_REVOKED)
        val access = server.access(record)
        val visible = targetVisible(event, access)
        val current = liveRecord(client) ?: return RemoteEventEnvelope(RemoteEventTypes.AUTH_REVOKED)
        // Target checks may suspend: discard an envelope prepared under withdrawn grants.
        if (server.access(current) != access) return RemoteEventEnvelope(RemoteEventTypes.PERMISSIONS_CHANGED)
        if (!RemoteAccessPolicy.canReceiveEvent(access, event.type, visible)) return null
        return try {
            if (event.type in PLAYBACK_SNAPSHOTS) {
                val snapshot = RemoteProtocol.json.decodeFromJsonElement<RemotePlaybackSnapshot>(event.payload)
                event.copy(payload = RemoteProtocol.json.encodeToJsonElement(HostRedactor.playback(snapshot, access)))
            } else event
        } catch (_: Exception) { RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED) }
    }

    private suspend fun targetVisible(event: RemoteEventEnvelope, access: RemoteEffectiveAccess): Boolean {
        if (event.type != RemoteEventTypes.LYRICS_CHANGED && event.type != RemoteEventTypes.ARTWORK_CHANGED) return false
        if (access.allows(RemoteRight.BROWSE_LIBRARY)) return true
        val payload = event.payload as? JsonObject ?: return event.type == RemoteEventTypes.ARTWORK_CHANGED
        val entityName = payload["entity"]?.jsonPrimitive?.content ?: "song"
        val id = (payload["songId"] ?: payload["id"])?.jsonPrimitive?.content ?: return false
        if (id == "*") return event.type == RemoteEventTypes.LYRICS_CHANGED
        val entity = RemoteArtworkEntity.fromWireName(entityName) ?: return false
        val route = if (event.type == RemoteEventTypes.LYRICS_CHANGED) RemoteRoute.LYRICS else when (entity) {
            RemoteArtworkEntity.SONG -> RemoteRoute.ARTWORK_SONG
            RemoteArtworkEntity.ALBUM -> RemoteRoute.ARTWORK_ALBUM
            RemoteArtworkEntity.ARTIST -> RemoteRoute.ARTWORK_ARTIST
            RemoteArtworkEntity.PLAYLIST -> RemoteRoute.ARTWORK_PLAYLIST
        }
        return try {
            server.commandHandler.checkTarget(route, access, RemoteEntityType.valueOf(entity.name), id)
            true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
    }
    private fun broadcast(event: RemoteEventEnvelope) {
        clients.values.forEach { it.outbox.offer(event) }
    }

    private var lastLine: Pair<Long, Int>? = null
    private fun positionTick() {
        if (clients.isEmpty() || !server.backend.playback.state.value.isPlaying) return
        tickCount.incrementAndGet()
        val state = server.backend.playback.state.value
        val position = server.backend.playback.positionState.value
        broadcast(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_POSITION, server.playbackRevision.value,
            buildJsonObject {
                put("positionMs", position.positionMs.coerceAtLeast(0))
                put("durationMs", state.durationMs.coerceAtLeast(0))
                put("bufferedPositionMs", position.bufferedPositionMs.coerceAtLeast(0))
                put("playing", state.isPlaying)
                put("buffering", state.isBuffering)
                put("revision", server.playbackRevision.value)
            }))
        val lyrics = currentLyrics?.takeIf { it.first == state.currentSong?.id }
        val lines = (lyrics?.second as? Lyrics.Synced)?.lines
        if (lines != null) {
            val line = lines.indexOfLast { it.startMs <= position.positionMs }
            val key = lyrics.first to line
            if (key != lastLine) {
                lastLine = key
                broadcast(RemoteEventEnvelope(RemoteEventTypes.LYRICS_CURRENT_LINE, payload = buildJsonObject {
                    put("songId", lyrics.first.toString()); put("lineIndex", line); put("positionMs", position.positionMs)
                }))
            }
        } else lastLine = null
    }

    private fun publishChanges(changes: List<RemoteChange>, revision: Long) {
        if (changes.isEmpty()) return
        for ((entity, entries) in changes.groupBy { it.entity }) {
            val type = when (entity) {
                RemoteEntityType.SONG -> RemoteEventTypes.SONG_CHANGED
                RemoteEntityType.ALBUM -> RemoteEventTypes.ALBUM_CHANGED
                RemoteEntityType.ARTIST -> RemoteEventTypes.ARTIST_CHANGED
                RemoteEntityType.GENRE -> RemoteEventTypes.GENRE_CHANGED
                RemoteEntityType.FOLDER -> RemoteEventTypes.LIBRARY_REVISION
                RemoteEntityType.PLAYLIST, RemoteEntityType.PLAYLIST_ITEM -> RemoteEventTypes.PLAYLIST_CHANGED
                RemoteEntityType.FAVORITE -> RemoteEventTypes.FAVOURITES_CHANGED
                RemoteEntityType.HISTORY -> RemoteEventTypes.HISTORY_CHANGED
                RemoteEntityType.STATS -> RemoteEventTypes.STATS_CHANGED
                RemoteEntityType.LYRICS -> RemoteEventTypes.LYRICS_CHANGED
                RemoteEntityType.ARTWORK -> RemoteEventTypes.ARTWORK_CHANGED
                RemoteEntityType.PROVIDER -> RemoteEventTypes.PROVIDERS_CHANGED
            }
            if (entity in setOf(RemoteEntityType.LYRICS, RemoteEntityType.ARTWORK)) {
                entries.distinctBy { it.id }.forEach { entry ->
                    // Identity only; never include raw DTOs or unvalidated location-like identifiers.
                    if (entry.id == "*") {
                        if (entity == RemoteEntityType.ARTWORK) broadcast(RemoteEventEnvelope(type, revision))
                        else {
                            broadcast(RemoteEventEnvelope(type, revision, buildJsonObject { put("songId", "*") }))
                        }
                        return@forEach
                    }
                    val parts = entry.id.split(':', limit = 2)
                    val id = if (entity == RemoteEntityType.ARTWORK && parts.size == 2) parts[1] else entry.id
                    if (RemoteRedactor.isLocationLike(id) || id.length > 256) return@forEach
                    if (entity == RemoteEntityType.ARTWORK && parts.size == 2 && RemoteArtworkEntity.fromWireName(parts[0]) == null) return@forEach
                    broadcast(RemoteEventEnvelope(type, revision, buildJsonObject {
                        if (entity == RemoteEntityType.LYRICS) put("songId", id)
                        else { put("entity", if (parts.size == 2) parts[0] else "song"); put("id", id) }
                    }))
                }
            } else {
                // Area events carry the area's own revision, which is what bootstrap and snapshots report for it.
                val eventRevision = RemoteChangeTracker.areaOf(entity)
                    ?.let { area -> changes.filter { it.entity in area }.maxOf { it.revision } } ?: revision
                broadcast(RemoteEventEnvelope(type, eventRevision))
                if (entries.any { it.operation == RemoteChangeOperation.DELETE }) {
                    val deleted = when (entity) {
                        RemoteEntityType.SONG -> RemoteEventTypes.SONG_DELETED
                        RemoteEntityType.PLAYLIST -> RemoteEventTypes.PLAYLIST_DELETED
                        else -> null
                    }
                    if (deleted != null) broadcast(RemoteEventEnvelope(deleted, eventRevision))
                }
            }
        }
        if (changes.any { it.entity in CATALOG })
            broadcast(RemoteEventEnvelope(RemoteEventTypes.LIBRARY_REVISION, revision))
    }

    suspend fun shutdown() {
        val current = synchronized(membership) {
            stopped = true
            updateMembership()
            clients.values.toList()
        }
        current.forEach { it.outbox.offer(RemoteEventEnvelope(RemoteEventTypes.SERVER_SHUTDOWN)) }
        withTimeoutOrNull(1_500) { current.forEach { it.finished.await() } }
        current.forEach { it.socket.cancel("Remote host stopped") }
        owner.cancel()
    }

    fun cancel() { stopped = true; updateMembership(); owner.cancel() }

    companion object {
        private val TERMINAL = setOf(RemoteEventTypes.AUTH_REVOKED, RemoteEventTypes.SERVER_SHUTDOWN)
        private val PLAYBACK_SNAPSHOTS = setOf(RemoteEventTypes.PLAYBACK_STATE,
            RemoteEventTypes.PLAYBACK_TRACK_CHANGED, RemoteEventTypes.PLAYBACK_BUFFERING)
        private val CATALOG = setOf(RemoteEntityType.SONG, RemoteEntityType.ALBUM, RemoteEntityType.ARTIST,
            RemoteEntityType.GENRE, RemoteEntityType.FOLDER)
    }
}
