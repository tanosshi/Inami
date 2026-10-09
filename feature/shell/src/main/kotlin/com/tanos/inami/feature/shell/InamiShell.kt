package com.tanos.inami.feature.shell

import com.tanos.inami.designsystem.InamiMotion
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.feature.shell.nav.DetachBackHandlersWhile
import com.tanos.inami.feature.shell.nav.passTouchesThroughWhile
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import com.tanos.inami.designsystem.component.LocalPlayerSharedTransition
import com.tanos.inami.designsystem.component.PlayerSharedTransition
import com.tanos.inami.designsystem.component.PlayerArtworkTheme
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.WideMiniPlayerHost
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.model.LibraryTab
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.MiniPlayerBar
import com.tanos.inami.designsystem.component.ProfileSheetContent
import com.tanos.inami.feature.library.picker.FolderPickerScreen
import com.tanos.inami.feature.player.PlayerScreen
import com.tanos.inami.feature.profile.screen.LastFmConnectScreen
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.Lyrics
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.rememberTopLevelBackStack
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.nav.topNavRoutes
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.shell.profile.lastFmProfileUrl
import com.tanos.inami.feature.shell.settings.SettingsRoute
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.MetadataInspectorScreen
import com.tanos.inami.feature.shell.settings.MetadataEnricherSettingsRoute
import com.tanos.inami.feature.shell.settings.equalizer.EqualizerRoute
import com.tanos.inami.feature.shell.settings.ProgressBarStyleRoute
import com.tanos.inami.feature.shell.settings.PlayerLookRoute
import com.tanos.inami.feature.shell.settings.NotificationStyleRoute
import com.tanos.inami.feature.shell.settings.LogViewerRoute
import com.tanos.inami.feature.shell.settings.UiPresetRoute
import com.tanos.inami.feature.shell.settings.FloatingLyricsCustomizerRoute
import com.tanos.inami.feature.shell.activity.ActivityKind
import com.tanos.inami.feature.shell.activity.BackgroundActivityHost
import com.tanos.inami.feature.shell.activity.LocalMiniPlayerAnchor
import com.tanos.inami.feature.shell.activity.MiniPlayerAnchor
import com.tanos.inami.feature.shell.activity.reportMiniPlayerTop
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.settings.BpmPredictorRoute
import com.tanos.inami.feature.shell.settings.RecommendationAnalysisRoute
import com.tanos.inami.feature.shell.settings.TelemetryRoute
import com.tanos.inami.feature.shell.settings.TelemetryViewModel
import com.tanos.inami.feature.shell.settings.DebugRoute
import com.tanos.inami.feature.shell.headgestures.HeadGesturesRoute
import com.tanos.inami.feature.shell.settings.RecyclingBinScreen
import com.tanos.inami.feature.shell.nav.EnrichmentProgress
import com.tanos.inami.feature.shell.nav.HigherQualitySongs
import com.tanos.inami.feature.shell.nav.ResolveProgress
import com.tanos.inami.feature.shell.nav.TranslationProgress
import com.tanos.inami.feature.shell.nav.AlbumDetail
import android.os.SystemClock
import androidx.compose.runtime.snapshotFlow
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.OnlinePlaylistDetail
import com.tanos.inami.feature.shell.nav.SongProperties
import com.tanos.inami.feature.shell.shells.TopNavShell
import com.tanos.inami.feature.shell.uipresets.SamsungMiniPlayer
import com.tanos.inami.feature.shell.uipresets.SamsungPlayerSheet
import com.tanos.inami.feature.shell.uipresets.SamsungShell
import com.tanos.inami.feature.shell.uipresets.SpotifyMiniPlayer
import com.tanos.inami.feature.shell.uipresets.SpotifyPlayerSheet
import com.tanos.inami.feature.shell.uipresets.SpotifyShell
import com.tanos.inami.feature.shell.uipresets.YtmMiniPlayer
import com.tanos.inami.feature.shell.uipresets.YtmPlayerSheet
import com.tanos.inami.feature.shell.uipresets.YtmShell
import com.tanos.inami.feature.streaming.StreamingScreen
import com.tanos.inami.feature.streaming.download.DownloadsScreen
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.streaming.download.SoulseekPickerHost
import com.tanos.inami.data.ACTION_OPEN_DOWNLOADS
import com.tanos.inami.data.work.TranslationBatchWorker
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.playerLyricsFontScale
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.metadata.BatchMetadataWorker

@Composable
fun InamiShell(
    settings: AppSettings,
    modifier: Modifier = Modifier,
    notificationAction: String? = null,
    onNotificationActionConsumed: () -> Unit = {},
    onAudioPermissionGranted: () -> Unit = {},
    playerBarViewModel: PlayerBarViewModel = hiltViewModel(),
    libraryHandoffViewModel: LibraryHandoffViewModel = hiltViewModel(),
) {
    val nowPlaying by playerBarViewModel.nowPlaying.collectAsStateWithLifecycle()
    val miniPlayerAnchor = remember { MiniPlayerAnchor() }
    CompositionLocalProvider(LocalNowPlaying provides nowPlaying, LocalMiniPlayerAnchor provides miniPlayerAnchor) {
        InamiShellContent(
            settings = settings,
            modifier = modifier,
            notificationAction = notificationAction,
            onNotificationActionConsumed = onNotificationActionConsumed,
            onAudioPermissionGranted = onAudioPermissionGranted,
            playerBarViewModel = playerBarViewModel,
            libraryHandoffViewModel = libraryHandoffViewModel,
        )
        PlaybackErrorDialogHost(playerBarViewModel)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InamiShellContent(
    settings: AppSettings,
    modifier: Modifier,
    notificationAction: String?,
    onNotificationActionConsumed: () -> Unit,
    onAudioPermissionGranted: () -> Unit,
    playerBarViewModel: PlayerBarViewModel,
    libraryHandoffViewModel: LibraryHandoffViewModel,
) {
    val tabs = remember(settings.enabledTabs) { topNavRoutes(settings.enabledTabs) }
    val startRoute = remember(tabs, settings.uiPreset) {
        when (settings.uiPreset) {
            UiPreset.DEFAULT -> tabs.firstOrNull() ?: Tracks
            UiPreset.SPOTIFY, UiPreset.YOUTUBE_MUSIC -> Home
            UiPreset.SAMSUNG_MUSIC -> Tracks
        }
    }
    val backStack = rememberTopLevelBackStack(startRoute)
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    var postFrameWorkReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        postFrameWorkReady = true
    }

    // Reconcile the restored/selected tab whenever Manage tabs changes the enabled set. Only the
    LaunchedEffect(tabs, settings.uiPreset) {
        when (settings.uiPreset) {
            UiPreset.DEFAULT -> if (backStack.topLevelRoute !in tabs || backStack.currentTabDepth > 1) {
                backStack.switchTo(startRoute)
            }
            UiPreset.SPOTIFY, UiPreset.YOUTUBE_MUSIC -> backStack.switchTo(Home)
            UiPreset.SAMSUNG_MUSIC -> backStack.switchTo(Tracks)
        }
    }

    val profileState = if (settings.replaceSettingsWithProfile) {
        val profileViewModel: ProfileViewModel = hiltViewModel()
        profileViewModel.profileUiState.collectAsStateWithLifecycle().value
    } else {
        ProfileUiState()
    }
    val miniPlayerActive by playerBarViewModel.hasCurrentSong.collectAsStateWithLifecycle()
    val downloadsViewModel = if (postFrameWorkReady) hiltViewModel<DownloadsViewModel>() else null
    val activeDownloadIds = if (downloadsViewModel != null) {
        downloadsViewModel.activeDownloadIds.collectAsStateWithLifecycle().value
    } else {
        emptySet()
    }

    var showProfileSheet by rememberSaveable { mutableStateOf(false) }
    var showFullPlayer by rememberSaveable { mutableStateOf(false) }
    var showPlayerSongOptions by remember { mutableStateOf(false) }
    var playerCardHidden by remember { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var settingsSearchActive by rememberSaveable { mutableStateOf(false) }
    var selectedSettingsCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var selectedSettingsTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    var seenDownloadIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val hasUnseenDownloads = containsUnseenDownloads(activeDownloadIds, seenDownloadIds)
    var showUiPresets by rememberSaveable { mutableStateOf(false) }
    var showProgressStyles by rememberSaveable { mutableStateOf(false) }
    var returnToPlayerLook by rememberSaveable { mutableStateOf(false) }
    var showPlayerLook by rememberSaveable { mutableStateOf(false) }
    var showNotificationStyle by rememberSaveable { mutableStateOf(false) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var showFloatingLyricsCustomizer by rememberSaveable { mutableStateOf(false) }
    var showDebug by rememberSaveable { mutableStateOf(false) }
    var showHeadGestures by rememberSaveable { mutableStateOf(false) }
    var headGesturesTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var showBpmPredictor by rememberSaveable { mutableStateOf(false) }
    var showRecommendationAnalysis by rememberSaveable { mutableStateOf(false) }
    var showTelemetry by rememberSaveable { mutableStateOf(false) }
    var showLibrarySources by rememberSaveable { mutableStateOf(false) }
    var showLastFmConnect by rememberSaveable { mutableStateOf(false) }
    var showDefaultComments by rememberSaveable { mutableStateOf(false) }
    var showMetadataInspector by rememberSaveable { mutableStateOf(false) }
    var showMetadataEnricherSettings by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var showRecyclingBin by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(backStack.topLevelRoute) {
        showFullPlayer = false
    }

    LaunchedEffect(activeDownloadIds) {
        seenDownloadIds = retainActiveDownloadIds(seenDownloadIds, activeDownloadIds)
    }
    val openDownloads = {
        seenDownloadIds = markDownloadsSeen(seenDownloadIds, activeDownloadIds)
        showSettings = false
        showSearch = false
        showDownloads = true
    }
    val lastFmConnectViewModel: LastFmConnectViewModel? =
        if (showLastFmConnect) hiltViewModel() else null
    val dismissLastFmConnect: () -> Unit = { showLastFmConnect = false }
    val cancelAndCloseLastFm: () -> Unit = {
        lastFmConnectViewModel?.cancelConnection()
        dismissLastFmConnect()
    }

    LaunchedEffect(showSettings) { 
        if (showSettings) {
            haptic.screenTransition()
            showFullPlayer = false
        }
    }
    LaunchedEffect(showSearch) { 
        if (showSearch) {
            haptic.screenTransition()
            showFullPlayer = false
        }
    }
    LaunchedEffect(showProfileSheet) { 
        if (showProfileSheet) {
            haptic.screenTransition()
            showFullPlayer = false
        }
    }
    LaunchedEffect(showLibrarySources) { if (showLibrarySources) haptic.screenTransition() }
    LaunchedEffect(showMetadataInspector) { if (showMetadataInspector) haptic.screenTransition() }
    LaunchedEffect(showMetadataEnricherSettings) { if (showMetadataEnricherSettings) haptic.screenTransition() }
    LaunchedEffect(showRecyclingBin) { if (showRecyclingBin) haptic.screenTransition() }

    RuntimePermissionOnboarding(
        playbackActive = miniPlayerActive,
        onAudioPermissionGranted = onAudioPermissionGranted,
        onChooseMusicFolder = { showLibrarySources = true },
    )

    LaunchedEffect(notificationAction) {
        when (notificationAction) {
            BatchMetadataWorker.ACTION_OPEN_ENRICHMENT -> {
                showSettings = false
                backStack.add(EnrichmentProgress)
            }
            BatchMetadataWorker.ACTION_OPEN_LOGS -> {
                showSettings = false
                showLogs = true
            }
            RecyclingBinRepository.ACTION_OPEN_RECYCLE_BIN -> {
                showSettings = false
                showRecyclingBin = true
            }
            TranslationBatchWorker.ACTION_OPEN_PROGRESS -> {
                showSettings = false
                backStack.add(TranslationProgress)
            }
            ACTION_OPEN_DOWNLOADS -> openDownloads()
            null -> return@LaunchedEffect
        }
        onNotificationActionConsumed()
    }

    val showProfileAction = settings.replaceSettingsWithProfile

    // Telemetry does not affect the rendered shell; construct it only after the first frame.
    if (postFrameWorkReady) {
        val telemetryViewModel: TelemetryViewModel = hiltViewModel()
        LaunchedEffect(telemetryViewModel) {
            var lastTab: String? = null
            var lastAt = SystemClock.elapsedRealtime()
            snapshotFlow { backStack.topLevelRoute }.collect { route ->
                val now = SystemClock.elapsedRealtime()
                lastTab?.let { telemetryViewModel.tabTime(it, now - lastAt) }
                lastTab = route::class.simpleName ?: "Tab"
                lastAt = now
            }
        }
        LaunchedEffect(telemetryViewModel) {
            snapshotFlow { backStack.currentTop }.collect { top ->
                when {
                    top == null || top == backStack.topLevelRoute -> Unit
                    top is ArtistDetail -> {
                        telemetryViewModel.pageOpened("ArtistDetail")
                        telemetryViewModel.artistViewed(top.artistName ?: top.artistId)
                    }
                    top is PlaylistDetail -> {
                        telemetryViewModel.pageOpened("PlaylistDetail")
                        telemetryViewModel.playlistOpened(top.id.toString())
                    }
                    else -> telemetryViewModel.pageOpened(top::class.simpleName ?: "Screen")
                }
            }
        }
        LaunchedEffect(showSettings, telemetryViewModel) {
            if (showSettings) telemetryViewModel.pageOpened("Settings")
        }
        LaunchedEffect(showSearch, telemetryViewModel) {
            if (showSearch) telemetryViewModel.pageOpened("Search")
        }
        LaunchedEffect(showFullPlayer, telemetryViewModel) {
            if (showFullPlayer) telemetryViewModel.pageOpened("Player")
        }
    }
    LaunchedEffect(showSettings) {
        if (!showSettings) {
            settingsSearchActive = false
            selectedSettingsCategory = null
            selectedSettingsTargetId = null
        }
    }
    val profileLetter = profileState.username.firstOrNull()?.uppercase() ?: "I"
    val openFullPlayer = {
        haptic.playerOpen()
        showFullPlayer = true
    }

    val shellContent: @Composable () -> Unit = {
        when (settings.uiPreset) {
            UiPreset.DEFAULT -> TopNavShell(
                backStack = backStack,
                avatarUrl = profileState.avatarUrl,
                onOpenProfile = { showProfileSheet = true },
                modifier = modifier.fillMaxSize(),
                tabs = tabs,
                showProfileAction = showProfileAction,
                animationSpeed = settings.animationSpeed,
                tabIndicatorStyle = settings.tabIndicatorStyle,
                onOpenSettings = { showSettings = true },
                showDownloadsAction = hasUnseenDownloads,
                onOpenDownloads = openDownloads,
                onOpenSearch = { showSearch = true },
                miniPlayerActive = miniPlayerActive,
                miniPlayer = { selectionActive ->
                    ShellMiniPlayer(
                        preset = UiPreset.DEFAULT,
                        viewModel = playerBarViewModel,
                        onClick = openFullPlayer,
                        selectionActive = selectionActive,
                    )
                },
            )

            UiPreset.SPOTIFY -> SpotifyShell(
                backStack = backStack,
                avatarUrl = profileState.avatarUrl,
                profileLetter = profileLetter,
                onOpenProfile = { showProfileSheet = true },
                showProfileAction = showProfileAction,
                modifier = modifier.fillMaxSize(),
                animationSpeed = settings.vendorAnimationSpeed,
                onOpenSettings = { showSettings = true },
                showDownloadsAction = hasUnseenDownloads,
                onOpenDownloads = openDownloads,
                onOpenSearch = { showSearch = true },
                miniPlayer = {
                    ShellMiniPlayer(UiPreset.SPOTIFY, playerBarViewModel, openFullPlayer)
                },
            )

            UiPreset.YOUTUBE_MUSIC -> YtmShell(
                backStack = backStack,
                avatarUrl = profileState.avatarUrl,
                profileLetter = profileLetter,
                onOpenProfile = { showProfileSheet = true },
                modifier = modifier.fillMaxSize(),
                showProfileAction = showProfileAction,
                animationSpeed = settings.vendorAnimationSpeed,
                onOpenSettings = { showSettings = true },
                showDownloadsAction = hasUnseenDownloads,
                onOpenDownloads = openDownloads,
                onOpenSearch = { showSearch = true },
                miniPlayer = {
                    ShellMiniPlayer(UiPreset.YOUTUBE_MUSIC, playerBarViewModel, openFullPlayer)
                },
            )

            UiPreset.SAMSUNG_MUSIC -> SamsungShell(
                backStack = backStack,
                modifier = modifier.fillMaxSize(),
                animationSpeed = settings.animationSpeed,
                onOpenSettings = { showSettings = true },
                showDownloadsAction = hasUnseenDownloads,
                onOpenDownloads = openDownloads,
                onOpenSearch = { showSearch = true },
                miniPlayer = {
                    ShellMiniPlayer(UiPreset.SAMSUNG_MUSIC, playerBarViewModel, openFullPlayer)
                },
            )
        }
    }

    if (showProfileSheet) {
        val profileSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val profileSheetScope = rememberCoroutineScope()
        var profileActionInProgress by remember { mutableStateOf(false) }
        ModalBottomSheet(
            onDismissRequest = {
                if (!profileActionInProgress) showProfileSheet = false
            },
            sheetState = profileSheetState,
        ) {
            ProfileSheetContent(
                state = profileState,
                onOpenLastFm = {
                    lastFmProfileUrl(profileState.username)?.let { url ->
                        showProfileSheet = false
                        uriHandler.openUri(url)
                    }
                },
                onConfigure = {
                    showProfileSheet = false
                    showSettings = true
                },
                onSignIn = {
                    if (!profileActionInProgress) {
                        profileActionInProgress = true
                        haptic.screenTransition()
                        profileSheetScope.launch {
                            profileSheetState.hide()
                            showProfileSheet = false
                            showLastFmConnect = true
                        }
                    }
                },
            )
        }
    }

    val defaultPlayerContent: @Composable (onBack: () -> Unit) -> Unit = { onBack ->
        Box(Modifier.fillMaxSize()) {
            PlayerScreen(
                onNavigateUp = onBack,
                progressBarStyle = settings.progressBarStyle,
                progressBarStateStyles = settings.progressBarStateStyles,
                defaultPlayerLayout = settings.defaultPlayerLayout,
                fluidProgressEnabled = settings.fluidProgressEnabled,
                commentButtonEnabled = settings.playerCommentButtonEnabled,
                onOpenComments = { showDefaultComments = true },
                onOpenSongOptions = { showPlayerSongOptions = true },
                showBack = settings.playerTopShowBack,
                showSongProperties = settings.playerTopShowSongProperties,
                showSleepTimer = settings.playerTopShowSleepTimer,
                showLyrics = settings.playerTopShowLyrics,
                showQueue = settings.playerTopShowQueue,
                showShuffle = settings.playerShowShuffle,
                showRepeat = settings.playerShowRepeat,
                showLike = settings.playerShowLike,
                autoArtworkFallback = settings.playerBottomPrefAutoArtworkFallback,
                topBarStyle = settings.playerTopBarStyle,
                likePosition = settings.playerLikePosition,
                sleepTimerPosition = settings.playerSleepTimerPosition,
                lyricsPosition = settings.playerLyricsPosition,
                queuePosition = settings.playerQueuePosition,
                shufflePosition = settings.playerShufflePosition,
                repeatPosition = settings.playerRepeatPosition,
                commentsPosition = settings.playerCommentsPosition,
                artworkTapShowsLyrics = settings.playerArtworkTapShowsLyrics,
                playerSwipeMode = settings.playerSwipeMode,
                alwaysShowLyrics = settings.playerAlwaysShowLyrics,
                centerTrackInfo = settings.playerCenterTrackInfo,
                playButtonCornerRadiusDp = settings.playerPlayButtonCornerRadiusDp,
                playButtonWide = settings.playerPlayButtonWide,
                playButtonAnimateRadius = settings.playerPlayButtonAnimateRadius,
                playButtonPlayingRadiusDp = settings.playerPlayButtonPlayingRadiusDp,
                showOneLineLyric = settings.playerShowOneLineLyric,
                lyricsLook = settings.lyricsLook,
                lyricsFontScale = playerLyricsFontScale(settings.playerLyricsFontScalePercent),
                oneLineLyricsFontScale = playerLyricsFontScale(settings.playerOneLineLyricsFontScalePercent),
                animationSpeed = settings.animationSpeed,
                showSectionSeparator = settings.playerShowSectionSeparator,
                actionOrder = settings.playerActionOrder,
                playerStyle = settings.playerStyle,
                // The player's own top bar handles status-bar insets so edge-to-edge covers can sit behind it.
                modifier = Modifier.fillMaxSize(),
            )
            val playback by playerBarViewModel.state.collectAsStateWithLifecycle()
            playback.currentSong?.takeIf { showPlayerSongOptions }?.let { song ->
                com.tanos.inami.feature.library.browse.SongActionsSheet(
                    song = song,
                    onDismiss = { showPlayerSongOptions = false },
                    onOpenArtist = { id -> onBack(); haptic.screenTransition(); backStack.add(ArtistDetail(id.toString())) },
                    onOpenAlbum = { id -> onBack(); haptic.screenTransition(); backStack.add(AlbumDetail(id.toString())) },
                    onOpenProperties = { id -> onBack(); haptic.screenTransition(); backStack.add(SongProperties(id)) },
                )
            }
        }
    }

    val inWindowPlayer = settings.uiPreset == UiPreset.DEFAULT && !settings.playerFloatingCard
    val albumColorViewModel: AlbumColorViewModel = hiltViewModel()
    val closeInWindowPlayer: () -> Unit = {
        showFullPlayer = false
        showDefaultComments = false
    }
    val overlayScreens: @Composable () -> Unit = {
        var overlayMiniPlayerHeight by remember { mutableStateOf(0.dp) }
        val overlayMiniPlayerVisible = miniPlayerActive && !showFullPlayer && (
            showSettings || showRecyclingBin || showFloatingLyricsCustomizer ||
                showMetadataInspector || showMetadataEnricherSettings || showEqualizer || showUiPresets ||
                showProgressStyles || showNotificationStyle || showPlayerLook || showLogs || showBpmPredictor ||
                showRecommendationAnalysis || showTelemetry || showDebug || showDownloads || showLibrarySources ||
                showHeadGestures
            )
        CompositionLocalProvider(
            LocalOverlayBottomClearance provides if (overlayMiniPlayerVisible) overlayMiniPlayerHeight else 0.dp,
        ) {
        AnimatedScreen(visible = showSettings) {
            FullScreenOverlay(
                title = "Settings",
                onBack = {
                    when {
                        settingsSearchActive -> settingsSearchActive = false
                        selectedSettingsCategory != null -> {
                            selectedSettingsCategory = null
                            selectedSettingsTargetId = null
                        }
                        else -> showSettings = false
                    }
                },
                largeTitle = true,
                actionsBesideLargeTitle = true,
                centeredTitle = settings.uiPreset == UiPreset.SPOTIFY ||
                    settings.uiPreset == UiPreset.YOUTUBE_MUSIC,
                actions = {
                    if (selectedSettingsCategory == null) {
                        IconButton(onClick = { settingsSearchActive = !settingsSearchActive }, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = if (settingsSearchActive) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = if (settingsSearchActive) "Close settings search" else "Search settings",
                            )
                        }
                    }
                },
            ) { padding ->
                SettingsRoute(
                    contentPadding = padding,
                    searchActive = settingsSearchActive,
                    onSearchActiveChange = { settingsSearchActive = it },
                    selectedCategory = selectedSettingsCategory,
                    selectedSettingId = selectedSettingsTargetId,
                    onOpenCategory = { category, targetSettingId ->
                        selectedSettingsCategory = category
                        selectedSettingsTargetId = targetSettingId
                    },
                    onNavigateUp = {
                        selectedSettingsCategory = null
                        selectedSettingsTargetId = null
                    },
                    onOpenLibrarySources = { showLibrarySources = true },
                    onOpenUiPresets = { showUiPresets = true },
                    onOpenProgressStyles = { returnToPlayerLook = false; showProgressStyles = true },
                    onOpenNotificationStyle = { showNotificationStyle = true },
                    onOpenDownloads = openDownloads,
                    onConnectLastFm = { showLastFmConnect = true },
                    onOpenPlayerLook = { showPlayerLook = true },
                    onOpenMetadataInspector = { showMetadataInspector = true },
                    onOpenEnricherSettings = { showMetadataEnricherSettings = true },
                    onOpenEqualizer = { showEqualizer = true },
                    onOpenHigherQualitySongs = {
                        showSettings = false
                        haptic.screenTransition()
                        backStack.add(HigherQualitySongs)
                    },
                    onOpenEnrichmentProgress = {
                        showSettings = false
                        haptic.screenTransition()
                        backStack.add(EnrichmentProgress)
                    },
                    onOpenTranslationProgress = {
                        showSettings = false
                        backStack.add(TranslationProgress)
                    },
                    onOpenLogs = { showLogs = true },
                    onOpenDebug = { showDebug = true },
                    onOpenHeadGestures = { target ->
                        headGesturesTarget = target
                        showHeadGestures = true
                    },
                    onOpenBpmPredictor = { showBpmPredictor = true },
                    onOpenRecommendationAnalysis = { showRecommendationAnalysis = true },
                    onOpenTelemetry = { showTelemetry = true },
                    onOpenFloatingLyricsCustomizer = { showFloatingLyricsCustomizer = true },
                    onOpenRecyclingBin = { showRecyclingBin = true },
                )
            }
        }

        AnimatedScreen(visible = showRecyclingBin) {
            BackHandler { showRecyclingBin = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                RecyclingBinScreen(onNavigateUp = { showRecyclingBin = false })
            }
        }

        AnimatedScreen(visible = showFloatingLyricsCustomizer) {
            FullScreenOverlay(
                title = "Customize floating lyrics",
                onBack = { showFloatingLyricsCustomizer = false },
            ) { padding ->
                FloatingLyricsCustomizerRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showMetadataInspector) {
            BackHandler { showMetadataInspector = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                MetadataInspectorScreen(onNavigateUp = { showMetadataInspector = false })
            }
        }

        AnimatedScreen(visible = showMetadataEnricherSettings) {
            BackHandler { showMetadataEnricherSettings = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                MetadataEnricherSettingsRoute(onNavigateUp = { showMetadataEnricherSettings = false })
            }
        }

        AnimatedScreen(visible = showHeadGestures) {
            BackHandler { showHeadGestures = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                HeadGesturesRoute(onNavigateUp = { showHeadGestures = false }, targetSettingId = headGesturesTarget)
            }
        }

        AnimatedScreen(visible = showEqualizer) {
            BackHandler { showEqualizer = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                EqualizerRoute(onNavigateUp = { showEqualizer = false })
            }
        }

        AnimatedScreen(visible = showUiPresets) {
            FullScreenOverlay(title = "UI preset", onBack = { showUiPresets = false }) { padding ->
                UiPresetRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showProgressStyles) {
            FullScreenOverlay(title = "Progress bar style", onBack = {
                showProgressStyles = false
                if (returnToPlayerLook) showPlayerLook = true
                returnToPlayerLook = false
            }) { padding ->
                ProgressBarStyleRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showNotificationStyle) {
            FullScreenOverlay(title = "Notification style", onBack = { showNotificationStyle = false }) { padding ->
                NotificationStyleRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showPlayerLook) {
            FullScreenOverlay(title = "Player look", onBack = { showPlayerLook = false }) { padding ->
                PlayerLookRoute(
                    contentPadding = padding,
                    onOpenProgressStyles = {
                        showPlayerLook = false
                        returnToPlayerLook = true
                        showProgressStyles = true
                    },
                )
            }
        }

        AnimatedScreen(visible = showLogs) {
            FullScreenOverlay(title = "Logs", onBack = { showLogs = false }) { padding ->
                LogViewerRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showBpmPredictor) {
            FullScreenOverlay(title = "BPM predictor", onBack = { showBpmPredictor = false }) { padding ->
                BpmPredictorRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showRecommendationAnalysis) {
            FullScreenOverlay(
                title = "Recommendation analysis",
                onBack = { showRecommendationAnalysis = false },
            ) { padding ->
                RecommendationAnalysisRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showTelemetry) {
            FullScreenOverlay(title = "Telemetry", onBack = { showTelemetry = false }) { padding ->
                TelemetryRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showDebug) {
            FullScreenOverlay(title = "Debug", onBack = { showDebug = false }) { padding ->
                DebugRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showDownloads) {
            BackHandler { showDownloads = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                DownloadsScreen(
                    onNavigateUp = { showDownloads = false },
                    viewModel = downloadsViewModel ?: hiltViewModel(),
                )
            }
        }

        AnimatedScreen(visible = showLibrarySources) {
            BackHandler { showLibrarySources = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                FolderPickerScreen(onNavigateUp = { showLibrarySources = false })
            }
        }

        AnimatedScreen(visible = showLastFmConnect) {
            lastFmConnectViewModel?.let { viewModel ->
                BackHandler { cancelAndCloseLastFm() }
                LastFmConnectScreen(
                    modifier = Modifier.fillMaxSize(),
                    onConnected = dismissLastFmConnect,
                    onCancelled = dismissLastFmConnect,
                    viewModel = viewModel,
                )
            }
        }
        }
        OverlayMiniPlayerHost(
            visible = overlayMiniPlayerVisible,
            padNavigationBar = settings.uiPreset != UiPreset.DEFAULT,
            onHeightChange = { overlayMiniPlayerHeight = it },
        ) {
            ShellMiniPlayer(settings.uiPreset, playerBarViewModel, openFullPlayer)
        }
    }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalPlayerSharedTransition provides if (inWindowPlayer) {
                PlayerSharedTransition(scope = this, expanded = showFullPlayer)
            } else {
                null
            },
            com.tanos.inami.feature.shell.nav.LocalLastFmConnectRequest provides { showLastFmConnect = true },
        ) {
            shellContent()
            CompositionLocalProvider(LocalPlayerSharedTransition provides null) {
                AnimatedScreen(visible = showSearch) {
                    BackHandler { showSearch = false }
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = { Text("Search") },
                                    navigationIcon = {
                                        IconButton(onClick = { showSearch = false }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                        }
                                    },
                                )
                            },
                            bottomBar = {
                                WideMiniPlayerHost(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                    ShellMiniPlayer(UiPreset.DEFAULT, playerBarViewModel, openFullPlayer)
                                }
                            },
                        ) { padding ->
                            StreamingScreen(
                                modifier = Modifier.fillMaxSize().padding(padding),
                                onOpenArtist = { artist ->
                                    showSearch = false
                                    haptic.screenTransition()
                                    backStack.add(ArtistDetail(artist.sourceId, artist.name, artist.imageUrl))
                                },
                                onOpenPlaylist = { playlist ->
                                    showSearch = false
                                    haptic.screenTransition()
                                    backStack.add(
                                        OnlinePlaylistDetail(
                                            playlist.id,
                                            playlist.title,
                                            playlist.thumbnailUrl,
                                            playlist.trackCount,
                                        ),
                                    )
                                },
                                onOpenDownloads = openDownloads,
                            )
                        }
                    }
                }
                overlayScreens()
            }
            if (inWindowPlayer) {
                ExpandedPlayerOverlay(
                    visible = showFullPlayer,
                    onDismiss = closeInWindowPlayer,
                    theme = { themed ->
                        val schemes by albumColorViewModel.playerSchemes.collectAsStateWithLifecycle()
                        PlayerArtworkTheme(schemes = schemes, content = themed)
                    },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        defaultPlayerContent(closeInWindowPlayer)
                        PlayerSheetPill(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
            }
        }
    }

    if (showFullPlayer && settings.uiPreset == UiPreset.DEFAULT && settings.playerFloatingCard) {
        FloatingPlayerCard(
            hidden = playerCardHidden,
            onHidden = { playerCardHidden = true },
            onReopenAfterHidden = { playerCardHidden = false },
            expandedContent = { defaultPlayerContent { showFullPlayer = false; playerCardHidden = false } },
            miniContent = {
                ShellMiniPlayer(
                    preset = UiPreset.DEFAULT,
                    viewModel = playerBarViewModel,
                    onClick = {},
                )
            },
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        )
    } else if (showFullPlayer && !inWindowPlayer) {
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val playerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetScope = rememberCoroutineScope()
        val closePlayer: () -> Unit = {
            sheetScope.launch { playerSheetState.hide() }.invokeOnCompletion {
                showFullPlayer = false
                showDefaultComments = false
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showFullPlayer = false },
            sheetState = playerSheetState,
            // Match the player's own background so over-dragging never exposes a different
            containerColor = MaterialTheme.colorScheme.surface,
            contentWindowInsets = { WindowInsets(0) },
            dragHandle = null,
            sheetMaxWidth = if (isLandscape) Dp.Unspecified else BottomSheetDefaults.SheetMaxWidth,
            shape = if (isLandscape || settings.uiPreset == UiPreset.SPOTIFY) {
                RectangleShape
            } else {
                RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            },
        ) {
            when (settings.uiPreset) {
                UiPreset.DEFAULT -> Box(Modifier.fillMaxSize()) {
                    defaultPlayerContent(closePlayer)
                    PlayerSheetPill(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
                UiPreset.SPOTIFY -> SpotifyPlayerSheet(
                    onClose = closePlayer,
                    modifier = Modifier.fillMaxSize(),
                    animationSpeed = settings.vendorAnimationSpeed,
                    progressBarStyle = settings.progressBarStyle,
                    progressBarStateStyles = settings.progressBarStateStyles,
                    fluidProgressEnabled = settings.fluidProgressEnabled,
                    showLike = settings.playerShowLike,
                    showShuffle = settings.playerShowShuffle,
                    showSleepTimer = settings.playerTopShowSleepTimer,
                    showShare = settings.playerShowShare,
                    showLyrics = settings.playerShowLyrics,
                )
                UiPreset.YOUTUBE_MUSIC -> YtmPlayerSheet(
                    onClose = closePlayer,
                    avatarUrl = profileState.avatarUrl,
                    profileLetter = profileLetter,
                    modifier = Modifier.fillMaxSize(),
                    animationSpeed = settings.vendorAnimationSpeed,
                    progressBarStyle = settings.progressBarStyle,
                    progressBarStateStyles = settings.progressBarStateStyles,
                    fluidProgressEnabled = settings.fluidProgressEnabled,
                    showLike = settings.playerShowLike,
                    showComments = settings.playerCommentButtonEnabled,
                    autoLoadComments = settings.networking.automaticCommentFetchEnabled &&
                        !settings.networking.offlineMode,
                    allowManualCommentFetch = !settings.networking.offlineMode,
                    showCommentProfilePictures = settings.networking.commentProfilePicturesEnabled &&
                        !settings.networking.offlineMode,
                    showShare = settings.playerShowShare,
                    showDownload = settings.playerShowDownload,
                    showShuffle = settings.playerShowShuffle,
                    showRepeat = settings.playerShowRepeat,
                    showLyrics = settings.playerShowLyrics,
                    showQueue = settings.playerTopShowQueue,
                )
                UiPreset.SAMSUNG_MUSIC -> SamsungPlayerSheet(
                    onClose = closePlayer,
                    progressBarStyle = settings.progressBarStyle,
                    progressBarStateStyles = settings.progressBarStateStyles,
                    fluidProgressEnabled = settings.fluidProgressEnabled,
                    modifier = Modifier.fillMaxSize(),
                    showLike = settings.playerShowLike,
                    showShuffle = settings.playerShowShuffle,
                    showRepeat = settings.playerShowRepeat,
                    showLyrics = settings.playerShowLyrics,
                    showQueue = settings.playerTopShowQueue,
                    shrinkCoverOnPause = settings.samsungShrinkCoverOnPause,
                )
            }
        }
    }

    if (showFullPlayer && showDefaultComments && settings.uiPreset == UiPreset.DEFAULT) {
        val commentsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val commentsScope = rememberCoroutineScope()
        val closeComments: () -> Unit = {
            commentsScope.launch { commentsSheetState.hide() }.invokeOnCompletion {
                showDefaultComments = false
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showDefaultComments = false },
            sheetState = commentsSheetState,
            contentWindowInsets = { WindowInsets(0) },
            dragHandle = null,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            DefaultCommentsOverlay(
                onBack = closeComments,
                allowNetworkFetch = !settings.networking.offlineMode,
                showProfilePictures = settings.networking.commentProfilePicturesEnabled &&
                    !settings.networking.offlineMode,
            )
        }
    }

    SoulseekPickerHost()

    val closeOverlays = {
        showSettings = false
        showLibrarySources = false
        showSearch = false
        showUiPresets = false
        showProgressStyles = false
        showPlayerLook = false
        showLogs = false
        showDebug = false
        showBpmPredictor = false
        showRecommendationAnalysis = false
        showTelemetry = false
        cancelAndCloseLastFm()
        showMetadataInspector = false
        showMetadataEnricherSettings = false
    }
    BackgroundActivityHost(
        style = settings.activityIndicatorStyle,
        miniPlayerActive = miniPlayerActive,
        hidden = showFullPlayer,
        onOpen = { kind ->
            haptic.screenTransition()
            when (kind) {
                ActivityKind.DOWNLOADS, ActivityKind.SOULSEEK -> openDownloads()
                ActivityKind.LIBRARY_SCAN -> {
                    closeOverlays()
                    showLibrarySources = true
                }
                else -> {
                    closeOverlays()
                    backStack.add(
                        when (kind) {
                            ActivityKind.PLAYLIST_RESOLVE -> ResolveProgress
                            ActivityKind.TRANSLATION -> TranslationProgress
                            ActivityKind.QUALITY_UPGRADE -> HigherQualitySongs
                            ActivityKind.LYRICS_INDEX -> SettingsCategoryDetail(SettingsCategory.SEARCH)
                            else -> EnrichmentProgress
                        },
                    )
                }
            }
        },
    )

    ResolvePickerHost()
}

@Preview(showBackground = true)
@Composable
private fun InamiShellDefaultPreview() {
    val settings = AppSettings(
        uiPreset = UiPreset.DEFAULT,
        enabledTabs = listOf(LibraryTab.TRACKS, LibraryTab.ALBUMS, LibraryTab.ARTISTS)
    )
    InamiTheme {
    }
}

@Composable
private fun PlayerSheetPill(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 8.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(color),
    )
}

@Composable
private fun ShellMiniPlayer(
    preset: UiPreset,
    viewModel: PlayerBarViewModel,
    onClick: () -> Unit,
    selectionActive: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val livePosition = viewModel.positionState.collectAsStateWithLifecycle()
    Box(Modifier.testTag(MINI_PLAYER_TEST_TAG).reportMiniPlayerTop(LocalMiniPlayerAnchor.current)) {
        when (preset) {
            UiPreset.DEFAULT -> MiniPlayerBar(
                state = state,
                onPlayPause = viewModel::playPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onClick = onClick,
                selectionActive = selectionActive,
                livePosition = livePosition,
            )
            UiPreset.SPOTIFY -> SpotifyMiniPlayer(
                state = state,
                onPlayPause = viewModel::playPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onClick = onClick,
                livePosition = livePosition,
            )
            UiPreset.YOUTUBE_MUSIC -> YtmMiniPlayer(
                state = state,
                onPlayPause = viewModel::playPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onClick = onClick,
            )
            UiPreset.SAMSUNG_MUSIC -> SamsungMiniPlayer(
                state = state,
                onPlayPause = viewModel::playPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onClick = onClick,
            )
        }
    }
}

const val MINI_PLAYER_TEST_TAG = "mini_player"

private val LocalOverlayBottomClearance = compositionLocalOf { 0.dp }

@Composable
private fun OverlayMiniPlayerHost(
    visible: Boolean,
    padNavigationBar: Boolean,
    onHeightChange: (Dp) -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(InamiMotion.current.fastEffects()),
        exit = fadeOut(InamiMotion.current.fastEffects()),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { onHeightChange(with(density) { it.height.toDp() }) }
                    .then(if (padNavigationBar) Modifier.navigationBarsPadding() else Modifier),
            ) {
                WideMiniPlayerHost { content() }
            }
        }
    }
}

@Composable
private fun AnimatedScreen(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(
            animationSpec = InamiMotion.current.fastEffects(),
            initialAlpha = 0.6f,
        ) + scaleIn(
            initialScale = 0.992f,
            animationSpec = InamiMotion.current.fastSpatial(),
        ),
        exit = fadeOut(
            animationSpec = InamiMotion.current.fastEffects(),
            targetAlpha = 0.6f,
        ) + scaleOut(
            targetScale = 0.992f,
            animationSpec = InamiMotion.current.fastSpatial(),
        ),
    ) {
        val bottomClearance = LocalOverlayBottomClearance.current
        Box(
            Modifier
                .fillMaxSize()
                .passTouchesThroughWhile { transition.targetState == EnterExitState.PostExit }
                .background(MaterialTheme.colorScheme.surface)
                .padding(bottom = bottomClearance)
                .consumeWindowInsets(PaddingValues(bottom = bottomClearance)),
        ) {
            DetachBackHandlersWhile(exiting = transition.targetState == EnterExitState.PostExit, content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreenOverlay(
    title: String,
    onBack: () -> Unit,
    centeredTitle: Boolean = false,
    largeTitle: Boolean = false,
    actionsBesideLargeTitle: Boolean = false,
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    BackHandler(onBack = onBack)
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Scaffold(
            topBar = {
                val navIcon: @Composable () -> Unit = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                if (largeTitle) {
                    LargeTopAppBar(
                        title = {
                            if (actionsBesideLargeTitle) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(title, style = MaterialTheme.typography.headlineLarge)
                                    actions()
                                }
                            } else {
                                Text(title, style = MaterialTheme.typography.headlineLarge)
                            }
                        },
                        navigationIcon = navIcon,
                        actions = { if (!actionsBesideLargeTitle) actions() },
                        expandedHeight = 96.dp,
                    )
                } else if (centeredTitle) {
                    androidx.compose.material3.CenterAlignedTopAppBar(
                        title = { Text(title) },
                        navigationIcon = navIcon,
                        actions = { actions() },
                    )
                } else {
                    TopAppBar(
                        title = { Text(title) },
                        navigationIcon = navIcon,
                        actions = { actions() },
                    )
                }
            },
        ) { padding ->
            content(padding)
        }
    }
}
