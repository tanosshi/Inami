package com.tanos.inami.remote.okhttp

import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.remote.diagnostics.RemoteLog
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.*
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.network.http.RemoteLanDns
import com.tanos.inami.network.http.RemoteLanHost
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.ByteString
import kotlin.coroutines.resume

/** Dedicated LAN client: no redirects, proxies, cookies, request logging or automatic command retries. */
class OkHttpRemoteTransport(
    private val maxJsonBytes: Long = 2 * 1024 * 1024,
    private val maxArtworkBytes: Long = 8 * 1024 * 1024,
    private val maxEventBytes: Int = 256 * 1024,
    private val timeoutMs: Long = 10_000,
) : RemoteTransport {
    init { require(maxJsonBytes > 0 && maxArtworkBytes > 0 && maxEventBytes > 0 && timeoutMs > 0) }
    private val client = HttpClientProvider.instrument(
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS).callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS).dns(RemoteLanDns()),
    ).build()
    private val lifecycle = Mutex()
    private val state = MutableStateFlow<RemoteConnectionState>(RemoteConnectionState.Disconnected)
    override val connectionState: StateFlow<RemoteConnectionState> = state.asStateFlow()
    private val buffer = RemoteEventBuffer()
    private val eventFlow = MutableSharedFlow<RemoteEventEnvelope>(extraBufferCapacity = 64)
    override val events: Flow<RemoteEventEnvelope> = eventFlow.asSharedFlow()
    private var publisher: Job? = null
    private class Connection(val target: RemoteTarget, val credential: RemoteCredential) {
        @Volatile var socket: WebSocket? = null
        @Volatile var connected = false
        @Volatile var lost = false
    }
    @Volatile private var active: Connection? = null

    override suspend fun connect(target: RemoteTarget, credential: RemoteCredential): RemoteResult<RemoteBootstrap> =
        lifecycle.withLock {
            reset()
            val connection = Connection(target, credential)
            active = connection
            publisher = CoroutineScope(Dispatchers.IO).launch { buffer.events.collect { eventFlow.emit(it) } }
            state.value = RemoteConnectionState.Connecting(target)
            try {
                val bootstrap = request<RemoteBootstrap>(target, credential, "GET", listOf("bootstrap"))
                if (bootstrap is RemoteResult.Failure) {
                    lost(connection, bootstrap.code)
                    return@withLock bootstrap
                }
                val value = (bootstrap as RemoteResult.Success).value
                if (value.deviceId != credential.deviceId) {
                    lost(connection, RemoteErrorCode.IDENTITY_MISMATCH)
                    return@withLock RemoteResult.Failure(RemoteErrorCode.IDENTITY_MISMATCH)
                }
                val opened = openEvents(connection)
                if (opened is RemoteResult.Failure) {
                    lost(connection, opened.code)
                    return@withLock opened
                }
                // A socket failure on an OkHttp thread must not be overwritten by Connected.
                val live = synchronized(connection) {
                    if (active !== connection || connection.lost) false
                    else { connection.connected = true; state.value = RemoteConnectionState.Connected(target); true }
                }
                if (live) RemoteLog.connection(credential.deviceId, "transport-connected", target.host, target.port)
                if (!live) return@withLock RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE)
                bootstrap
            } catch (cancelled: CancellationException) {
                if (active === connection) reset()
                throw cancelled
            }
        }

    override suspend fun disconnect() = lifecycle.withLock { reset() }

    private fun reset() {
        publisher?.cancel()
        publisher = null
        val previous = active
        active = null
        previous?.socket?.cancel()
        buffer.clear()
        state.value = RemoteConnectionState.Disconnected
    }

    private fun lost(connection: Connection, code: RemoteErrorCode) {
        synchronized(connection) {
            if (active !== connection) return
            connection.lost = true
            connection.connected = false
            state.value = RemoteConnectionState.Lost(connection.target, code)
        }
        RemoteLog.connection(connection.credential.deviceId, "transport-lost", connection.target.host, connection.target.port, code)
        connection.socket?.cancel()
    }

    private suspend fun openEvents(connection: Connection): RemoteResult<Unit> {
        val opened = CompletableDeferred<RemoteResult<Unit>>()
        val eventUrl = url(connection.target, listOf("events"), emptyMap())
        val request = Request.Builder().url(eventUrl)
            .header("Authorization", "Bearer ${connection.credential.token}").build()
        fun logSocket(state: String, code: Int, error: Throwable? = null) {
            if (!PerfDiagnostics.enabled) return
            val errorField = if (error != null) {
                " error=${PerfDiagnostics.quote(error.javaClass.simpleName)}"
            } else {
                ""
            }
            PerfDiagnostics.event("http_ws") {
                "state=$state code=$code method=GET host=${eventUrl.host} " +
                    "httpPath=${PerfDiagnostics.quote(eventUrl.encodedPath.take(80))} transport=okhttp " +
                    "origin=OkHttpRemoteTransport.openEvents module=remote.okhttp " +
                    "screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)}$errorField"
            }
        }
        connection.socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                logSocket("open", 101)
                if (active !== connection) { webSocket.cancel(); return }
                opened.complete(RemoteResult.Success(Unit))
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (active !== connection) return
                if (text.length > maxEventBytes || text.toByteArray(Charsets.UTF_8).size > maxEventBytes) {
                    buffer.offer(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED))
                    lost(connection, RemoteErrorCode.INVALID_REQUEST)
                    return
                }
                val event = try { RemoteProtocol.json.decodeFromString<RemoteEventEnvelope>(text) }
                catch (_: SerializationException) { invalidEvent(connection); return }
                catch (_: IllegalArgumentException) { invalidEvent(connection); return }
                if (event.protocolVersion != INAMI_REMOTE_PROTOCOL_VERSION) {
                    lost(connection, RemoteErrorCode.PROTOCOL_UNSUPPORTED)
                    return
                }
                if (event.type != RemoteEventTypes.PLAYBACK_POSITION) RemoteLog.event(event.type, event.revision)
                buffer.offer(event)
                when (event.type) {
                    RemoteEventTypes.AUTH_REVOKED -> lost(connection, RemoteErrorCode.AUTH_REVOKED)
                    RemoteEventTypes.SERVER_SHUTDOWN -> lost(connection, RemoteErrorCode.HOST_STOPPED)
                }
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { invalidEvent(connection) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                logSocket("closing", code)
                webSocket.close(code, null)
                if (state.value !is RemoteConnectionState.Lost) lost(connection, RemoteErrorCode.HOST_OFFLINE)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                logSocket("closed", code)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                // cancel() during disconnect or after a lost connection surfaces as onFailure(IOException: Canceled).
                if (active !== connection || connection.lost) {
                    logSocket("cancelled", response?.code ?: 0)
                } else {
                    logSocket("failed", response?.code ?: 0, t)
                }
                val failure = eventFailure(response)
                val code = failure.code
                opened.complete(failure)
                // Preserve the explicit revoked/protocol failure that caused cancellation.
                if (active === connection && state.value !is RemoteConnectionState.Lost) lost(connection, code)
                response?.close()
            }
        })
        return try { withTimeout(timeoutMs) { opened.await() } }
        catch (_: TimeoutCancellationException) { RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE, retryable = true) }
        catch (cancelled: CancellationException) { connection.socket?.cancel(); throw cancelled }
    }

    private fun eventFailure(response: Response?): RemoteResult.Failure {
        val fallback = when (response?.code) {
            400, 413 -> RemoteErrorCode.INVALID_REQUEST
            401 -> RemoteErrorCode.AUTH_REQUIRED
            403 -> RemoteErrorCode.AUTH_DENIED
            426 -> RemoteErrorCode.PROTOCOL_UNSUPPORTED
            else -> RemoteErrorCode.HOST_OFFLINE
        }
        // A failed upgrade still has an HTTP error envelope. Read a bounded copy only.
        val error = try {
            val bytes = response?.peekBody(maxJsonBytes + 1)?.bytes()
            if (bytes != null && bytes.size <= maxJsonBytes)
                RemoteProtocol.json.decodeFromString<RemoteErrorEnvelope>(bytes.toString(Charsets.UTF_8)).error
            else null
        } catch (_: Exception) { null }
        val code = error?.code ?: fallback
        return RemoteResult.Failure(code, response?.code,
            error?.retryable ?: (fallback == RemoteErrorCode.HOST_OFFLINE), rejectedVersion(code))
    }

    private fun invalidEvent(connection: Connection) {
        if (active !== connection) return
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED))
        lost(connection, RemoteErrorCode.INVALID_REQUEST)
    }

    override suspend fun identify(target: RemoteTarget, deviceId: String, pinnedKey: String?): RemoteResult<String> = safely {
        val challenge = com.tanos.inami.remote.auth.RemoteHostKey.newChallenge()
        when (val result = request<RemoteIdentityProof>(target, null, "GET", listOf("identity"), mapOf("challenge" to challenge))) {
            is RemoteResult.Failure ->
                // A host without this route predates identity keys and must be updated first.
                if (result.httpStatus == 404) RemoteResult.Failure(RemoteErrorCode.PROTOCOL_UNSUPPORTED, 404,
                    compatibility = RemoteProtocolCompatibility.HostTooOld) else result
            is RemoteResult.Success -> {
                val proof = result.value
                val trusted = (pinnedKey == null || proof.identityKey == pinnedKey) &&
                    com.tanos.inami.remote.auth.RemoteHostKey.verify(proof, challenge, deviceId)
                if (trusted) RemoteResult.Success(proof.identityKey) else RemoteResult.Failure(RemoteErrorCode.IDENTITY_MISMATCH)
            }
        }
    }

    override suspend fun startPairing(target: RemoteTarget, request: RemotePairingRequest): RemoteResult<RemotePairingChallenge> =
        safely { this.request(target, null, "POST", listOf("pairing"), body = encode(request)) }
    override suspend fun pollPairing(target: RemoteTarget, requestId: String, clientSecret: String): RemoteResult<RemotePairingResult> =
        safely { request(target, null, "POST", listOf("pairing", requestId, "status"), body = encode(RemotePairingStatusRequest(clientSecret))) }

    private fun url(target: RemoteTarget, path: List<String>, query: Map<String, String>): HttpUrl {
        val builder = HttpUrl.Builder().scheme("http").host(RemoteLanHost.wrap(target.host)).port(target.port)
            .addPathSegment("api").addPathSegment("v1")
        path.forEach { segment ->
            require(segment.isNotBlank() && segment != "." && segment != ".." && segment.length <= 4096)
            builder.addPathSegment(segment)
        }
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build()
    }

    private data class WireResponse(val status: Int, val bytes: ByteArray, val contentType: String?, val etag: String?)
    private class InvalidBody : IOException()
    private suspend fun wire(target: RemoteTarget, credential: RemoteCredential?, method: String,
        path: List<String>, query: Map<String, String>, body: String?, limit: Long, etag: String? = null,
        timeoutMs: Long = this.timeoutMs): RemoteResult<WireResponse> {
        return try {
            val payload = body?.toByteArray(Charsets.UTF_8)
            if (payload != null && payload.size > maxJsonBytes) return RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST)
            val builder = Request.Builder().url(url(target, path, query))
                .header("Accept", "application/json")
            credential?.let { builder.header("Authorization", "Bearer ${it.token}") }
            etag?.let { builder.header("If-None-Match", it) }
            val requestBody = if (method in setOf("POST", "PUT", "PATCH"))
                (payload ?: ByteArray(0)).toRequestBody("application/json; charset=utf-8".toMediaType()) else null
            val http = if (timeoutMs > this.timeoutMs) slowClient else client
            val call = http.newCall(builder.method(method, requestBody).build())
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        RemoteLog.failure(method, path, e)
                        if (continuation.isActive) continuation.resume(RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE, retryable = true))
                    }
                    override fun onResponse(call: Call, response: Response) {
                        val result = try {
                            response.use {
                                val source = it.body?.source()
                                if ((it.body?.contentLength() ?: 0) > limit) throw InvalidBody()
                                val bytes = Buffer()
                                if (source != null) {
                                    while (bytes.size <= limit) {
                                        if (source.read(bytes, minOf(8192L, limit + 1 - bytes.size)) == -1L) break
                                    }
                                }
                                if (bytes.size > limit) throw InvalidBody()
                                RemoteResult.Success(WireResponse(it.code, bytes.readByteArray(), it.header("Content-Type"), it.header("ETag")))
                            }
                        } catch (_: InvalidBody) {
                            RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST)
                        } catch (_: IOException) {
                            RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE, retryable = true)
                        }
                        if (continuation.isActive) continuation.resume(result)
                    }
                })
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IllegalArgumentException) { RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST) }
    }

    private fun error(response: WireResponse): RemoteResult.Failure {
        val envelope = try { RemoteProtocol.json.decodeFromString<RemoteErrorEnvelope>(response.bytes.toString(Charsets.UTF_8)).error }
        catch (_: Exception) { null }
        val fallback = when (response.status) {
            400, 413 -> RemoteErrorCode.INVALID_REQUEST
            426 -> RemoteErrorCode.PROTOCOL_UNSUPPORTED
            401 -> RemoteErrorCode.AUTH_REQUIRED
            403 -> RemoteErrorCode.PERMISSION_DENIED
            404 -> RemoteErrorCode.NOT_FOUND
            409 -> RemoteErrorCode.CONFLICT
            410 -> RemoteErrorCode.FULL_RESYNC_REQUIRED
            429 -> RemoteErrorCode.RATE_LIMITED
            503 -> RemoteErrorCode.SERVER_BUSY
            else -> RemoteErrorCode.INTERNAL_ERROR
        }
        val code = envelope?.code ?: fallback
        return RemoteResult.Failure(code, response.status, envelope?.retryable ?: (response.status >= 500), rejectedVersion(code))
    }

    /** Clients never send their version, so a host that refuses one has judged this client too old. */
    private fun rejectedVersion(code: RemoteErrorCode): RemoteProtocolCompatibility? =
        if (code == RemoteErrorCode.PROTOCOL_UNSUPPORTED) RemoteProtocolCompatibility.ClientTooOld else null

    private suspend inline fun <reified T> request(target: RemoteTarget, credential: RemoteCredential?,
        method: String, path: List<String>, query: Map<String,String> = emptyMap(), body: String? = null,
        timeoutMs: Long = this.timeoutMs): RemoteResult<T> {
        val response = wire(target, credential, method, path, query, body, maxJsonBytes, timeoutMs = timeoutMs)
        if (response is RemoteResult.Failure) {
            RemoteLog.request(method, path, null, response.code)
            return response
        }
        val value = (response as RemoteResult.Success).value
        return withContext(Dispatchers.IO) {
            if (value.status !in 200..299) return@withContext error(value).also { RemoteLog.request(method, path, value.status, it.code) }
            try {
                val parsed = when {
                    T::class == Unit::class -> Unit as T
                    T::class == RemoteBootstrap::class -> RemoteProtocol.decodeBootstrap(value.bytes.toString(Charsets.UTF_8)) as T
                    else -> RemoteProtocol.json.decodeFromString<T>(value.bytes.toString(Charsets.UTF_8))
                }
                RemoteResult.Success(parsed)
            } catch (e: RemoteProtocolException) { RemoteResult.Failure(e.code, value.status, compatibility = e.compatibility) }
            catch (_: SerializationException) { RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST, value.status) }
            catch (_: IllegalArgumentException) { RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST, value.status) }
        }
    }

    /**
     * One request failing on the network (a timeout on weak Wi-Fi, a slow host lookup) does not end
     * the connection: the event socket and its pings decide that. A rejected token does.
     */
    private suspend inline fun <reified T> api(method: String, path: List<String>,
        query: Map<String, String> = emptyMap(), body: String? = null, timeoutMs: Long = this.timeoutMs): RemoteResult<T> {
        val connection = active
        if (connection == null || !connection.connected) return disconnectedFailure()
        val result = request<T>(connection.target, connection.credential, method, path, query, body, timeoutMs)
        if (active !== connection) return RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE)
        if (result is RemoteResult.Failure && result.code in REJECTED_CREDENTIAL) lost(connection, result.code)
        return result
    }

    private fun disconnectedFailure(): RemoteResult.Failure =
        RemoteResult.Failure((state.value as? RemoteConnectionState.Lost)?.code ?: RemoteErrorCode.AUTH_REQUIRED)

    private inline fun <reified T> encode(value: T): String = RemoteProtocol.json.encodeToString(value)
    private fun pageQuery(request: RemotePageRequest): Map<String,String> = buildMap {
        put("limit", request.limit.toString())
        request.cursor?.let { put("cursor", it) }
        request.snapshotRevision?.let { put("snapshotRevision", it.toString()) }
    }
    override suspend fun bootstrap(): RemoteResult<RemoteBootstrap> = safely {
        val connection = active ?: return@safely disconnectedFailure()
        val result = api<RemoteBootstrap>("GET", listOf("bootstrap"))
        if (result is RemoteResult.Success && result.value.deviceId != connection.credential.deviceId) {
            lost(connection, RemoteErrorCode.IDENTITY_MISMATCH)
            RemoteResult.Failure(RemoteErrorCode.IDENTITY_MISMATCH)
        } else result
    }

    override suspend fun songs(request: RemotePageRequest): RemoteResult<RemotePage<RemoteSongDto>> = safely { api("GET", listOf("songs"), pageQuery(request)) }

    override suspend fun albums(request: RemotePageRequest): RemoteResult<RemotePage<RemoteAlbumDto>> = safely { api("GET", listOf("albums"), pageQuery(request)) }

    override suspend fun artists(request: RemotePageRequest): RemoteResult<RemotePage<RemoteArtistDto>> = safely { api("GET", listOf("artists"), pageQuery(request)) }

    override suspend fun genres(request: RemotePageRequest): RemoteResult<RemotePage<RemoteGenreDto>> = safely { api("GET", listOf("genres"), pageQuery(request)) }

    override suspend fun folders(request: RemotePageRequest): RemoteResult<RemotePage<RemoteFolderDto>> = safely { api("GET", listOf("folders"), pageQuery(request)) }

    override suspend fun playlists(request: RemotePageRequest): RemoteResult<RemotePage<RemotePlaylistDto>> = safely { api("GET", listOf("playlists"), pageQuery(request)) }

    override suspend fun favorites(request: RemotePageRequest): RemoteResult<RemotePage<RemoteFavoriteDto>> = safely { api("GET", listOf("favorites"), pageQuery(request)) }

    override suspend fun history(request: RemotePageRequest): RemoteResult<RemotePage<RemoteHistoryEntryDto>> = safely { api("GET", listOf("history"), pageQuery(request)) }

    override suspend fun playlistItems(playlistId: String, request: RemotePageRequest): RemoteResult<RemotePage<RemotePlaylistItemDto>> = safely { api("GET", listOf("playlists", playlistId, "items"), pageQuery(request)) }

    override suspend fun stats(): RemoteResult<RemoteStatsDto> = safely { api("GET", listOf("stats")) }

    override suspend fun changes(afterRevision: Long, limit: Int): RemoteResult<RemoteChanges> = safely { require(afterRevision >= 0 && limit in 1..500); api("GET", listOf("sync", "changes"), mapOf("after" to afterRevision.toString(), "limit" to limit.toString())) }

    override suspend fun lyrics(songId: String): RemoteResult<RemoteLyricsDto> =
        safely { api("GET", listOf("lyrics", songId), timeoutMs = slowTimeoutMs) }

    override suspend fun playback(): RemoteResult<RemotePlaybackSnapshot> = safely { api("GET", listOf("player")) }

    override suspend fun createAudioSession(songId: String, mode: RemoteAudioMode): RemoteResult<RemoteAudioSessionDto> =
        safely { api("POST", listOf("audio", "sessions"), body = encode(RemoteAudioSessionRequest(songId, mode))) }

    override fun audioUrl(sessionId: String): String? {
        val connection = active?.takeIf { it.connected } ?: return null
        if (!sessionId.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null
        return url(connection.target, listOf("audio", "sessions", sessionId), emptyMap()).toString()
    }

    override suspend fun reportPlay(report: RemotePlayReport): RemoteResult<RemotePlayReportResult> =
        safely { api("POST", listOf("history", "plays"), body = encode(report)) }

    override suspend fun peekPlayback(target: RemoteTarget, credential: RemoteCredential, pinnedKey: String):
        RemoteResult<RemotePlaybackSnapshot> =
        when (val identity = identify(target, credential.deviceId, pinnedKey)) {
            is RemoteResult.Failure -> identity
            is RemoteResult.Success -> safely { request(target, credential, "GET", listOf("player")) }
        }

    override suspend fun play(): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "play")) }

    override suspend fun pause(): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "pause")) }

    override suspend fun togglePlayPause(): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "toggle")) }

    override suspend fun next(): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "next")) }

    override suspend fun previous(): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "previous")) }

    override suspend fun seek(positionMs: Long): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "seek"), body = encode(RemoteSeekRequest(positionMs))) }

    override suspend fun setShuffle(enabled: Boolean): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "shuffle"), body = encode(RemoteShuffleRequest(enabled))) }

    override suspend fun setRepeat(mode: RemoteRepeatMode): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "repeat"), body = encode(RemoteRepeatRequest(mode))) }

    override suspend fun playItem(request: RemotePlayItemRequest): RemoteResult<RemotePlaybackSnapshot> = safely { api("POST", listOf("player", "play-item"), body = encode(request)) }

    override suspend fun queue(): RemoteResult<RemoteQueueSnapshot> = safely { api("GET", listOf("queue")) }

    override suspend fun addToQueue(songIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> = safely { api("POST", listOf("queue", "add"), body = encode(RemoteQueueAddRequest(songIds, expectedRevision))) }

    override suspend fun playNext(songIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> = safely { api("POST", listOf("queue", "play-next"), body = encode(RemoteQueueAddRequest(songIds, expectedRevision))) }

    override suspend fun removeFromQueue(itemIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> = safely { api("POST", listOf("queue", "remove"), body = encode(RemoteQueueRemoveRequest(itemIds, expectedRevision))) }

    override suspend fun moveQueueItem(itemId: String, toIndex: Int, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> = safely { api("POST", listOf("queue", "move"), body = encode(RemoteQueueMoveRequest(itemId, toIndex, expectedRevision))) }

    override suspend fun createPlaylist(name: String, description: String?): RemoteResult<RemotePlaylistMutationResult> = safely { api("POST", listOf("playlists"), body = encode(RemotePlaylistCreateRequest(name, description))) }

    override suspend fun updatePlaylist(playlistId: String, request: RemotePlaylistUpdateRequest): RemoteResult<RemotePlaylistMutationResult> = safely { api("PATCH", listOf("playlists", playlistId), body = encode(request)) }

    override suspend fun deletePlaylist(playlistId: String, expectedRevision: Long): RemoteResult<Unit> = safely { require(expectedRevision >= 0); api("DELETE", listOf("playlists", playlistId), mapOf("expectedRevision" to expectedRevision.toString())) }

    override suspend fun addPlaylistItems(playlistId: String, songIds: List<String>, expectedRevision: Long): RemoteResult<RemotePlaylistMutationResult> = safely { api("POST", listOf("playlists", playlistId, "items"), body = encode(RemotePlaylistItemsAddRequest(songIds, expectedRevision))) }

    override suspend fun removePlaylistItems(playlistId: String, itemIds: List<String>, expectedRevision: Long): RemoteResult<RemotePlaylistMutationResult> = safely { api("POST", listOf("playlists", playlistId, "items", "remove"), body = encode(RemotePlaylistItemsRemoveRequest(itemIds, expectedRevision))) }

    override suspend fun movePlaylistItem(playlistId: String, itemId: String, toIndex: Int, expectedRevision: Long): RemoteResult<RemotePlaylistMutationResult> = safely { api("POST", listOf("playlists", playlistId, "items", "move"), body = encode(RemotePlaylistItemMoveRequest(itemId, toIndex, expectedRevision))) }

    override suspend fun setFavorite(entity: RemoteFavoriteEntity, id: String, favorite: Boolean): RemoteResult<RemoteFavoriteDto> = safely { api("PUT", listOf("favorites", entity.wireName, id), body = encode(RemoteFavoriteRequest(favorite))) }

    override suspend fun diagnostics(): RemoteResult<RemoteDiagnosticsDto> = safely { api("GET", listOf("diagnostics")) }

    override suspend fun providers(): RemoteResult<List<RemoteProviderDto>> = safely { api("GET", listOf("providers")) }

    override suspend fun recycleSongs(songIds: List<String>): RemoteResult<List<String>> =
        safely { api<RemoteFileActionResult>("POST", listOf("songs", "recycle"), body = encode(RemoteSongIdsRequest(songIds))) }.map { it.songIds }

    override suspend fun restoreSongs(songIds: List<String>): RemoteResult<List<String>> =
        safely { api<RemoteFileActionResult>("POST", listOf("songs", "restore"), body = encode(RemoteSongIdsRequest(songIds))) }.map { it.songIds }

    /** The host's tag writer can take a while on large files. */
    override suspend fun editSongMetadata(songId: String, request: RemoteMetadataEditRequest): RemoteResult<RemoteMetadataEditResult> =
        safely { api("PATCH", listOf("songs", songId, "metadata"), body = encode(request), timeoutMs = slowTimeoutMs) }

    override suspend fun downloads(): RemoteResult<RemoteDownloadsDto> = safely { api("GET", listOf("downloads")) }

    override suspend fun startDownloads(songIds: List<String>): RemoteResult<RemoteDownloadStartResult> =
        safely { api("POST", listOf("downloads"), body = encode(RemoteSongIdsRequest(songIds))) }


    override suspend fun artwork(ref: RemoteArtworkRef, maxDimensionPx: Int, ifNoneMatch: String?): RemoteResult<RemoteArtworkResponse> = safely {
        require(ref.entity in setOf("song", "album", "artist", "playlist") && maxDimensionPx in 1..1200)
        val connection = active
        if (connection == null || !connection.connected) return@safely disconnectedFailure()
        val size = when { maxDimensionPx <= 160 -> "small"; maxDimensionPx <= 512 -> "medium"; else -> "large" }
        val raw = wire(connection.target, connection.credential, "GET", listOf("artwork", ref.entity, ref.id),
            mapOf("size" to size), null, maxArtworkBytes, ifNoneMatch, slowTimeoutMs)
        if (active !== connection) return@safely RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE)
        if (raw is RemoteResult.Failure) return@safely raw
        val value = (raw as RemoteResult.Success).value
        when {
            value.status == 304 -> RemoteResult.Success(RemoteArtworkResponse.NotModified)
            value.status !in 200..299 -> error(value).also {
                if (it.code in REJECTED_CREDENTIAL) lost(connection, it.code)
            }
            value.contentType?.substringBefore(';') !in setOf("image/jpeg", "image/png", "image/webp") ->
                RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST)
            else -> RemoteResult.Success(RemoteArtworkResponse.Image(value.bytes, value.contentType!!.substringBefore(';'), value.etag ?: ref.revision))
        }
    }

    /** Lyrics can wait on host provider lookups; large artwork can be slow on weak Wi-Fi. */
    private val slowTimeoutMs = timeoutMs * 3
    private val slowClient = client.newBuilder()
        .readTimeout(slowTimeoutMs, TimeUnit.MILLISECONDS).callTimeout(slowTimeoutMs, TimeUnit.MILLISECONDS).build()

    private companion object {
        val REJECTED_CREDENTIAL = setOf(RemoteErrorCode.AUTH_REQUIRED, RemoteErrorCode.AUTH_DENIED, RemoteErrorCode.AUTH_REVOKED)
    }

    private suspend inline fun <T> safely(block: () -> RemoteResult<T>): RemoteResult<T> =
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IllegalArgumentException) { RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST) }
}
