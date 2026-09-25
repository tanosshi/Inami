@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.app

import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.YouTubeMusicPlaylist
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.SharedInamiTheme
import com.tanos.inami.designsystem.input.trackPointerPosition
import com.tanos.inami.designsystem.component.DesktopMiniPlayerHost
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.InamiSwipeLinkedTabRow
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.InamiAlbumsContent
import com.tanos.inami.feature.library.browse.InamiArtistsContent
import com.tanos.inami.feature.library.browse.InamiFavouritesContent
import com.tanos.inami.feature.library.browse.CollectionActionsPresentation
import com.tanos.inami.feature.library.browse.InamiPlaylistsContent
import com.tanos.inami.feature.library.browse.InamiTracksContent
import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibraryFilterMode
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterSheet
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.feature.library.browse.OnlinePlaylistActionsPresentation
import com.tanos.inami.feature.library.browse.PlaylistActionsPresentation
import com.tanos.inami.feature.library.browse.SongRow
import com.tanos.inami.feature.library.browse.SongActionsPresentation
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.tanos.inami.data.YouTubeMusicConnection
import kotlinx.coroutines.flow.flowOf
import com.tanos.inami.feature.library.browse.filterLibrarySongs
import com.tanos.inami.feature.library.browse.hasActiveSortOrFilter
import com.tanos.inami.feature.library.detail.ArtistDetailPresentation
import com.tanos.inami.feature.library.detail.CollectionDetailKind
import com.tanos.inami.feature.library.detail.CollectionDetailPresentation
import com.tanos.inami.feature.library.detail.YouTubeMusicPlaylistPresentation
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.home.HomeDashboardContent
import com.tanos.inami.feature.library.home.SharedHomeArtist
import com.tanos.inami.feature.library.home.SharedHomeGenre
import com.tanos.inami.feature.library.home.SharedHomeUiState
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.ArtistLocalSongs
import com.tanos.inami.feature.shell.nav.Favourites
import com.tanos.inami.feature.shell.nav.Folders
import com.tanos.inami.feature.shell.nav.Genres
import com.tanos.inami.feature.shell.nav.GenreDetail
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.MostPlayed
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.PlaylistCrossSync
import com.tanos.inami.feature.shell.nav.OnlinePlaylistDetail
import com.tanos.inami.feature.shell.nav.RecentlyPlayed
import com.tanos.inami.feature.shell.nav.Settings
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.feature.shell.nav.topNavRoutes
import com.tanos.inami.feature.shell.settings.StatefulSettingsScreen
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.streaming.search.InamiSearchPresentation
import com.tanos.inami.feature.streaming.search.RemoteSongActionsSheet
import com.tanos.inami.feature.streaming.search.SearchFilter
import com.tanos.inami.model.Artist
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.data.LibraryManagementState
import com.tanos.inami.data.LibraryScanPhase
import com.tanos.inami.data.RemoteSearchScope
import com.tanos.inami.data.TranslationBatchService
import com.tanos.inami.data.DesktopSettingsActions
import com.tanos.inami.data.StreamingService
import com.tanos.inami.data.rankRemoteRecommendations
import com.tanos.inami.data.LyricsIndexService
import com.tanos.inami.data.MetadataService
import com.tanos.inami.platform.PathRef
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.platform.inamiLayoutModeForWidth
import com.tanos.inami.platform.PlatformInfo
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import com.tanos.inami.feature.library.browse.LibrarySortDirection

private val libraryDestinations: Set<NavKey> = setOf(
    Home,
    Tracks,
    Albums,
    Artists,
    Genres,
    Folders,
    Playlists,
    Favourites,
)

@Composable
private fun ScreenLifecycleOwner(key: Any, content: @Composable () -> Unit) {
    val owner = androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current
    if (owner == null) {
        content()
        return
    }
    val localOwner = remember(key) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(localOwner) {
        onDispose { localOwner.viewModelStore.clear() }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides localOwner) {
        content()
    }
}

private fun NavKey.libraryEntityType(): LibraryEntityType? = when (this) {
    Tracks -> LibraryEntityType.TRACKS
    Albums -> LibraryEntityType.ALBUMS
    Artists -> LibraryEntityType.ARTISTS
    Playlists -> LibraryEntityType.PLAYLISTS
    else -> null
}

@Composable
fun AdaptiveInamiApp(
    dependencies: AppDependencies,
    platform: PlatformInfo,
    modifier: Modifier = Modifier,
    remoteClientSettings: com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController? = null,
    remoteInitializationError: String? = null,
) {
    BoxWithConstraints(modifier) {
        val layoutMode = inamiLayoutModeForWidth(maxWidth.value)
        InamiApp(dependencies, platform, layoutMode, Modifier.fillMaxSize(), remoteClientSettings, remoteInitializationError)
    }
}

@Composable
internal fun BackendInamiApp(
    dependencies: AppDependencies,
    platform: PlatformInfo,
    windowClass: InamiLayoutMode,
    modifier: Modifier = Modifier,
    initialDestination: NavKey? = null,
    onRootDestinationChanged: (NavKey) -> Unit = {},
) {
    val settingsViewModel = viewModel {
        SharedSettingsViewModel(dependencies.settingsRepository, dependencies.appearanceSettingsStore)
    }
    val libraryViewModel = viewModel {
        SharedLibraryViewModel(
            musicRepository = dependencies.musicRepository,
            playlistRepository = dependencies.playlistRepository,
            favoritesRepository = dependencies.favoritesRepository,
            libraryManager = dependencies.libraryManager,
            youtubeMusicConnection = dependencies.desktopSettingsActions?.youtubeMusicConnection,
        )
    }
    val settingsState by settingsViewModel.state.collectAsState()
    val libraryState by libraryViewModel.state.collectAsState()
    val homeStats by dependencies.homeStatsRepository?.state?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.data.HomeStats()) }
    val profile by dependencies.desktopSettingsActions?.profile?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.model.ProfileUiState()) }
    
    val settings = settingsState.settings
    val playbackState = dependencies.playerController?.state?.collectAsState()?.value
    val currentArtworkUri = playbackState?.currentSong?.artworkUri
    var albumThemeSeed by remember { mutableStateOf<Long?>(null) }
    val backendPolicy = LocalBackendUiPolicy.current
    val enabledDestinations = topNavRoutes(settings.enabledTabs).distinct().filter { backendSupports(it, backendPolicy) }

    var destination by remember { mutableStateOf<NavKey>(initialDestination ?: enabledDestinations.firstOrNull() ?: Home) }
    LaunchedEffect(destination) { onRootDestinationChanged(destination) }
    LaunchedEffect(backendPolicy) {
        if (!backendSupports(destination, backendPolicy)) destination = Home
    }
    var previousDestination by remember { mutableStateOf<NavKey>(destination) }
    var searchVisible by remember { mutableStateOf(false) }
    var artistSearchReturn by remember { mutableStateOf<Pair<NavKey, String>?>(null) }
    var sortFilters by remember { mutableStateOf<Map<NavKey, LibrarySortFilterState>>(emptyMap()) }
    var sortFilterEntity by remember { mutableStateOf<LibraryEntityType?>(null) }
    var settingsCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var createPlaylistVisible by remember { mutableStateOf(false) }
    var fullPlayerVisible by remember { mutableStateOf(false) }
    var playlistAddMusicVisible by remember { mutableStateOf(false) }
    var playlistOptionsVisible by remember { mutableStateOf(false) }
    var playlistOptionsPlaylistId by remember { mutableStateOf<Long?>(null) }
    var playlistRenameTarget by remember { mutableStateOf<Playlist?>(null) }
    var playlistPickerTargetSongs by remember { mutableStateOf<List<Song>?>(null) }
    var albumOptionsVisible by remember { mutableStateOf(false) }
    var albumOptionsAlbumId by remember { mutableStateOf<Long?>(null) }
    var artistOptionsVisible by remember { mutableStateOf(false) }
    var artistOptionsArtistId by remember { mutableStateOf<Long?>(null) }
    var onlinePlaylistOptionsVisible by remember { mutableStateOf(false) }
    var onlinePlaylistOptionsPlaylist by remember { mutableStateOf<YouTubeMusicPlaylist?>(null) }
    var remoteCollectionError by remember { mutableStateOf<String?>(null) }
    var actionSongs by remember { mutableStateOf(emptyList<Song>()) }
    var remoteActionTrack by remember { mutableStateOf<RemoteTrack?>(null) }
    var selectedSongIds by remember { mutableStateOf(emptySet<Long>()) }
    var selectionAnchorId by remember { mutableStateOf<Long?>(null) }
    var lastPointerPosition by remember { mutableStateOf(Offset.Zero) }
    val isDesktopDropdown = platform.capabilities.supportsDesktopContextMenu && windowClass == InamiLayoutMode.Expanded
    val actionScope = rememberCoroutineScope()
    val rootFocusRequester = remember { FocusRequester() }
    val clipboardManager = LocalClipboardManager.current
    
    val telemetry = dependencies.telemetryRepository
    if (telemetry != null) {
        LaunchedEffect(destination) {
            val name = destination::class.simpleName ?: "Screen"
            telemetry.record("pageOpen", name)
            when (val route = destination) {
                is ArtistLocalSongs -> telemetry.record("artistView", route.artistName)
                is PlaylistDetail -> telemetry.record("playlistOpen", route.id.toString())
                is AlbumDetail -> telemetry.record("pageOpen", "AlbumDetail")
                else -> Unit
            }
        }
        LaunchedEffect(searchVisible) {
            if (searchVisible) telemetry.record("pageOpen", "Search")
        }
        LaunchedEffect(fullPlayerVisible) {
            if (fullPlayerVisible) telemetry.record("pageOpen", "Player")
        }
        LaunchedEffect(Unit) {
            var lastTab: String? = null
            var lastAt = kotlin.time.TimeSource.Monotonic.markNow()
            androidx.compose.runtime.snapshotFlow { destination }.collect { route ->
                val now = kotlin.time.TimeSource.Monotonic.markNow()
                lastTab?.let { telemetry.recordDuration("tabMs", it, (now - lastAt).inWholeMilliseconds) }
                lastTab = route::class.simpleName ?: "Tab"
                lastAt = now
            }
        }
    }

    val onOnlinePlaylistOptions: (YouTubeMusicPlaylist) -> Unit = { playlist ->
        onlinePlaylistOptionsPlaylist = playlist
        onlinePlaylistOptionsVisible = true
    }

    val miniPlayer: @Composable (Boolean, Modifier) -> Unit = { compact, playerModifier ->
        dependencies.playerController?.let { controller ->
            SharedMiniPlayer(
                controller = controller,
                onOpenPlayer = { fullPlayerVisible = true },
                compact = compact,
                modifier = playerModifier,
            )
        }
    }

    fun navigate(route: NavKey) {
        if (!backendSupports(route, backendPolicy)) return
        if (route is ArtistDetail && searchVisible) {
            artistSearchReturn = destination to libraryViewModel.searchQuery.value
        } else if (destination is ArtistDetail && artistSearchReturn?.first == route) {
            val saved = artistSearchReturn!!
            artistSearchReturn = null
            destination = saved.first
            searchVisible = true
            libraryViewModel.setSearchQuery(saved.second)
            return
        } else if (route !is ArtistDetail) {
            artistSearchReturn = null
        }
        if (route != destination) {
            selectedSongIds = emptySet()
            selectionAnchorId = null
            actionSongs = emptyList()
            remoteActionTrack = null

            if (destination != Settings) {
                previousDestination = destination
            }
        }
        destination = route
        searchVisible = false
        fullPlayerVisible = false
        if (route !is ArtistDetail) libraryViewModel.setSearchQuery("")
        libraryViewModel.setSortOrder((sortFilters[route] ?: LibrarySortFilterState()).toSortOrder())
    }

    fun openSortFilter() {
        sortFilterEntity = destination.libraryEntityType()
    }

    fun toggleSongSelection(song: Song) {
        selectedSongIds = if (song.id in selectedSongIds) selectedSongIds - song.id else selectedSongIds + song.id
        selectionAnchorId = song.id
    }

    fun selectSongRange(song: Song, areaSongs: List<Song>) {
        selectedSongIds = selectedSongIds + selectionRangeIds(areaSongs, selectionAnchorId, song.id)
        if (selectionAnchorId == null) selectionAnchorId = song.id
    }

    fun openSongActions(song: Song, areaSongs: List<Song>) {
        val selected = areaSongs.filter { it.id in selectedSongIds }
        actionSongs = if (song.id in selectedSongIds && selected.size > 1) selected else listOf(song)
    }

    fun withRemoteCollection(
        request: com.tanos.inami.data.SongPagingRequest,
        action: (List<Song>) -> Unit,
    ) {
        val repository = dependencies.musicRepository as? com.tanos.inami.remote.backend.RemoteMusicRepository ?: return
        actionScope.launch {
            try {
                action(repository.collectionSongs(request))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                remoteCollectionError = "Couldn't load this collection. Sync the device, or choose up to 10,000 songs."
            }
        }
    }

    fun activateSong(songId: Long, songs: List<Song>) {
        val song = songs.firstOrNull { it.id == songId } ?: return
        if (selectedSongIds.isNotEmpty()) toggleSongSelection(song) else playSong(dependencies, songs, songId)
    }

    fun activateRemote(track: RemoteTrack) {
        val service = dependencies.streamingService ?: return
        val controller = dependencies.playerController ?: return
        val preload = settings.networking.onlineSongPreloadingEnabled || settings.autoplaySimilarSongs
        val candidates = if (preload) rankRemoteRecommendations(
            service.searchState.value.results.distinctBy { "${it.backend}:${it.sourceId}" },
            profile, settings.lastFmRecommendationImprovementEnabled,
        ).filterNot { it.backend == track.backend && it.sourceId == track.sourceId }
            .take(settings.newPipeResolveAmount.coerceIn(1, 24)) else emptyList()
        // Publish selection immediately. The player owns resolution and cancels it on a new selection.
        controller.setPendingStreamQueue((listOf(track) + candidates).map { it.toPendingStreamSpec() }, 0)
        if (settings.resolveImportDownloadsEnabled && !settings.downloadTreeUri.isNullOrBlank()) {
            service.download(track, settings.defaultDownloadFormat, settings)
        }
    }

    fun enqueueRemote(track: RemoteTrack) {
        val service = dependencies.streamingService ?: return
        val controller = dependencies.playerController ?: return
        actionScope.launch { service.resolve(track, settings).getOrNull()?.let(controller::enqueueResolved) }
    }

    fun downloadAndAddRemote(track: RemoteTrack, playlistId: Long) {
        dependencies.streamingService?.download(track, settings.defaultDownloadFormat, settings)
        actionScope.launch { dependencies.playlistRepository?.addResolvedOnlineTracks(playlistId, listOf(track)) }
    }

    fun navigateWithShortcut(key: Key): Boolean {
        val index = destinationShortcutIndex(key) ?: return false
        val route = enabledDestinations.getOrNull(index) ?: return false
        navigate(route)
        return true
    }

    LaunchedEffect(Unit) {
        rootFocusRequester.requestFocus()
    }
    LaunchedEffect(settings.syncThemeToAlbum, settings.uiPreset, currentArtworkUri, dependencies.artworkColorExtractor) {
        albumThemeSeed = if (
            settings.syncThemeToAlbum && settings.uiPreset == UiPreset.DEFAULT
        ) {
            dependencies.artworkColorExtractor?.colorFor(currentArtworkUri)
        } else {
            null
        }
    }
    LaunchedEffect(searchVisible) {
        if (!searchVisible) rootFocusRequester.requestFocus()
        if (searchVisible) fullPlayerVisible = false
    }
    LaunchedEffect(settings.lyricsPreIndexEnabled, dependencies.lyricsIndexService) {
        if (settings.lyricsPreIndexEnabled) dependencies.lyricsIndexService?.start()
    }
    LaunchedEffect(enabledDestinations) {
        if (destination in libraryDestinations && destination !in enabledDestinations) {
            destination = enabledDestinations.firstOrNull() ?: Settings
        }
    }

    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    SharedInamiTheme(
        preset = ThemePresets.builtIn(settings.themePresetId),
        darkTheme = darkTheme,
        customSeedColor = albumThemeSeed ?: settings.customSeedColor,
        amoledDark = settings.amoledDark,
        cornerRadiusDp = settings.cornerRadiusDp,
        appFont = settings.appFont,
        uiPreset = settings.uiPreset,
        animationSpeed = settings.animationSpeed,
    ) {
        Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
            Box(
                Modifier
                    .fillMaxSize()
                    .trackPointerPosition { lastPointerPosition = it }
                    .focusRequester(rootFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.isCtrlPressed && event.key == Key.F -> {
                                com.tanos.inami.platform.traceInteraction("search-open")
                                searchVisible = true
                                true
                            }
                            event.isCtrlPressed && navigateWithShortcut(event.key) -> true
                            event.key == Key.Escape && searchVisible -> {
                                searchVisible = false
                                libraryViewModel.setSearchQuery("")
                                true
                            }
                            event.key == Key.Escape && actionSongs.isNotEmpty() -> {
                                actionSongs = emptyList()
                                true
                            }
                            event.key == Key.Escape && selectedSongIds.isNotEmpty() -> {
                                selectedSongIds = emptySet()
                                true
                            }
                            event.key == Key.Escape && createPlaylistVisible -> {
                                createPlaylistVisible = false
                                true
                            }
                            event.key == Key.Escape && fullPlayerVisible -> {
                                fullPlayerVisible = false
                                true
                            }
                            event.key == Key.Escape && settingsCategory != null -> {
                                settingsCategory = null
                                true
                            }
                            event.key == Key.Escape && destination == Settings -> {
                                navigate(previousDestination)
                                true
                            }
                            event.key == Key.Escape && destination is AlbumDetail -> {
                                navigate(Albums)
                                true
                            }
                            event.key == Key.Escape && (destination is ArtistLocalSongs || destination is ArtistDetail) -> {
                                navigate(previousDestination)
                                true
                            }
                            event.key == Key.Escape && destination is PlaylistDetail -> {
                                navigate(Playlists)
                                true
                            }
                            event.key == Key.Escape && destination is GenreDetail -> {
                                navigate(Genres)
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                when {
                searchVisible && windowClass == InamiLayoutMode.Compact -> {
                    val searchQuery by libraryViewModel.searchQuery.collectAsState()
                    LaunchedEffect(searchQuery, settings.searchByLyricsEnabled, dependencies.lyricsIndexService) {
                        if (settings.searchByLyricsEnabled) dependencies.lyricsIndexService?.search(searchQuery)
                    }
                    val lyricsSearchIds by dependencies.lyricsIndexService?.matchedSongIds?.collectAsState()
                        ?: remember { mutableStateOf(emptySet<Long>()) }
                    val matchedLyrics by dependencies.lyricsIndexService?.matchedLyrics?.collectAsState()
                        ?: remember { mutableStateOf(emptyMap<Long, List<String>>()) }
                    SearchOverlay(
                        query = searchQuery,
                        onQueryChange = libraryViewModel::setSearchQuery,
                        libraryViewModel = libraryViewModel,
                        favoriteIds = libraryState.favoriteSongIds,
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onSongClick = { id, songs -> activateSong(id, songs) },
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = { song, songs -> openSongActions(song, songs) },
                        onSongRangeSelect = ::selectSongRange,
                        selectedSongIds = selectedSongIds,
                        onBack = {
                            searchVisible = false
                            libraryViewModel.setSearchQuery("")
                        },
                        bottomBar = {
                            miniPlayer(windowClass == InamiLayoutMode.Compact, Modifier.fillMaxWidth())
                        },
                        onNavigate = ::navigate,
                        settings = settings,
                        streamingService = dependencies.streamingService,
                        onRemoteClick = ::activateRemote,
                        onRemoteActions = { remoteActionTrack = it },
                        matchedLyrics = matchedLyrics,
                        lyricsSearchIds = lyricsSearchIds,
                    )
                }

                windowClass == InamiLayoutMode.Compact && destination == Settings -> SettingsOverlay(
                    state = settingsState,
                    viewModel = settingsViewModel,
                    platform = platform,
                    selectedCategory = settingsCategory,
                    onSelectedCategoryChange = { settingsCategory = it },
                    onBack = {
                        if (settingsCategory != null) settingsCategory = null else navigate(previousDestination)
                    },
                    bottomBar = { miniPlayer(true, Modifier.fillMaxWidth()) },
                    settingsRuntime = dependencies.settingsRuntime,
                    lyricsExportService = dependencies.lyricsExportService,
                    streamingService = dependencies.streamingService,
                    lyricsIndexService = dependencies.lyricsIndexService,
                    metadataService = dependencies.metadataService,
                    translationBatchService = dependencies.translationBatchService,
                    desktopSettingsActions = dependencies.desktopSettingsActions,
                    libraryManagement = libraryState.libraryManagement,
                    settingsRepository = dependencies.settingsRepository,
                    libraryRepository = dependencies.libraryManager as? com.tanos.inami.data.LibraryRepository,
                    onAddLibraryRoot = libraryViewModel::addLibraryRoot,
                    onRemoveLibraryRoot = libraryViewModel::removeLibraryRoot,
                    onRescanLibrary = libraryViewModel::rescanLibrary,
                )

                windowClass == InamiLayoutMode.Compact && settings.navMode == NavMode.TOP_AUXIO -> CompactTopShell(
                    destination = destination,
                    destinations = enabledDestinations,
                    sortFilterActive = sortFilters[destination]?.hasActiveSortOrFilter() == true,
                    onDestinationChange = ::navigate,
                    onSearch = { searchVisible = true },
                    onSortFilter = ::openSortFilter,
                    onSettings = { navigate(Settings) },
                    profileAvatarUrl = profile.avatarUrl.takeIf { settings.replaceSettingsWithProfile && profile.isLoggedIn },
                    indicatorStyle = settings.tabIndicatorStyle,
                    bottomBar = { miniPlayer(true, Modifier.fillMaxWidth()) },
                ) { padding ->
                    SharedDestinationContent(
                        destination = destination,
                        libraryState = libraryState,
                        libraryViewModel = libraryViewModel,
                        homeStats = homeStats,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = { id, songs -> activateSong(id, songs) },
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = { song, songs -> openSongActions(song, songs) },
                        onSongRangeSelect = { song, songs -> selectSongRange(song, songs) },
                        selectedSongIds = selectedSongIds,
                        onPlayCollection = { collection -> collection.firstOrNull()?.let { playSong(dependencies, collection, it.id) } },
                        onShuffle = { collection -> shuffleSongs(dependencies, collection) },
                        onCreatePlaylist = { createPlaylistVisible = true },
                        onAddLibraryRoot = libraryViewModel::addLibraryRoot,
                        onRemoveLibraryRoot = libraryViewModel::removeLibraryRoot,
                        onRescanLibrary = libraryViewModel::rescanLibrary,
                        settingsState = settingsState,
                        settingsViewModel = settingsViewModel,
                        settingsCategory = settingsCategory,
                        onSettingsCategoryChange = { settingsCategory = it },
                        platform = platform,
                        settingsRuntime = dependencies.settingsRuntime,
                        lyricsExportService = dependencies.lyricsExportService,
                        streamingService = dependencies.streamingService,
                        onPlaylistAddMusic = { playlistAddMusicVisible = true },
                        onPlaylistOptions = {
                            playlistOptionsPlaylistId = null
                            playlistOptionsVisible = true
                        },
                        onPlaylistOptionsForId = { playlistId ->
                            playlistOptionsPlaylistId = playlistId
                            playlistOptionsVisible = true
                        },
                        onOnlinePlaylistOptions = onOnlinePlaylistOptions,
                        onAlbumOptions = { albumId ->
                            albumOptionsAlbumId = albumId
                            albumOptionsVisible = true
                        },
                        onArtistOptions = { artistId ->
                            artistOptionsArtistId = artistId
                            artistOptionsVisible = true
                        },
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        windowClass = windowClass,
                        dependencies = dependencies,
                        onActivateRemote = ::activateRemote,
                        contentPadding = padding,
                        onNavigate = ::navigate,
                    )
                }

                windowClass == InamiLayoutMode.Compact -> CompactBottomShell(
                    destination = destination,
                    destinations = enabledDestinations,
                    onDestinationChange = ::navigate,
                    onOpenProfile = { navigate(Settings) },
                    profileAvatarUrl = profile.avatarUrl.takeIf { settings.replaceSettingsWithProfile && profile.isLoggedIn },
                    onSearch = { searchVisible = true },
                    sortFilterAvailable = destination.libraryEntityType() != null,
                    sortFilterActive = sortFilters[destination]?.hasActiveSortOrFilter() == true,
                    onSortFilter = ::openSortFilter,
                    selectionCount = selectedSongIds.size,
                    onClearSelection = { selectedSongIds = emptySet() },
                    miniPlayer = { miniPlayer(true, Modifier.fillMaxWidth()) },
                ) { padding ->
                    SharedDestinationContent(
                        destination = destination,
                        libraryState = libraryState,
                        libraryViewModel = libraryViewModel,
                        homeStats = homeStats,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = { id, songs -> activateSong(id, songs) },
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = { song, songs -> openSongActions(song, songs) },
                        onSongRangeSelect = { song, songs -> selectSongRange(song, songs) },
                        selectedSongIds = selectedSongIds,
                        onPlayCollection = { collection -> collection.firstOrNull()?.let { playSong(dependencies, collection, it.id) } },
                        onShuffle = { collection -> shuffleSongs(dependencies, collection) },
                        onCreatePlaylist = { createPlaylistVisible = true },
                        onAddLibraryRoot = libraryViewModel::addLibraryRoot,
                        onRemoveLibraryRoot = libraryViewModel::removeLibraryRoot,
                        onRescanLibrary = libraryViewModel::rescanLibrary,
                        settingsState = settingsState,
                        settingsViewModel = settingsViewModel,
                        settingsCategory = settingsCategory,
                        onSettingsCategoryChange = { settingsCategory = it },
                        platform = platform,
                        settingsRuntime = dependencies.settingsRuntime,
                        lyricsExportService = dependencies.lyricsExportService,
                        streamingService = dependencies.streamingService,
                        onPlaylistAddMusic = { playlistAddMusicVisible = true },
                        onPlaylistOptions = {
                            playlistOptionsPlaylistId = null
                            playlistOptionsVisible = true
                        },
                        onPlaylistOptionsForId = { playlistId ->
                            playlistOptionsPlaylistId = playlistId
                            playlistOptionsVisible = true
                        },
                        onOnlinePlaylistOptions = onOnlinePlaylistOptions,
                        onAlbumOptions = { albumId ->
                            albumOptionsAlbumId = albumId
                            albumOptionsVisible = true
                        },
                        onArtistOptions = { artistId ->
                            artistOptionsArtistId = artistId
                            artistOptionsVisible = true
                        },
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        windowClass = windowClass,
                        dependencies = dependencies,
                        onActivateRemote = ::activateRemote,
                        contentPadding = padding,
                        onNavigate = ::navigate,
                    )
                }

                windowClass == InamiLayoutMode.Medium -> MediumShell(
                    destination = destination,
                    destinations = enabledDestinations,
                    onDestinationChange = ::navigate,
                    onSearch = { searchVisible = true },
                    searchSelected = searchVisible,
                    onOpenProfile = { navigate(Settings) },
                    profileAvatarUrl = profile.avatarUrl.takeIf { settings.replaceSettingsWithProfile && profile.isLoggedIn },
                    miniPlayer = { miniPlayer(false, Modifier.fillMaxWidth()) },
                ) {
                    if (searchVisible) {
                        val searchQuery by libraryViewModel.searchQuery.collectAsState()
                        LaunchedEffect(searchQuery, settings.searchByLyricsEnabled, dependencies.lyricsIndexService) {
                            if (settings.searchByLyricsEnabled) dependencies.lyricsIndexService?.search(searchQuery)
                        }
                        val lyricsSearchIds by dependencies.lyricsIndexService?.matchedSongIds?.collectAsState()
                            ?: remember { mutableStateOf(emptySet<Long>()) }
                        val matchedLyrics by dependencies.lyricsIndexService?.matchedLyrics?.collectAsState()
                            ?: remember { mutableStateOf(emptyMap<Long, List<String>>()) }
                        SearchOverlay(
                            query = searchQuery,
                            onQueryChange = libraryViewModel::setSearchQuery,
                            libraryViewModel = libraryViewModel,
                            favoriteIds = libraryState.favoriteSongIds,
                            onFavoriteChange = libraryViewModel::setFavorite,
                            onSongClick = { id, songs -> activateSong(id, songs) },
                            onSongSelect = ::toggleSongSelection,
                            onSongOptions = { song, songs -> openSongActions(song, songs) },
                            onSongRangeSelect = ::selectSongRange,
                            selectedSongIds = selectedSongIds,
                            onBack = {
                                searchVisible = false
                                libraryViewModel.setSearchQuery("")
                            },
                            bottomBar = {},
                            onNavigate = ::navigate,
                            settings = settings,
                            streamingService = dependencies.streamingService,
                            onRemoteClick = ::activateRemote,
                            onRemoteActions = { remoteActionTrack = it },
                            matchedLyrics = matchedLyrics,
                            lyricsSearchIds = lyricsSearchIds,
                        )
                    } else SharedDestinationContent(
                        destination = destination,
                        libraryState = libraryState,
                        libraryViewModel = libraryViewModel,
                        homeStats = homeStats,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = { id, songs -> activateSong(id, songs) },
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = { song, songs -> openSongActions(song, songs) },
                        onSongRangeSelect = { song, songs -> selectSongRange(song, songs) },
                        selectedSongIds = selectedSongIds,
                        onPlayCollection = { collection -> collection.firstOrNull()?.let { playSong(dependencies, collection, it.id) } },
                        onShuffle = { collection -> shuffleSongs(dependencies, collection) },
                        onCreatePlaylist = { createPlaylistVisible = true },
                        onAddLibraryRoot = libraryViewModel::addLibraryRoot,
                        onRemoveLibraryRoot = libraryViewModel::removeLibraryRoot,
                        onRescanLibrary = libraryViewModel::rescanLibrary,
                        settingsState = settingsState,
                        settingsViewModel = settingsViewModel,
                        settingsCategory = settingsCategory,
                        onSettingsCategoryChange = { settingsCategory = it },
                        platform = platform,
                        settingsRuntime = dependencies.settingsRuntime,
                        lyricsExportService = dependencies.lyricsExportService,
                        streamingService = dependencies.streamingService,
                        onPlaylistAddMusic = { playlistAddMusicVisible = true },
                        onPlaylistOptions = {
                            playlistOptionsPlaylistId = null
                            playlistOptionsVisible = true
                        },
                        onPlaylistOptionsForId = { playlistId ->
                            playlistOptionsPlaylistId = playlistId
                            playlistOptionsVisible = true
                        },
                        onOnlinePlaylistOptions = onOnlinePlaylistOptions,
                        onAlbumOptions = { albumId ->
                            albumOptionsAlbumId = albumId
                            albumOptionsVisible = true
                        },
                        onArtistOptions = { artistId ->
                            artistOptionsArtistId = artistId
                            artistOptionsVisible = true
                        },
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        windowClass = windowClass,
                        dependencies = dependencies,
                        onActivateRemote = ::activateRemote,
                        onNavigate = ::navigate,
                    )
                }

                else -> ExpandedShell(
                    destination = destination,
                    destinations = enabledDestinations,
                    onDestinationChange = ::navigate,
                    onSearch = { searchVisible = true },
                    searchSelected = searchVisible,
                    profileAvatarUrl = profile.avatarUrl.takeIf { settings.replaceSettingsWithProfile && profile.isLoggedIn },
                    miniPlayer = { miniPlayer(false, Modifier.fillMaxWidth()) },
                ) {
                    if (searchVisible) {
                        val searchQuery by libraryViewModel.searchQuery.collectAsState()
                        LaunchedEffect(searchQuery, settings.searchByLyricsEnabled, dependencies.lyricsIndexService) {
                            if (settings.searchByLyricsEnabled) dependencies.lyricsIndexService?.search(searchQuery)
                        }
                        val lyricsSearchIds by dependencies.lyricsIndexService?.matchedSongIds?.collectAsState()
                            ?: remember { mutableStateOf(emptySet<Long>()) }
                        val matchedLyrics by dependencies.lyricsIndexService?.matchedLyrics?.collectAsState()
                            ?: remember { mutableStateOf(emptyMap<Long, List<String>>()) }
                        SearchOverlay(
                            query = searchQuery,
                            onQueryChange = libraryViewModel::setSearchQuery,
                            libraryViewModel = libraryViewModel,
                            favoriteIds = libraryState.favoriteSongIds,
                            onFavoriteChange = libraryViewModel::setFavorite,
                            onSongClick = { id, songs -> activateSong(id, songs) },
                            onSongSelect = ::toggleSongSelection,
                            onSongOptions = { song, songs -> openSongActions(song, songs) },
                            onSongRangeSelect = ::selectSongRange,
                            selectedSongIds = selectedSongIds,
                            onBack = {
                                searchVisible = false
                                libraryViewModel.setSearchQuery("")
                            },
                            bottomBar = {},
                            onNavigate = ::navigate,
                            settings = settings,
                            streamingService = dependencies.streamingService,
                            onRemoteClick = ::activateRemote,
                            onRemoteActions = { remoteActionTrack = it },
                            matchedLyrics = matchedLyrics,
                            lyricsSearchIds = lyricsSearchIds,
                        )
                    } else SharedDestinationContent(
                        destination = destination,
                        backDestination = previousDestination,
                        libraryState = libraryState,
                        libraryViewModel = libraryViewModel,
                        homeStats = homeStats,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = { id, songs -> activateSong(id, songs) },
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = { song, songs -> openSongActions(song, songs) },
                        onSongRangeSelect = { song, songs -> selectSongRange(song, songs) },
                        selectedSongIds = selectedSongIds,
                        onPlayCollection = { collection -> collection.firstOrNull()?.let { playSong(dependencies, collection, it.id) } },
                        onShuffle = { collection -> shuffleSongs(dependencies, collection) },
                        onCreatePlaylist = { createPlaylistVisible = true },
                        onAddLibraryRoot = libraryViewModel::addLibraryRoot,
                        onRemoveLibraryRoot = libraryViewModel::removeLibraryRoot,
                        onRescanLibrary = libraryViewModel::rescanLibrary,
                        settingsState = settingsState,
                        settingsViewModel = settingsViewModel,
                        settingsCategory = settingsCategory,
                        onSettingsCategoryChange = { settingsCategory = it },
                        platform = platform,
                        settingsRuntime = dependencies.settingsRuntime,
                        lyricsExportService = dependencies.lyricsExportService,
                        streamingService = dependencies.streamingService,
                        onPlaylistAddMusic = { playlistAddMusicVisible = true },
                        onPlaylistOptions = {
                            playlistOptionsPlaylistId = null
                            playlistOptionsVisible = true
                        },
                        onPlaylistOptionsForId = { playlistId ->
                            playlistOptionsPlaylistId = playlistId
                            playlistOptionsVisible = true
                        },
                        onOnlinePlaylistOptions = onOnlinePlaylistOptions,
                        onAlbumOptions = { albumId ->
                            albumOptionsAlbumId = albumId
                            albumOptionsVisible = true
                        },
                        onArtistOptions = { artistId ->
                            artistOptionsArtistId = artistId
                            artistOptionsVisible = true
                        },
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        windowClass = windowClass,
                        dependencies = dependencies,
                        onActivateRemote = ::activateRemote,
                        onNavigate = ::navigate,
                    )
                }
            }

                AnimatedVisibility(
                    visible = fullPlayerVisible && dependencies.playerController != null,
                    enter = slideInVertically(
                        initialOffsetY = { it },
                        animationSpec = tween(320, easing = FastOutSlowInEasing),
                    ) + fadeIn(tween(160)),
                    exit = slideOutVertically(
                        targetOffsetY = { it },
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                    ) + fadeOut(tween(140)),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = when (windowClass) {
                                InamiLayoutMode.Medium -> 88.dp
                                InamiLayoutMode.Expanded -> 184.dp
                                else -> 0.dp
                            },
                        ),
                ) {
                    dependencies.playerController?.let { controller ->
                        SharedFullPlayer(
                            controller = controller,
                            lyricsRepository = dependencies.lyricsRepository,
                            commentsRepository = dependencies.commentsRepository,
                            translationBatchService = dependencies.translationBatchService,
                            settings = settings,
                            settingsRuntime = dependencies.settingsRuntime,
                            onDismiss = { fullPlayerVisible = false },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        if (createPlaylistVisible) {
            CreatePlaylistDialog(
                enabled = libraryState.hasPlaylistRepository,
                onDismiss = { createPlaylistVisible = false },
                onCreate = { name ->
                    libraryViewModel.createPlaylist(name)
                    createPlaylistVisible = false
                },
            )
        }

        if (playlistAddMusicVisible) {
            val allSongs by libraryViewModel.songs.collectAsState()
            var addMusicSelectedIds by remember { mutableStateOf(emptySet<Long>()) }
            PlaylistAddMusicDialog(
                librarySongs = allSongs,
                selectedSongIds = addMusicSelectedIds,
                onToggleSongSelection = { songId ->
                    addMusicSelectedIds = if (songId in addMusicSelectedIds) {
                        addMusicSelectedIds - songId
                    } else {
                        addMusicSelectedIds + songId
                    }
                },
                onDismiss = {
                    playlistAddMusicVisible = false
                    addMusicSelectedIds = emptySet()
                },
                onAddSelected = {
                    if (destination is PlaylistDetail) {
                        libraryViewModel.addToPlaylist((destination as PlaylistDetail).id, addMusicSelectedIds.toList())
                    }
                    playlistAddMusicVisible = false
                    addMusicSelectedIds = emptySet()
                },
            )
        }

        if (playlistOptionsVisible) {
            val playlists by libraryViewModel.playlists.collectAsState()
            val playlist = playlistOptionsPlaylistId?.let { playlistId ->
                playlists.firstOrNull { it.id == playlistId }
            } ?: (destination as? PlaylistDetail)?.let { route ->
                playlists.firstOrNull { it.id == route.id }
            }
            playlist?.let { pl ->
                val crossSyncLinks by libraryViewModel.crossSyncLinks.collectAsState(emptyList())
                val linked = crossSyncLinks.any { it.localPlaylistId == pl.id && !it.autoLinked }
                PlaylistActionsPresentation(
                    playlist = pl,
                    crossSyncEnabled = linked,
                    asDropdown = isDesktopDropdown,
                    dropdownOffset = lastPointerPosition,
                    onDismiss = {
                        playlistOptionsVisible = false
                        playlistOptionsPlaylistId = null
                    },
                    onPlay = {
                        actionScope.launch {
                            val tracks = dependencies.playlistRepository?.observePlaylistTracks(pl.id)?.first()
                            if (!tracks.isNullOrEmpty()) playSong(dependencies, tracks, tracks.first().id)
                        }
                    },
                    onRename = { playlistRenameTarget = pl },
                    onChangeCover = { /* Cover change requires file picker, not yet in shared */ },
                    onCrossSync = { navigate(PlaylistCrossSync(pl.id)) },
                    onShare = {
                        actionScope.launch {
                            val tracks = dependencies.playlistRepository?.observePlaylistTracks(pl.id)?.first()
                            val text = buildString {
                                appendLine(pl.name)
                                tracks?.forEach { appendLine("${it.artist} - ${it.title}") }
                            }
                            clipboardManager.setText(AnnotatedString(text))
                        }
                    },
                    onDelete = {
                        libraryViewModel.deletePlaylist(pl.id)
                        if (destination is PlaylistDetail && (destination as PlaylistDetail).id == pl.id) {
                            navigate(Playlists)
                        }
                    },
                )
            } ?: run {
                playlistOptionsVisible = false
                playlistOptionsPlaylistId = null
            }
        }

        if (onlinePlaylistOptionsVisible) {
            onlinePlaylistOptionsPlaylist?.let { pl ->
                val crossSyncLinks by libraryViewModel.crossSyncLinks.collectAsState(emptyList())
                val link = crossSyncLinks.firstOrNull {
                    it.remotePlaylistId.removePrefix("VL") == pl.id.removePrefix("VL")
                }
                OnlinePlaylistActionsPresentation(
                    title = pl.title,
                    trackCount = pl.trackCount,
                    artworkModel = pl.thumbnailUrl,
                    downloadAvailable = (pl.trackCount ?: 0) > 0,
                    crossSyncEnabled = link != null && !link.autoLinked,
                    deleteAvailable = true,
                    asDropdown = isDesktopDropdown,
                    dropdownOffset = lastPointerPosition,
                    onDismiss = {
                        onlinePlaylistOptionsVisible = false
                        onlinePlaylistOptionsPlaylist = null
                    },
                    onPlay = {
                        actionScope.launch {
                            dependencies.desktopSettingsActions?.getYouTubeMusicPlaylistTracks(pl.id)?.onSuccess { tracks ->
                                if (tracks.isNotEmpty()) {
                                    val controller = dependencies.playerController ?: return@onSuccess
                                    val specs = tracks.map { it.toPendingStreamSpec() }
                                    controller.setPendingStreamQueue(specs, 0)
                                }
                            }
                        }
                    },
                    onDownload = {
                        // TODO: Implement online playlist download in shared/desktop
                    },
                    onCrossSync = { link?.let { navigate(PlaylistCrossSync(it.localPlaylistId)) } },
                    onShare = {
                        val url = "https://music.youtube.com/playlist?list=${pl.id.removePrefix("VL")}"
                        clipboardManager.setText(AnnotatedString("${pl.title}\n$url"))
                    },
                    onDelete = {
                        // TODO: Implement online playlist deletion in shared/desktop if needed
                        onlinePlaylistOptionsVisible = false
                        onlinePlaylistOptionsPlaylist = null
                    }
                )
            } ?: run {
                onlinePlaylistOptionsVisible = false
                onlinePlaylistOptionsPlaylist = null
            }
        }

        playlistRenameTarget?.let { pl ->
            var newName by remember(pl.id) { mutableStateOf(pl.name) }
            AlertDialog(
                onDismissRequest = { playlistRenameTarget = null },
                title = { Text("Rename playlist") },
                text = {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        libraryViewModel.renamePlaylist(pl.id, newName)
                        playlistRenameTarget = null
                    }, enabled = newName.isNotBlank()) {
                        Text("Rename")
                    }
                },
                dismissButton = { TextButton(onClick = { playlistRenameTarget = null }) { Text("Cancel") } },
            )
        }

        remoteCollectionError?.let { message ->
            AlertDialog(onDismissRequest = { remoteCollectionError = null },
                title = { Text("Collection unavailable") }, text = { Text(message) },
                confirmButton = { TextButton(onClick = { remoteCollectionError = null }) { Text("OK") } })
        }
        if (albumOptionsVisible) {
            val albums by libraryViewModel.albums.collectAsState()
            val songs by libraryViewModel.songs.collectAsState()
            val album = albumOptionsAlbumId?.let { albumId ->
                albums.firstOrNull { it.id == albumId }
            }
            album?.let { al ->
                val albumSongs = songs.filter { it.album == al.name && it.artist == al.artistName }
                CollectionActionsPresentation(
                    title = al.name,
                    subtitle = al.artistName,
                    artworkUri = al.artworkUri,
                    artworkShape = RoundedCornerShape(8.dp),
                    trackCount = al.trackCount,
                    asDropdown = isDesktopDropdown,
                    dropdownOffset = lastPointerPosition,
                    onDismiss = {
                        albumOptionsVisible = false
                        albumOptionsAlbumId = null
                    },
                    onPlay = {
                        if (backendPolicy.remote) withRemoteCollection(com.tanos.inami.data.SongPagingRequest(albumId = al.id)) { tracks ->
                            tracks.firstOrNull()?.let { playSong(dependencies, tracks, it.id) }
                        } else if (albumSongs.isNotEmpty()) playSong(dependencies, albumSongs, albumSongs.first().id)
                    },
                    onShuffle = {
                        if (backendPolicy.remote) withRemoteCollection(com.tanos.inami.data.SongPagingRequest(albumId = al.id)) { tracks ->
                            val shuffled = tracks.shuffled()
                            shuffled.firstOrNull()?.let { playSong(dependencies, shuffled, it.id) }
                        } else if (albumSongs.isNotEmpty()) shuffleSongs(dependencies, albumSongs)
                    },
                    onAddToPlaylist = {
                        if (backendPolicy.remote) withRemoteCollection(com.tanos.inami.data.SongPagingRequest(albumId = al.id)) {
                            playlistPickerTargetSongs = it
                        } else playlistPickerTargetSongs = albumSongs
                    },
                    onShare = {
                        val text = buildString {
                            appendLine("${al.artistName} - ${al.name}")
                            albumSongs.forEach { appendLine(it.title) }
                        }
                        clipboardManager.setText(AnnotatedString(text))
                    },
                    onDelete = {
                        libraryViewModel.recycleSongs(albumSongs.map(Song::id))
                    },
                )
            } ?: run {
                albumOptionsVisible = false
                albumOptionsAlbumId = null
            }
        }

        if (artistOptionsVisible) {
            val artists by libraryViewModel.artists.collectAsState()
            val songs by libraryViewModel.songs.collectAsState()
            val artist = artistOptionsArtistId?.let { artistId ->
                artists.firstOrNull { it.id == artistId }
            }
            artist?.let { ar ->
                val artistSongs = songs.filter { it.artist == ar.name }
                CollectionActionsPresentation(
                    title = ar.name,
                    subtitle = ar.country?.takeIf(String::isNotBlank)
                        ?: "${ar.albumCount} ${if (ar.albumCount == 1) "album" else "albums"}",
                    artworkUri = ar.imageUri,
                    artworkShape = CircleShape,
                    trackCount = ar.trackCount,
                    asDropdown = isDesktopDropdown,
                    dropdownOffset = lastPointerPosition,
                    onDismiss = {
                        artistOptionsVisible = false
                        artistOptionsArtistId = null
                    },
                    onPlay = {
                        if (backendPolicy.remote) withRemoteCollection(com.tanos.inami.data.SongPagingRequest(artistId = ar.id)) { tracks ->
                            tracks.firstOrNull()?.let { playSong(dependencies, tracks, it.id) }
                        } else if (artistSongs.isNotEmpty()) playSong(dependencies, artistSongs, artistSongs.first().id)
                    },
                    onShuffle = {
                        if (backendPolicy.remote) withRemoteCollection(com.tanos.inami.data.SongPagingRequest(artistId = ar.id)) { tracks ->
                            val shuffled = tracks.shuffled()
                            shuffled.firstOrNull()?.let { playSong(dependencies, shuffled, it.id) }
                        } else if (artistSongs.isNotEmpty()) shuffleSongs(dependencies, artistSongs)
                    },
                    onAddToPlaylist = {
                        if (backendPolicy.remote) withRemoteCollection(com.tanos.inami.data.SongPagingRequest(artistId = ar.id)) {
                            playlistPickerTargetSongs = it
                        } else playlistPickerTargetSongs = artistSongs
                    },
                    onShare = {
                        val text = buildString {
                            appendLine(ar.name)
                            artistSongs.forEach { appendLine("${it.album} - ${it.title}") }
                        }
                        clipboardManager.setText(AnnotatedString(text))
                    },
                    onDelete = {
                        libraryViewModel.recycleSongs(artistSongs.map(Song::id))
                    },
                )
            } ?: run {
                artistOptionsVisible = false
                artistOptionsArtistId = null
            }
        }

        playlistPickerTargetSongs?.let { targetSongs ->
            val playlists by libraryViewModel.playlists.collectAsState()
            PlaylistPickerDialog(
                playlists = playlists,
                onDismiss = { playlistPickerTargetSongs = null },
                onSelect = { playlistId ->
                    libraryViewModel.addToPlaylist(playlistId, targetSongs.map(Song::id))
                    playlistPickerTargetSongs = null
                }
            )
        }
        sortFilterEntity?.let { entity ->
            LibrarySortFilterSheet(
                entityType = entity,
                current = sortFilters[destination] ?: LibrarySortFilterState(),
                onApply = { state ->
                    sortFilters = sortFilters + (destination to state)
                    libraryViewModel.setSortOrder(state.toSortOrder())
                    sortFilterEntity = null
                },
                onDismiss = { sortFilterEntity = null },
            )
        }
        actionSongs.firstOrNull()?.let { song ->
            val modalSongs = actionSongs
            val playlists by libraryViewModel.playlists.collectAsState()
            val artists by libraryViewModel.artists.collectAsState()
            val albums by libraryViewModel.albums.collectAsState()
            val dropdownOffset = lastPointerPosition
            SongActionsPresentation(
                song = song,
                playlists = playlists,
                selectionCount = modalSongs.size,
                onDismiss = { actionSongs = emptyList() },
                onPlay = { playSong(dependencies, modalSongs, song.id) },
                onPlayNext = { modalSongs.asReversed().forEach { dependencies.playerController?.playNext(it.toMediaItemSpec()) } },
                onAddToPlaylist = { playlistId -> libraryViewModel.addToPlaylist(playlistId, modalSongs.map(Song::id)) },
                onOpenArtist = {
                    val artist = artists.firstOrNull { it.name == song.artist }
                    if (artist != null) navigate(ArtistLocalSongs(artist.id, artist.name))
                },
                onOpenAlbum = {
                    val album = albums.firstOrNull { it.name == song.album && it.artistName == song.artist }
                    if (album != null) navigate(AlbumDetail(album.id.toString()))
                },
                onSelect = { toggleSongSelection(song) },
                onDelete = { callback ->
                    val ids = modalSongs.map(Song::id).toSet()
                    libraryViewModel.recycleSongs(ids.toList()) { success ->
                        if (success) selectedSongIds = selectedSongIds - ids
                        callback(success)
                    }
                },
                onForceDelete = {
                    val ids = modalSongs.map(Song::id).toSet()
                    libraryViewModel.forceDeleteSongs(ids.toList()) { success ->
                        if (success) selectedSongIds = selectedSongIds - ids
                    }
                },
                onShare = {
                    actionScope.launch {
                        dependencies.shareService?.shareText(
                            if (modalSongs.size == 1) song.title else "${modalSongs.size} Inami songs",
                            modalSongs.joinToString("\n", transform = Song::sourceUri),
                        )
                    }
                },
                asDropdown = isDesktopDropdown,
                dropdownOffset = dropdownOffset,
            )
        }
        remoteActionTrack?.let { track ->
            val playlists by libraryViewModel.playlists.collectAsState()
            RemoteSongActionsSheet(
                track = track,
                playlists = playlists,
                onDismiss = { remoteActionTrack = null },
                onAddToQueue = { enqueueRemote(track) },
                onDownload = { format -> dependencies.streamingService?.download(track, format, settings) },
                onDownloadAndAddToPlaylist = { playlistId -> downloadAndAddRemote(track, playlistId) },
            )
        }
    }
}

@Composable
private fun CompactTopShell(
    destination: NavKey,
    destinations: List<NavKey>,
    sortFilterActive: Boolean,
    onDestinationChange: (NavKey) -> Unit,
    onSearch: () -> Unit,
    onSortFilter: () -> Unit,
    onSettings: () -> Unit,
    profileAvatarUrl: String?,
    indicatorStyle: TabIndicatorStyle,
    bottomBar: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    val selectedIndex = destinations.indexOf(destination).coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = selectedIndex,
        pageCount = { destinations.size },
    )
    LaunchedEffect(selectedIndex) {
        if (pagerState.currentPage != selectedIndex) pagerState.animateScrollToPage(selectedIndex)
    }
    Scaffold(
        bottomBar = bottomBar,
        topBar = {
            Column {
                InamiTopBar(
                    title = "Inami",
                    actions = {
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                    if (destination.libraryEntityType() != null) {
                        IconButton(onClick = onSortFilter) {
                            Icon(
                                Icons.Filled.FilterList,
                                contentDescription = "Sort and filter",
                                tint = if (sortFilterActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    IconButton(onClick = onSettings) {
                        ProfileSettingsIcon(profileAvatarUrl, 36)
                    }
                    },
                )
                InamiSwipeLinkedTabRow(
                    labels = destinations.map { routeMeta(it).label },
                    pagerState = pagerState,
                    selectedIndex = selectedIndex,
                    indicatorStyle = indicatorStyle,
                    onTabClick = { index -> onDestinationChange(destinations[index]) },
                )
            }
        },
    ) { padding -> content(padding) }
}

@Composable
private fun CompactBottomShell(
    destination: NavKey,
    destinations: List<NavKey>,
    onDestinationChange: (NavKey) -> Unit,
    onOpenProfile: () -> Unit,
    profileAvatarUrl: String?,
    onSearch: () -> Unit,
    sortFilterAvailable: Boolean,
    sortFilterActive: Boolean,
    onSortFilter: () -> Unit,
    selectionCount: Int,
    onClearSelection: () -> Unit,
    miniPlayer: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            if (destination in destinations || selectionCount > 0) {
                Column {
                    Spacer(Modifier.height(12.dp))
                    TopAppBar(
                        title = {
                            Text(
                                if (selectionCount > 0) "$selectionCount selected" else routeMeta(destination).label,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        actions = {
                            if (selectionCount > 0) {
                                IconButton(onClick = onClearSelection) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                                }
                            } else {
                                IconButton(onClick = onSearch) {
                                    Icon(Icons.Filled.Search, contentDescription = "Search")
                                }
                                if (sortFilterAvailable) {
                                    IconButton(onClick = onSortFilter) {
                                        Icon(
                                            Icons.Filled.FilterList,
                                            contentDescription = "Sort and filter",
                                            tint = if (sortFilterActive) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                }
                                IconButton(onClick = onOpenProfile) {
                                    ProfileSettingsIcon(profileAvatarUrl, 34)
                                }
                            }
                        },
                    )
                }
            }
        },
        bottomBar = {
            Column {
                miniPlayer()
                NavigationBar {
                    destinations.forEach { route ->
                        val meta = routeMeta(route)
                        NavigationBarItem(
                            selected = destination == route,
                            onClick = { onDestinationChange(route) },
                            icon = { Icon(meta.icon, contentDescription = meta.label) },
                            label = { Text(meta.label) },
                        )
                    }
                }
            }
        },
    ) { padding -> content(padding) }
}

@Composable
private fun MediumShell(
    destination: NavKey,
    destinations: List<NavKey>,
    onDestinationChange: (NavKey) -> Unit,
    onSearch: () -> Unit,
    searchSelected: Boolean,
    onOpenProfile: () -> Unit,
    profileAvatarUrl: String?,
    miniPlayer: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.width(88.dp).fillMaxHeight().padding(horizontal = 8.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                modifier = Modifier.size(46.dp).clickable(onClick = onOpenProfile),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ProfileSettingsIcon(profileAvatarUrl, 28)
                }
            }
            Spacer(Modifier.weight(1f))
            FloatingRailItem(
                label = "Search",
                selected = searchSelected,
                icon = { Icon(Icons.Filled.Search, contentDescription = null) },
                onClick = onSearch,
            )
            destinations.forEach { route ->
                val meta = routeMeta(route)
                FloatingRailItem(
                    label = meta.label,
                    selected = !searchSelected && destination == route,
                    icon = { Icon(meta.icon, contentDescription = null) },
                    onClick = { onDestinationChange(route) },
                )
            }
            Spacer(Modifier.height(18.dp))
        }
        Scaffold(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            bottomBar = {
                DesktopMiniPlayerHost(Modifier.padding(bottom = 10.dp)) { miniPlayer() }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) { content() }
        }
    }
}

@Composable
private fun FloatingRailItem(
    label: String,
    selected: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Surface(
            modifier = Modifier.width(56.dp).height(36.dp),
            shape = RoundedCornerShape(20.dp),
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
            contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Box(contentAlignment = Alignment.Center) { icon() }
        }
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun ExpandedShell(
    destination: NavKey,
    destinations: List<NavKey>,
    onDestinationChange: (NavKey) -> Unit,
    onSearch: () -> Unit,
    searchSelected: Boolean,
    profileAvatarUrl: String?,
    miniPlayer: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.width(184.dp).fillMaxHeight(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.fillMaxHeight().padding(horizontal = 10.dp, vertical = 16.dp)) {
                Text(
                    "Inami",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Spacer(Modifier.height(20.dp))
                NavigationDrawerItem(
                    label = { Text("Search") },
                    icon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    selected = searchSelected,
                    onClick = onSearch,
                    modifier = Modifier.padding(vertical = 1.dp),
                )
                destinations.forEach { route ->
                    val meta = routeMeta(route)
                    NavigationDrawerItem(
                        label = { Text(meta.label) },
                        icon = { Icon(meta.icon, contentDescription = meta.label) },
                        selected = !searchSelected && destination == route,
                        onClick = { onDestinationChange(route) },
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                NavigationDrawerItem(
                    label = { Text(if (profileAvatarUrl != null) "Profile" else "Settings") },
                    icon = {
                        if (profileAvatarUrl != null) ProfileSettingsIcon(profileAvatarUrl, 26)
                        else Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    },
                    selected = !searchSelected && destination == Settings,
                    onClick = { onDestinationChange(Settings) },
                )
            }
        }
        Scaffold(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            bottomBar = {
                DesktopMiniPlayerHost(Modifier.padding(bottom = 10.dp)) { miniPlayer() }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) { content() }
        }
    }
}

@Composable
private fun ProfileSettingsIcon(avatarUrl: String?, sizeDp: Int) {
    if (avatarUrl != null) {
        com.tanos.inami.designsystem.component.ArtworkImage(
            avatarUrl,
            "Profile and settings",
            Modifier.size(sizeDp.dp),
            CircleShape,
        )
    } else {
        Icon(Icons.Filled.AccountCircle, contentDescription = "Profile and settings", Modifier.size(sizeDp.dp))
    }
}

@Composable
private fun SharedDestinationContent(
    destination: NavKey,
    libraryState: SharedLibraryUiState,
    libraryViewModel: SharedLibraryViewModel,
    homeStats: com.tanos.inami.data.HomeStats,
    sortFilterState: LibrarySortFilterState,
    onFavoriteChange: (Long, Boolean) -> Unit,
    onAlbumFavoriteChange: (Long, Boolean) -> Unit,
    onPlaylistFavoriteChange: (Long, Boolean) -> Unit,
    onSongClick: (Long, List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onSongRangeSelect: (Song, List<Song>) -> Unit,
    selectedSongIds: Set<Long>,
    onPlayCollection: (List<Song>) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onCreatePlaylist: () -> Unit,
    onAddLibraryRoot: () -> Unit,
    onRemoveLibraryRoot: (com.tanos.inami.platform.PathRef) -> Unit,
    onRescanLibrary: () -> Unit,
    settingsState: SettingsUiState,
    settingsViewModel: SharedSettingsViewModel,
    settingsCategory: SettingsCategory?,
    onSettingsCategoryChange: (SettingsCategory?) -> Unit,
    platform: PlatformInfo,
    settingsRuntime: com.tanos.inami.data.SettingsRuntime?,
    lyricsExportService: com.tanos.inami.data.LyricsExportService?,
    streamingService: StreamingService?,
    onPlaylistAddMusic: () -> Unit,
    onPlaylistOptions: () -> Unit,
    onPlaylistOptionsForId: (Long) -> Unit,
    onOnlinePlaylistOptions: (YouTubeMusicPlaylist) -> Unit,
    onAlbumOptions: (Long) -> Unit,
    onArtistOptions: (Long) -> Unit,
    lyricsIndexService: LyricsIndexService?,
    metadataService: MetadataService?,
    translationBatchService: TranslationBatchService?,
    desktopSettingsActions: DesktopSettingsActions?,
    windowClass: InamiLayoutMode,
    dependencies: AppDependencies,
    onActivateRemote: (RemoteTrack) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    backDestination: NavKey = destination,
    onNavigate: (NavKey) -> Unit,
) {
    val currentBackendPolicy = LocalBackendUiPolicy.current
    val remoteMusic = dependencies.musicRepository as? com.tanos.inami.remote.backend.RemoteMusicRepository
    if (remoteMusic != null) {
        if (destination == Folders) {
            val folderRequest = remember(sortFilterState) {
                com.tanos.inami.data.SongPagingRequest(
                    sortOrder = sortFilterState.toSortOrder(),
                    filters = sortFilterState.filters.map { com.tanos.inami.data.SongLibraryFilter.valueOf(it.name) }.toSet(),
                    matchAllFilters = sortFilterState.filterMode == com.tanos.inami.feature.library.browse.LibraryFilterMode.AND,
                )
            }
            RemoteFolderBrowserContent(
                remoteMusic, folderRequest, libraryState.favoriteSongIds, selectedSongIds,
                onSongClick, onSongSelect, onSongOptions, onFavoriteChange, contentPadding,
            )
            return
        }
        val request = remember(destination, sortFilterState) {
            val base = com.tanos.inami.data.SongPagingRequest(
                sortOrder = sortFilterState.toSortOrder(),
                filters = sortFilterState.filters.map { com.tanos.inami.data.SongLibraryFilter.valueOf(it.name) }.toSet(),
                matchAllFilters = sortFilterState.filterMode == com.tanos.inami.feature.library.browse.LibraryFilterMode.AND,
            )
            when (val route = destination) {
                Tracks -> base
                Favourites -> base.copy(filters = base.filters + com.tanos.inami.data.SongLibraryFilter.LIKED)
                is AlbumDetail -> base.copy(albumId = route.albumId.toLongOrNull() ?: -1,
                    sortOrder = com.tanos.inami.model.SortOrder.TRACK_NUMBER_ASC)
                is ArtistLocalSongs -> base.copy(artistId = route.artistId)
                is ArtistDetail -> base.copy(artistId = route.artistId.toLongOrNull() ?: -1)
                is GenreDetail -> base.copy(genreId = route.genreId)
                else -> null
            }
        }
        if (request != null) {
            val title = when (val route = destination) {
                Tracks -> "Tracks"
                Favourites -> "Favourites"
                is AlbumDetail -> {
                    val albums by libraryViewModel.albums.collectAsState()
                    albums.firstOrNull { it.id == request.albumId }?.name ?: "Album"
                }
                is ArtistLocalSongs -> route.artistName
                is ArtistDetail -> route.artistName ?: "Artist"
                is GenreDetail -> route.genreName
                else -> "Tracks"
            }
            InamiPagedTracksContent(
                repository = remoteMusic, request = request, title = title,
                favoriteIds = libraryState.favoriteSongIds, selectedSongIds = selectedSongIds,
                onSongClick = onSongClick, onSongSelect = onSongSelect, onSongOptions = onSongOptions,
                onFavoriteChange = onFavoriteChange, contentPadding = contentPadding,
                onBack = if (destination is AlbumDetail || destination is ArtistLocalSongs ||
                    destination is ArtistDetail || destination is GenreDetail) {
                    { onNavigate(backendRoot(destination, currentBackendPolicy)) }
                } else null,
            )
            return
        }
    }
    var repositoryDetailSongs by remember { mutableStateOf(emptyList<Song>()) }
    var missingAlbumSongs by remember { mutableStateOf(emptyList<CatalogTrack>()) }
    var missingAlbumLoading by remember { mutableStateOf(false) }
    var missingAlbumError by remember { mutableStateOf<String?>(null) }
    var missingAlbumResolving by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(destination, dependencies.musicRepository, dependencies.playlistRepository) {
        repositoryDetailSongs = emptyList()
        when (val route = destination) {
            is PlaylistDetail -> dependencies.playlistRepository?.observePlaylistTracks(route.id)?.collect {
                repositoryDetailSongs = it
            }
            is GenreDetail -> dependencies.musicRepository?.observeGenreTracks(route.genreId)?.collect {
                repositoryDetailSongs = it
            }
            else -> Unit
        }
    }

    LaunchedEffect(destination, settingsState.settings.findMissingAlbumSongs, settingsState.settings.networking.offlineMode, libraryViewModel) {
        missingAlbumSongs = emptyList()
        missingAlbumError = null
        val route = destination as? AlbumDetail ?: return@LaunchedEffect
        if (!settingsState.settings.findMissingAlbumSongs || settingsState.settings.networking.offlineMode) return@LaunchedEffect
        val albumsList = libraryViewModel.albums.first()
        val album = albumsList.firstOrNull { it.id.toString() == route.albumId } ?: return@LaunchedEffect
        val songsList = libraryViewModel.songs.first()
        val local = songsList.filter { it.album == album.name && it.artist == album.artistName }
        missingAlbumLoading = true
        dependencies.streamingService
            ?.findMissingAlbumSongs(album.artistName, album.name, local.map(Song::title).toSet())
            ?.fold(
                onSuccess = { missingAlbumSongs = it },
                onFailure = { missingAlbumError = it.message ?: "Missing-track lookup failed" },
            )
        missingAlbumLoading = false
    }

    val actionScope = rememberCoroutineScope()
    fun activateCatalogTrack(track: CatalogTrack) {
        val service = dependencies.streamingService ?: return
        missingAlbumResolving += track.title
        actionScope.launch {
            service.search("${track.artist} ${track.title}", RemoteSearchScope.ALL, settingsState.settings)
            repeat(100) {
                val remote = service.searchState.value
                if (!remote.searching && remote.query.isNotBlank()) {
                    remote.results.maxByOrNull { candidate ->
                        val titleMatch = candidate.title.contains(track.title, ignoreCase = true)
                        val artistMatch = candidate.artist.orEmpty().contains(track.artist, ignoreCase = true)
                        (if (titleMatch) 2 else 0) + (if (artistMatch) 1 else 0)
                    }?.let(onActivateRemote)
                    missingAlbumResolving -= track.title
                    return@launch
                }
                delay(50)
            }
            missingAlbumResolving -= track.title
        }
    }

    AnimatedContent(
        targetState = destination,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentKey = NavKey::toString,
        label = "Inami destination",
        modifier = Modifier.fillMaxSize(),
    ) { route ->
        ScreenLifecycleOwner(key = route.toString()) {
            when (route) {
                Home -> {
                    val home by remember(dependencies.musicRepository, homeStats.topSongIds, libraryState.favoriteSongIds) {
                        homeLibrary(dependencies.musicRepository, homeStats.topSongIds, libraryState.favoriteSongIds)
                    }.collectAsState(HomeLibrary.Loading)
                    val artists by libraryViewModel.artists.collectAsState()
                    val genres by libraryViewModel.genres.collectAsState(emptyList())
                    HomeContent(
                        home = home,
                        remote = currentBackendPolicy.remote,
                        artists = artists,
                        genres = genres,
                        state = libraryState,
                        stats = homeStats,
                        onSongClick = { id -> onSongClick(id, home.shown) },
                        contentPadding = contentPadding,
                        onNavigate = onNavigate,
                        onRefresh = onRescanLibrary,
                    )
                }
                Tracks -> {
                    val allSongs by libraryViewModel.songs.collectAsState()
                    val songs = remember(allSongs, sortFilterState, libraryState.favoriteSongIds) {
                        filterLibrarySongs(
                            songs = allSongs,
                            state = sortFilterState,
                            favoriteIds = libraryState.favoriteSongIds,
                            playedIds = emptySet(),
                            nowEpochSeconds = kotlin.time.Clock.System.now().epochSeconds,
                        )
                    }
                    InamiTracksContent(
                        state = libraryUiState(songs, libraryState.hasLibraryRepository, libraryState.errorMessage),
                        favoriteIds = libraryState.favoriteSongIds,
                        onSongClick = { id -> onSongClick(id, songs) },
                        onSongLongClick = onSongSelect,
                        onSongRangeSelect = { song, range -> onSongRangeSelect(song, songs) },
                        onSongOptions = { song -> onSongOptions(song, songs) },
                        selectedSongIds = selectedSongIds,
                        onFavoriteChange = onFavoriteChange,
                        onShuffle = { onShuffle(songs) },
                        management = libraryState.libraryManagement,
                        showManagementBar = windowClass != InamiLayoutMode.Compact,
                        onAddFolder = onAddLibraryRoot,
                        onRemoveFolder = onRemoveLibraryRoot,
                        onRescan = onRescanLibrary,
                        contentPadding = contentPadding,
                    )
                }
                Albums -> {
                    val albums by libraryViewModel.albums.collectAsState()
                    val filtered = remember(albums, sortFilterState, libraryState.favoriteAlbumIds) {
                        albums.filter {
                            LibraryFilterOption.LIKED !in sortFilterState.filters || it.id in libraryState.favoriteAlbumIds
                        }
                    }
                    InamiAlbumsContent(
                        state = libraryUiState(filtered, libraryState.hasLibraryRepository, libraryState.errorMessage),
                        onAlbumClick = { onNavigate(AlbumDetail(it.toString())) },
                        onAlbumLongClick = { onAlbumOptions(it.id) },
                        sortField = sortFilterState.field,
                        contentPadding = contentPadding,
                    )
                }
                Artists -> {
                    val artists by libraryViewModel.artists.collectAsState()
                    InamiArtistsContent(
                        state = libraryUiState(artists, libraryState.hasLibraryRepository, libraryState.errorMessage),
                        onArtistClick = { id ->
                            val artist = artists.firstOrNull { it.id == id }
                            onNavigate(ArtistLocalSongs(id, artist?.name ?: "Artist"))
                        },
                        onArtistLongClick = { onArtistOptions(it.id) },
                        sortField = sortFilterState.field,
                        contentPadding = contentPadding,
                    )
                }
                Playlists -> {
                    val playlists by libraryViewModel.playlists.collectAsState()
                    val connection by (libraryViewModel.youtubeMusicConnection ?: flowOf(YouTubeMusicConnection.Disconnected)).collectAsState(YouTubeMusicConnection.Disconnected)
                    val onlinePlaylists = (connection as? YouTubeMusicConnection.Connected)?.library?.playlists ?: emptyList()

                    val filtered = remember(playlists, sortFilterState, libraryState.favoritePlaylistIds) {
                        playlists
                            .filter {
                                LibraryFilterOption.LIKED !in sortFilterState.filters || it.id in libraryState.favoritePlaylistIds
                            }
                            .let { entries ->
                                when (sortFilterState.field) {
                                    LibrarySortField.DATE_ADDED -> if (sortFilterState.direction == com.tanos.inami.feature.library.browse.LibrarySortDirection.ASCENDING) {
                                        entries.sortedBy(com.tanos.inami.model.Playlist::createdAtSec)
                                    } else {
                                        entries.sortedByDescending(com.tanos.inami.model.Playlist::createdAtSec)
                                    }
                                    LibrarySortField.SHUFFLED -> entries.sortedBy { (it.id * 1_103_515_245L + 12_345L).xor(it.id shl 13) }
                                    else -> if (sortFilterState.direction == com.tanos.inami.feature.library.browse.LibrarySortDirection.ASCENDING) {
                                        entries.sortedBy { it.name.lowercase() }
                                    } else {
                                        entries.sortedByDescending { it.name.lowercase() }
                                    }
                                }
                            }
                    }
                    InamiPlaylistsContent(
                        state = libraryUiState(filtered, libraryState.hasPlaylistRepository, libraryState.errorMessage),
                        onlinePlaylists = onlinePlaylists,
                        onPlaylistClick = { onNavigate(PlaylistDetail(it)) },
                        onOnlinePlaylistClick = { playlist ->
                            onNavigate(OnlinePlaylistDetail(playlist.id, playlist.title, playlist.thumbnailUrl, playlist.trackCount))
                        },
                        onCreatePlaylist = onCreatePlaylist,
                        onPlaylistOptions = onPlaylistOptionsForId,
                        onOnlinePlaylistOptions = onOnlinePlaylistOptions,
                        contentPadding = contentPadding,
                    )
                }
                Favourites -> {
                    val allSongs by libraryViewModel.songs.collectAsState()
                    val albums by libraryViewModel.albums.collectAsState()
                    val playlists by libraryViewModel.playlists.collectAsState()
                    val favoriteSongs = allSongs.filter { it.id in libraryState.favoriteSongIds }
                    InamiFavouritesContent(
                        songs = favoriteSongs,
                        albums = albums.filter { it.id in libraryState.favoriteAlbumIds },
                        playlists = playlists.filter { it.id in libraryState.favoritePlaylistIds },
                        onSongClick = { id -> onSongClick(id, favoriteSongs) },
                        onSongLongClick = onSongSelect,
                        onSongRangeSelect = { song, range -> onSongRangeSelect(song, favoriteSongs) },
                        onSongOptions = { song -> onSongOptions(song, favoriteSongs) },
                        selectedSongIds = selectedSongIds,
                        onAlbumClick = { onNavigate(AlbumDetail(it.toString())) },
                        onAlbumOptions = onAlbumOptions,
                        onPlaylistClick = { onNavigate(PlaylistDetail(it)) },
                        onPlaylistOptions = onPlaylistOptionsForId,
                        contentPadding = contentPadding,
                    )
                }
                RecentlyPlayed -> {
                    val allSongs by libraryViewModel.songs.collectAsState()
                    val songs = remember(allSongs, homeStats.recentSongIds) {
                        homeStats.recentSongIds.mapNotNull(allSongs.associateBy(Song::id)::get)
                    }
                    DetailTracksContent(
                        title = "Recently played",
                        songs = songs,
                        favoriteIds = libraryState.favoriteSongIds,
                        onFavoriteChange = onFavoriteChange,
                        onSongClick = onSongClick,
                        onSongSelect = onSongSelect,
                        onSongOptions = onSongOptions,
                        onSongRangeSelect = onSongRangeSelect,
                        selectedSongIds = selectedSongIds,
                        onBack = { onNavigate(Home) },
                    )
                }
                MostPlayed -> {
                    val allSongs by libraryViewModel.songs.collectAsState()
                    val songs = remember(allSongs, homeStats.topSongIds) {
                        homeStats.topSongIds.mapNotNull(allSongs.associateBy(Song::id)::get)
                    }
                    DetailTracksContent(
                        title = "Most played",
                        songs = songs,
                        favoriteIds = libraryState.favoriteSongIds,
                        onFavoriteChange = onFavoriteChange,
                        onSongClick = onSongClick,
                        onSongSelect = onSongSelect,
                        onSongOptions = onSongOptions,
                        onSongRangeSelect = onSongRangeSelect,
                        selectedSongIds = selectedSongIds,
                        onBack = { onNavigate(Home) },
                    )
                }
                Settings -> SettingsDestination(
                    state = settingsState,
                    viewModel = settingsViewModel,
                    platform = platform,
                    selectedCategory = settingsCategory,
                    onSelectedCategoryChange = onSettingsCategoryChange,
                    twoPane = windowClass == InamiLayoutMode.Expanded,
                    settingsRuntime = settingsRuntime,
                    lyricsExportService = lyricsExportService,
                    streamingService = streamingService,
                    lyricsIndexService = lyricsIndexService,
                    metadataService = metadataService,
                    translationBatchService = translationBatchService,
                    desktopSettingsActions = desktopSettingsActions,
                    libraryManagement = libraryState.libraryManagement,
                    settingsRepository = dependencies.settingsRepository,
                    libraryRepository = dependencies.libraryManager as? com.tanos.inami.data.LibraryRepository,
                    onAddLibraryRoot = onAddLibraryRoot,
                    onRemoveLibraryRoot = onRemoveLibraryRoot,
                    onRescanLibrary = onRescanLibrary,
                )
                Genres -> {
                    val genres by libraryViewModel.genres.collectAsState(emptyList())
                    GenreContent(genres, contentPadding) { genre ->
                        onNavigate(GenreDetail(genre.id, genre.name))
                    }
                }
                Folders -> FolderContent(
                    state = libraryState.libraryManagement,
                    onAddFolder = onAddLibraryRoot,
                    onRemoveFolder = onRemoveLibraryRoot,
                    onRescan = onRescanLibrary,
                    contentPadding = contentPadding,
                )
                is AlbumDetail -> {
                    val allSongs by libraryViewModel.songs.collectAsState()
                    val albums by libraryViewModel.albums.collectAsState()
                    val album = albums.firstOrNull { it.id.toString() == route.albumId }
                    val albumSongs = album?.let { target ->
                            allSongs.filter { song ->
                                song.album == target.name && song.artist == target.artistName
                            }
                        }.orEmpty()
                    CollectionDetailPresentation(
                        kind = CollectionDetailKind.Album,
                        artworkUri = album?.artworkUri ?: albumSongs.firstOrNull()?.artworkUri,
                        title = album?.name ?: "Album",
                        metadata = listOfNotNull(album?.artistName, album?.year?.toString()).joinToString(" • ").ifBlank {
                            "${albumSongs.size} tracks"
                        },
                        songs = albumSongs,
                        liked = album?.id in libraryState.favoriteAlbumIds,
                        onToggleLiked = { album?.let { onAlbumFavoriteChange(it.id, it.id !in libraryState.favoriteAlbumIds) } },
                        onPlay = { onPlayCollection(albumSongs) },
                        onShuffle = { onShuffle(albumSongs) },
                        onSongClick = { song -> onSongClick(song.id, albumSongs) },
                        onSongSelect = onSongSelect,
                        onSongOptions = { song -> onSongOptions(song, albumSongs) },
                        onSongRangeSelect = { song, songs -> onSongRangeSelect(song, songs) },
                        contentPadding = contentPadding,
                        selectedSongIds = selectedSongIds,
                        missingSongs = missingAlbumSongs,
                        missingSongsLoading = missingAlbumLoading,
                        missingSongsError = missingAlbumError,
                        missingSongLoadingKeys = missingAlbumResolving,
                        onMissingSongClick = ::activateCatalogTrack,
                        onMissingSongOptions = ::activateCatalogTrack,
                        onNavigateUp = { onNavigate(Albums) },
                    )
                }
                is ArtistDetail -> {
                    val repository = dependencies.artistStreamingRepository
                    val settingsRepository = dependencies.settingsRepository
                    val player = dependencies.playerController
                    if (repository != null && settingsRepository != null && player != null) {
                        val artistModel = viewModel(key = "remote-artist-detail") {
                            com.tanos.inami.feature.shell.SharedArtistDetailViewModel(
                                repository, settingsRepository, player,
                                playSoulseek = { onActivateRemote(it) }, playerResolvesPending = true,
                            )
                        }
                        val online by artistModel.state.collectAsState()
                        val artists by libraryViewModel.artists.collectAsState()
                        val localArtist = artists.firstOrNull { it.name.equals(route.artistName ?: online.displayName, ignoreCase = true) }
                        val localTracksFlow = remember(localArtist?.id, dependencies.musicRepository) {
                            localArtist?.let { dependencies.musicRepository?.observeArtistTracks(it.id) }
                                ?: kotlinx.coroutines.flow.flowOf(emptyList<Song>())
                        }
                        val localTracks by localTracksFlow.collectAsState(emptyList())
                        LaunchedEffect(route.artistId, route.artistName) {
                            artistModel.load(route.artistName ?: route.artistId)
                        }
                        ArtistDetailPresentation(
                            backdropUri = online.imageUrl ?: route.imageUrl,
                            title = online.displayName ?: route.artistName ?: "Artist",
                            subtitle = online.message ?: if (online.offlineMode) "Offline mode" else "${online.songs.size} online tracks",
                            songs = localTracks,
                            favoriteSongIds = libraryState.favoriteSongIds,
                            onlineSongs = online.songs,
                            onlineLoading = online.isLoading,
                            onlineHasMore = online.hasMoreSongs,
                            onPlay = { artistModel.playAll(localTracks) },
                            onRadio = { artistModel.playAll(localTracks, shuffle = true) },
                            onSongClick = { onSongClick(it.id, localTracks) }, onSongSelect = onSongSelect,
                            onSongOptions = { onSongOptions(it, localTracks) }, onOpenLocalSongs = null,
                            onOnlineSongClick = artistModel::play,
                            onLoadMoreOnlineSongs = artistModel::loadMoreOnlineSongs,
                            contentPadding = contentPadding,
                            onNavigateUp = { onNavigate(backDestination) },
                        )
                    }
                }
                is ArtistLocalSongs -> {
                    val allSongs by libraryViewModel.songs.collectAsState()
                    val artists by libraryViewModel.artists.collectAsState()
                    val artist = artists.firstOrNull { it.id == route.artistId }
                    val artistSongs = allSongs.filter { it.artist == route.artistName }
                    ArtistDetailPresentation(
                        backdropUri = artist?.imageUri ?: artistSongs.firstOrNull()?.artworkUri,
                        title = artist?.name ?: route.artistName,
                        subtitle = "${artist?.albumCount ?: artistSongs.map(Song::album).distinct().size} albums • ${artistSongs.size} tracks",
                        songs = artistSongs,
                        favoriteSongIds = libraryState.favoriteSongIds,
                        onlineSongs = emptyList(),
                        onlineLoading = false,
                        onlineHasMore = false,
                        onPlay = { onPlayCollection(artistSongs) },
                        onRadio = { onPlayCollection(artistSongs.shuffled()) },
                        onSongClick = { song -> onSongClick(song.id, artistSongs) },
                        onSongSelect = onSongSelect,
                        onSongOptions = { song -> onSongOptions(song, artistSongs) },
                        onSongRangeSelect = { song, range -> onSongRangeSelect(song, artistSongs) },
                        onOpenLocalSongs = null,
                        onOnlineSongClick = {},
                        onLoadMoreOnlineSongs = {},
                        contentPadding = contentPadding,
                        selectedSongIds = selectedSongIds,
                        onNavigateUp = { onNavigate(backDestination) },
                    )
                }
                is PlaylistDetail -> {
                    val playlists by libraryViewModel.playlists.collectAsState()
                    val playlist = playlists.firstOrNull { it.id == route.id }
                    CollectionDetailPresentation(
                        kind = CollectionDetailKind.Playlist,
                        artworkUri = playlist?.customArtworkUri ?: playlist?.artworkUris?.firstOrNull() ?: repositoryDetailSongs.firstOrNull()?.artworkUri,
                        title = playlist?.name ?: "Playlist",
                        metadata = "${repositoryDetailSongs.size} ${if (repositoryDetailSongs.size == 1) "track" else "tracks"}",
                        songs = repositoryDetailSongs,
                        liked = route.id in libraryState.favoritePlaylistIds,
                        onToggleLiked = { onPlaylistFavoriteChange(route.id, route.id !in libraryState.favoritePlaylistIds) },
                        onPlay = { onPlayCollection(repositoryDetailSongs) },
                        onShuffle = { onShuffle(repositoryDetailSongs) },
                        showSongCovers = settingsState.settings.playlistShowCovers,
                        onSongClick = { song -> onSongClick(song.id, repositoryDetailSongs) },
                        onSongSelect = onSongSelect,
                        onSongOptions = { song -> onSongOptions(song, repositoryDetailSongs) },
                        onSongRangeSelect = { song, range -> onSongRangeSelect(song, repositoryDetailSongs) },
                        contentPadding = contentPadding,
                        selectedSongIds = selectedSongIds,
                        onNavigateUp = { onNavigate(Playlists) },
                        onAddMusic = onPlaylistAddMusic,
                        onCollectionOptions = onPlaylistOptions,
                        onMoveSong = if (!currentBackendPolicy.playlistEditing) null else { from, to ->
                            val ordered = repositoryDetailSongs.map { it.id }.toMutableList().apply { add(to, removeAt(from)) }
                            actionScope.launch { dependencies.playlistRepository?.reorder(route.id, ordered) }
                        },
                    )
                }
                is OnlinePlaylistDetail -> {
                    var tracks by remember { mutableStateOf(emptyList<RemoteTrack>()) }
                    var loading by remember { mutableStateOf(true) }
                    var error by remember { mutableStateOf<String?>(null) }
                    
                    LaunchedEffect(route.playlistId) {
                        loading = true
                        dependencies.desktopSettingsActions?.getYouTubeMusicPlaylistTracks(route.playlistId)
                            ?.onSuccess { tracks = it; loading = false }
                            ?.onFailure { error = it.message; loading = false }
                    }

                    YouTubeMusicPlaylistPresentation(
                        playlistId = route.playlistId,
                        title = route.title,
                        thumbnailUrl = route.thumbnailUrl,
                        tracks = tracks,
                        loading = loading,
                        error = error,
                        onBack = { onNavigate(Playlists) },
                        onCollectionOptions = { onOnlinePlaylistOptions(YouTubeMusicPlaylist(route.playlistId, route.title, tracks.size, route.thumbnailUrl)) },
                        onPlayTrack = { clicked, allTracks ->
                            if (allTracks.isEmpty()) return@YouTubeMusicPlaylistPresentation
                            actionScope.launch {
                                val service = dependencies.streamingService ?: return@launch
                                val controller = dependencies.playerController ?: return@launch
                                val settings = settingsState.settings
                                val startIndex = allTracks
                                    .indexOfFirst { it.backend == clicked.backend && it.sourceId == clicked.sourceId }
                                    .coerceAtLeast(0)
                                val pending = allTracks.map { track ->
                                    MediaItemSpec(
                                        id = track.sourceId,
                                        uri = track.sourceUrl,
                                        title = track.title,
                                        artist = track.artist ?: "YouTube Music",
                                        artworkUri = track.thumbnailUrl,
                                        source = com.tanos.inami.model.SongSource.STREAM,
                                        sourceUrl = track.sourceUrl,
                                        sourceBackend = track.backend.name,
                                        durationMs = track.durationMs,
                                    )
                                }
                                controller.setPendingStreamQueue(pending, startIndex)
                                val resolved = service.resolve(clicked, settings).getOrNull()
                                if (resolved != null) {
                                    controller.replaceCurrentIfStream(clicked.sourceId, resolved)
                                    if (settings.resolveImportDownloadsEnabled && !settings.downloadTreeUri.isNullOrBlank()) {
                                        service.download(clicked, settings.defaultDownloadFormat, settings)
                                    }
                                }
                            }
                        },
                        onPlayAll = {
                            if (tracks.isNotEmpty()) {
                                actionScope.launch {
                                    val service = dependencies.streamingService ?: return@launch
                                    val controller = dependencies.playerController ?: return@launch
                                    val resolved = coroutineScope {
                                        tracks.map { candidate -> async { service.resolve(candidate, settingsState.settings).getOrNull() } }.awaitAll()
                                    }.filterNotNull()
                                    if (resolved.isNotEmpty()) {
                                        controller.setPendingStreamQueue(resolved, 0)
                                    }
                                }
                            }
                        },
                        onShuffle = {
                            if (tracks.isNotEmpty()) {
                                actionScope.launch {
                                    val service = dependencies.streamingService ?: return@launch
                                    val controller = dependencies.playerController ?: return@launch
                                    val shuffled = tracks.shuffled()
                                    val resolved = coroutineScope {
                                        shuffled.map { candidate -> async { service.resolve(candidate, settingsState.settings).getOrNull() } }.awaitAll()
                                    }.filterNotNull()
                                    if (resolved.isNotEmpty()) {
                                        controller.setPendingStreamQueue(resolved, 0)
                                    }
                                }
                            }
                        },
                        contentPadding = contentPadding,
                    )
                }
                is GenreDetail -> DetailTracksContent(
                    title = route.genreName,
                    songs = repositoryDetailSongs,
                    favoriteIds = libraryState.favoriteSongIds,
                    onFavoriteChange = onFavoriteChange,
                    onSongClick = { id, songs -> onSongClick(id, songs) },
                    onSongSelect = onSongSelect,
                    onSongOptions = { song, songs -> onSongOptions(song, songs) },
                    onSongRangeSelect = { song, songs -> onSongRangeSelect(song, songs) },
                    selectedSongIds = selectedSongIds,
                    onBack = { onNavigate(Genres) },
                )
                else -> EmptyState("This destination is unavailable")
            }
        }
    }
}

@Composable
private fun GenreContent(
    genres: List<com.tanos.inami.model.Genre>,
    contentPadding: PaddingValues,
    onGenreClick: (com.tanos.inami.model.Genre) -> Unit,
) {
    if (genres.isEmpty()) {
        EmptyState("No genres yet", hint = "Genres appear after the library is indexed.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        items(genres.sortedBy { it.name.lowercase() }, key = { it.id }) { genre ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onGenreClick(genre) }.padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(genre.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${genre.trackCount} tracks",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun DetailTracksContent(
    title: String,
    songs: List<Song>,
    favoriteIds: Set<Long>,
    onFavoriteChange: (Long, Boolean) -> Unit,
    onSongClick: (Long, List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onSongRangeSelect: (Song, List<Song>) -> Unit,
    selectedSongIds: Set<Long>,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        InamiTracksContent(
            state = if (songs.isEmpty()) UiState.Empty else UiState.Content(songs),
            favoriteIds = favoriteIds,
            onSongClick = { onSongClick(it, songs) },
            onFavoriteChange = onFavoriteChange,
            onSongLongClick = onSongSelect,
            onSongOptions = { onSongOptions(it, songs) },
            selectedSongIds = selectedSongIds,
            contentPadding = padding,
        )
    }
}

@Composable
internal fun FolderContent(
    state: LibraryManagementState?,
    onAddFolder: () -> Unit,
    onRemoveFolder: (PathRef) -> Unit,
    onRescan: () -> Unit,
    contentPadding: PaddingValues,
) {
    if (state == null) {
        EmptyState("Music folders unavailable", hint = "This platform does not provide filesystem indexing.")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = contentPadding.calculateTopPadding() + 20.dp,
            end = 20.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onAddFolder) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add folder")
                }
                Button(onClick = onRescan, enabled = state.phase != LibraryScanPhase.SCANNING) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Rescan")
                }
            }
        }
        if (state.phase == LibraryScanPhase.SCANNING) {
            item("progress") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Indexed ${state.indexedFileCount} of ${state.discoveredFileCount} discovered files")
                }
            }
        }
        state.message?.let { message ->
            item("message") {
                Text(
                    message,
                    color = if (state.phase == LibraryScanPhase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (state.roots.isEmpty()) {
            item("empty") { Text("No music folders selected.") }
        } else {
            items(state.roots, key = PathRef::value) { root ->
                Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Text(
                            root.value,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(onClick = { onRemoveFolder(root) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove folder")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeContent(
    home: HomeLibrary,
    remote: Boolean,
    artists: List<Artist>,
    genres: List<Genre>,
    state: SharedLibraryUiState,
    stats: com.tanos.inami.data.HomeStats,
    onSongClick: (Long) -> Unit,
    contentPadding: PaddingValues,
    onNavigate: (NavKey) -> Unit,
    onRefresh: () -> Unit,
) {
    when {
        home.songCount == null -> return
        home.songCount == 0 && remote -> {
            // Another device's library: there is no folder to choose here.
            EmptyState(
                message = "No songs from this device yet",
                hint = "Songs appear here once the other device shares its library and it finishes syncing.",
                modifier = Modifier.padding(contentPadding),
            )
            return
        }
        home.songCount == 0 -> {
            EmptyState(
                message = "Your library is empty",
                hint = "Choose a music folder to start building your Inami library.",
                actionLabel = "Open folders",
                onAction = { onNavigate(Folders) },
                modifier = Modifier.padding(contentPadding),
            )
            return
        }
    }
    HomeDashboardContent(
        state = SharedHomeUiState(
            recentSongs = home.recentSongs,
            suggestions = home.suggestions,
            topArtists = artists.sortedWith(compareByDescending<com.tanos.inami.model.Artist> { stats.artistPlayCounts[it.id] ?: 0 }.thenByDescending { it.trackCount }).take(8).map {
                SharedHomeArtist(it.id, it.name, it.imageUri, stats.artistPlayCounts[it.id] ?: 0)
            },
            genres = genres.sortedWith(compareByDescending<com.tanos.inami.model.Genre> { stats.genrePlayCounts[it.name.lowercase()] ?: 0 }.thenByDescending { it.trackCount }).map {
                SharedHomeGenre(it.id, it.name, stats.genrePlayCounts[it.name.lowercase()] ?: 0, it.trackCount)
            },
            isRefreshing = state.libraryManagement?.phase == LibraryScanPhase.SCANNING,
        ),
        onSongClick = onSongClick,
        onArtistClick = { id -> artists.firstOrNull { it.id == id }?.let { onNavigate(ArtistLocalSongs(it.id, it.name)) } },
        onOpenTracks = { onNavigate(Tracks) },
        onOpenRecentlyPlayed = { onNavigate(RecentlyPlayed) },
        onOpenMostPlayed = { onNavigate(MostPlayed) },
        onOpenFavourites = { onNavigate(Favourites) },
        onGenreClick = { id, name -> onNavigate(GenreDetail(id, name)) },
        onOpenGenres = { onNavigate(Genres) },
        onRefresh = onRefresh,
        contentPadding = contentPadding,
    )
}

@Composable
private fun SearchOverlay(
    query: String,
    onQueryChange: (String) -> Unit,
    libraryViewModel: SharedLibraryViewModel,
    favoriteIds: Set<Long>,
    onFavoriteChange: (Long, Boolean) -> Unit,
    onSongClick: (Long, List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onSongRangeSelect: (Song, List<Song>) -> Unit,
    selectedSongIds: Set<Long>,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit,
    onNavigate: (NavKey) -> Unit,
    settings: AppSettings,
    streamingService: StreamingService?,
    onRemoteClick: (RemoteTrack) -> Unit,
    onRemoteActions: (RemoteTrack) -> Unit,
    matchedLyrics: Map<Long, List<String>> = emptyMap(),
    lyricsSearchIds: Set<Long> = emptySet(),
) {
    val remoteMusic = LocalActiveDependencies.current?.musicRepository as? com.tanos.inami.remote.backend.RemoteMusicRepository
    if (remoteMusic != null) {
        Scaffold(bottomBar = bottomBar, topBar = {
            TopAppBar(title = { Text("Search") }, navigationIcon = { TextButton(onClick = onBack) { Text("Back") } })
        }) { padding ->
            InamiSearchPresentation(
                query = query, onQueryChange = onQueryChange, onClearQuery = { onQueryChange("") },
                onOpenDownloads = null, filters = listOf(SearchFilter.Library),
                activeFilter = SearchFilter.Library, onFilterChange = {},
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                if (query.isNotBlank()) InamiPagedTracksContent(
                    repository = remoteMusic,
                    request = remember(query) { com.tanos.inami.data.SongPagingRequest(query = query) },
                    title = "Library", favoriteIds = favoriteIds, selectedSongIds = selectedSongIds,
                    onSongClick = onSongClick, onSongSelect = onSongSelect, onSongOptions = onSongOptions,
                    onFavoriteChange = onFavoriteChange,
                )
            }
        }
        return
    }
    val songs = if (settings.searchByLyricsEnabled && lyricsSearchIds.isNotEmpty()) {
        libraryViewModel.songs.collectAsState().value
    } else emptyList()
    val selectedSearchFilter by libraryViewModel.searchFilter.collectAsState()
    val visibleSongs by libraryViewModel.visibleSongs.collectAsState(emptyList())
    val artists by libraryViewModel.searchArtists.collectAsState(emptyList())
    val openArtist: (RemoteArtist) -> Unit = { artist ->
        onNavigate(ArtistDetail(artist.sourceId, artist.name, artist.imageUrl))
    }

    val searchSongs by androidx.compose.runtime.produceState(
        visibleSongs, visibleSongs, songs, lyricsSearchIds, settings.searchByLyricsEnabled,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            if (!settings.searchByLyricsEnabled || lyricsSearchIds.isEmpty()) visibleSongs
            else (visibleSongs + songs.filter { it.id in lyricsSearchIds }).distinctBy(Song::id)
        }
    }

    val remoteState by streamingService?.searchState?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.data.RemoteSearchState()) }
    val filters = remember(settings.streamingEnabled, settings.soundCloudSearchEnabled, settings.soulseekSearchEnabled) {
        buildList {
            add(SearchFilter.All)
            add(SearchFilter.Songs)
            add(SearchFilter.Artists)
            add(SearchFilter.Library)
            if (settings.soulseekSearchEnabled) add(SearchFilter.Soulseek)
            if (settings.soundCloudSearchEnabled) add(SearchFilter.SoundCloud)
            if (settings.streamingEnabled) add(SearchFilter.YouTubeMusic)
        }
    }
    Scaffold(
        bottomBar = bottomBar,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Search") },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            InamiSearchPresentation(
                query = query,
                onQueryChange = onQueryChange,
                onClearQuery = { onQueryChange("") },
                onOpenDownloads = null,
                filters = filters,
                modifier = Modifier.fillMaxSize().padding(padding),
                activityStatus = remoteState.message,
                activeFilter = selectedSearchFilter,
                onFilterChange = { libraryViewModel.searchFilter.value = it },
            ) { filter ->
                val remoteScope = when (filter) {
                    SearchFilter.All -> RemoteSearchScope.ALL
                    SearchFilter.Artists -> if (settings.deezerArtistSearchEnabled) RemoteSearchScope.ALL else null
                    SearchFilter.Soulseek -> RemoteSearchScope.SOULSEEK
                    SearchFilter.SoundCloud -> RemoteSearchScope.SOUNDCLOUD
                    SearchFilter.YouTubeMusic -> RemoteSearchScope.YOUTUBE
                    else -> null
                }
                LaunchedEffect(query, remoteScope, settings) {
                    if (remoteScope != null && streamingService != null) {
                        streamingService.search(query, remoteScope, settings)
                    } else {
                        streamingService?.cancelSearch()
                    }
                }
                when (filter) {
                    SearchFilter.Artists -> {
                        val matches = artists
                        Column(Modifier.fillMaxSize()) {
                            if (matches.isNotEmpty()) {
                                Text("Library", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                                InamiArtistsContent(
                                    state = UiState.Content(matches),
                                    modifier = Modifier.weight(1f),
                                    onArtistClick = { id ->
                                        val artist = matches.firstOrNull { it.id == id }
                                        onNavigate(ArtistLocalSongs(id, artist?.name ?: "Artist"))
                                    },
                                )
                            }
                            if (remoteState.artists.isNotEmpty()) {
                                Text("Deezer", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                                RemoteArtistResults(remoteState.artists, openArtist, Modifier.weight(1f))
                            } else if (matches.isEmpty() && !remoteState.searching) {
                                EmptyState("No artists", Modifier.fillMaxSize(), "Try another artist name")
                            }
                        }
                    }
                    SearchFilter.All -> SearchAllResults(
                        songs = searchSongs,
                        remoteTracks = remoteState.results,
                        remoteArtists = remoteState.artists,
                        remoteLoading = remoteState.searching,
                        onSongClick = { id -> onSongClick(id, searchSongs) },
                        onSongSelect = onSongSelect,
                        onSongOptions = { song -> onSongOptions(song, searchSongs) },
                        onRemoteClick = onRemoteClick,
                        onRemoteActions = onRemoteActions,
                        onRemoteArtistClick = openArtist,
                        showExtraInformation = settings.showExtraSearchInformation,
                        query = query,
                        matchedLyrics = matchedLyrics,
                    )
                    SearchFilter.Soulseek, SearchFilter.SoundCloud, SearchFilter.YouTubeMusic -> RemoteSearchResults(
                        tracks = remoteState.results,
                        loading = remoteState.searching,
                        onClick = onRemoteClick,
                        onActions = onRemoteActions,
                        showExtraInformation = settings.showExtraSearchInformation,
                    )
                    else -> InamiTracksContent(
                        state = if (searchSongs.isEmpty()) UiState.Empty else UiState.Content(searchSongs),
                        favoriteIds = favoriteIds,
                        onSongClick = { id -> onSongClick(id, searchSongs) },
                        onFavoriteChange = onFavoriteChange,
                        onSongLongClick = onSongSelect,
                        onSongRangeSelect = { song, range -> onSongRangeSelect(song, searchSongs) },
                        onSongOptions = { song -> onSongOptions(song, searchSongs) },
                        selectedSongIds = selectedSongIds,
                        modifier = Modifier.fillMaxSize(),
                        searchQuery = query,
                        lyricsQuery = query,
                        matchedLyrics = matchedLyrics,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchAllResults(
    songs: List<Song>,
    remoteTracks: List<RemoteTrack>,
    remoteArtists: List<RemoteArtist>,
    remoteLoading: Boolean,
    onSongClick: (Long) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onRemoteClick: (RemoteTrack) -> Unit,
    onRemoteActions: (RemoteTrack) -> Unit,
    onRemoteArtistClick: (RemoteArtist) -> Unit,
    showExtraInformation: Boolean,
    query: String = "",
    matchedLyrics: Map<Long, List<String>> = emptyMap(),
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (songs.isNotEmpty()) item { SearchResultHeader("Library", Modifier.animateItem()) }
        items(songs, key = { "local:${it.id}" }) { song ->
            SongRow(
                title = song.title,
                artist = song.artist,
                album = song.album,
                artworkUri = song.artworkUri,
                modifier = Modifier.animateItem(),
                onClick = { onSongClick(song.id) },
                onLongClick = { onSongSelect(song) },
                onSecondaryClick = { onSongOptions(song) },
                trailing = {
                    IconButton(onClick = { onSongOptions(song) }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Track actions")
                    }
                },
                searchQuery = query,
                lyricsQuery = query,
                matchedLyrics = matchedLyrics[song.id].orEmpty(),
            )
        }
        if (remoteTracks.isNotEmpty()) item { SearchResultHeader("Online", Modifier.animateItem()) }
        items(remoteTracks, key = { "remote:${it.backend}:${it.sourceId}" }) { track ->
            RemoteSearchRow(track, onRemoteClick, showExtraInformation, Modifier.animateItem(), onRemoteActions)
        }
        if (remoteArtists.isNotEmpty()) item { SearchResultHeader("Artists · Deezer", Modifier.animateItem()) }
        items(remoteArtists, key = { "artist:${it.sourceId}" }) { artist ->
            RemoteArtistRow(artist, Modifier.animateItem()) { onRemoteArtistClick(artist) }
        }
        if (remoteLoading) item {
            Box(Modifier.fillMaxWidth().animateItem().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun RemoteSearchResults(
    tracks: List<RemoteTrack>,
    loading: Boolean,
    onClick: (RemoteTrack) -> Unit,
    onActions: (RemoteTrack) -> Unit,
    showExtraInformation: Boolean,
) {
    when {
        loading && tracks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        tracks.isEmpty() -> EmptyState("No online results", Modifier.fillMaxSize(), "Try another title or artist")
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            items(tracks, key = { "${it.backend}:${it.sourceId}" }) {
                RemoteSearchRow(it, onClick, showExtraInformation, Modifier.animateItem(), onActions)
            }
        }
    }
}

@Composable
private fun RemoteSearchRow(
    track: RemoteTrack,
    onClick: (RemoteTrack) -> Unit,
    showExtraInformation: Boolean,
    modifier: Modifier = Modifier,
    onActions: (RemoteTrack) -> Unit,
) {
    val durationText = track.durationMs.takeIf { it > 0 }?.let { duration ->
        "${duration / 60_000}:${((duration / 1_000) % 60).toString().padStart(2, '0')}"
    }.orEmpty()
    SongRow(
        title = track.title,
        artist = track.artist.orEmpty(),
        album = if (showExtraInformation) {
            listOfNotNull(
                track.album,
                track.youtubeInfo?.category,
            ).joinToString(" · ").ifBlank { track.backend.name.lowercase().replaceFirstChar(Char::uppercase) }
        } else track.album ?: track.backend.name.lowercase().replaceFirstChar(Char::uppercase),
        artworkUri = track.thumbnailUrl,
        modifier = modifier,
        onClick = { onClick(track) },
        onLongClick = { onActions(track) },
        onSecondaryClick = { onActions(track) },
        trailing = {
            if (durationText.isNotEmpty()) {
                Text(
                    text = durationText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun RemoteArtistResults(
    artists: List<RemoteArtist>,
    onClick: (RemoteArtist) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 96.dp)) {
        items(artists, key = { it.sourceId }) { artist ->
            RemoteArtistRow(artist, Modifier.animateItem()) { onClick(artist) }
        }
    }
}

@Composable
private fun RemoteArtistRow(artist: RemoteArtist, modifier: Modifier = Modifier, onClick: () -> Unit) {
    SongRow(
        title = artist.name,
        artist = "Artist",
        album = "Deezer",
        artworkUri = artist.imageUrl,
        modifier = modifier,
        onClick = onClick,
        trailing = { Text("DEEZER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
}

@Composable
private fun SearchResultHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

@Composable
private fun SettingsOverlay(
    state: SettingsUiState,
    viewModel: SharedSettingsViewModel,
    platform: PlatformInfo,
    selectedCategory: SettingsCategory?,
    onSelectedCategoryChange: (SettingsCategory?) -> Unit,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit,
    settingsRuntime: com.tanos.inami.data.SettingsRuntime?,
    lyricsExportService: com.tanos.inami.data.LyricsExportService?,
    streamingService: StreamingService?,
    lyricsIndexService: LyricsIndexService?,
    metadataService: MetadataService?,
    translationBatchService: TranslationBatchService?,
    desktopSettingsActions: DesktopSettingsActions?,
    libraryManagement: LibraryManagementState?,
    settingsRepository: com.tanos.inami.data.SettingsRepository?,
    libraryRepository: com.tanos.inami.data.LibraryRepository?,
    onAddLibraryRoot: () -> Unit,
    onRemoveLibraryRoot: (PathRef) -> Unit,
    onRescanLibrary: () -> Unit,
) {
    var searchActive by remember { mutableStateOf(false) }
    Scaffold(
        bottomBar = bottomBar,
        topBar = {
            if (selectedCategory == null) {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                if (searchActive) {
                                    searchActive = false
                                } else {
                                    onBack()
                                }
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (searchActive) {
                            Text(
                                "Search settings",
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { searchActive = false }) {
                                Icon(Icons.Filled.Close, contentDescription = "Close search")
                            }
                        } else {
                            Text(
                                "Settings",
                                style = MaterialTheme.typography.headlineLarge,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { searchActive = true }) {
                                Icon(Icons.Filled.Search, contentDescription = "Search settings")
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        SettingsDestination(
            state = state,
            viewModel = viewModel,
            platform = platform,
            selectedCategory = selectedCategory,
            onSelectedCategoryChange = onSelectedCategoryChange,
            contentPadding = padding,
            searchActive = searchActive,
            onSearchActiveChange = { searchActive = it },
            settingsRuntime = settingsRuntime,
            lyricsExportService = lyricsExportService,
            streamingService = streamingService,
            lyricsIndexService = lyricsIndexService,
            metadataService = metadataService,
            translationBatchService = translationBatchService,
            desktopSettingsActions = desktopSettingsActions,
            libraryManagement = libraryManagement,
            settingsRepository = settingsRepository,
            libraryRepository = libraryRepository,
            onAddLibraryRoot = onAddLibraryRoot,
            onRemoveLibraryRoot = onRemoveLibraryRoot,
            onRescanLibrary = onRescanLibrary,
        )
    }
}

@Composable
private fun SettingsDestination(
    state: SettingsUiState,
    viewModel: SharedSettingsViewModel,
    platform: PlatformInfo,
    selectedCategory: SettingsCategory?,
    onSelectedCategoryChange: (SettingsCategory?) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    twoPane: Boolean = false,
    searchActive: Boolean = false,
    onSearchActiveChange: (Boolean) -> Unit = {},
    settingsRuntime: com.tanos.inami.data.SettingsRuntime? = null,
    lyricsExportService: com.tanos.inami.data.LyricsExportService? = null,
    streamingService: StreamingService? = null,
    lyricsIndexService: LyricsIndexService? = null,
    metadataService: MetadataService? = null,
    translationBatchService: TranslationBatchService? = null,
    desktopSettingsActions: DesktopSettingsActions? = null,
    libraryManagement: LibraryManagementState? = null,
    settingsRepository: com.tanos.inami.data.SettingsRepository? = null,
    libraryRepository: com.tanos.inami.data.LibraryRepository? = null,
    onAddLibraryRoot: () -> Unit = {},
    onRemoveLibraryRoot: (PathRef) -> Unit = {},
    onRescanLibrary: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize()) {
        state.errorMessage?.let { message ->
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        val local = LocalSettingsDependencies.current
        val localLibrary = local?.libraryManager?.state?.collectAsState()?.value
        val localSettingsScope = rememberCoroutineScope()
        StatefulSettingsScreen(
            remoteClientSettings = LocalDeviceControls.current?.client,
            settings = state.settings,
            onSettingsChange = viewModel::setSettings,
            selectedCategory = selectedCategory,
            onSelectedCategoryChange = onSelectedCategoryChange,
            modifier = Modifier.weight(1f),
            contentPadding = contentPadding,
            searchActive = searchActive,
            onSearchActiveChange = onSearchActiveChange,
            allowTwoPane = twoPane,
            settingsRuntime = local?.settingsRuntime ?: settingsRuntime,
            lyricsExportService = local?.lyricsExportService ?: lyricsExportService,
            streamingService = local?.streamingService ?: streamingService,
            lyricsIndexService = local?.lyricsIndexService ?: lyricsIndexService,
            metadataService = local?.metadataService ?: metadataService,
            translationBatchService = local?.translationBatchService ?: translationBatchService,
            desktopSettingsActions = local?.desktopSettingsActions ?: desktopSettingsActions,
            libraryManagement = localLibrary ?: libraryManagement,
            settingsRepository = local?.settingsRepository ?: settingsRepository,
            libraryRepository = local?.musicRepository as? com.tanos.inami.data.LibraryRepository ?: libraryRepository,
            onAddLibraryRoot = if (local?.libraryManager != null) {
                { localSettingsScope.launch { if (local.libraryManager.chooseAndAddRoot()) local.libraryManager.scan() }; Unit }
            } else onAddLibraryRoot,
            onRemoveLibraryRoot = if (local?.libraryManager != null) {
                { root -> localSettingsScope.launch { local.libraryManager.removeRoot(root); local.libraryManager.scan() }; Unit }
            } else onRemoveLibraryRoot,
            onRescanLibrary = if (local?.libraryManager != null) {
                { localSettingsScope.launch { local.libraryManager.scan() }; Unit }
            } else onRescanLibrary,
        )
    }
}

@Composable
private fun CreatePlaylistDialog(
    enabled: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                )
                if (!enabled) {
                    Text(
                        "Playlists become available after the Desktop library database is connected.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name) }, enabled = enabled && name.isNotBlank()) {
                Text("Create")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PlaylistAddMusicDialog(
    librarySongs: List<Song>,
    selectedSongIds: Set<Long>,
    onToggleSongSelection: (Long) -> Unit,
    onDismiss: () -> Unit,
    onAddSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add songs to playlist") },
        text = {
            Column(modifier = Modifier.height(400.dp)) {
                if (librarySongs.isEmpty()) {
                    Text(
                        "No songs available in library",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn {
                        items(librarySongs) { song ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleSongSelection(song.id) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = song.id in selectedSongIds,
                                    onCheckedChange = { onToggleSongSelection(song.id) },
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(song.title, maxLines = 1)
                                    Text(
                                        song.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAddSelected,
                enabled = selectedSongIds.isNotEmpty(),
            ) {
                Text("Add ${selectedSongIds.size} songs")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PlaylistOptionsDialog(
    playlistId: Long,
    playlistName: String,
    playlistTrackCount: Int,
    playlistArtwork: String?,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(playlistName) }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRename(newName)
                    showRenameDialog = false
                    onDismiss()
                }, enabled = newName.isNotBlank()) {
                    Text("Rename")
                }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } },
        )
    } else if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete playlist") },
            text = { Text("Are you sure you want to delete \"$playlistName\"? This action cannot be undone.") },
            confirmButton = {
                Button(onClick = {
                    onDelete()
                    showDeleteConfirm = false
                    onDismiss()
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(playlistName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "$playlistTrackCount ${if (playlistTrackCount == 1) "song" else "songs"}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaylistSheetActionRow(
                            label = "Play",
                            icon = Icons.Filled.PlayArrow,
                            onClick = { onDismiss() },
                        )
                        PlaylistSheetActionRow(
                            label = "Rename playlist",
                            icon = Icons.Filled.Edit,
                            onClick = { showRenameDialog = true },
                        )
                        PlaylistSheetActionRow(
                            label = "Share",
                            icon = Icons.Filled.Share,
                            onClick = { onDismiss() },
                        )
                        PlaylistSheetActionRow(
                            label = "Delete playlist",
                            icon = Icons.Filled.DeleteOutline,
                            isDestructive = true,
                            onClick = { showDeleteConfirm = true },
                        )
                    }
                }
            },
            confirmButton = { },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PlaylistSheetActionRow(
    label: String,
    icon: ImageVector,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val color = if (isDestructive) MaterialTheme.colorScheme.error else Color.Unspecified
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(label, color = color) },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

private enum class CollectionDialogPage { Actions, Playlists, ConfirmDelete }

@Composable
private fun CollectionOptionsDialog(
    title: String,
    subtitle: String,
    artworkUri: String?,
    artworkShape: Shape,
    declaredTrackCount: Int,
    songs: List<Song>,
    playlists: List<Playlist>,
    deleteTitle: String,
    deleteMessage: String,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onDelete: () -> Unit,
) {
    var page by remember { mutableStateOf(CollectionDialogPage.Actions) }
    val actionsEnabled = songs.isNotEmpty()
    when (page) {
        CollectionDialogPage.Actions -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.tanos.inami.designsystem.component.ArtworkImage(
                            model = artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            shape = artworkShape,
                            crossfade = false,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$declaredTrackCount ${if (declaredTrackCount == 1) "song" else "songs"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaylistSheetActionRow(
                            label = "Play",
                            icon = Icons.Filled.PlayArrow,
                            onClick = onPlay,
                        )
                        PlaylistSheetActionRow(
                            label = "Shuffle",
                            icon = Icons.Filled.Shuffle,
                            onClick = onShuffle,
                        )
                        PlaylistSheetActionRow(
                            label = "Add to playlist",
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            onClick = { page = CollectionDialogPage.Playlists },
                        )
                        PlaylistSheetActionRow(
                            label = "Share",
                            icon = Icons.Filled.Share,
                            onClick = onDismiss,
                        )
                        PlaylistSheetActionRow(
                            label = "Delete",
                            icon = Icons.Filled.DeleteOutline,
                            isDestructive = true,
                            onClick = { page = CollectionDialogPage.ConfirmDelete },
                        )
                    }
                }
            },
            confirmButton = { },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
        CollectionDialogPage.Playlists -> AlertDialog(
            onDismissRequest = { page = CollectionDialogPage.Actions },
            title = { Text("Add $title to") },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    if (playlists.isEmpty()) {
                        Text(
                            "No playlists yet",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 20.dp),
                        )
                    } else {
                        LazyColumn(
                            Modifier.fillMaxWidth().heightIn(max = 400.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(playlists, key = Playlist::id) { playlist ->
                                ListItem(
                                    modifier = Modifier.selectable(
                                        selected = false,
                                        onClick = { onAddToPlaylist(playlist.id) },
                                    ),
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = { Text(playlist.name) },
                                    supportingContent = {
                                        Text("${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}")
                                    },
                                    leadingContent = {
                                        com.tanos.inami.designsystem.component.ArtworkImage(
                                            playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
                                            null,
                                            Modifier.size(48.dp),
                                            crossfade = false,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { },
            dismissButton = { TextButton(onClick = { page = CollectionDialogPage.Actions }) { Text("Back") } },
        )
        CollectionDialogPage.ConfirmDelete -> AlertDialog(
            onDismissRequest = { page = CollectionDialogPage.Actions },
            title = { Text(deleteTitle) },
            text = { Text(deleteMessage) },
            confirmButton = {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { page = CollectionDialogPage.Actions }) { Text("Cancel") } },
        )
    }
}

private fun <T> libraryUiState(
    items: List<T>,
    hasRepository: Boolean,
    errorMessage: String?,
): UiState<List<T>> = when {
    errorMessage != null && items.isEmpty() -> UiState.Error(errorMessage)
    items.isNotEmpty() -> UiState.Content(items)
    hasRepository -> UiState.Empty
    else -> UiState.Empty
}

private fun playSong(dependencies: AppDependencies, songs: List<Song>, songId: Long) {
    val controller = dependencies.playerController ?: return
    val index = songs.indexOfFirst { it.id == songId }
    if (index < 0) return
    controller.setQueue(songs.map(Song::toMediaItemSpec), index)
    if (dependencies.backendServices?.key !is com.tanos.inami.remote.session.BackendKey.Remote) controller.play()
}

private fun shuffleSongs(dependencies: AppDependencies, songs: List<Song>) {
    val controller = dependencies.playerController ?: return
    val song = songs.randomOrNull() ?: return
    playSong(dependencies, songs, song.id)
    controller.setShuffleEnabled(true)
}

private fun Song.toMediaItemSpec() = MediaItemSpec(
    id = id.toString(),
    uri = sourceUri,
    title = title,
    artist = artist,
    album = album,
    artworkUri = artworkUri,
    durationMs = durationMs,
    source = source,
    mimeType = mimeType,
    sourceUrl = streamSourceUrl,
    sourceBackend = streamSourceBackend?.name,
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
)

@Composable
private fun PlaylistPickerDialog(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            if (playlists.isEmpty()) {
                Text("No playlists yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(playlists, key = Playlist::id) { playlist ->
                        ListItem(
                            modifier = Modifier.clickable { onSelect(playlist.id) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(playlist.name) },
                            supportingContent = {
                                Text("${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}")
                            },
                            leadingContent = {
                                com.tanos.inami.designsystem.component.ArtworkImage(
                                    playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
                                    null,
                                    Modifier.size(48.dp),
                                    crossfade = false,
                                )
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun com.tanos.inami.model.RemoteTrack.toPendingStreamSpec() = MediaItemSpec(
    id = "${backend.name}:$sourceId",
    uri = sourceUrl,
    title = title,
    artist = artist.orEmpty(),
    album = album.orEmpty(),
    durationMs = durationMs,
    artworkUri = thumbnailUrl,
    source = com.tanos.inami.model.SongSource.STREAM,
    sourceUrl = sourceUrl,
    sourceBackend = backend.name,
)
