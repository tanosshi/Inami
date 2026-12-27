package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.library.browse.AlbumsScreen as LibraryAlbumsScreen
import com.tanos.inami.feature.library.browse.ArtistsScreen as LibraryArtistsScreen
import com.tanos.inami.feature.library.browse.FavouritesScreen as LibraryFavouritesScreen
import com.tanos.inami.feature.library.browse.FoldersScreen as LibraryFoldersScreen
import com.tanos.inami.feature.library.browse.GenreDetailScreen as LibraryGenreDetailScreen
import com.tanos.inami.feature.library.browse.GenresScreen as LibraryGenresScreen
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.TrackSelectionController
import com.tanos.inami.feature.library.browse.TracksScreen as LibraryTracksScreen
import com.tanos.inami.feature.library.home.HomeDashboardScreen
import com.tanos.inami.feature.library.playlist.PlaylistsScreen as LibraryPlaylistsScreen
import com.tanos.inami.feature.player.ambience.RelaxingSoundsRow
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.home.HomeStart
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.BulkPlaylistImport
import com.tanos.inami.feature.shell.nav.Favourites
import com.tanos.inami.feature.shell.nav.FavouritesDetail
import com.tanos.inami.feature.shell.nav.FolderPicker
import com.tanos.inami.feature.shell.nav.Folders
import com.tanos.inami.feature.shell.nav.GenreDetail
import com.tanos.inami.feature.shell.nav.Genres
import com.tanos.inami.feature.shell.nav.GenresDetail
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.Library
import com.tanos.inami.feature.shell.nav.LikedSongs
import com.tanos.inami.feature.shell.nav.MostPlayed
import com.tanos.inami.feature.shell.nav.OnlinePlaylistDetail
import com.tanos.inami.feature.shell.nav.PlaylistCrossSync
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.RecentlyAdded
import com.tanos.inami.feature.shell.nav.RecentlyPlayed
import com.tanos.inami.feature.shell.nav.Search
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.nav.SmartPlaylistEditor
import com.tanos.inami.feature.shell.nav.SongProperties
import com.tanos.inami.feature.shell.nav.MusicServers
import com.tanos.inami.feature.shell.nav.TaildriveBrowser
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.entryViewModel
import com.tanos.inami.feature.shell.nav.openHomeDestination
import com.tanos.inami.feature.shell.settings.SettingsCategory

@Composable
internal fun HomeScreen(
    onSongClick: (Long) -> Unit = {},
    onOpenAlbum: (AlbumDetail) -> Unit = {},
    onOpenArtist: (ArtistDetail) -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenSmartPlaylist: (Long) -> Unit = {},
    onOpenRecentlyPlayed: () -> Unit = {},
    onOpenMostPlayed: () -> Unit = {},
    onOpenRecentlyAdded: () -> Unit = {},
    onOpenFavourites: () -> Unit = {},
    onGenreClick: (Long, String) -> Unit = { _, _ -> },
    onOpenGenres: () -> Unit = {},
    onOpenPage: (NavKey) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenOnThisDay: () -> Unit = {},
    onOpenSongProperties: ((Long) -> Unit)? = null,
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    HomeDashboardScreen(
        onOpenSongProperties = onOpenSongProperties,
        onPlaySongs = { songs, songId -> handoff.playPlaylist(songs, songId) },
        onOpenOnThisDay = onOpenOnThisDay,
        onOpenAlbum = { albumId -> onOpenAlbum(AlbumDetail(albumId.toString())) },
        onSongClick = { songId ->
            handoff.playSong(songId)
            onSongClick(songId)
        },
        onArtistClick = { artistId -> onOpenArtist(ArtistDetail(artistId.toString())) },
        onOpenRecentlyAdded = onOpenRecentlyAdded,
        onOpenRecentlyPlayed = onOpenRecentlyPlayed,
        onOpenMostPlayed = onOpenMostPlayed,
        onOpenFavourites = onOpenFavourites,
        onGenreClick = onGenreClick,
        onOpenGenres = onOpenGenres,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        onOpenArtistByName = { name -> onOpenArtist(ArtistDetail(artistId = "lastfm:$name", artistName = name)) },
        onOpenPlaylist = { playlist ->
            if (playlist.isSmart) onOpenSmartPlaylist(playlist.id) else onOpenPlaylist(playlist.id)
        },
        onOpenAmbience = { onOpenPage(SettingsCategoryDetail(SettingsCategory.AMBIENCE)) },
        onEditHome = { onOpenPage(SettingsCategoryDetail(SettingsCategory.HOME)) },
        emptyLibrary = { startModifier ->
            HomeStart(
                onSearchOnline = { onOpenPage(Search) },
                onChooseSources = { onOpenPage(SettingsCategoryDetail(SettingsCategory.PROVIDERS)) },
                modifier = startModifier,
            )
        },
        relaxingSounds = { edges -> RelaxingSoundsRow(contentPadding = edges) },
    )
}

@Composable
fun TracksScreen(
    onSongClick: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenFolderPicker: () -> Unit = {},
    miniPlayerActive: Boolean = false,
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    selectionController: TrackSelectionController? = null,
    viewModel: LibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LibraryTracksScreen(
        onSongClick = { songId -> handoff.playSong(songId, viewModel::filteredQueue); onSongClick(songId) },
        onShuffle = { handoff.shuffleAll(viewModel::filteredQueue) },
        modifier = modifier.testTag("tracks_list"),
        contentPadding = contentPadding,
        onOpenFolderPicker = onOpenFolderPicker,
        miniPlayerActive = miniPlayerActive,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
        selectionController = selectionController,
        viewModel = viewModel,
    )
}

@Composable
fun FoldersScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    onOpenFolderPicker: () -> Unit = {},
    onOpenTaildrive: (() -> Unit)? = null,
    onOpenServers: (() -> Unit)? = null,
) {
    LibraryFoldersScreen(
        modifier = modifier,
        contentPadding = contentPadding,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
        onOpenFolderPicker = onOpenFolderPicker,
        onOpenTaildrive = onOpenTaildrive,
        onOpenServers = onOpenServers,
    )
}

@Composable
fun GenresScreen(
    onGenreClick: (Long, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryGenresScreen(
        onGenreClick = onGenreClick,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
fun GenreDetailScreen(
    key: GenreDetail,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    Box(modifier.fillMaxSize()) {
        LibraryGenreDetailScreen(
            genreId = key.genreId,
            genreName = key.genreName,
            onNavigateUp = onNavigateUp,
            onSongClick = { songId -> handoff.playSong(songId) },
            onPlayAll = { handoff.playGenre(key.genreId) },
            onShuffle = { handoff.shuffleGenre(key.genreId) },
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
            viewModel = entryViewModel(),
        )
    }
}

@Composable
fun FavouritesScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenAlbum: (Long) -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenArtist: (ArtistDetail) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LibraryFavouritesScreen(
        onSongClick = handoff::playSong,
        onAlbumClick = onOpenAlbum,
        onPlaylistClick = onOpenPlaylist,
        onArtistClick = { artist ->
            onOpenArtist(ArtistDetail(artist.libraryId?.toString() ?: "liked:${artist.key}", artist.name, artist.artwork))
        },
        onPlaySongs = { songs -> handoff.playPlaylist(songs) },
        onShuffleSongs = handoff::shufflePlaylist,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
fun TabPageContent(
    route: NavKey,
    backStack: TopLevelBackStack,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenSettings: () -> Unit = {},
    miniPlayerActive: Boolean = false,
    trackSelectionController: TrackSelectionController? = null,
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    when (route) {
        Home -> HomeScreen(
            onOpenAlbum = backStack::add,
            onOpenArtist = backStack::add,
            onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
            onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
            onOpenRecentlyPlayed = { backStack.openHomeDestination(RecentlyPlayed) },
            onOpenMostPlayed = { backStack.openHomeDestination(MostPlayed) },
            onOpenRecentlyAdded = { backStack.openHomeDestination(RecentlyAdded) },
            onOpenOnThisDay = { backStack.openHomeDestination(com.tanos.inami.feature.shell.nav.OnThisDay) },
            onOpenFavourites = { backStack.openHomeDestination(FavouritesDetail) },
            onGenreClick = { id, name -> backStack.add(GenreDetail(id, name)) },
            onOpenGenres = { backStack.openHomeDestination(GenresDetail) },
            onOpenPage = backStack::add,
            contentPadding = contentPadding,
            onOpenSongProperties = { id -> backStack.add(SongProperties(id)) },
        )
        Library -> LibraryScreen(onOpenPage = backStack::add, contentPadding = contentPadding)
        Tracks -> TracksScreen(
            contentPadding = contentPadding,
            onOpenFolderPicker = { backStack.add(FolderPicker) },
            miniPlayerActive = miniPlayerActive,
            onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
            onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
            onOpenProperties = { id -> backStack.add(SongProperties(id)) },
            selectionController = trackSelectionController,
            viewModel = libraryViewModel,
        )
        Albums -> AlbumsScreen(onOpen = backStack::add, contentPadding = contentPadding)
        Artists -> ArtistsScreen(onOpen = backStack::add, contentPadding = contentPadding)
        Playlists -> PlaylistsScreen(
            onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
            onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
            onOpenOnlinePlaylist = { pl ->
                backStack.add(OnlinePlaylistDetail(pl.id, pl.title, pl.thumbnailUrl, pl.trackCount))
            },
            onOpenCrossSync = { id -> backStack.add(PlaylistCrossSync(id)) },
            onOpenBulkImport = { backStack.add(BulkPlaylistImport) },
            onOpenLikedSongs = { backStack.add(LikedSongs) },
            contentPadding = contentPadding,
        )
        Folders -> FoldersScreen(
            contentPadding = contentPadding,
            onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
            onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
            onOpenProperties = { id -> backStack.add(SongProperties(id)) },
            onOpenFolderPicker = { backStack.add(FolderPicker) },
            onOpenTaildrive = { backStack.add(TaildriveBrowser) },
            onOpenServers = { backStack.add(MusicServers) },
        )
        Genres -> GenresScreen(
            onGenreClick = { id, name -> backStack.add(GenreDetail(id, name)) },
            contentPadding = contentPadding,
        )
        Favourites -> FavouritesScreen(
            contentPadding = contentPadding,
            onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
            onOpenPlaylist = { backStack.add(PlaylistDetail(it)) },
            onOpenArtist = backStack::add,
        )
        else -> TracksScreen(contentPadding = contentPadding)
    }
}

@Composable
fun PlaylistsScreen(
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    onOpenOnlinePlaylist: (com.tanos.inami.model.YouTubeMusicPlaylist) -> Unit,
    onOpenCrossSync: (Long) -> Unit,
    onOpenBulkImport: () -> Unit,
    onOpenLikedSongs: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryPlaylistsScreen(
        onOpenPlaylist = onOpenPlaylist,
        onOpenSmartPlaylist = onOpenSmartPlaylist,
        modifier = modifier,
        contentPadding = contentPadding,
        onOpenOnlinePlaylist = onOpenOnlinePlaylist,
        onOpenCrossSync = onOpenCrossSync,
        onOpenBulkImport = onOpenBulkImport,
        onOpenLikedSongs = onOpenLikedSongs,
    )
}

@Composable
fun AlbumsScreen(
    onOpen: (AlbumDetail) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryAlbumsScreen(
        onAlbumClick = { albumId -> onOpen(AlbumDetail(albumId = albumId.toString())) },
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
fun ArtistsScreen(
    onOpen: (ArtistDetail) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryArtistsScreen(
        onArtistClick = { artistId -> onOpen(ArtistDetail(artistId = artistId.toString())) },
        modifier = modifier,
        contentPadding = contentPadding,
    )
}
