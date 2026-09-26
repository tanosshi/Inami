package com.tanos.inami.remote.server.routes

import com.tanos.inami.remote.host.RemoteHostFileActions
import com.tanos.inami.remote.server.HostRedactor
import com.tanos.inami.remote.host.RemoteRoute
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteHostServer
import com.tanos.inami.remote.server.RemoteServerException
import com.tanos.inami.remote.server.respondRemote
import io.ktor.server.application.*
import io.ktor.server.routing.*

/**
 * What a host tells devices about itself and the actions it allows on its own files (Stage 9): diagnostics (G12),
 * providers (G07), recycling or restoring songs (G08), song info edits (G11) and downloads (G02). Each route is
 * gated by its right in [RemoteRoute].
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

    patch(RemoteRoute.SONG_METADATA.path) {
        server.authorize(call, RemoteRoute.SONG_METADATA)
        val songId = requireNotNull(call.parameters["songId"]).also { require(it.length <= 128) }
        val request = server.body<RemoteMetadataEditRequest>(call)
        val editor = server.backend.metadataEditor ?: throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        server.authorize(call, RemoteRoute.SONG_METADATA)
        val outcome = editor.edit(songId, request)
        // The saved song as this device may see it now, so its list updates before the next sync.
        val access = server.authorize(call, RemoteRoute.SONG_METADATA)
        val song = if (outcome == RemoteMetadataEditOutcome.SAVED) {
            server.backend.library.songsByIds(listOf(songId)).firstOrNull()?.let { HostRedactor.song(it, access) }
        } else null
        call.respondRemote(RemoteMetadataEditResult(outcome, song))
    }

    get(RemoteRoute.DOWNLOADS.path) {
        server.authorize(call, RemoteRoute.DOWNLOADS)
        val downloads = server.backend.downloads ?: throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        val items = downloads.downloads()
        server.authorize(call, RemoteRoute.DOWNLOADS)
        call.respondRemote(RemoteDownloadsDto(items))
    }
    post(RemoteRoute.DOWNLOADS_START.path) {
        server.authorize(call, RemoteRoute.DOWNLOADS_START)
        val request = server.body<RemoteSongIdsRequest>(call)
        val downloads = server.backend.downloads ?: throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        server.authorize(call, RemoteRoute.DOWNLOADS_START)
        call.respondRemote(downloads.download(request.songIds.distinct()))
    }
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
