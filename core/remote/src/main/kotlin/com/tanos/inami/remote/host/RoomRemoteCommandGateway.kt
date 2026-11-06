package com.tanos.inami.remote.host

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.*
import com.tanos.inami.database.*
import com.tanos.inami.model.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteServerException
import com.tanos.inami.remote.server.routes.RemoteHostCommandGateway
import com.tanos.inami.remote.server.routes.recheckRemoteMutation
import com.tanos.inami.remote.transport.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first

/**
 * A host's mutations over the shared [InamiDatabase] and the app's own repositories, for both the Android and
 * the Windows host. Every playlist change re-checks its revision and the client's right inside one
 * transaction ([transactions]), so a local edit or a revoked client cannot slip in between.
 */
open class RoomRemoteCommandGateway(
    private val transactions: RemoteHostTransactions,
    private val songs: SongDao,
    private val albumDao: AlbumDao,
    private val playlistDao: PlaylistDao,
    private val music: MusicRepository,
    private val playlists: PlaylistRepository,
    private val favorites: FavoritesRepository,
    private val lyricsRepository: LyricsRepository,
    private val library: RoomRemoteLibrarySource,
    private val player: PlayerController,
    private val smart: RemoteHostSmartPlaylists,
    /** Where player commands run: the thread the platform's player expects. */
    override val playerDispatcher: CoroutineDispatcher,
) : RemoteHostCommandGateway {
    override suspend fun resolveSongs(ids: List<String>): List<MediaItemSpec> {
        require(ids.size <= RemoteRequestLimits.MAX_BULK_ITEMS)
        val numeric = ids.map(::remoteId)
        if (songs.getByIds(numeric).any { it.isDeleted || it.isUnavailable }) unavailable()
        val local = music.getSongs(numeric).associateBy { it.id }
        val queued = player.state.value.queue.associateBy { it.id }
        return numeric.map { id ->
            val song = local[id] ?: queued[id] ?: unavailable()
            if (song.sourceUri.isBlank()) unavailable()
            MediaItemSpec(song.id.toString(), song.sourceUri, song.title, song.artist, song.album,
                artworkUri = song.artworkUri, source = song.source, durationMs = song.durationMs,
                // Online songs keep their page URL as the source so the player resolves a stream, never plays the page.
                sourceUrl = song.streamSourceUrl, sourceBackend = song.streamSourceBackend?.name,
                trackGainDb = song.trackGainDb, albumGainDb = song.albumGainDb)
        }
    }

    override suspend fun isInAccessiblePlaylist(entity: RemoteEntityType, id: String): Boolean =
        if (entity == RemoteEntityType.PLAYLIST) {
            if (RemoteHostSmartPlaylists.isSmart(id)) smart.exists(id)
            else playlistDao.remoteByIds(listOf(remoteId(id))).isNotEmpty()
        } else playlistDao.remoteContains(entity.name.lowercase(), remoteId(id)) || smart.contains(entity, remoteId(id))

    override suspend fun lyrics(songId: String): RemoteLyricsDto {
        val id = remoteId(songId)
        var document = lyricsRepository.observeLyrics(id).first()
        if (document == Lyrics.None) {
            val song = music.getSong(id) ?: player.state.value.queue.firstOrNull { it.id == id }
            if (song != null) {
                val loaded = lyricsRepository.load(id, song.title, song.artist, song.album)
                if (loaded is InamiResult.Success) document = loaded.data
            }
        }
        return RemoteHostMappers.lyrics(songId, document, library.revision)
    }

    override suspend fun setFavorite(entity: RemoteFavoriteEntity, id: String, favorite: Boolean) {
        RemoteHostSmartPlaylists.rejectMutation(id)
        val localId = remoteId(id)
        when (entity) {
            RemoteFavoriteEntity.SONG -> {
                if (songs.getById(localId)?.isDeleted != false) unavailable()
                recheckRemoteMutation()
                favorites.setFavorite(localId, favorite)
            }
            RemoteFavoriteEntity.ALBUM -> {
                if (albumDao.remoteByIds(listOf(localId)).isEmpty()) unavailable()
                recheckRemoteMutation()
                favorites.setAlbumFavorite(localId, favorite)
            }
            RemoteFavoriteEntity.PLAYLIST -> {
                if (playlistDao.remoteByIds(listOf(localId)).isEmpty()) unavailable()
                recheckRemoteMutation()
                favorites.setPlaylistFavorite(localId, favorite)
            }
        }
    }

    override suspend fun createPlaylist(request: RemotePlaylistCreateRequest): RemotePlaylistDto = transactions.transaction {
        require(request.description.isNullOrBlank()) { "Playlist descriptions are unavailable" }
        recheckRemoteMutation()
        val id = playlists.createPlaylist(request.name)
        library.playlistDto(row(id))
    }

    override suspend fun updatePlaylist(id: String, request: RemotePlaylistUpdateRequest): RemotePlaylistDto =
        mutate(id, request.expectedRevision) { localId ->
            require(request.description.isNullOrBlank()) { "Playlist descriptions are unavailable" }
            request.name?.let { playlists.renamePlaylist(localId, it) }
        }

    override suspend fun deletePlaylist(id: String, expectedRevision: Long) = transactions.transaction {
        RemoteHostSmartPlaylists.rejectMutation(id)
        val localId = remoteId(id)
        check(localId, expectedRevision)
        recheckRemoteMutation()
        playlists.deletePlaylist(localId)
    }

    override suspend fun addPlaylistItems(id: String, request: RemotePlaylistItemsAddRequest): RemotePlaylistMutationResult =
        transactions.transaction {
            RemoteHostSmartPlaylists.rejectMutation(id)
            val localId = remoteId(id)
            check(localId, request.expectedRevision)
            val ids = request.songIds.map(::remoteId).distinct()
            val found = songs.getByIds(ids).filterNot { it.isDeleted || it.isUnavailable }.map { it.id }.toSet()
            if (found.size != ids.size) unavailable()
            // The existing local playlist schema has unique song membership; retain those semantics.
            val existing = playlistDao.playlistSongIds(localId).toSet()
            val added = ids.filterNot { it in existing }
            recheckRemoteMutation()
            playlists.addToPlaylist(localId, added)
            val result = library.playlistDto(row(localId), forceRevision = true)
            RemotePlaylistMutationResult(result, playlistDao.playlistMembers(localId)
                .filter { it.songId in added }.map(library::itemDto))
        }

    override suspend fun removePlaylistItems(id: String, request: RemotePlaylistItemsRemoveRequest): RemotePlaylistDto =
        mutate(id, request.expectedRevision) { localId ->
            val members = playlistDao.playlistMembers(localId).associateBy { library.itemDto(it).itemId }
            request.itemIds.forEach { itemId ->
                recheckRemoteMutation()
                playlistDao.removeMember(localId, members[itemId]?.songId ?: notFound())
            }
        }

    override suspend fun movePlaylistItem(id: String, request: RemotePlaylistItemMoveRequest): RemotePlaylistDto =
        mutate(id, request.expectedRevision) { localId ->
            val members = playlistDao.playlistMembers(localId).toMutableList()
            val from = members.indexOfFirst { library.itemDto(it).itemId == request.itemId }
            if (from < 0) notFound()
            require(request.toIndex in members.indices)
            members.add(request.toIndex, members.removeAt(from))
            recheckRemoteMutation()
            playlists.reorder(localId, members.map { it.songId })
        }

    private suspend fun mutate(id: String, expected: Long, action: suspend (Long) -> Unit): RemotePlaylistDto =
        transactions.transaction {
            RemoteHostSmartPlaylists.rejectMutation(id)
            val localId = remoteId(id)
            check(localId, expected)
            recheckRemoteMutation()
            action(localId)
            library.playlistDto(row(localId), forceRevision = true)
        }

    private suspend fun check(id: Long, expected: Long) {
        val dto = library.playlistDto(row(id))
        if (dto.revision != expected) throw RemoteServerException(RemoteErrorCode.CONFLICT)
        if (playlistDao.remoteReadOnly(id)) throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
    }
    // A playlist or item deleted on this device is NOT_FOUND, so the client refreshes its stale copy.
    private suspend fun row(id: Long) = playlistDao.remoteByIds(listOf(id)).singleOrNull() ?: notFound()
    private fun notFound(): Nothing = throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
    private fun unavailable(): Nothing = throw RemoteServerException(RemoteErrorCode.ITEM_UNAVAILABLE)
}
