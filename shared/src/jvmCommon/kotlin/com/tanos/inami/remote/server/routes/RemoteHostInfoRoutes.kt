package com.tanos.inami.remote.server.routes

import com.tanos.inami.remote.host.RemoteHostFileActions
import com.tanos.inami.remote.host.RemoteRoute
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteHostServer
import com.tanos.inami.remote.server.RemoteServerException
import com.tanos.inami.remote.server.respondRemote
import io.ktor.server.application.*
import io.ktor.server.routing.*

/**
 * What a host tells devices about itself and the file actions it allows (Stage 9): diagnostics (G12),
 * providers (G07), and recycling or restoring songs (G08). Each route is gated by its right in [RemoteRoute].
 */
internal fun Route.installRemoteHostInfo(server: RemoteHostServer) {
    get(RemoteRoute.DIAGNOSTICS.path) {
        server.authorize(call, RemoteRoute.DIAGNOSTICS)
        val failure = server.lastFailure
        call.respondRemote(RemoteDiagnosticsDto(
            protocolVersion = INAMI_REMOTE_PROTOCOL_VERSION,
            serverVersion = server.backend.identity.appVersion,
            libraryRevision = server.revisions().library,
            connectedDevices = server.eventHub?.connectedClientIds?.value?.size ?: 0,
            activeTransfers = server.audioTransfers.activeCount(),
            audioSessions = server.audioSessions.activeSessionCount(),
            lastErrorCode = failure?.first,
            lastErrorAtMs = failure?.second,
        ))
    }
    get(RemoteRoute.PROVIDERS.path) {
        server.authorize(call, RemoteRoute.PROVIDERS)
        call.respondRemote(server.backend.providers?.providers().orEmpty())
    }
    post(RemoteRoute.SONGS_RECYCLE.path) { fileAction(server, call, RemoteRoute.SONGS_RECYCLE) { actions, ids -> actions.recycle(ids) } }
    post(RemoteRoute.SONGS_RESTORE.path) { fileAction(server, call, RemoteRoute.SONGS_RESTORE) { actions, ids -> actions.restore(ids) } }
}

private suspend fun fileAction(
    server: RemoteHostServer,
    call: ApplicationCall,
    route: RemoteRoute,
    action: suspend (RemoteHostFileActions, List<String>) -> List<String>,
) {
    server.authorize(call, route)
    val request = server.body<RemoteSongIdsRequest>(call)
    val actions = server.backend.fileActions ?: throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
    // Access may have changed while the body was read.
    server.authorize(call, route)
    call.respondRemote(RemoteFileActionResult(action(actions, request.songIds.distinct())))
}
