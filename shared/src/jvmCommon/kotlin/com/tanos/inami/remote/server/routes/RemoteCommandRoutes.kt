package com.tanos.inami.remote.server.routes

import com.tanos.inami.model.RepeatMode
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.*
import com.tanos.inami.remote.transport.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.encodeToJsonElement

fun Route.installRemoteHostCommands(server: RemoteHostServer) {
    val handler = server.commandHandler
    val player = server.backend.playback

    fun Route.playerPost(route: RemoteRoute, action: suspend (ApplicationCall, RemoteEffectiveAccess) -> RemotePlaybackSnapshot) {
        post(route.path) {
            val result = handler.action(call, route) { access ->
                val snapshot = action(call, access)
                HostRedactor.playback(snapshot, server.authorize(call, route))
            }
            call.respondRemote(result)
        }
    }
    get(RemoteRoute.PLAYER_STATE.path) {
        server.authorize(call, RemoteRoute.PLAYER_STATE)
        val snapshot = server.playbackSnapshot()
        call.respondRemote(HostRedactor.playback(snapshot, server.authorize(call, RemoteRoute.PLAYER_STATE)))
    }
    playerPost(RemoteRoute.PLAYER_PLAY) { _, _ -> handler.playerCommand(player::play) }
    playerPost(RemoteRoute.PLAYER_PAUSE) { _, _ -> handler.playerCommand(player::pause) }
    playerPost(RemoteRoute.PLAYER_TOGGLE) { _, _ -> handler.playerCommand { if (player.state.value.isPlaying) player.pause() else player.play() } }
    playerPost(RemoteRoute.PLAYER_NEXT) { _, _ -> handler.playerCommand(player::skipToNext) }
    playerPost(RemoteRoute.PLAYER_PREVIOUS) { _, _ -> handler.playerCommand(player::skipToPrevious) }
    playerPost(RemoteRoute.PLAYER_SEEK) { call, _ ->
        val request = server.body<RemoteSeekRequest>(call)
        handler.playerCommand { player.seekTo(player.state.value.durationMs.takeIf { it > 0 }?.let(request.positionMs::coerceAtMost) ?: request.positionMs) }
    }
    playerPost(RemoteRoute.PLAYER_SHUFFLE) { call, _ ->
        val request = server.body<RemoteShuffleRequest>(call)
        handler.playerCommand { player.setShuffleEnabled(request.enabled) }
    }
    playerPost(RemoteRoute.PLAYER_REPEAT) { call, _ ->
        val request = server.body<RemoteRepeatRequest>(call)
        handler.playerCommand { player.setRepeatMode(when (request.mode) {
            RemoteRepeatMode.OFF -> RepeatMode.OFF
            RemoteRepeatMode.ONE -> RepeatMode.ONE
            RemoteRepeatMode.ALL -> RepeatMode.ALL
        }) }
    }
    playerPost(RemoteRoute.PLAYER_PLAY_ITEM) { call, access -> handler.playItem(server.body(call), access) }

    get(RemoteRoute.QUEUE.path) {
        val access = server.authorize(call, RemoteRoute.QUEUE)
        call.respondRemote(HostRedactor.queue(handler.queueSnapshot(), access))
    }
    for (route in listOf(RemoteRoute.QUEUE_ADD, RemoteRoute.QUEUE_PLAY_NEXT)) {
        post(route.path) {
            val result = handler.action(call, route) { access ->
                val request = server.body<RemoteQueueAddRequest>(call)
                handler.addQueue(request.songIds, request.expectedRevision, route == RemoteRoute.QUEUE_PLAY_NEXT, access)
            }
            call.respondRemote(result)
        }
    }
    post(RemoteRoute.QUEUE_REMOVE.path) {
        call.respondRemote(handler.action(call, RemoteRoute.QUEUE_REMOVE) {
            val request = server.body<RemoteQueueRemoveRequest>(call)
            handler.removeQueue(request.itemIds, request.expectedRevision)
        })
    }
    post(RemoteRoute.QUEUE_MOVE.path) {
        call.respondRemote(handler.action(call, RemoteRoute.QUEUE_MOVE) {
            val request = server.body<RemoteQueueMoveRequest>(call)
            handler.moveQueue(request.itemId, request.toIndex, request.expectedRevision)
        })
    }

    fun playlistId(call: ApplicationCall): String =
        requireNotNull(call.parameters["playlistId"]).also(RemoteHostCommandHandler::validId)

    suspend fun changed(dto: RemotePlaylistDto) {
        server.tracker.record(RemoteEntityType.PLAYLIST, RemoteChangeOperation.UPSERT, dto.id,
            RemoteProtocol.json.encodeToJsonElement(dto))
    }
    post(RemoteRoute.PLAYLIST_CREATE.path) {
        call.respondRemote(handler.action(call, RemoteRoute.PLAYLIST_CREATE) { access ->
            val request = server.body<RemotePlaylistCreateRequest>(call)
            handler.recheck()
            val dto = handler.gateway.createPlaylist(request)
            changed(dto)
            HostRedactor.playlist(dto, handler.recheck())
        })
    }
    patch(RemoteRoute.PLAYLIST_UPDATE.path) {
        call.respondRemote(handler.action(call, RemoteRoute.PLAYLIST_UPDATE) { access ->
            val request = server.body<RemotePlaylistUpdateRequest>(call)
            require(request.expectedRevision >= 0)
            handler.recheck()
            val dto = handler.gateway.updatePlaylist(playlistId(call), request)
            changed(dto)
            HostRedactor.playlist(dto, handler.recheck())
        })
    }
    delete(RemoteRoute.PLAYLIST_DELETE.path) {
        handler.action(call, RemoteRoute.PLAYLIST_DELETE) {
            val id = playlistId(call)
            val revision = requireNotNull(call.request.queryParameters["expectedRevision"]?.toLongOrNull())
            require(revision >= 0)
            handler.recheck()
            handler.gateway.deletePlaylist(id, revision)
            server.tracker.record(RemoteEntityType.PLAYLIST, RemoteChangeOperation.DELETE, id)
        }
        call.respondRemote(Unit)
    }
    post(RemoteRoute.PLAYLIST_ADD_ITEMS.path) {
        call.respondRemote(handler.action(call, RemoteRoute.PLAYLIST_ADD_ITEMS) { access ->
            val request = server.body<RemotePlaylistItemsAddRequest>(call)
            require(request.expectedRevision >= 0)
            request.songIds.forEach { handler.checkTarget(RemoteRoute.PLAYLIST_ADD_ITEMS, access, RemoteEntityType.SONG, it) }
            handler.recheck()
            val result = handler.gateway.addPlaylistItems(playlistId(call), request)
            require(result.addedItems.size <= request.songIds.size)
            changed(result.playlist)
            result.copy(playlist = HostRedactor.playlist(result.playlist, handler.recheck()),
                addedItems = result.addedItems.map(HostRedactor::playlistItem))
        })
    }
    post(RemoteRoute.PLAYLIST_REMOVE_ITEMS.path) {
        call.respondRemote(handler.action(call, RemoteRoute.PLAYLIST_REMOVE_ITEMS) { access ->
            val request = server.body<RemotePlaylistItemsRemoveRequest>(call)
            require(request.expectedRevision >= 0)
            request.itemIds.forEach(RemoteHostCommandHandler::validId)
            handler.recheck()
            val dto = handler.gateway.removePlaylistItems(playlistId(call), request)
            changed(dto)
            HostRedactor.playlist(dto, handler.recheck())
        })
    }
    post(RemoteRoute.PLAYLIST_MOVE_ITEM.path) {
        call.respondRemote(handler.action(call, RemoteRoute.PLAYLIST_MOVE_ITEM) { access ->
            val request = server.body<RemotePlaylistItemMoveRequest>(call)
            require(request.expectedRevision >= 0)
            RemoteHostCommandHandler.validId(request.itemId)
            handler.recheck()
            val dto = handler.gateway.movePlaylistItem(playlistId(call), request)
            changed(dto)
            HostRedactor.playlist(dto, handler.recheck())
        })
    }
    put(RemoteRoute.FAVORITE_SET.path) {
        call.respondRemote(handler.action(call, RemoteRoute.FAVORITE_SET) { access ->
            val type = RemoteFavoriteEntity.entries.firstOrNull { it.wireName == call.parameters["entity"] }
                ?: throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST)
            val id = requireNotNull(call.parameters["id"])
            val entity = when (type) { RemoteFavoriteEntity.SONG -> RemoteEntityType.SONG
                RemoteFavoriteEntity.ALBUM -> RemoteEntityType.ALBUM; RemoteFavoriteEntity.PLAYLIST -> RemoteEntityType.PLAYLIST }
            handler.checkTarget(RemoteRoute.FAVORITE_SET, access, entity, id)
            val request = server.body<RemoteFavoriteRequest>(call)
            handler.recheck()
            handler.gateway.setFavorite(type, id, request.favorite)
            val revision = server.tracker.record(RemoteEntityType.FAVORITE, RemoteChangeOperation.UPSERT, id)
            RemoteFavoriteDto(type.wireName, id, request.favorite, revision)
        })
    }

    get(RemoteRoute.LYRICS.path) {
        val access = server.authorize(call, RemoteRoute.LYRICS)
        val id = requireNotNull(call.parameters["songId"])
        handler.checkTarget(RemoteRoute.LYRICS, access, RemoteEntityType.SONG, id)
        val lyrics = handler.gateway.lyrics(id)
        val fresh = server.authorize(call, RemoteRoute.LYRICS)
        handler.checkTarget(RemoteRoute.LYRICS, fresh, RemoteEntityType.SONG, id)
        call.respondRemote(HostRedactor.lyrics(lyrics, server.authorize(call, RemoteRoute.LYRICS)))
    }
    for ((entity, route) in listOf(RemoteArtworkEntity.SONG to RemoteRoute.ARTWORK_SONG,
        RemoteArtworkEntity.ALBUM to RemoteRoute.ARTWORK_ALBUM, RemoteArtworkEntity.ARTIST to RemoteRoute.ARTWORK_ARTIST,
        RemoteArtworkEntity.PLAYLIST to RemoteRoute.ARTWORK_PLAYLIST)) {
        get(route.path) {
            val access = server.authorize(call, route)
            val id = requireNotNull(call.parameters["id"])
            handler.checkTarget(route, access, RemoteEntityType.valueOf(entity.name), id)
            val requested = call.request.queryParameters["size"]?.let {
                RemoteArtworkSize.fromWireName(it) ?: throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST)
            } ?: RemoteArtworkSize.SMALL
            val size = if (requested == RemoteArtworkSize.LARGE && !server.backend.sharing.value.fullSizeArtwork)
                RemoteArtworkSize.MEDIUM else requested
            val artwork = if (size != RemoteArtworkSize.LARGE) server.backend.artwork.load(entity, id, size) else {
                val client = server.client(call).client.id
                server.limits.take(RemoteRateLimiter.Limit.ARTWORK_LARGE, client)
                server.limits.withArtworkSlot(client) { server.backend.artwork.load(entity, id, size) }
            } ?: throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
            handler.checkTarget(route, server.authorize(call, route), RemoteEntityType.valueOf(entity.name), id)
            server.authorize(call, route)
            if (artwork.bytes.size > 8 * 1024 * 1024) throw RemoteServerException(RemoteErrorCode.ITEM_UNAVAILABLE)
            val etag = "\"" + MessageDigest.getInstance("SHA-256").digest(artwork.bytes).joinToString("") { "%02x".format(it) } + "\""
            call.response.header(HttpHeaders.ETag, etag)
            call.response.header(HttpHeaders.CacheControl, "private, no-cache")
            val matches = call.request.headers[HttpHeaders.IfNoneMatch]?.split(',')?.any { it.trim().removePrefix("W/") == etag || it.trim() == "*" } == true
            if (matches) call.respond(HttpStatusCode.NotModified)
            else call.respondBytes(artwork.bytes, ContentType.parse(artwork.mimeType))
        }
    }
}
