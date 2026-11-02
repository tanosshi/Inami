package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.library.detail.ArtistDetailPresentation
import com.tanos.inami.feature.library.detail.CollectionDetailKind
import com.tanos.inami.feature.library.detail.CollectionDetailPresentation
import androidx.compose.ui.Alignment
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.LibraryScreen
import com.tanos.inami.feature.library.home.HomeDashboardScreen
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.PagerSwipeHaptics
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Close
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.feature.library.browse.AlbumsScreen as LibraryAlbumsScreen
import com.tanos.inami.feature.library.browse.ArtistsScreen as LibraryArtistsScreen
import com.tanos.inami.feature.library.browse.FavouritesScreen as LibraryFavouritesScreen
import com.tanos.inami.feature.library.browse.FoldersScreen as LibraryFoldersScreen
import com.tanos.inami.feature.library.browse.GenreDetailScreen as LibraryGenreDetailScreen
import com.tanos.inami.feature.library.browse.GenresScreen as LibraryGenresScreen
import com.tanos.inami.feature.library.browse.TrackSelectionController
import com.tanos.inami.feature.library.browse.TracksScreen as LibraryTracksScreen
import com.tanos.inami.feature.library.home.RecentlyPlayedScreen as LibraryRecentlyPlayedScreen
import com.tanos.inami.feature.library.playlist.PlaylistBuilderScreen as LibraryPlaylistBuilderScreen
import com.tanos.inami.feature.library.playlist.PlaylistCrossSyncScreen as LibraryPlaylistCrossSyncScreen
import com.tanos.inami.feature.library.playlist.PlaylistsScreen as LibraryPlaylistsScreen
import com.tanos.inami.feature.library.smart.SmartPlaylistEditorScreen as LibrarySmartPlaylistEditorScreen
import com.tanos.inami.feature.library.home.MostPlayedScreen as LibraryMostPlayedScreen
import com.tanos.inami.feature.library.tageditor.TagEditorScreen as LibraryTagEditorScreen
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.ARTIST_PAGE_SIZE
import com.tanos.inami.feature.shell.ArtistDetailViewModel
import com.tanos.inami.feature.shell.withoutCrossSpellingDuplicates
import com.tanos.inami.feature.shell.AlbumMissingViewModel
import com.tanos.inami.feature.shell.artistSongPages
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.BulkPlaylistImport
import com.tanos.inami.feature.shell.nav.SongProperties
import com.tanos.inami.feature.shell.nav.OnlinePlaylistDetail
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.ArtistOnlineSongs
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.Favourites
import com.tanos.inami.feature.shell.nav.FolderPicker
import com.tanos.inami.feature.shell.nav.TaildriveBrowser
import com.tanos.inami.feature.shell.nav.Folders
import com.tanos.inami.feature.shell.nav.GenreDetail
import com.tanos.inami.feature.shell.nav.Genres
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.MostPlayed
import com.tanos.inami.feature.shell.nav.RecentlyPlayed
import com.tanos.inami.feature.shell.nav.RecentlyAdded
import com.tanos.inami.feature.shell.nav.FavouritesDetail
import com.tanos.inami.feature.shell.nav.GenresDetail
import com.tanos.inami.feature.shell.nav.openHomeDestination
import com.tanos.inami.feature.shell.nav.PlaylistCrossSync
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.SmartPlaylistEditor
import com.tanos.inami.feature.shell.nav.TagEditor
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.Tracks
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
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
    onOpenFolderPicker: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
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
        onConnectLastFm = com.tanos.inami.feature.shell.nav.LocalLastFmConnectRequest.current,
        onOpenPlaylist = { playlist ->
            if (playlist.isSmart) onOpenSmartPlaylist(playlist.id) else onOpenPlaylist(playlist.id)
        },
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
        onSongClick = { songId -> handoff.playSong(songId); onSongClick(songId) },
        onShuffle = handoff::shuffleAll,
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
) {
    LibraryFoldersScreen(
        modifier = modifier,
        contentPadding = contentPadding,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
        onOpenFolderPicker = onOpenFolderPicker,
        onOpenTaildrive = onOpenTaildrive,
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
        )
    }
}

@Composable
fun FavouritesScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenAlbum: (Long) -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LibraryFavouritesScreen(
        onSongClick = handoff::playSong,
        onAlbumClick = onOpenAlbum,
        onPlaylistClick = onOpenPlaylist,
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
            onOpenFolderPicker = { backStack.add(FolderPicker) },
            onOpenSettings = onOpenSettings,
            contentPadding = contentPadding,
            onOpenSongProperties = { id -> backStack.add(SongProperties(id)) },
        )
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
            onOpenBulkImport = { backStack.add(BulkPlaylistImport) },
            contentPadding = contentPadding,
        )
        Folders -> FoldersScreen(
            contentPadding = contentPadding,
            onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
            onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
            onOpenProperties = { id -> backStack.add(SongProperties(id)) },
            onOpenFolderPicker = { backStack.add(FolderPicker) },
            onOpenTaildrive = { backStack.add(TaildriveBrowser) },
        )
        Genres -> GenresScreen(
            onGenreClick = { id, name -> backStack.add(GenreDetail(id, name)) },
            contentPadding = contentPadding,
        )
        Favourites -> FavouritesScreen(
            contentPadding = contentPadding,
            onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
            onOpenPlaylist = { backStack.add(PlaylistDetail(it)) },
        )
        else -> TracksScreen(contentPadding = contentPadding)
    }
}

@Composable
fun PlaylistsScreen(
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenSmartPlaylist: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenOnlinePlaylist: (com.tanos.inami.model.YouTubeMusicPlaylist) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    onOpenBulkImport: () -> Unit = {},
) {
    LibraryPlaylistsScreen(
        onOpenPlaylist = onOpenPlaylist,
        onOpenSmartPlaylist = onOpenSmartPlaylist,
        modifier = modifier,
        contentPadding = contentPadding,
        onOpenOnlinePlaylist = onOpenOnlinePlaylist,
        onOpenCrossSync = onOpenCrossSync,
        onOpenBulkImport = onOpenBulkImport,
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

@Composable
fun PlaylistDetailScreen(
    key: PlaylistDetail,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenOnlineArtist: (String) -> Unit = {},
    onOpenSongProperties: (Long) -> Unit = {},
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    var openCounted by rememberSaveable(key.id) { mutableStateOf(false) }
    LaunchedEffect(key.id) {
        if (!openCounted) {
            openCounted = true
            handoff.recordPlaylistOpened(key.id)
        }
    }
    Box(modifier.fillMaxSize()) {
        LibraryPlaylistBuilderScreen(
            playlistId = key.id,
            onNavigateUp = onNavigateUp,
            onSongClick = { songId -> handoff.playSong(songId) },
            onPlaySongInPlaylist = { tracks, songId -> handoff.playPlaylist(tracks, songId) },
            onShufflePlaylistTracks = { tracks -> handoff.shufflePlaylist(tracks) },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onOpenOnlineArtist = onOpenOnlineArtist,
            onOpenSongProperties = onOpenSongProperties,
            onOpenOnlineSongProperties = onOpenOnlineSongProperties,
            onOpenCrossSync = onOpenCrossSync,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        )
    }
}

@Composable
fun PlaylistCrossSyncScreen(
    key: PlaylistCrossSync,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    Box(modifier.fillMaxSize()) {
        LibraryPlaylistCrossSyncScreen(
            playlistId = key.id,
            onNavigateUp = onNavigateUp,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        )
    }
}

@Composable
fun TagEditorScreen(
    key: TagEditor,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LibraryTagEditorScreen(
        songId = key.songId,
        onNavigateUp = onNavigateUp,
        onWritten = onNavigateUp,
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
fun SmartPlaylistEditorScreen(
    key: SmartPlaylistEditor,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LibrarySmartPlaylistEditorScreen(
        smartPlaylistId = key.id,
        onNavigateUp = onNavigateUp,
        onSaved = onNavigateUp,
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
fun RecentlyPlayedScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LibraryRecentlyPlayedScreen(
        onNavigateUp = onNavigateUp,
        onSongClick = { songId -> handoff.playSong(songId) },
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
    )
}

@Composable
fun MostPlayedScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LibraryMostPlayedScreen(
        onNavigateUp = onNavigateUp,
        onSongClick = { songId -> handoff.playSong(songId) },
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
    )
}

@Composable
fun AlbumDetailScreen(
    key: AlbumDetail,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: (() -> Unit)? = null,
    onOpenArtist: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    onOpenOnlineProperties: (RemoteTrack) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    missingViewModel: AlbumMissingViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
) {
    val albumId = key.albumId.toLongOrNull()
    val favoriteAlbumIds by favouritesViewModel.favoriteAlbumIds.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var missingSheetTrack by remember { mutableStateOf<CatalogTrack?>(null) }
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val tracksFlow = remember(albumId, libraryViewModel) {
        albumId?.let(libraryViewModel::observeAlbumTracks)
            ?: kotlinx.coroutines.flow.flowOf<UiState<List<Song>>>(UiState.Empty)
    }
    val tracksState by tracksFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val album = albumId?.let { id -> (albumsState as? UiState.Content)?.data?.firstOrNull { it.matchesId(id) } }
    val canonicalAlbumId = album?.id ?: albumId
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val songs = remember(tracks, album?.name) {
        tracks.filter { album != null && it.album.trim().equals(album.name.trim(), ignoreCase = true) }
    }
    val missingState by missingViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(album?.artistName, album?.name, songs) {
        val current = album ?: return@LaunchedEffect
        missingViewModel.load(current.artistName, current.name, songs.map { it.title })
    }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(missingState.message) {
        val message = missingState.message ?: return@LaunchedEffect
        missingViewModel.consumeMessage()
        snackbarHostState.showSnackbar(message)
    }

    val libraryDisplay by libraryViewModel.libraryDisplay.collectAsStateWithLifecycle()

    Box(modifier.fillMaxSize()) {
        val display = libraryDisplay
        if (display == null) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        } else CollectionDetailPresentation(
                kind = CollectionDetailKind.Album,
                poster = display.playlistScreenStyle == com.tanos.inami.model.PlaylistScreenStyle.POSTER,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                artworkUri = album?.artworkUri,
                title = album?.name ?: "Album",
                metadata = listOfNotNull(
                    album?.artistName?.takeIf { it.isNotBlank() },
                    album?.year?.takeIf { it > 0 }?.toString(),
                    "${songs.size} tracks",
                ).joinToString(" • "),
                onPlay = { canonicalAlbumId?.let(handoff::playAlbum) },
                onShuffle = { canonicalAlbumId?.let(handoff::shuffleAlbum) },
                liked = canonicalAlbumId != null && canonicalAlbumId in favoriteAlbumIds,
                onToggleLiked = { canonicalAlbumId?.let(favouritesViewModel::toggleAlbum) },
                songs = songs,
                onSongClick = { handoff.playSong(it.id) },
                onSongSelect = { sheetSong = it },
                onSongOptions = { sheetSong = it },
                onNavigateUp = onNavigateUp,
                missingSongs = missingState.tracks,
                missingSongsLoading = missingState.isLoading,
                missingSongLoadingKeys = missingState.resolvingTrackKeys,
                onMissingSongClick = missingViewModel::play,
                onMissingSongOptions = { missingSheetTrack = it },
                footer = album?.takeIf { it.artistName.isNotBlank() && it.name.isNotBlank() }?.let { current ->
                    { com.tanos.inami.feature.library.lastfm.LastFmAlbumCard(artist = current.artistName, album = current.name) }
                },
            )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding() + 16.dp),
        )
    }
    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = {},
            onOpenProperties = onOpenProperties,
        )
    }
    missingSheetTrack?.let { track ->
        MissingSongActionsSheet(
            track = track,
            artworkUri = album?.artworkUri,
            onDismiss = { missingSheetTrack = null },
            onPlay = { missingViewModel.play(track) },
            onPlayNext = { missingViewModel.playNext(track) },
            onDownload = { missingViewModel.download(track) },
            onShowProperties = { missingViewModel.showProperties(track, onOpenOnlineProperties) },
            onShare = { missingViewModel.share(track) { copySongUrl(context, it) } },
        )
    }
}

internal fun artistDetailSubtitle(
    albumCount: Int,
    localSongCount: Int,
    onlineSongCount: Int,
    showOnline: Boolean,
): String = buildList {
    if (albumCount > 0) add(if (albumCount == 1) "1 album" else "$albumCount albums")
    if (localSongCount > 0) add("$localSongCount local")
    if (showOnline && onlineSongCount > 0) add("$onlineSongCount online")
}.joinToString(" • ").ifEmpty { "Artist" }

@Composable
fun ArtistDetailScreen(
    key: ArtistDetail,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: () -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    onOpenLocalSongs: (Long, String) -> Unit = { _, _ -> },
    onOpenArtistByName: (String) -> Unit = {},
    onOpenOnlineSongs: (String) -> Unit = {},
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
    artistDetailViewModel: ArtistDetailViewModel = hiltViewModel(),
    artistLookViewModel: com.tanos.inami.feature.shell.ArtistLookViewModel = hiltViewModel(),
) {
    var onlineOptions by remember { mutableStateOf<RemoteTrack?>(null) }
    val artistsState by libraryViewModel.artists.collectAsStateWithLifecycle()
    val localArtists = (artistsState as? UiState.Content)?.data.orEmpty()
    // Online entries carry the provider's id (or a numeric Deezer id that means nothing locally), so the
    // local artist is found by name; a local entry's own id is only trusted when it names that artist.
    val artistId = remember(key, localArtists) {
        val byId = key.artistId.toLongOrNull()?.let { id -> localArtists.firstOrNull { it.id == id } }
        val wanted = key.artistName?.let(::artistMatchKey)
        when {
            byId != null && (wanted == null || artistMatchKey(byId.name) == wanted) -> byId.id
            wanted != null -> localArtists.firstOrNull { artistMatchKey(it.name) == wanted }?.id
                ?: localArtists.firstOrNull { artistMatchKey(com.tanos.inami.model.ArtistCredit.primary(it.name)) == wanted }?.id
            else -> key.artistId.toLongOrNull()
        }
    }
    val tracksFlow = remember(artistId, libraryViewModel) {
        artistId?.let(libraryViewModel::observeArtistTracks)
            ?: kotlinx.coroutines.flow.flowOf<UiState<List<Song>>>(UiState.Empty)
    }
    val tracksState by tracksFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val favoriteSongIds by favouritesViewModel.favoriteIds.collectAsStateWithLifecycle()
    val onlineState by artistDetailViewModel.state.collectAsStateWithLifecycle()
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    val artist = (artistsState as? UiState.Content)?.data?.firstOrNull { it.id == artistId }
    val artistName = artist?.name ?: key.artistName
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val grouped = (artist?.mergedIds?.size ?: 0) > 1
    val songs = remember(tracks, artistName, grouped) {
        val wanted = artistName?.let(::artistMatchKey)
        if (grouped) {
            tracks.withoutCrossSpellingDuplicates()
        } else {
            tracks.filter { song ->
                wanted != null && com.tanos.inami.model.ArtistCredit.split(song.artist.replace(BracketedFeature, " "))
                    .any { artistMatchKey(it) == wanted }
            }
        }
    }

    LaunchedEffect(artistName) { artistName?.let(artistDetailViewModel::load) }
    val backdropUri = remember(artist?.imageUri, key.imageUrl, onlineState.imageUrl, songs, artistId) {
        artist?.imageUri?.takeIf { it.isNotBlank() }
            ?: key.imageUrl?.takeIf { it.isNotBlank() }
            ?: onlineState.imageUrl?.takeIf { it.isNotBlank() }
            ?: run {
                val covers = songs.mapNotNull { it.artworkUri?.takeIf { uri -> uri.isNotBlank() } }.distinct()
                if (covers.isEmpty()) {
                    null
                } else {
                    val seed = artistId ?: 0L
                    covers[(seed.mod(covers.size.toLong())).toInt()]
                }
            }
    }

    val pageTitle = (onlineState.displayName ?: artistName)?.let(com.tanos.inami.model.ArtistCredit::primary) ?: "Artist"
    val pageSubtitle = artistDetailSubtitle(
        albumCount = artist?.albumCount ?: 0,
        localSongCount = songs.size,
        onlineSongCount = onlineState.songs.size,
        showOnline = onlineState.settingsLoaded && !onlineState.offlineMode,
    )
    LaunchedEffect(pageTitle, backdropUri) { artistLookViewModel.show(pageTitle.takeIf { artistName != null }, backdropUri) }
    val look by artistLookViewModel.look.collectAsStateWithLifecycle()
    val artistFooter: (@Composable () -> Unit)? = (onlineState.displayName ?: artistName)?.takeIf(String::isNotBlank)?.let { name ->
        { com.tanos.inami.feature.library.lastfm.LastFmArtistCard(artist = name, onOpenArtist = onOpenArtistByName) }
    }

    Box(modifier.fillMaxSize()) {
        val currentLook = look
        if (currentLook == null) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        } else if (currentLook.style == com.tanos.inami.model.ArtistPageStyle.APPLE) {
            val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
            val artistAlbums = remember(albumsState, artist, artistName) {
                val ids = artist?.let { it.mergedIds.toSet() + it.id }.orEmpty()
                val wanted = artistName?.let(::artistMatchKey)
                (albumsState as? UiState.Content)?.data.orEmpty().filter { album ->
                    album.artistId in ids || (wanted != null && artistMatchKey(album.artistName) == wanted)
                }
            }
            com.tanos.inami.feature.library.detail.ArtistApplePresentation(
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                backdropUri = currentLook.photoUrl ?: backdropUri,
                title = pageTitle,
                subtitle = pageSubtitle,
                logoUrl = currentLook.logoUrl,
                pageColor = currentLook.pageColor,
                accentColor = currentLook.accentColor,
                songs = songs,
                favoriteSongIds = favoriteSongIds,
                albums = artistAlbums,
                onlineSongs = onlineState.songs,
                onlineLoading = onlineState.isLoading,
                onlineHasMore = onlineState.hasMoreSongs,
                onPlay = { artistDetailViewModel.playAll(songs) },
                onRadio = { artistDetailViewModel.playAll(songs, shuffle = true) },
                onSongClick = { handoff.playSong(it.id) },
                onSongSelect = { sheetSong = it },
                onSongOptions = { sheetSong = it },
                onOpenLocalSongs = {
                    if (artistId != null && artistName != null) onOpenLocalSongs(artistId, artistName)
                },
                onOpenAlbum = onOpenAlbum,
                onOnlineSongClick = artistDetailViewModel::play,
                onOnlineSongOptions = { onlineOptions = it },
                onOpenOnlineSongs = { onOpenOnlineSongs(onlineState.displayName ?: artistName ?: key.artistName.orEmpty()) },
                onlineResolvingIds = onlineState.resolvingIds,
                onNavigateUp = onNavigateUp,
                footer = artistFooter,
            )
        } else ArtistDetailPresentation(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            backdropUri = backdropUri,
            title = pageTitle,
            subtitle = pageSubtitle,
            onPlay = { artistDetailViewModel.playAll(songs) },
            onRadio = { artistDetailViewModel.playAll(songs, shuffle = true) },
            songs = songs,
            favoriteSongIds = favoriteSongIds,
            onSongClick = { handoff.playSong(it.id) },
            onSongSelect = { sheetSong = it },
            onSongOptions = { sheetSong = it },
            onOpenLocalSongs = {
                if (artistId != null && artistName != null) onOpenLocalSongs(artistId, artistName)
            },
            onlineSongs = onlineState.songs,
            onlineLoading = onlineState.isLoading,
            onlineHasMore = onlineState.hasMoreSongs,
            onOnlineSongClick = artistDetailViewModel::play,
            onLoadMoreOnlineSongs = artistDetailViewModel::loadMoreOnlineSongs,
            onOnlineSongOptions = { onlineOptions = it },
            onOpenOnlineSongs = { onOpenOnlineSongs(onlineState.displayName ?: artistName ?: key.artistName.orEmpty()) },
            onlineResolvingIds = onlineState.resolvingIds,
            onNavigateUp = onNavigateUp,
            footer = artistFooter,
        )
    }
    onlineOptions?.let { track ->
        OnlineTrackActionsSheet(
            track = track,
            onDismiss = { onlineOptions = null },
            onPlay = { artistDetailViewModel.play(track) },
            onEnqueue = { artistDetailViewModel.enqueue(track) },
            onOpenProperties = { onOpenOnlineSongProperties(track) },
        )
    }
    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = {},
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
        )
    }
}

@Composable
private fun AlbumDetailContent(
    artworkUri: String?,
    title: String,
    metadata: String,
    playEnabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    songs: List<Song>,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Song) -> Unit = {},
    missingSongs: List<CatalogTrack>,
    missingSongsLoading: Boolean,
    missingSongLoadingKeys: Set<String>,
    onMissingSongClick: (CatalogTrack) -> Unit,
    onMissingSongOptions: (CatalogTrack) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    ArtworkImage(
                        model = artworkUri,
                        contentDescription = "$title artwork",
                        modifier = Modifier.size(160.dp),
                        shape = RoundedCornerShape(6.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = metadata,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row {
                            IconButton(onClick = onToggleFavorite, enabled = playEnabled, shapes = IconButtonDefaults.shapes()) {
                                Icon(
                                    if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = if (favorite) "Unlike album" else "Like album",
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onPlay,
                        enabled = playEnabled && songs.isNotEmpty(),
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        shape = RoundedCornerShape(21.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Play", fontSize = 16.sp)
                    }
                    OutlinedButton(
                        onClick = onShuffle,
                        enabled = playEnabled && songs.isNotEmpty(),
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        shape = RoundedCornerShape(21.dp),
                        colors = ButtonDefaults.outlinedButtonColors(),
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Shuffle", fontSize = 16.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            ListItem(
                modifier = Modifier.combinedClickable(
                    onClick = { onSongClick(song.id) },
                    onLongClick = { onSongOptions(song) },
                ),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(
                        text = song.artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = (index + 1).toString(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                trailingContent = {
                    IconButton(onClick = { onSongOptions(song) }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
                    }
                },
            )
        }
        if (missingSongsLoading) {
            item(key = "missing-loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadingIndicator(modifier = Modifier.size(20.dp))
                    Text(
                        text = "Checking for missing tracks…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (missingSongs.isNotEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().animateItem().padding(top = 12.dp)) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Text(
                        text = "Missing",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    )
                }
            }
            items(missingSongs, key = { "missing:${it.trackNumber}:${it.title}" }) { track ->
                val isLoading = track.title in missingSongLoadingKeys
                ListItem(
                    modifier = Modifier
                        .animateItem()
                        .combinedClickable(
                            onClick = { onMissingSongClick(track) },
                            onLongClick = { onMissingSongOptions(track) },
                        ),
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = {
                        Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                track.trackNumber.takeIf { it > 0 }?.toString() ?: "–",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    trailingContent = {
                        if (isLoading) {
                            LoadingIndicator(modifier = Modifier.size(22.dp))
                        } else {
                            IconButton(onClick = { onMissingSongOptions(track) }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${track.title}")
                            }
                        }
                    },
                )
            }
        }
        if (songs.isEmpty()) {
            item {
                Text(
                    text = "No tracks indexed for this album yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

private data class MissingSongAction(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val run: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MissingSongActionsSheet(
    track: CatalogTrack,
    artworkUri: String?,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onDownload: () -> Unit,
    onShowProperties: () -> Unit,
    onShare: () -> Unit,
) {
    val haptic = LocalHapticController.current
    LaunchedEffect(Unit) { haptic.accordionUnfold() }
    val actions = listOf(
        MissingSongAction("Play", Icons.Filled.PlayArrow, onPlay),
        MissingSongAction("Play next", Icons.AutoMirrored.Filled.QueueMusic, onPlayNext),
        MissingSongAction("Download", Icons.Filled.Download, onDownload),
        MissingSongAction("Show properties", Icons.Filled.Info, onShowProperties),
        MissingSongAction("Share", Icons.Filled.Share, onShare),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(artworkUri, null, Modifier.size(58.dp))
                Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artist,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Close, contentDescription = "Close")
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            actions.forEach { action ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptic.quickClick()
                            onDismiss()
                            action.run()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(action.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private fun copySongUrl(context: android.content.Context, url: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
        as android.content.ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Song URL", url))
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) return
    android.widget.Toast.makeText(
        context,
        "Song URL copied to clipboard",
        android.widget.Toast.LENGTH_SHORT,
    ).show()
}

@Composable
private fun DetailHero(
    artworkUri: String?,
    circularArt: Boolean,
    title: String,
    subtitle: String,
    playLabel: String,
    playEnabled: Boolean,
    onPlay: () -> Unit,
    songs: List<Song>,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    listHeading: String? = null,
    onNavigateUp: (() -> Unit)? = null,
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (onNavigateUp != null) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.align(Alignment.Start),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(220.dp),
                    shape = if (circularArt) CircleShape else RoundedCornerShape(16.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Button(
                    onClick = onPlay,
                    enabled = playEnabled,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(text = playLabel, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (listHeading != null && songs.isNotEmpty()) {
            item {
                Text(
                    text = listHeading,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        items(songs, key = { it.id }) { song ->
            ListItem(
                modifier = Modifier
                    .animateItem()
                    .clickable { onSongClick(song.id) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(
                        text = song.artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    ArtworkImage(
                        model = song.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(8.dp),
                    )
                },
            )
        }
        if (songs.isEmpty()) {
            item {
                Text(
                    text = "No tracks indexed for this entry yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun ArtistHero(
    backdropUri: String?,
    title: String,
    subtitle: String,
    playEnabled: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    songs: List<Song>,
    favoriteSongIds: Set<Long>,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenLocalSongs: () -> Unit,
    onlineSongs: List<RemoteTrack>,
    onlineLoading: Boolean,
    onlineHasMore: Boolean,
    onOnlineSongClick: (RemoteTrack) -> Unit,
    onLoadMoreOnlineSongs: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: (() -> Unit)? = null,
) {
    val background = MaterialTheme.colorScheme.background
    val songPages = remember(songs, favoriteSongIds) {
        songs.artistSongPages(favoriteSongIds)
    }
    val songPagerState = rememberPagerState(pageCount = { songPages.size })
    PagerSwipeHaptics(songPagerState)
    val scope = rememberCoroutineScope()

    LaunchedEffect(songPages.size) {
        if (songPages.isNotEmpty() && songPagerState.currentPage > songPages.lastIndex) {
            songPagerState.scrollToPage(songPages.lastIndex)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                ArtworkImage(
                    model = backdropUri,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    shape = RoundedCornerShape(0.dp),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to background.copy(alpha = 0.15f),
                                    0.55f to background.copy(alpha = 0.55f),
                                    1.0f to background,
                                ),
                            ),
                        ),
                )
                if (onNavigateUp != null) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onPlay,
                    enabled = playEnabled,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = RoundedCornerShape(23.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Play", fontSize = 16.sp)
                }
                OutlinedButton(
                    onClick = onRadio,
                    enabled = playEnabled,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = RoundedCornerShape(23.dp),
                ) {
                    Icon(Icons.Filled.Radio, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Radio", fontSize = 16.sp)
                }
            }
        }
        if (songs.isNotEmpty()) {
            item { ArtistSectionHeader(title = "Songs", onClick = onOpenLocalSongs) }
            item {
                HorizontalPager(
                    state = songPagerState,
                    modifier = Modifier.fillMaxWidth().height((songPages.first().size * 78).dp),
                    beyondViewportPageCount = 1,
                ) { page ->
                    Column(Modifier.fillMaxWidth()) {
                        songPages.getOrNull(page).orEmpty().forEach { song ->
                            ArtistSongRow(
                                song = song,
                                isFavorite = song.id in favoriteSongIds,
                                onClick = { onSongClick(song.id) },
                                onOptions = { onSongOptions(song) },
                            )
                        }
                    }
                }
            }
            if (songPages.size > 1) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        IconButton(
                            enabled = songPagerState.currentPage > 0,
                            onClick = {
                                scope.launch { songPagerState.animateScrollToPage(songPagerState.currentPage - 1) }
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous songs")
                        }
                        Text(
                            text = "${songPagerState.currentPage + 1}/${songPages.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                        IconButton(
                            enabled = songPagerState.currentPage < songPages.lastIndex,
                            onClick = {
                                scope.launch { songPagerState.animateScrollToPage(songPagerState.currentPage + 1) }
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next songs")
                        }
                    }
                }
            }
        }
        if (onlineSongs.isNotEmpty()) {
            item { ArtistSectionHeader(title = "Online songs") }
            items(
                items = onlineSongs,
                key = { "online:${it.backend}:${it.sourceId}" },
            ) { track ->
                OnlineArtistSongRow(track = track, onClick = { onOnlineSongClick(track) })
            }
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        onlineLoading -> LoadingIndicator(modifier = Modifier.size(28.dp))
                        onlineHasMore -> Button(onClick = onLoadMoreOnlineSongs, shapes = ButtonDefaults.shapes()) { Text("Load more") }
                        else -> Text(
                            text = "No more songs to show",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else if (onlineLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(modifier = Modifier.size(32.dp))
                }
            }
        }
        if (songs.isEmpty() && onlineSongs.isEmpty() && !onlineLoading) {
            item {
                Text(
                    text = "No songs found for this artist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun ArtistSectionHeader(title: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
            IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Show more $title")
            }
        }
    }
}

@Composable
private fun OnlineArtistSongRow(track: RemoteTrack, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                listOfNotNull(track.artist, track.backend.name.replace('_', ' ')).joinToString(" • "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            ArtworkImage(
                model = track.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(54.dp),
                shape = RoundedCornerShape(7.dp),
            )
        },
    )
}

@Composable
private fun ArtistSongRow(
    song: Song,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit = {},
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onOptions),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            Text(
                text = song.title,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isFavorite) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = "Liked",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Icon(
                    Icons.Filled.DownloadDone,
                    contentDescription = "On this device",
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "${song.artist} • ${song.durationMs.asTrackDuration()}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        leadingContent = {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(54.dp),
                shape = RoundedCornerShape(7.dp),
            )
        },
        trailingContent = {
            IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${song.title}")
            }
        },
    )
}

private fun Long.asTrackDuration(): String {
    val totalSeconds = this / 1_000
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

@Composable
fun DetailPlaceholder(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "Select an item",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DetailHeroPreview() {
    val songs = listOf(
        Song(1L, "Moonlight Sunrise", "TWICE", "Ready to Be", 180_000L, sourceUri = "", source = SongSource.LOCAL),
        Song(2L, "Ditto", "NewJeans", "OMG", 186_000L, sourceUri = "", source = SongSource.LOCAL)
    )
    InamiTheme {
        DetailHero(
            artworkUri = null,
            circularArt = false,
            title = "Sample Album",
            subtitle = "TWICE • 2023 • 2 tracks",
            playLabel = "Play album",
            playEnabled = true,
            onPlay = {},
            songs = songs,
            onSongClick = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ArtistHeroPreview() {
    val songs = listOf(
        Song(1L, "Moonlight Sunrise", "TWICE", "Ready to Be", 180_000L, sourceUri = "", source = SongSource.LOCAL),
        Song(2L, "Ditto", "NewJeans", "OMG", 186_000L, sourceUri = "", source = SongSource.LOCAL)
    )
    InamiTheme {
        ArtistHero(
            backdropUri = null,
            title = "NewJeans",
            subtitle = "1 albums • 2 tracks",
            playEnabled = true,
            onPlay = {},
            onRadio = {},
            songs = songs,
            favoriteSongIds = setOf(2L),
            onSongClick = {},
            onSongOptions = {},
            onOpenLocalSongs = {},
            onlineSongs = emptyList(),
            onlineLoading = false,
            onlineHasMore = false,
            onOnlineSongClick = {},
            onLoadMoreOnlineSongs = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DetailPlaceholderPreview() {
    InamiTheme {
        DetailPlaceholder()
    }
}

private val BracketedFeature = Regex("""\s*[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s+[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

private fun artistMatchKey(name: String): String = com.tanos.inami.common.TrackMatching.normalize(name)
    .replace(Regex("\\s*-\\s*topic$"), "")
    .replace(Regex("[^\\p{L}\\p{N}]+"), "")
