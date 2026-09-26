package com.tanos.inami.remote.server

import com.tanos.inami.remote.diagnostics.RemoteLog
import com.tanos.inami.remote.server.events.RemoteHostEventHub
import com.tanos.inami.remote.auth.*
import com.tanos.inami.remote.server.routes.installRemoteAudio
import com.tanos.inami.remote.server.routes.installRemoteHostCommands
import com.tanos.inami.remote.server.routes.installRemoteHostInfo
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.transport.RemotePairingStatusRequest
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.util.AttributeKey
import io.ktor.websocket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlin.time.Duration.Companion.seconds

/** Public for a JVM testApplication; production calls through RemoteHostServer.start(). */
fun Application.installRemoteHost(server: RemoteHostServer) {
    install(ContentNegotiation) { json(RemoteProtocol.json) }
    install(WebSockets) {
        pingPeriod = 20.seconds
        timeout = 30.seconds
        maxFrameSize = 256 * 1024
        masking = false
    }
    install(StatusPages) {
        exception<Throwable> { call, failure ->
            if (failure is CancellationException) throw failure
            val code = when (failure) {
                is RemoteAuthException -> failure.code
                is RemoteServerException -> failure.code
                is SerializationException, is IllegalArgumentException -> RemoteErrorCode.INVALID_REQUEST
                else -> RemoteErrorCode.INTERNAL_ERROR
            }
            val status = (failure as? RemoteServerException)?.status?.let(HttpStatusCode::fromValue) ?: remoteErrorStatus(code)
            (failure as? RemoteServerException)?.retryAfterSeconds?.let { call.response.headers.append(HttpHeaders.RetryAfter, it.toString()) }
            // Diagnostics show the host's own failures, never a client's mistakes (G12).
            if (status.value >= 500) server.recordFailure(code)
            RemoteLog.hostRequest(call.request.httpMethod.value,
                call.request.path().split('/').filter { it.isNotEmpty() }.drop(2), status.value, code)
            call.respondRemote(RemoteErrorEnvelope(RemoteError(code, code.name, status.value >= 500,
                (failure as? RemoteServerException)?.right)), status)
        }
    }
    if (!server.continuousJournal) launch { server.followChanges() }
    val events = RemoteHostEventHub(server, this)
    server.eventHub = events
    monitor.subscribe(ApplicationStopped) { events.cancel() }

    server.audioSessions.startSweeping(this)
    routing {
        installRemoteHostCommands(server)
        installRemoteAudio(server, server.commandHandler)
        installRemoteHostInfo(server)
        post(RemoteRoute.PAIRING_START.path) {
            val request = server.body<RemotePairingRequest>(call)
            call.respondRemote(server.pairing.request(request, call.request.local.remoteAddress))
        }
        post(RemoteRoute.PAIRING_STATUS.path) {
            val body = server.body<RemotePairingStatusRequest>(call)
            val id = requireNotNull(call.parameters["requestId"])
            require(id.length <= 128)
            val result = server.pairing.poll(id, body.clientSecret)
            call.respondRemote(result.copy(device = result.device?.copy(identityKey = server.hostKey.publicKey)))
        }
        get(RemoteRoute.IDENTITY.path) {
            server.enforceLan(call)
            val challenge = call.request.queryParameters["challenge"]
            require(challenge != null && com.tanos.inami.remote.auth.RemoteHostKey.isChallenge(challenge))
            call.respondRemote(server.hostKey.prove(challenge, server.backend.identity.id, INAMI_REMOTE_PROTOCOL_VERSION))
        }
        get(RemoteRoute.BOOTSTRAP.path) {
            server.authorize(call, RemoteRoute.BOOTSTRAP)
            server.limits.take(RemoteRateLimiter.Limit.BOOTSTRAP, server.client(call).client.id)
            val playback = server.playbackSnapshot()
            val access = server.authorize(call, RemoteRoute.BOOTSTRAP)
            call.respondRemote(HostRedactor.bootstrap(server.backend.identity, server.backend.identity.appVersion,
                access, server.revisions(), playback))
        }
        get(RemoteRoute.SONGS.path) {
            server.authorize(call, RemoteRoute.SONGS)
            val page = server.page(call, RemoteEntityType.SONG, server.backend.library::songs)
            val access = server.authorize(call, RemoteRoute.SONGS)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.song(it, access) }))
        }
        get(RemoteRoute.ALBUMS.path) {
            server.authorize(call, RemoteRoute.ALBUMS)
            val page = server.page(call, RemoteEntityType.ALBUM, server.backend.library::albums)
            val access = server.authorize(call, RemoteRoute.ALBUMS)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.album(it, access) }))
        }
        get(RemoteRoute.ARTISTS.path) {
            server.authorize(call, RemoteRoute.ARTISTS)
            val page = server.page(call, RemoteEntityType.ARTIST, server.backend.library::artists)
            val access = server.authorize(call, RemoteRoute.ARTISTS)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.artist(it, access) }))
        }
        get(RemoteRoute.GENRES.path) {
            server.authorize(call, RemoteRoute.GENRES)
            val page = server.page(call, RemoteEntityType.GENRE, server.backend.library::genres)
            val access = server.authorize(call, RemoteRoute.GENRES)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.genre(it, access) }))
        }
        get(RemoteRoute.FOLDERS.path) {
            server.authorize(call, RemoteRoute.FOLDERS)
            val page = server.page(call, RemoteEntityType.FOLDER, server.backend.library::folders)
            val access = server.authorize(call, RemoteRoute.FOLDERS)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.folder(it, access) }))
        }
        get(RemoteRoute.PLAYLISTS.path) {
            server.authorize(call, RemoteRoute.PLAYLISTS)
            val page = server.page(call, RemoteEntityType.PLAYLIST, server.backend.library::playlists)
            val access = server.authorize(call, RemoteRoute.PLAYLISTS)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.playlist(it, access) }))
        }
        get(RemoteRoute.FAVORITES.path) {
            server.authorize(call, RemoteRoute.FAVORITES)
            val page = server.page(call, RemoteEntityType.FAVORITE, server.backend.library::favorites)
            val access = server.authorize(call, RemoteRoute.FAVORITES)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.favorite(it, access) }))
        }
        get(RemoteRoute.HISTORY.path) {
            server.authorize(call, RemoteRoute.HISTORY)
            val page = server.page(call, RemoteEntityType.HISTORY, server.backend.library::history)
            val access = server.authorize(call, RemoteRoute.HISTORY)
            call.respondRemote(page.copy(items = page.items.mapNotNull { HostRedactor.history(it, access) }))
        }

        get(RemoteRoute.PLAYLIST_ITEMS.path) {
            server.authorize(call, RemoteRoute.PLAYLIST_ITEMS)
            val playlistId = requireNotNull(call.parameters["playlistId"])
            val page = server.page(call, RemoteEntityType.PLAYLIST_ITEM) { cursor, limit -> server.backend.library.playlistItems(playlistId, cursor, limit) }
            server.authorize(call, RemoteRoute.PLAYLIST_ITEMS)
            call.respondRemote(page.copy(items = page.items.map(HostRedactor::playlistItem)))
        }
        get(RemoteRoute.STATS.path) {
            server.authorize(call, RemoteRoute.STATS)
            val data = server.backend.library.stats(100)
            val stats = HostRedactor.stats(data, server.authorize(call, RemoteRoute.STATS))
                ?: throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
            call.respondRemote(stats)
        }
        get(RemoteRoute.SYNC_CHANGES.path) {
            val access = server.authorize(call, RemoteRoute.SYNC_CHANGES)
            val after = call.request.queryParameters["after"]?.toLongOrNull()
                ?: throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST)
            val limit = call.request.queryParameters["limit"]?.let { it.toIntOrNull()
                ?: throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST) } ?: 500
            val changes = server.tracker.changes(after, limit)
            call.respondRemote(changes.copy(changes = changes.changes.mapNotNull { server.redactChange(it, access) }))
        }
        // Authenticate before the upgrade so rejected clients receive the normal HTTP error envelope.
        val socketClient = AttributeKey<PairedClientRecord>("inami-remote-client")
        route(RemoteRoute.EVENTS.path) {
            intercept(ApplicationCallPipeline.Call) {
                call.attributes.put(socketClient, server.client(call))
            }
            webSocket { events.serve(call.attributes[socketClient], this) }
        }
    }
}
