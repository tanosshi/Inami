package com.tanos.inami.remote.server

import com.tanos.inami.model.RepeatMode
import com.tanos.inami.remote.auth.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.transport.RemotePairingStatusRequest
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.utils.io.*
import io.ktor.websocket.*
import java.net.InetAddress
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*
import kotlin.time.Duration.Companion.seconds

/** Listener exists only between start and stop; Android lifecycle owns those decisions. */
class RemoteHostServer(
    val backend: RemoteHostBackend,
    val tokens: RemoteTokenRegistry,
    val pairing: RemotePairingManager,
    val tracker: RemoteChangeTracker = RemoteChangeTracker(),
    val maxRequestBytes: Long = 64 * 1024,
    /** Persisted by the host platform; tests may use a fresh key. */
    val hostKey: com.tanos.inami.remote.auth.RemoteHostKey = com.tanos.inami.remote.auth.RemoteHostKey.generate(),
    /** When true the owner runs [followChanges] for the server's whole life, so restarts keep client cursors valid. */
    val continuousJournal: Boolean = false,
    val limits: RemoteRateLimiter = RemoteRateLimiter(),
) {
    /** Readable audio sessions; revoked when a client loses the right, is revoked, or the host stops. */
    val audioSessions = com.tanos.inami.remote.audio.RemoteAudioSessionManager()
    val audioTransfers = com.tanos.inami.remote.audio.RemoteAudioTransfers { backend.sharing.value.audio.maximumSimultaneousTransfers }
    val playReports = RemotePlayReportLedger()

    /** The last failure this host caused (a 5xx) and when, for diagnostics (G12). */
    @Volatile var lastFailure: Pair<RemoteErrorCode, Long>? = null
        private set

    fun recordFailure(code: RemoteErrorCode) {
        lastFailure = code to System.currentTimeMillis()
    }

    /** Whether a paired, unrevoked client currently holds [right]; audio reads check this between chunks. */
    fun clientMay(clientId: String, right: RemoteRight): Boolean =
        tokens.clients().firstOrNull { it.client.id == clientId && !it.revoked && it.tokenHash != null }
            ?.let { access(it).allows(right) } == true

    init { require(maxRequestBytes in 1..(2 * 1024 * 1024)) }
    val commandHandler by lazy { com.tanos.inami.remote.server.routes.RemoteHostCommandHandler(this) }
    private val lifecycle = Mutex()
    @Volatile var eventHub: com.tanos.inami.remote.server.events.RemoteHostEventHub? = null
        internal set
    private val queueCounter = kotlinx.coroutines.flow.MutableStateFlow(System.currentTimeMillis())
    private val playbackCounter = kotlinx.coroutines.flow.MutableStateFlow(System.currentTimeMillis())
    val queueRevision: kotlinx.coroutines.flow.StateFlow<Long> = queueCounter.asStateFlow()
    val playbackRevision: kotlinx.coroutines.flow.StateFlow<Long> = playbackCounter.asStateFlow()

    @Synchronized fun advanceQueueRevision(): Long {
        queueCounter.value += 1
        advancePlaybackRevision()
        return queueCounter.value
    }

    @Synchronized fun advancePlaybackRevision(): Long {
        playbackCounter.value += 1
        return playbackCounter.value
    }
    private var stopEngine: (() -> Unit)? = null
    @Volatile var boundPort: Int? = null
        private set

    suspend fun start(host: String = "0.0.0.0", port: Int = 3001): Int = lifecycle.withLock {
        require(port in 0..65535)
        require(isLanAddress(host, allowAny = true)) { "Host must be a local network address" }
        boundPort?.let { return@withLock it }
        // Without an owner-run journal, local changes while the listener was stopped were missed.
        if (!continuousJournal) tracker.invalidate()
        val engine = embeddedServer(CIO, host = host, port = port) { installRemoteHost(this@RemoteHostServer) }
        try {
            withContext(Dispatchers.IO) { engine.start(wait = false) }
            val actualPort = engine.engine.resolvedConnectors().first().port
            boundPort = actualPort
            stopEngine = { engine.stop(100, 1000) }
            actualPort
        } catch (failure: Throwable) {
            engine.stop(0, 0)
            throw failure
        }
    }

    suspend fun stop() = lifecycle.withLock {
        val stop = stopEngine
        stopEngine = null
        boundPort = null
        pairing.cancelAll()
        audioSessions.revokeAll()
        eventHub?.shutdown()
        eventHub = null
        withContext(Dispatchers.IO) { stop?.invoke() }
    }

    fun client(call: ApplicationCall): PairedClientRecord {
        enforceLan(call)
        val authorization = call.request.headers[HttpHeaders.Authorization]
            ?: throw RemoteServerException(RemoteErrorCode.AUTH_REQUIRED)
        if (!authorization.startsWith("Bearer ", ignoreCase = true))
            throw RemoteServerException(RemoteErrorCode.AUTH_REQUIRED)
        return tokens.authenticate(authorization.substring(7))
    }

    fun access(record: PairedClientRecord): RemoteEffectiveAccess = RemoteAccessPolicy.resolve(
        record.accessLevel, record.permissions.granted, backend.sharing.value, backend.platformCapabilities.value)

    fun authorize(call: ApplicationCall, route: RemoteRoute): RemoteEffectiveAccess {
        val access = access(client(call))
        if (!RemoteRoutePermissions.isAllowed(route, access)) throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        return access
    }

    fun enforceLan(call: ApplicationCall) {
        if (!isLanAddress(call.request.local.remoteAddress)) throw RemoteServerException(RemoteErrorCode.LAN_ONLY)
    }

    suspend inline fun <reified T> body(call: ApplicationCall): T {
        enforceLan(call)
        if (call.request.contentType().withoutParameters() != ContentType.Application.Json)
            throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST, 415)
        val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (length != null && length > maxRequestBytes) throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST, 413)
        val bytes = call.receiveChannel().readRemaining(maxRequestBytes + 1).readByteArray()
        if (bytes.size > maxRequestBytes) throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST, 413)
        return RemoteProtocol.json.decodeFromString(bytes.toString(Charsets.UTF_8))
    }

    suspend fun playbackSnapshot(): RemotePlaybackSnapshot {
        val queue = commandHandler.queueSnapshot()
        val player = backend.playback.state.value
        val position = backend.playback.positionState.value
        val song = player.currentSong
        val current = song?.let {
            backend.library.songsByIds(listOf(it.id.toString())).firstOrNull()
                ?: RemoteSongDto(it.id.toString(), title = it.title, durationMs = it.durationMs)
        }
        return RemotePlaybackSnapshot(
            currentQueueItemId = queue.items.getOrNull(queue.currentIndex)?.itemId,
            playing = player.isPlaying, buffering = player.isBuffering, currentMediaId = current?.id, currentSong = current,
            positionMs = position.positionMs.coerceAtLeast(0), durationMs = player.durationMs.coerceAtLeast(0),
            bufferedPositionMs = position.bufferedPositionMs.coerceAtLeast(0),
            shuffle = player.shuffleEnabled,
            repeat = when (player.repeatMode) { RepeatMode.OFF -> RemoteRepeatMode.OFF; RepeatMode.ONE -> RemoteRepeatMode.ONE; RepeatMode.ALL -> RemoteRepeatMode.ALL },
            queueRevision = queueRevision.value, revision = playbackRevision.value)
    }

    fun revisions(): RemoteRevisions {
        commandHandler.queueSnapshot()
        return RemoteRevisions(
            library = tracker.revision.value,
            queue = queueRevision.value,
            playlists = tracker.areaRevision(RemoteEntityType.PLAYLIST),
            favorites = tracker.areaRevision(RemoteEntityType.FAVORITE),
            history = tracker.areaRevision(RemoteEntityType.HISTORY),
            providers = tracker.areaRevision(RemoteEntityType.PROVIDER),
        )
    }

    suspend fun <T> page(call: ApplicationCall, entity: RemoteEntityType, read: suspend (String?, Int) -> RemoteHostPage<T>): RemotePage<T> {
        val params = call.request.queryParameters
        val limit = params["limit"]?.let { it.toIntOrNull() ?: invalid() } ?: RemoteHostLimits.DEFAULT_PAGE_SIZE
        require(limit in 1..RemoteHostLimits.MAX_PAGE_SIZE)
        // New snapshots pin the collection's own revision, matching what bootstrap reports for it.
        val expected = params["snapshotRevision"]?.let { it.toLongOrNull() ?: invalid() } ?: tracker.areaRevision(entity)
        if (params["cursor"] == null) {
            val scope = entity.name + (call.parameters["playlistId"]?.let { ":$it" } ?: "")
            limits.take(RemoteRateLimiter.Limit.SNAPSHOT_RESTART, client(call).client.id, scope)
        }
        tracker.validateSnapshot(expected, entity)
        val cursor = params["cursor"]
        require(cursor == null || cursor.length <= 4096 && cursor.isNotBlank())
        val page = read(cursor, limit)
        tracker.validateSnapshot(expected, entity)
        require(page.items.size <= limit)
        return RemotePage(page.items, expected, page.nextCursor)
    }

    /** Journals library changes until cancelled; a failed lookup forces clients to resync instead of missing it. */
    suspend fun followChanges() {
        backend.library.changes.collect { change ->
            try { record(change) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { tracker.invalidate() }
        }
    }

    suspend fun record(change: RemoteHostChange) {
        when (change) {
            is RemoteHostChange.Invalidated -> {
                tracker.record(change.entity, RemoteChangeOperation.UPSERT, "*")
            }
            is RemoteHostChange.Deleted -> change.ids.forEach { tracker.record(change.entity, RemoteChangeOperation.DELETE, it) }
            is RemoteHostChange.Upserted -> {
                for (ids in change.ids.chunked(RemoteHostLimits.MAX_IDS_PER_LOOKUP)) {
                    when (change.entity) {
                        RemoteEntityType.SONG -> backend.library.songsByIds(ids).forEach { recordDto(change.entity, it.id, it) }
                        RemoteEntityType.ALBUM -> backend.library.albumsByIds(ids).forEach { recordDto(change.entity, it.id, it) }
                        RemoteEntityType.ARTIST -> backend.library.artistsByIds(ids).forEach { recordDto(change.entity, it.id, it) }
                        RemoteEntityType.GENRE -> backend.library.genresByIds(ids).forEach { recordDto(change.entity, it.id, it) }
                        RemoteEntityType.FOLDER -> backend.library.foldersByIds(ids).forEach { recordDto(change.entity, it.id, it) }
                        RemoteEntityType.PLAYLIST -> backend.library.playlistsByIds(ids).forEach { recordDto(change.entity, it.id, it) }
                        else -> ids.forEach { tracker.record(change.entity, RemoteChangeOperation.UPSERT, it) }
                    }
                }
            }
        }
    }

    private inline fun <reified T> recordDto(entity: RemoteEntityType, id: String, dto: T) {
        tracker.record(entity, RemoteChangeOperation.UPSERT, id, RemoteProtocol.json.encodeToJsonElement(dto))
    }

    fun redactChange(change: RemoteChange, access: RemoteEffectiveAccess): RemoteChange? {
        if (!access.allows(RemoteAccessPolicy.rightFor(change.entity))) return null
        // Full-catalog deltas cannot reveal unrelated artwork/lyrics to playback-only clients.
        if (change.entity in setOf(RemoteEntityType.LYRICS, RemoteEntityType.ARTWORK) && !access.allows(RemoteRight.BROWSE_LIBRARY))
            return null
        if (change.operation == RemoteChangeOperation.DELETE) return change
        val payload = change.payload ?: return if (change.id == "*" || change.entity !in CATALOG_ENTITIES) change else null
        val json = RemoteProtocol.json
        val redacted = when (change.entity) {
            RemoteEntityType.SONG -> json.encodeToJsonElement(HostRedactor.song(json.decodeFromJsonElement<RemoteSongDto>(payload), access))
            RemoteEntityType.ALBUM -> json.encodeToJsonElement(HostRedactor.album(json.decodeFromJsonElement<RemoteAlbumDto>(payload), access))
            RemoteEntityType.ARTIST -> json.encodeToJsonElement(HostRedactor.artist(json.decodeFromJsonElement<RemoteArtistDto>(payload), access))
            RemoteEntityType.GENRE -> json.encodeToJsonElement(HostRedactor.genre(json.decodeFromJsonElement<RemoteGenreDto>(payload), access))
            RemoteEntityType.FOLDER -> json.encodeToJsonElement(HostRedactor.folder(json.decodeFromJsonElement<RemoteFolderDto>(payload), access))
            RemoteEntityType.PLAYLIST -> json.encodeToJsonElement(HostRedactor.playlist(json.decodeFromJsonElement<RemotePlaylistDto>(payload), access))
            // Other collections use invalidation and authoritative paged refreshes.
            else -> return null
        }
        return change.copy(payload = redacted)
    }

    companion object {
        private val CATALOG_ENTITIES = setOf(RemoteEntityType.SONG, RemoteEntityType.ALBUM,
            RemoteEntityType.ARTIST, RemoteEntityType.GENRE, RemoteEntityType.FOLDER)
        private fun invalid(): Nothing = throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST)
        fun isLanAddress(host: String, allowAny: Boolean = false): Boolean {
            val address = try { InetAddress.getByName(host) } catch (_: Exception) { return false }
            val uniqueLocalV6 = address.address.size == 16 && (address.address[0].toInt() and 0xfe) == 0xfc
            return allowAny && address.isAnyLocalAddress || address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress || uniqueLocalV6
        }
    }
}

suspend inline fun <reified T> ApplicationCall.respondRemote(value: T, status: HttpStatusCode = HttpStatusCode.OK) {
    respondText(RemoteProtocol.json.encodeToString(value), ContentType.Application.Json, status)
}

fun remoteErrorStatus(code: RemoteErrorCode): HttpStatusCode = when (code) {
    RemoteErrorCode.AUTH_REQUIRED -> HttpStatusCode.Unauthorized
    RemoteErrorCode.AUTH_DENIED, RemoteErrorCode.AUTH_REVOKED, RemoteErrorCode.PERMISSION_DENIED,
    RemoteErrorCode.LAN_ONLY -> HttpStatusCode.Forbidden
    RemoteErrorCode.NOT_FOUND, RemoteErrorCode.ITEM_UNAVAILABLE -> HttpStatusCode.NotFound
    RemoteErrorCode.CONFLICT -> HttpStatusCode.Conflict
    RemoteErrorCode.FULL_RESYNC_REQUIRED -> HttpStatusCode.Gone
    RemoteErrorCode.INVALID_REQUEST -> HttpStatusCode.BadRequest
    RemoteErrorCode.PROTOCOL_UNSUPPORTED -> HttpStatusCode.UpgradeRequired
    RemoteErrorCode.PROVIDER_RATE_LIMITED, RemoteErrorCode.RATE_LIMITED -> HttpStatusCode.TooManyRequests
    RemoteErrorCode.SERVER_BUSY -> HttpStatusCode.ServiceUnavailable
    RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE -> HttpStatusCode.NotFound
    RemoteErrorCode.AUDIO_STREAM_FORBIDDEN, RemoteErrorCode.AUDIO_DOWNLOAD_FORBIDDEN -> HttpStatusCode.Forbidden
    else -> HttpStatusCode.InternalServerError
}
