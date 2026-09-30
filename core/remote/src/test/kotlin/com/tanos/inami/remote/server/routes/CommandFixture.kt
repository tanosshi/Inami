package com.tanos.inami.remote.server.routes

import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.*
import com.tanos.inami.remote.transport.*
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow

internal class CommandFixture {
    val base = RemoteServerFixture()
    val calls = mutableListOf<String>()
    var onQueueChange: () -> Unit = {}
    /** Simulates a player that applies queue edits some time after the call returns. */
    var queueApplyDelayMs = 0L
    var onResolve: suspend () -> Unit = {}
    var onAccessibleCheck: suspend () -> Unit = {}
    var commandDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Unconfined
    fun song(id: String) = Song(id.toLong(), "Song $id", "Artist", "Album", 120_000, sourceUri = "/private/$id.mp3")
    val state = MutableStateFlow(PlaybackState(queue = listOf(song("1"), song("1"), song("2")),
        currentIndex = 0, currentSong = song("1"), durationMs = 120_000))
    val position = MutableStateFlow(PlaybackPositionState())
    private val player = Proxy.newProxyInstance(PlayerController::class.java.classLoader,
        arrayOf(PlayerController::class.java)) { _, method, args ->
        val arg = args.orEmpty()
        val current = state.value
        fun queue(items: List<Song>, index: Int = current.currentIndex) {
            val apply = {
                state.value = state.value.copy(queue = items, currentIndex = index.coerceAtMost(items.lastIndex),
                    currentSong = items.getOrNull(index.coerceAtMost(items.lastIndex)))
                onQueueChange()
            }
            if (queueApplyDelayMs == 0L) apply()
            else Thread { Thread.sleep(queueApplyDelayMs); apply() }.apply { isDaemon = true }.start()
        }
        when (method.name) {
            "getState", "getStructuralState" -> state
            "getPositionState" -> position
            "play" -> { calls += "play"; state.value = current.copy(isPlaying = true); null }
            "pause" -> { calls += "pause"; state.value = current.copy(isPlaying = false); null }
            "seekTo" -> { calls += "seek"; position.value = PlaybackPositionState(arg[0] as Long); null }
            "seekToIndex" -> { calls += "index"; queue(current.queue, arg[0] as Int); null }
            "setRepeatMode" -> { calls += "repeat"; state.value = current.copy(repeatMode = arg[0] as RepeatMode); null }
            "setShuffleEnabled" -> { calls += "shuffle"; state.value = current.copy(shuffleEnabled = arg[0] as Boolean); null }
            "skipToNext", "skipToPrevious" -> { calls += method.name; null }
            "setQueue" -> {
                calls += "setQueue"
                @Suppress("UNCHECKED_CAST") val specs = arg[0] as List<MediaItemSpec>
                queue(specs.map { song(it.id) }, arg[1] as Int); null
            }
            "enqueueResolved" -> { calls += "add"; queue(current.queue + song((arg[0] as MediaItemSpec).id)); null }
            "playNext" -> {
                calls += "playNext"
                queue(current.queue.toMutableList().apply { add((current.currentIndex + 1).coerceAtLeast(0), song((arg[0] as MediaItemSpec).id)) }); null
            }
            "moveQueueItem" -> { calls += "move"; queue(current.queue.toMutableList().apply { add(arg[1] as Int, removeAt(arg[0] as Int)) }); null }
            "removeQueueItem" -> { calls += "remove"; queue(current.queue.toMutableList().apply { removeAt(arg[0] as Int) }); null }
            else -> null
        }
    } as PlayerController
    var playlist = RemotePlaylistDto("p", name = "Playlist", revision = 3)
    var items = mutableListOf(RemotePlaylistItemDto("p-a", "1", 0), RemotePlaylistItemDto("p-b", "1", 1))
    val gateway: RemoteHostCommandGateway = object : RemoteHostCommandGateway {
        override val playerDispatcher get() = commandDispatcher
        override suspend fun resolveSongs(ids: List<String>): List<MediaItemSpec> {
            onResolve()
            return ids.map { id ->
            if (id !in listOf("1", "2", "3")) throw RemoteServerException(RemoteErrorCode.ITEM_UNAVAILABLE)
            MediaItemSpec(id, "/private/$id.mp3", "Song $id", "Artist")
            }
        }
        override suspend fun isInAccessiblePlaylist(entity: RemoteEntityType, id: String): Boolean {
            onAccessibleCheck()
            return entity == RemoteEntityType.SONG && items.any { it.songId == id }
        }
        override suspend fun lyrics(songId: String): RemoteLyricsDto { calls += "lyrics"; return RemoteLyricsDto(songId, RemoteLyricsKind.PLAIN, "Hello") }
        override suspend fun setFavorite(entity: RemoteFavoriteEntity, id: String, favorite: Boolean) { calls += "favorite" }
        override suspend fun createPlaylist(request: RemotePlaylistCreateRequest): RemotePlaylistDto {
            calls += "create"; playlist = playlist.copy(name = request.name, description = request.description, revision = playlist.revision + 1); return playlist
        }
        fun check(id: String, expected: Long) { require(id == playlist.id); RemoteHostCommandHandler.requireRevision(expected, playlist.revision) }
        fun changed(): RemotePlaylistDto { playlist = playlist.copy(revision = playlist.revision + 1, songCount = items.size); return playlist }
        override suspend fun updatePlaylist(id: String, request: RemotePlaylistUpdateRequest): RemotePlaylistDto {
            check(id, request.expectedRevision); calls += "rename"; playlist = playlist.copy(name = request.name ?: playlist.name); return changed()
        }
        override suspend fun deletePlaylist(id: String, expectedRevision: Long) { check(id, expectedRevision); calls += "delete" }
        override suspend fun addPlaylistItems(id: String, request: RemotePlaylistItemsAddRequest): RemotePlaylistMutationResult {
            check(id, request.expectedRevision); calls += "playlistAdd"
            val added = request.songIds.mapIndexed { i, songId -> RemotePlaylistItemDto("new-$i", songId, items.size + i) }
            items.addAll(added); return RemotePlaylistMutationResult(changed(), added)
        }
        override suspend fun removePlaylistItems(id: String, request: RemotePlaylistItemsRemoveRequest): RemotePlaylistDto {
            check(id, request.expectedRevision); calls += "playlistRemove"; items.removeAll { it.itemId in request.itemIds }; return changed()
        }
        override suspend fun movePlaylistItem(id: String, request: RemotePlaylistItemMoveRequest): RemotePlaylistDto {
            check(id, request.expectedRevision); calls += "playlistMove"
            val from = items.indexOfFirst { it.itemId == request.itemId }; require(from >= 0 && request.toIndex in items.indices)
            items.add(request.toIndex, items.removeAt(from)); return changed()
        }
    }
    val backend: RemoteHostCommandBackend = object : RemoteHostCommandBackend, RemoteHostBackend by base.backend {
        override val playback = player
        override val commands = gateway
        override val artwork = object : RemoteHostArtworkSource {
            override suspend fun load(entity: RemoteArtworkEntity, id: String, size: RemoteArtworkSize): RemoteHostArtwork {
                calls += "artwork:${size.wireName}"; return RemoteHostArtwork(byteArrayOf(1, 2, 3), "image/png", "v1")
            }
        }
    }
    val server = RemoteHostServer(backend, base.registry, base.pairing)
}
