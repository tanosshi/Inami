package com.tanos.inami.remote.server

import com.tanos.inami.data.*
import com.tanos.inami.model.*
import com.tanos.inami.remote.auth.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.*

internal class RemoteServerFixture(continuousJournal: Boolean = false) {
    val sharing = MutableStateFlow(RemoteSharingSettings())
    val changes = MutableSharedFlow<RemoteHostChange>(extraBufferCapacity = 16)
    var throwSongs = false
    var beforeSongs: suspend () -> Unit = {}
    val lyricsState = MutableStateFlow<Lyrics>(Lyrics.None)
    var providerSource: RemoteHostProviderSource? = null
    var fileActionsSource: RemoteHostFileActions? = null
    var metadataEditorSource: RemoteHostMetadataEditor? = null
    var downloadsSource: RemoteHostDownloads? = null
    var songs = listOf(RemoteSongDto("1", title = "Private title", artists = listOf(RemoteArtistRef("2", "Private artist")),
        durationMs = 120000, playCount = 77, lastPlayedMs = 999,
        lookupIdentity = RemoteLookupIdentity("1", "Private title", listOf("Private artist"))),
        RemoteSongDto("2", title = "Second", durationMs = 90000))
    val playerState = MutableStateFlow(PlaybackState(
        currentSong = Song(1, "Private title", "Private artist", "Album", 120000, sourceUri = "/storage/private/song.mp3"),
        durationMs = 120000))
    val player: PlayerController = proxy { method ->
        when (method) {
            "getState", "getStructuralState" -> playerState
            "getPositionState" -> MutableStateFlow(PlaybackPositionState())
            else -> null
        }
    }
    val library = object : RemoteHostLibrarySource {
        override val changes = this@RemoteServerFixture.changes
        override suspend fun songs(cursor: String?, limit: Int): RemoteHostPage<RemoteSongDto> {
            beforeSongs()
            if (throwSongs) error("private /storage/path and java.lang.StackTrace")
            val offset = cursor?.toIntOrNull() ?: if (cursor == null) 0 else throw IllegalArgumentException()
            require(offset in 0..songs.size)
            val rows = songs.drop(offset).take(limit)
            return RemoteHostPage(rows, (offset + rows.size).takeIf { it < songs.size }?.toString())
        }
        override suspend fun albums(cursor: String?, limit: Int) = RemoteHostPage<RemoteAlbumDto>(emptyList(), null)
        override suspend fun artists(cursor: String?, limit: Int) = RemoteHostPage<RemoteArtistDto>(emptyList(), null)
        override suspend fun genres(cursor: String?, limit: Int) = RemoteHostPage<RemoteGenreDto>(emptyList(), null)
        override suspend fun folders(cursor: String?, limit: Int) = RemoteHostPage<RemoteFolderDto>(emptyList(), null)
        override suspend fun playlists(cursor: String?, limit: Int) = RemoteHostPage<RemotePlaylistDto>(emptyList(), null)
        override suspend fun favorites(cursor: String?, limit: Int) = RemoteHostPage<RemoteFavoriteDto>(emptyList(), null)
        override suspend fun history(cursor: String?, limit: Int) = RemoteHostPage<RemoteHistoryEntryDto>(emptyList(), null)
        override suspend fun playlistItems(playlistId: String, cursor: String?, limit: Int) = RemoteHostPage<RemotePlaylistItemDto>(emptyList(), null)
        override suspend fun stats(limit: Int) = RemoteStatsDto(topSongIds = listOf("1"))
        override suspend fun songsByIds(ids: List<String>) = songs.filter { it.id in ids }
        override suspend fun albumsByIds(ids: List<String>) = emptyList<RemoteAlbumDto>()
        override suspend fun artistsByIds(ids: List<String>) = emptyList<RemoteArtistDto>()
        override suspend fun genresByIds(ids: List<String>) = emptyList<RemoteGenreDto>()
        override suspend fun foldersByIds(ids: List<String>) = emptyList<RemoteFolderDto>()
        override suspend fun playlistsByIds(ids: List<String>) = emptyList<RemotePlaylistDto>()
    }
    val backend = object : RemoteHostBackend {
        override val identity = RemoteDeviceInfo("phone", "Phone", RemotePlatform.ANDROID, "test")
        override val platformCapabilities = MutableStateFlow(RemoteCapabilities(playback = true, queueEditing = true, stagedQueue = true,
            libraryBrowsing = true, playlistBrowsing = true, playlistEditing = true, favoritesEditing = true,
            metadata = true, history = true, lyrics = true, artwork = true, fileActions = true, diagnostics = true,
            metadataEditing = true, downloads = true))
        override val sharing = this@RemoteServerFixture.sharing
        override val playback = player
        override val playlists: PlaylistRepository = proxy { null }
        override val favorites: FavoritesRepository = proxy { null }
        override val lyrics: LyricsRepository = proxy { if (it == "observeLyrics") lyricsState else null }
        override val library = this@RemoteServerFixture.library
        override val providers get() = providerSource
        override val fileActions get() = fileActionsSource
        override val metadataEditor get() = metadataEditorSource
        override val downloads get() = downloadsSource
        override val artwork = object : RemoteHostArtworkSource {
            override suspend fun load(entity: RemoteArtworkEntity, id: String, size: RemoteArtworkSize): RemoteHostArtwork? = null
        }
    }
    val registry = RemoteTokenRegistry(InMemoryPairedClientStore())
    val token = registry.issue(RemoteClientInfo("pc", "PC", platform = RemotePlatform.WINDOWS),
        RemoteAccessLevel.LIBRARY_AND_PLAYLISTS,
        RemoteClientPermissions(RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.LIBRARY_AND_PLAYLISTS))).token
    val pairing = RemotePairingManager(registry, { backend.identity }, {})
    val tracker = RemoteChangeTracker(initialRevision = 10, capacity = 2)
    val server = RemoteHostServer(backend, registry, pairing, tracker, maxRequestBytes = 1024, continuousJournal = continuousJournal)

    companion object {
        @Suppress("UNCHECKED_CAST")
        inline fun <reified T> proxy(crossinline invoke: (String) -> Any?): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> invoke(method.name) } as T
    }
}
