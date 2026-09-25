package com.tanos.inami.remote.android

import android.content.Context
import androidx.room.withTransaction
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.*
import com.tanos.inami.database.*
import com.tanos.inami.model.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteServerException
import com.tanos.inami.remote.server.routes.*
import com.tanos.inami.remote.transport.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** Uses the application's existing player and repositories. Never owns or releases the local player. */
@Singleton
class AndroidRemoteHostBackend @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: RemoteSettingsStore,
    override val playback: PlayerController,
    override val playlists: PlaylistRepository,
    override val favorites: FavoritesRepository,
    override val lyrics: LyricsRepository,
    override val library: AndroidRemoteLibrarySource,
    override val artwork: AndroidRemoteArtworkSource,
    override val commands: AndroidRemoteCommandGateway,
    override val audio: AndroidRemoteAudioSource,
) : RemoteHostCommandBackend, com.tanos.inami.remote.host.RemoteHostAudioBackend {
    @Suppress("DEPRECATION")
    override val identity: RemoteDeviceInfo get() = RemoteDeviceInfo(settings.deviceId,
        settings.settings.value.deviceName, RemotePlatform.ANDROID,
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Inami")
    override val sharing = settings.sharing
    override val platformCapabilities = MutableStateFlow(RemoteCapabilities(
        playback = true, queueEditing = true, stagedQueue = true, libraryBrowsing = true, playlistBrowsing = true,
        playlistEditing = true, favoritesEditing = true, metadata = true, history = true,
        lyrics = true, artwork = true, streamAudio = true, saveAudio = true,
    ))
}

@Singleton
class AndroidRemoteCommandGateway @Inject constructor(
    private val database: InamiDatabase,
    private val songs: SongDao,
    private val albumDao: AlbumDao,
    private val playlistDao: PlaylistDao,
    private val music: MusicRepository,
    private val playlists: PlaylistRepository,
    private val favorites: FavoritesRepository,
    private val lyricsRepository: LyricsRepository,
    private val library: AndroidRemoteLibrarySource,
    private val player: PlayerController,
    private val smart: AndroidRemoteSmartPlaylists,
) : RemoteHostCommandGateway {
    override val playerDispatcher = Dispatchers.Main.immediate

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
                trackGainDb = song.trackGainDb, albumGainDb = song.albumGainDb)
        }
    }

    override suspend fun isInAccessiblePlaylist(entity: RemoteEntityType, id: String): Boolean =
        if (entity == RemoteEntityType.PLAYLIST) {
            if (AndroidRemoteSmartPlaylists.isSmart(id)) smart.exists(id)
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
        AndroidRemoteSmartPlaylists.rejectMutation(id)
        val localId = remoteId(id)
        when (entity) {
            RemoteFavoriteEntity.SONG -> {
                if (songs.getById(localId)?.isDeleted != false) unavailable()
                com.tanos.inami.remote.server.routes.recheckRemoteMutation()
                favorites.setFavorite(localId, favorite)
            }
            RemoteFavoriteEntity.ALBUM -> {
                if (albumDao.remoteByIds(listOf(localId)).isEmpty()) unavailable()
                com.tanos.inami.remote.server.routes.recheckRemoteMutation()
                favorites.setAlbumFavorite(localId, favorite)
            }
            RemoteFavoriteEntity.PLAYLIST -> {
                if (playlistDao.remoteByIds(listOf(localId)).isEmpty()) unavailable()
                com.tanos.inami.remote.server.routes.recheckRemoteMutation()
                favorites.setPlaylistFavorite(localId, favorite)
            }
        }
    }

    override suspend fun createPlaylist(request: RemotePlaylistCreateRequest): RemotePlaylistDto = database.withTransaction {
        require(request.description.isNullOrBlank()) { "Playlist descriptions are unavailable" }
        com.tanos.inami.remote.server.routes.recheckRemoteMutation()
        val id = playlists.createPlaylist(request.name)
        library.playlistDto(row(id))
    }

    override suspend fun updatePlaylist(id: String, request: RemotePlaylistUpdateRequest): RemotePlaylistDto =
        mutate(id, request.expectedRevision) { localId ->
            require(request.description.isNullOrBlank()) { "Playlist descriptions are unavailable" }
            request.name?.let { playlists.renamePlaylist(localId, it) }
        }

    override suspend fun deletePlaylist(id: String, expectedRevision: Long) = database.withTransaction {
        AndroidRemoteSmartPlaylists.rejectMutation(id)
        val localId = remoteId(id)
        check(localId, expectedRevision)
        com.tanos.inami.remote.server.routes.recheckRemoteMutation()
        playlists.deletePlaylist(localId)
    }

    override suspend fun addPlaylistItems(id: String, request: RemotePlaylistItemsAddRequest): RemotePlaylistMutationResult =
        database.withTransaction {
            AndroidRemoteSmartPlaylists.rejectMutation(id)
        val localId = remoteId(id)
            check(localId, request.expectedRevision)
            val ids = request.songIds.map(::remoteId).distinct()
            val found = songs.getByIds(ids).filterNot { it.isDeleted || it.isUnavailable }.map { it.id }.toSet()
            if (found.size != ids.size) unavailable()
            // The existing local playlist schema has unique song membership; retain those semantics.
            val existing = playlistDao.playlistSongIds(localId).toSet()
            val added = ids.filterNot { it in existing }
            com.tanos.inami.remote.server.routes.recheckRemoteMutation()
            playlists.addToPlaylist(localId, added)
            val result = library.playlistDto(row(localId), forceRevision = true)
            RemotePlaylistMutationResult(result, playlistDao.playlistMembers(localId)
                .filter { it.songId in added }.map(library::itemDto))
        }

    override suspend fun removePlaylistItems(id: String, request: RemotePlaylistItemsRemoveRequest): RemotePlaylistDto =
        mutate(id, request.expectedRevision) { localId ->
            val members = playlistDao.playlistMembers(localId).associateBy { library.itemDto(it).itemId }
            request.itemIds.forEach { itemId ->
                com.tanos.inami.remote.server.routes.recheckRemoteMutation()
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
            com.tanos.inami.remote.server.routes.recheckRemoteMutation()
            playlists.reorder(localId, members.map { it.songId })
        }

    private suspend fun mutate(id: String, expected: Long, action: suspend (Long) -> Unit): RemotePlaylistDto =
        database.withTransaction {
            AndroidRemoteSmartPlaylists.rejectMutation(id)
        val localId = remoteId(id)
            check(localId, expected)
            com.tanos.inami.remote.server.routes.recheckRemoteMutation()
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
