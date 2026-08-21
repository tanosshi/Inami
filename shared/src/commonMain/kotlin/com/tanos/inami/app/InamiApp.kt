@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.app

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.SharedInamiTheme
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.InamiSwipeLinkedTabRow
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.InamiAlbumsContent
import com.tanos.inami.feature.library.browse.InamiArtistsContent
import com.tanos.inami.feature.library.browse.InamiFavouritesContent
import com.tanos.inami.feature.library.browse.InamiPlaylistsContent
import com.tanos.inami.feature.library.browse.InamiTracksContent
import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibraryFilterMode
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterSheet
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.feature.library.browse.SongRow
import com.tanos.inami.feature.library.browse.SongActionsPresentation
import com.tanos.inami.feature.library.browse.filterLibrarySongs
import com.tanos.inami.feature.library.browse.hasActiveSortOrFilter
import com.tanos.inami.feature.library.detail.ArtistDetailPresentation
import com.tanos.inami.feature.library.detail.CollectionDetailKind
import com.tanos.inami.feature.library.detail.CollectionDetailPresentation
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.home.HomeDashboardContent
import com.tanos.inami.feature.library.home.SharedHomeArtist
import com.tanos.inami.feature.library.home.SharedHomeGenre
import com.tanos.inami.feature.library.home.SharedHomeUiState
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.ArtistLocalSongs
import com.tanos.inami.feature.shell.nav.Favourites
import com.tanos.inami.feature.shell.nav.Folders
import com.tanos.inami.feature.shell.nav.Genres
import com.tanos.inami.feature.shell.nav.GenreDetail
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.MostPlayed
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.PlaylistDetail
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
) {
    BoxWithConstraints(modifier) {
        val layoutMode = inamiLayoutModeForWidth(maxWidth.value)
        InamiApp(dependencies, platform, layoutMode, Modifier.fillMaxSize())
    }
}

@Composable
fun InamiApp(
    dependencies: AppDependencies,
    platform: PlatformInfo,
    windowClass: InamiLayoutMode,
    modifier: Modifier = Modifier,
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
        )
    }
    val settingsState by settingsViewModel.state.collectAsState()
    val libraryState by libraryViewModel.state.collectAsState()
    val homeStats by dependencies.homeStatsRepository?.state?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.data.HomeStats()) }
    val profile by dependencies.desktopSettingsActions?.profile?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.model.ProfileUiState()) }
    val visibleSongs by libraryViewModel.visibleSongs.collectAsState()
    val searchQuery by libraryViewModel.searchQuery.collectAsState()
    val lyricsSearchIds by dependencies.lyricsIndexService?.matchedSongIds?.collectAsState()
        ?: remember { mutableStateOf(emptySet<Long>()) }
    val settings = settingsState.settings
    val searchSongs = remember(visibleSongs, libraryState.songs, lyricsSearchIds, settings.searchByLyricsEnabled) {
        if (!settings.searchByLyricsEnabled) visibleSongs else {
            (visibleSongs + libraryState.songs.filter { it.id in lyricsSearchIds }).distinctBy(Song::id)
        }
    }
    val playbackState = dependencies.playerController?.state?.collectAsState()?.value
    val currentArtworkUri = playbackState?.currentSong?.artworkUri
    var albumThemeSeed by remember { mutableStateOf<Long?>(null) }
    val enabledDestinations = topNavRoutes(settings.enabledTabs).distinct()

    var destination by remember { mutableStateOf<NavKey>(enabledDestinations.firstOrNull() ?: Settings) }
    var previousDestination by remember { mutableStateOf<NavKey>(destination) }
    var searchVisible by remember { mutableStateOf(false) }
    var sortFilters by remember { mutableStateOf<Map<NavKey, LibrarySortFilterState>>(emptyMap()) }
    var sortFilterEntity by remember { mutableStateOf<LibraryEntityType?>(null) }
    var settingsCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var createPlaylistVisible by remember { mutableStateOf(false) }
    var fullPlayerVisible by remember { mutableStateOf(false) }
    var repositoryDetailSongs by remember { mutableStateOf(emptyList<Song>()) }
    var missingAlbumSongs by remember { mutableStateOf(emptyList<CatalogTrack>()) }
    var missingAlbumLoading by remember { mutableStateOf(false) }
    var missingAlbumError by remember { mutableStateOf<String?>(null) }
    var missingAlbumResolving by remember { mutableStateOf(emptySet<String>()) }
    var actionSongs by remember { mutableStateOf(emptyList<Song>()) }
    var remoteActionTrack by remember { mutableStateOf<RemoteTrack?>(null) }
    var selectedSongIds by remember { mutableStateOf(emptySet<Long>()) }
    var selectionAnchorId by remember { mutableStateOf<Long?>(null) }
    val actionScope = rememberCoroutineScope()
    val rootFocusRequester = remember { FocusRequester() }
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
        if (route != destination && (route in libraryDestinations || route == Settings)) {
            selectedSongIds = emptySet()
            selectionAnchorId = null
            actionSongs = emptyList()
        }
        if (route != Settings) previousDestination = route
        destination = route
        searchVisible = false
        libraryViewModel.setSearchQuery("")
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

    fun openSongActions(song: Song) {
        val selected = libraryState.songs.filter { it.id in selectedSongIds }
        actionSongs = if (song.id in selectedSongIds && selected.size > 1) selected else listOf(song)
    }

    fun activateSong(songId: Long) {
        val song = libraryState.songs.firstOrNull { it.id == songId } ?: return
        if (selectedSongIds.isNotEmpty()) toggleSongSelection(song) else playSong(dependencies, libraryState.songs, songId)
    }

    fun activateRemote(track: RemoteTrack) {
        val service = dependencies.streamingService ?: return
        val controller = dependencies.playerController ?: return
        actionScope.launch {
            // 1. Resolve and play the selected song immediately
            val selected = service.resolve(track, settings).getOrNull() ?: return@launch
            controller.setPendingStreamQueue(listOf(selected), 0)

            if (settings.resolveImportDownloadsEnabled && !settings.downloadTreeUri.isNullOrBlank()) {
                service.download(track, settings.defaultDownloadFormat, settings)
            }

            // 2. Preload remaining candidates in background if enabled
            val preload = settings.networking.onlineSongPreloadingEnabled || settings.autoplaySimilarSongs
            if (preload) {
                val related = service.searchState.value.results
                    .distinctBy { "${it.backend}:${it.sourceId}" }
                val ranked = rankRemoteRecommendations(
                    candidates = related,
                    profile = profile,
                    improvementEnabled = settings.lastFmRecommendationImprovementEnabled,
                )
                val candidates = ranked.filterNot { it.backend == track.backend && it.sourceId == track.sourceId }
                    .take(settings.newPipeResolveAmount.coerceIn(1, 24))
                if (candidates.isNotEmpty()) {
                    val resolved = coroutineScope {
                        candidates.map { candidate -> async { service.resolve(candidate, settings).getOrNull() } }.awaitAll()
                    }.filterNotNull()
                    if (resolved.isNotEmpty()) {
                        controller.setPendingStreamQueue(listOf(selected) + resolved, 0)
                    }
                }
            }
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
    }
    LaunchedEffect(searchQuery, settings.searchByLyricsEnabled, dependencies.lyricsIndexService) {
        if (settings.searchByLyricsEnabled) dependencies.lyricsIndexService?.search(searchQuery)
    }
    LaunchedEffect(settings.lyricsPreIndexEnabled, dependencies.lyricsIndexService) {
        if (settings.lyricsPreIndexEnabled) dependencies.lyricsIndexService?.start()
    }
    LaunchedEffect(enabledDestinations) {
        if (destination in libraryDestinations && destination !in enabledDestinations) {
            destination = enabledDestinations.firstOrNull() ?: Settings
        }
    }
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
    LaunchedEffect(destination, settings.findMissingAlbumSongs, settings.networking.offlineMode, libraryState.albums, libraryState.songs) {
        missingAlbumSongs = emptyList()
        missingAlbumError = null
        val route = destination as? AlbumDetail ?: return@LaunchedEffect
        if (!settings.findMissingAlbumSongs || settings.networking.offlineMode) return@LaunchedEffect
        val album = libraryState.albums.firstOrNull { it.id.toString() == route.albumId } ?: return@LaunchedEffect
        val local = libraryState.songs.filter { it.album == album.name && it.artist == album.artistName }
        missingAlbumLoading = true
        dependencies.streamingService
            ?.findMissingAlbumSongs(album.artistName, album.name, local.map(Song::title).toSet())
            ?.fold(
                onSuccess = { missingAlbumSongs = it },
                onFailure = { missingAlbumError = it.message ?: "Missing-track lookup failed" },
            )
        missingAlbumLoading = false
    }

    fun activateCatalogTrack(track: CatalogTrack) {
        val service = dependencies.streamingService ?: return
        missingAlbumResolving += track.title
        actionScope.launch {
            service.search("${track.artist} ${track.title}", RemoteSearchScope.ALL, settings)
            repeat(100) {
                val remote = service.searchState.value
                if (!remote.searching && remote.query.isNotBlank()) {
                    remote.results.maxByOrNull { candidate ->
                        val titleMatch = candidate.title.contains(track.title, ignoreCase = true)
                        val artistMatch = candidate.artist.orEmpty().contains(track.artist, ignoreCase = true)
                        (if (titleMatch) 2 else 0) + (if (artistMatch) 1 else 0)
                    }?.let(::activateRemote)
                    missingAlbumResolving -= track.title
                    return@launch
                }
                delay(50)
            }
            missingAlbumResolving -= track.title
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
                    .focusRequester(rootFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.isCtrlPressed && event.key == Key.F -> {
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
                            event.key == Key.Escape && destination is ArtistLocalSongs -> {
                                navigate(Artists)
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
                searchVisible && windowClass == InamiLayoutMode.Compact -> SearchOverlay(
                    query = searchQuery,
                    onQueryChange = libraryViewModel::setSearchQuery,
                    songs = searchSongs,
                    artists = libraryState.artists,
                    favoriteIds = libraryState.favoriteSongIds,
                    onFavoriteChange = libraryViewModel::setFavorite,
                    onSongClick = ::activateSong,
                    onSongSelect = ::toggleSongSelection,
                    onSongOptions = ::openSongActions,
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
                )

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
                        homeStats = homeStats,
                        visibleSongs = visibleSongs,
                        repositoryDetailSongs = repositoryDetailSongs,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = ::activateSong,
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = ::openSongActions,
                        onSongRangeSelect = ::selectSongRange,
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
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        missingAlbumSongs = missingAlbumSongs,
                        missingAlbumLoading = missingAlbumLoading,
                        missingAlbumError = missingAlbumError,
                        missingAlbumResolving = missingAlbumResolving,
                        onMissingAlbumSong = ::activateCatalogTrack,
                        windowClass = windowClass,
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
                        homeStats = homeStats,
                        visibleSongs = visibleSongs,
                        repositoryDetailSongs = repositoryDetailSongs,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = ::activateSong,
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = ::openSongActions,
                        onSongRangeSelect = ::selectSongRange,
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
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        missingAlbumSongs = missingAlbumSongs,
                        missingAlbumLoading = missingAlbumLoading,
                        missingAlbumError = missingAlbumError,
                        missingAlbumResolving = missingAlbumResolving,
                        onMissingAlbumSong = ::activateCatalogTrack,
                        windowClass = windowClass,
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
                    if (searchVisible) SearchOverlay(
                        query = searchQuery,
                        onQueryChange = libraryViewModel::setSearchQuery,
                        songs = searchSongs,
                        artists = libraryState.artists,
                        favoriteIds = libraryState.favoriteSongIds,
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onSongClick = ::activateSong,
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = ::openSongActions,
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
                    ) else SharedDestinationContent(
                        destination = destination,
                        libraryState = libraryState,
                        homeStats = homeStats,
                        visibleSongs = visibleSongs,
                        repositoryDetailSongs = repositoryDetailSongs,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = ::activateSong,
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = ::openSongActions,
                        onSongRangeSelect = ::selectSongRange,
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
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        missingAlbumSongs = missingAlbumSongs,
                        missingAlbumLoading = missingAlbumLoading,
                        missingAlbumError = missingAlbumError,
                        missingAlbumResolving = missingAlbumResolving,
                        onMissingAlbumSong = ::activateCatalogTrack,
                        windowClass = windowClass,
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
                    if (searchVisible) SearchOverlay(
                        query = searchQuery,
                        onQueryChange = libraryViewModel::setSearchQuery,
                        songs = searchSongs,
                        artists = libraryState.artists,
                        favoriteIds = libraryState.favoriteSongIds,
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onSongClick = ::activateSong,
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = ::openSongActions,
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
                    ) else SharedDestinationContent(
                        destination = destination,
                        libraryState = libraryState,
                        homeStats = homeStats,
                        visibleSongs = visibleSongs,
                        repositoryDetailSongs = repositoryDetailSongs,
                        sortFilterState = sortFilters[destination] ?: LibrarySortFilterState(),
                        onFavoriteChange = libraryViewModel::setFavorite,
                        onAlbumFavoriteChange = libraryViewModel::setAlbumFavorite,
                        onPlaylistFavoriteChange = libraryViewModel::setPlaylistFavorite,
                        onSongClick = ::activateSong,
                        onSongSelect = ::toggleSongSelection,
                        onSongOptions = ::openSongActions,
                        onSongRangeSelect = ::selectSongRange,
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
                        lyricsIndexService = dependencies.lyricsIndexService,
                        metadataService = dependencies.metadataService,
                        translationBatchService = dependencies.translationBatchService,
                        desktopSettingsActions = dependencies.desktopSettingsActions,
                        missingAlbumSongs = missingAlbumSongs,
                        missingAlbumLoading = missingAlbumLoading,
                        missingAlbumError = missingAlbumError,
                        missingAlbumResolving = missingAlbumResolving,
                        onMissingAlbumSong = ::activateCatalogTrack,
                        windowClass = windowClass,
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
                    modifier = Modifier.fillMaxSize(),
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
            SongActionsPresentation(
                song = song,
                playlists = libraryState.playlists,
                selectionCount = modalSongs.size,
                onDismiss = { actionSongs = emptyList() },
                onPlay = { playSong(dependencies, modalSongs, song.id) },
                onPlayNext = { modalSongs.asReversed().forEach { dependencies.playerController?.playNext(it.toMediaItemSpec()) } },
                onAddToPlaylist = { playlistId -> libraryViewModel.addToPlaylist(playlistId, modalSongs.map(Song::id)) },
                onOpenArtist = {
                    val artist = libraryState.artists.firstOrNull { it.name == song.artist }
                    if (artist != null) navigate(ArtistLocalSongs(artist.id, artist.name))
                },
                onOpenAlbum = {
                    val album = libraryState.albums.firstOrNull { it.name == song.album && it.artistName == song.artist }
                    if (album != null) navigate(AlbumDetail(album.id.toString()))
                },
                onSelect = { toggleSongSelection(song) },
                onDelete = {
                    val ids = modalSongs.map(Song::id).toSet()
                    libraryViewModel.recycleSongs(ids.toList())
                    dependencies.playerController?.removeRecycledSongs(ids)
                    selectedSongIds = selectedSongIds - ids
                },
                onShare = {
                    actionScope.launch {
                        dependencies.shareService?.shareText(
                            if (modalSongs.size == 1) song.title else "${modalSongs.size} Inami songs",
                            modalSongs.joinToString("\n", transform = Song::sourceUri),
                        )
                    }
                },
            )
        }
        remoteActionTrack?.let { track ->
            RemoteSongActionsSheet(
                track = track,
                playlists = libraryState.playlists,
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
                Box(Modifier.fillMaxWidth().padding(bottom = 10.dp)) { miniPlayer() }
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
                Box(Modifier.fillMaxWidth().padding(bottom = 10.dp)) { miniPlayer() }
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
    homeStats: com.tanos.inami.data.HomeStats,
    visibleSongs: List<Song>,
    repositoryDetailSongs: List<Song>,
    sortFilterState: LibrarySortFilterState,
    onFavoriteChange: (Long, Boolean) -> Unit,
    onAlbumFavoriteChange: (Long, Boolean) -> Unit,
    onPlaylistFavoriteChange: (Long, Boolean) -> Unit,
    onSongClick: (Long) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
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
    lyricsIndexService: LyricsIndexService?,
    metadataService: MetadataService?,
    translationBatchService: TranslationBatchService?,
    desktopSettingsActions: DesktopSettingsActions?,
    missingAlbumSongs: List<CatalogTrack>,
    missingAlbumLoading: Boolean,
    missingAlbumError: String?,
    missingAlbumResolving: Set<String>,
    onMissingAlbumSong: (CatalogTrack) -> Unit,
    windowClass: InamiLayoutMode,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigate: (NavKey) -> Unit,
) {
    val quickFilteredSongs = libraryState.songs.mapNotNull {
        it.applyMinimalQuickFilter(settingsState.settings.minimalQuickFilterEnabled)
    }
    val allSongs = if (settingsState.settings.hideDuplicatesEnabled) {
        quickFilteredSongs.withoutDuplicateSongs()
    } else {
        quickFilteredSongs
    }
    val detailRepositorySongs = if (settingsState.settings.hideDuplicatesEnabled) {
        repositoryDetailSongs.withoutDuplicateSongs()
    } else {
        repositoryDetailSongs
    }
    val songs = filterLibrarySongs(
        songs = allSongs,
        state = sortFilterState,
        favoriteIds = libraryState.favoriteSongIds,
        playedIds = emptySet(),
        nowEpochSeconds = kotlin.time.Clock.System.now().epochSeconds,
    )
    val albums = libraryState.albums.mapNotNull {
        it.applyMinimalQuickFilter(settingsState.settings.minimalQuickFilterEnabled)
    }.filter {
        LibraryFilterOption.LIKED !in sortFilterState.filters || it.id in libraryState.favoriteAlbumIds
    }
    val artists = libraryState.artists.mapNotNull {
        it.applyMinimalQuickFilter(settingsState.settings.minimalQuickFilterEnabled)
    }
    val playlists = libraryState.playlists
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
    AnimatedContent(
        targetState = destination,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentKey = NavKey::toString,
        label = "Inami destination",
        modifier = Modifier.fillMaxSize(),
    ) { route ->
        when (route) {
            Home -> HomeContent(
                state = libraryState.copy(songs = allSongs),
                stats = homeStats,
                onSongClick = onSongClick,
                contentPadding = contentPadding,
                onNavigate = onNavigate,
                onRefresh = onRescanLibrary,
            )
            Tracks -> InamiTracksContent(
                state = libraryUiState(songs, libraryState.hasLibraryRepository, libraryState.errorMessage),
                favoriteIds = libraryState.favoriteSongIds,
                onSongClick = onSongClick,
                onSongLongClick = onSongSelect,
                onSongRangeSelect = onSongRangeSelect,
                onSongOptions = onSongOptions,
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
            Albums -> InamiAlbumsContent(
                state = libraryUiState(albums, libraryState.hasLibraryRepository, libraryState.errorMessage),
                onAlbumClick = { onNavigate(AlbumDetail(it.toString())) },
                sortField = sortFilterState.field,
                contentPadding = contentPadding,
            )
            Artists -> InamiArtistsContent(
                state = libraryUiState(artists, libraryState.hasLibraryRepository, libraryState.errorMessage),
                onArtistClick = { id ->
                    val artist = libraryState.artists.firstOrNull { it.id == id }
                    onNavigate(ArtistLocalSongs(id, artist?.name ?: "Artist"))
                },
                sortField = sortFilterState.field,
                contentPadding = contentPadding,
            )
            Playlists -> InamiPlaylistsContent(
                state = libraryUiState(playlists, libraryState.hasPlaylistRepository, libraryState.errorMessage),
                onPlaylistClick = { onNavigate(PlaylistDetail(it)) },
                onCreatePlaylist = onCreatePlaylist,
                contentPadding = contentPadding,
            )
            Favourites -> InamiFavouritesContent(
                songs = allSongs.filter { it.id in libraryState.favoriteSongIds },
                albums = libraryState.albums.filter { it.id in libraryState.favoriteAlbumIds },
                playlists = libraryState.playlists.filter { it.id in libraryState.favoritePlaylistIds },
                onSongClick = onSongClick,
                onSongLongClick = onSongSelect,
                onSongRangeSelect = onSongRangeSelect,
                onSongOptions = onSongOptions,
                selectedSongIds = selectedSongIds,
                onAlbumClick = { onNavigate(AlbumDetail(it.toString())) },
                onPlaylistClick = { onNavigate(PlaylistDetail(it)) },
                contentPadding = contentPadding,
            )
            RecentlyPlayed -> DetailTracksContent(
                title = "Recently played",
                songs = homeStats.recentSongIds.mapNotNull(allSongs.associateBy(Song::id)::get),
                favoriteIds = libraryState.favoriteSongIds,
                onFavoriteChange = onFavoriteChange,
                onSongClick = onSongClick,
                onSongSelect = onSongSelect,
                onSongOptions = onSongOptions,
                onSongRangeSelect = onSongRangeSelect,
                selectedSongIds = selectedSongIds,
                onBack = { onNavigate(Home) },
            )
            MostPlayed -> DetailTracksContent(
                title = "Most played",
                songs = homeStats.topSongIds.mapNotNull(allSongs.associateBy(Song::id)::get),
                favoriteIds = libraryState.favoriteSongIds,
                onFavoriteChange = onFavoriteChange,
                onSongClick = onSongClick,
                onSongSelect = onSongSelect,
                onSongOptions = onSongOptions,
                onSongRangeSelect = onSongRangeSelect,
                selectedSongIds = selectedSongIds,
                onBack = { onNavigate(Home) },
            )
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
                onAddLibraryRoot = onAddLibraryRoot,
                onRemoveLibraryRoot = onRemoveLibraryRoot,
                onRescanLibrary = onRescanLibrary,
            )
            Genres -> GenreContent(libraryState, contentPadding) { genre ->
                onNavigate(GenreDetail(genre.id, genre.name))
            }
            Folders -> FolderContent(
                state = libraryState.libraryManagement,
                onAddFolder = onAddLibraryRoot,
                onRemoveFolder = onRemoveLibraryRoot,
                onRescan = onRescanLibrary,
                contentPadding = contentPadding,
            )
            is AlbumDetail -> {
                val album = libraryState.albums.firstOrNull { it.id.toString() == route.albumId }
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
                    onSongClick = { onSongClick(it.id) },
                    onSongSelect = onSongSelect,
                    onSongOptions = onSongOptions,
                    onSongRangeSelect = onSongRangeSelect,
                    contentPadding = contentPadding,
                    selectedSongIds = selectedSongIds,
                    missingSongs = missingAlbumSongs,
                    missingSongsLoading = missingAlbumLoading,
                    missingSongsError = missingAlbumError,
                    missingSongLoadingKeys = missingAlbumResolving,
                    onMissingSongClick = onMissingAlbumSong,
                    onMissingSongOptions = onMissingAlbumSong,
                    onNavigateUp = { onNavigate(Albums) },
                )
            }
            is ArtistLocalSongs -> {
                val artist = libraryState.artists.firstOrNull { it.id == route.artistId }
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
                    onSongClick = { onSongClick(it.id) },
                    onSongSelect = onSongSelect,
                    onSongOptions = onSongOptions,
                    onSongRangeSelect = onSongRangeSelect,
                    onOpenLocalSongs = null,
                    onOnlineSongClick = {},
                    onLoadMoreOnlineSongs = {},
                    contentPadding = contentPadding,
                    selectedSongIds = selectedSongIds,
                    onNavigateUp = { onNavigate(Artists) },
                )
            }
            is PlaylistDetail -> {
                val playlist = libraryState.playlists.firstOrNull { it.id == route.id }
                CollectionDetailPresentation(
                    kind = CollectionDetailKind.Playlist,
                    artworkUri = playlist?.customArtworkUri ?: playlist?.artworkUris?.firstOrNull() ?: detailRepositorySongs.firstOrNull()?.artworkUri,
                    title = playlist?.name ?: "Playlist",
                    metadata = "${detailRepositorySongs.size} ${if (detailRepositorySongs.size == 1) "track" else "tracks"}",
                    songs = detailRepositorySongs,
                    liked = route.id in libraryState.favoritePlaylistIds,
                    onToggleLiked = { onPlaylistFavoriteChange(route.id, route.id !in libraryState.favoritePlaylistIds) },
                    onPlay = { onPlayCollection(detailRepositorySongs) },
                    onShuffle = { onShuffle(detailRepositorySongs) },
                    showSongCovers = settingsState.settings.playlistShowCovers,
                    onSongClick = { onSongClick(it.id) },
                    onSongSelect = onSongSelect,
                    onSongOptions = onSongOptions,
                    onSongRangeSelect = onSongRangeSelect,
                    contentPadding = contentPadding,
                    selectedSongIds = selectedSongIds,
                    onNavigateUp = { onNavigate(Playlists) },
                )
            }
            is GenreDetail -> DetailTracksContent(
                title = route.genreName,
                songs = detailRepositorySongs,
                favoriteIds = libraryState.favoriteSongIds,
                onFavoriteChange = onFavoriteChange,
                onSongClick = onSongClick,
                onSongSelect = onSongSelect,
                onSongOptions = onSongOptions,
                onSongRangeSelect = onSongRangeSelect,
                selectedSongIds = selectedSongIds,
                onBack = { onNavigate(Genres) },
            )
            else -> EmptyState("This destination is unavailable")
        }
    }
}

@Composable
private fun GenreContent(
    state: SharedLibraryUiState,
    contentPadding: PaddingValues,
    onGenreClick: (com.tanos.inami.model.Genre) -> Unit,
) {
    if (state.genres.isEmpty()) {
        EmptyState("No genres yet", hint = "Genres appear after the library is indexed.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        items(state.genres.sortedBy { it.name.lowercase() }, key = { it.id }) { genre ->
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
    onSongClick: (Long) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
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
            onSongClick = onSongClick,
            onFavoriteChange = onFavoriteChange,
            onSongLongClick = onSongSelect,
            onSongOptions = onSongOptions,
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
    state: SharedLibraryUiState,
    stats: com.tanos.inami.data.HomeStats,
    onSongClick: (Long) -> Unit,
    contentPadding: PaddingValues,
    onNavigate: (NavKey) -> Unit,
    onRefresh: () -> Unit,
) {
    if (state.songs.isEmpty()) {
        EmptyState(
            message = "Your library is empty",
            hint = "Choose a music folder to start building your Inami library.",
            actionLabel = "Open folders",
            onAction = { onNavigate(Folders) },
            modifier = Modifier.padding(contentPadding),
        )
        return
    }
    val songsById = state.songs.associateBy(Song::id)
    val recentSongs = state.songs.sortedByDescending(Song::dateAddedSec).take(8)
    val suggestions = (stats.topSongIds.mapNotNull(songsById::get) + state.songs.filter { it.id in state.favoriteSongIds } + recentSongs)
        .distinctBy(Song::id)
        .take(9)
    HomeDashboardContent(
        state = SharedHomeUiState(
            recentSongs = recentSongs,
            suggestions = suggestions,
            topArtists = state.artists.sortedWith(compareByDescending<com.tanos.inami.model.Artist> { stats.artistPlayCounts[it.id] ?: 0 }.thenByDescending { it.trackCount }).take(8).map {
                SharedHomeArtist(it.id, it.name, it.imageUri, stats.artistPlayCounts[it.id] ?: it.trackCount)
            },
            genres = state.genres.sortedWith(compareByDescending<com.tanos.inami.model.Genre> { stats.genrePlayCounts[it.name.lowercase()] ?: 0 }.thenByDescending { it.trackCount }).map {
                SharedHomeGenre(it.id, it.name, stats.genrePlayCounts[it.name.lowercase()] ?: 0, it.trackCount)
            },
            isRefreshing = state.libraryManagement?.phase == LibraryScanPhase.SCANNING,
        ),
        onSongClick = onSongClick,
        onArtistClick = { id -> state.artists.firstOrNull { it.id == id }?.let { onNavigate(ArtistLocalSongs(it.id, it.name)) } },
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
    songs: List<Song>,
    artists: List<Artist>,
    favoriteIds: Set<Long>,
    onFavoriteChange: (Long, Boolean) -> Unit,
    onSongClick: (Long) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onSongRangeSelect: (Song, List<Song>) -> Unit,
    selectedSongIds: Set<Long>,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit,
    onNavigate: (NavKey) -> Unit,
    settings: AppSettings,
    streamingService: StreamingService?,
    onRemoteClick: (RemoteTrack) -> Unit,
    onRemoteActions: (RemoteTrack) -> Unit,
) {
    var popped by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        popped = true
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
        AnimatedVisibility(
            visible = popped,
            enter = fadeIn(tween(110)) + scaleIn(
                initialScale = 0.965f,
                animationSpec = tween(180, easing = FastOutSlowInEasing),
            ),
        ) {
            InamiSearchPresentation(
                query = query,
                onQueryChange = onQueryChange,
                onClearQuery = { onQueryChange("") },
                onOpenDownloads = null,
                filters = filters,
                modifier = Modifier.fillMaxSize().padding(padding),
                activityStatus = remoteState.message,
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
                        val matches = artists.filter { it.name.contains(query, ignoreCase = true) }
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
                                RemoteArtistResults(remoteState.artists, onQueryChange, Modifier.weight(1f))
                            } else if (matches.isEmpty() && !remoteState.searching) {
                                EmptyState("No artists", Modifier.fillMaxSize(), "Try another artist name")
                            }
                        }
                    }
                    SearchFilter.All -> SearchAllResults(
                        songs = songs,
                        remoteTracks = remoteState.results,
                        remoteArtists = remoteState.artists,
                        remoteLoading = remoteState.searching,
                        onSongClick = onSongClick,
                        onSongSelect = onSongSelect,
                        onSongOptions = onSongOptions,
                        onRemoteClick = onRemoteClick,
                        onRemoteActions = onRemoteActions,
                        onRemoteArtistClick = onQueryChange,
                        showExtraInformation = settings.showExtraSearchInformation,
                    )
                    SearchFilter.Soulseek, SearchFilter.SoundCloud, SearchFilter.YouTubeMusic -> RemoteSearchResults(
                        tracks = remoteState.results,
                        loading = remoteState.searching,
                        onClick = onRemoteClick,
                        onActions = onRemoteActions,
                        showExtraInformation = settings.showExtraSearchInformation,
                    )
                    else -> InamiTracksContent(
                        state = if (songs.isEmpty()) UiState.Empty else UiState.Content(songs),
                        favoriteIds = favoriteIds,
                        onSongClick = onSongClick,
                        onFavoriteChange = onFavoriteChange,
                        onSongLongClick = onSongSelect,
                        onSongRangeSelect = onSongRangeSelect,
                        onSongOptions = onSongOptions,
                        selectedSongIds = selectedSongIds,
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
    onRemoteArtistClick: (String) -> Unit,
    showExtraInformation: Boolean,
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
            )
        }
        if (remoteTracks.isNotEmpty()) item { SearchResultHeader("Online", Modifier.animateItem()) }
        items(remoteTracks, key = { "remote:${it.backend}:${it.sourceId}" }) { track ->
            RemoteSearchRow(track, onRemoteClick, showExtraInformation, Modifier.animateItem(), onRemoteActions)
        }
        if (remoteArtists.isNotEmpty()) item { SearchResultHeader("Artists · Deezer", Modifier.animateItem()) }
        items(remoteArtists, key = { "artist:${it.sourceId}" }) { artist ->
            RemoteArtistRow(artist, Modifier.animateItem()) { onRemoteArtistClick(artist.name) }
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
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 96.dp)) {
        items(artists, key = { it.sourceId }) { artist ->
            RemoteArtistRow(artist, Modifier.animateItem()) { onClick(artist.name) }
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
        StatefulSettingsScreen(
            settings = state.settings,
            onSettingsChange = viewModel::setSettings,
            selectedCategory = selectedCategory,
            onSelectedCategoryChange = onSelectedCategoryChange,
            modifier = Modifier.weight(1f),
            contentPadding = contentPadding,
            searchActive = searchActive,
            onSearchActiveChange = onSearchActiveChange,
            allowTwoPane = twoPane,
            settingsRuntime = settingsRuntime,
            lyricsExportService = lyricsExportService,
            streamingService = streamingService,
            lyricsIndexService = lyricsIndexService,
            metadataService = metadataService,
            translationBatchService = translationBatchService,
            desktopSettingsActions = desktopSettingsActions,
            libraryManagement = libraryManagement,
            onAddLibraryRoot = onAddLibraryRoot,
            onRemoveLibraryRoot = onRemoveLibraryRoot,
            onRescanLibrary = onRescanLibrary,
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
    controller.play()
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
