package com.tanos.inami.feature.shell

import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.ambience.AmbienceIntents
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.data.ACTION_OPEN_DOWNLOADS
import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.data.PluginLinkInbox
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.metadata.BatchMetadataWorker
import com.tanos.inami.data.work.BackupReminder
import com.tanos.inami.data.work.FileWriteWorker
import com.tanos.inami.data.work.TranslationBatchWorker
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.LocalCoversWait
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.designsystem.component.LocalPlayerSharedTransition
import com.tanos.inami.designsystem.component.MiniPlayerBar
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.PlayerArtworkTheme
import com.tanos.inami.designsystem.component.PlayerSharedTransition
import com.tanos.inami.designsystem.component.ProfileSheetContent
import com.tanos.inami.designsystem.component.abovePlayerArtwork
import com.tanos.inami.designsystem.component.miniPlayerBarHeight
import com.tanos.inami.designsystem.component.predictiveBack
import com.tanos.inami.designsystem.component.rememberPredictiveBack
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partTopShape
import com.tanos.inami.feature.library.browse.ArtistPickerHost
import com.tanos.inami.feature.library.browse.LocalOpenArtistByName
import com.tanos.inami.feature.library.browse.rememberArtistCreditOpener
import com.tanos.inami.feature.library.insight.SignedOutProfile
import com.tanos.inami.feature.library.picker.FolderPickerScreen
import com.tanos.inami.feature.player.PlayerScreen
import com.tanos.inami.feature.player.style.LocalPlayerArtistOpener
import com.tanos.inami.feature.profile.screen.LastFmConnectScreen
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.feature.shell.activity.ActivityKind
import com.tanos.inami.feature.shell.activity.BackgroundActivityHost
import com.tanos.inami.feature.shell.activity.LocalMiniPlayerAnchor
import com.tanos.inami.feature.shell.activity.MiniPlayerAnchor
import com.tanos.inami.feature.shell.activity.reportMiniPlayerBounds
import com.tanos.inami.feature.shell.device.DeviceCapabilitiesRoute
import com.tanos.inami.feature.shell.freshmix.FreshMixPickerSheet
import com.tanos.inami.feature.shell.headgestures.HeadGesturesRoute
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.CornerEditor
import com.tanos.inami.feature.shell.nav.DetachBackHandlersWhile
import com.tanos.inami.feature.shell.nav.HeadGestures
import com.tanos.inami.feature.shell.nav.Lyrics
import com.tanos.inami.feature.shell.nav.MusicInsight
import com.tanos.inami.feature.shell.nav.OnlinePlaylistDetail
import com.tanos.inami.feature.shell.nav.PlaylistCrossSync
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.ResolveProgress
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.nav.SongInfoPage
import com.tanos.inami.feature.shell.nav.SongProperties
import com.tanos.inami.feature.shell.nav.TaildriveBrowser
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.TranslationProgress
import com.tanos.inami.feature.shell.nav.keyId
import com.tanos.inami.feature.shell.nav.passTouchesThroughWhile
import com.tanos.inami.feature.shell.nav.rememberTopLevelBackStack
import com.tanos.inami.feature.shell.nav.resolveKey
import com.tanos.inami.feature.shell.nav.toNavKey
import com.tanos.inami.feature.shell.nav.topNavRoutes
import com.tanos.inami.feature.shell.news.CoversHint
import com.tanos.inami.feature.shell.news.HardwareQuestion
import com.tanos.inami.feature.shell.news.NewsSheetHost
import com.tanos.inami.feature.shell.perflab.PerfLabRoute
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.shell.profile.lastFmProfileUrl
import com.tanos.inami.feature.shell.settings.AudioIndexRoute
import com.tanos.inami.feature.shell.settings.BpmPredictorRoute
import com.tanos.inami.feature.shell.settings.DebugRoute
import com.tanos.inami.feature.shell.settings.FloatingLyricsCustomizerRoute
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.LogViewerRoute
import com.tanos.inami.feature.shell.settings.LyricsAppearanceRoute
import com.tanos.inami.feature.shell.settings.MetadataInspectorScreen
import com.tanos.inami.feature.shell.settings.NotificationStyleRoute
import com.tanos.inami.feature.shell.settings.PlayerLookRoute
import com.tanos.inami.feature.shell.settings.ProgressBarStyleRoute
import com.tanos.inami.feature.shell.settings.RecommendationAnalysisRoute
import com.tanos.inami.feature.shell.settings.RecyclingBinScreen
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsLinks
import com.tanos.inami.feature.shell.settings.SettingsRoute
import com.tanos.inami.feature.shell.settings.TelemetryRoute
import com.tanos.inami.feature.shell.settings.TelemetryViewModel
import com.tanos.inami.feature.shell.settings.equalizer.EqualizerRoute
import com.tanos.inami.feature.shell.settings.settingsCategory
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.feature.shell.shells.TopNavShell
import com.tanos.inami.feature.shell.storage.StorageRoute
import com.tanos.inami.feature.shell.uipresets.ClassicPlayerSheet
import com.tanos.inami.feature.shell.uipresets.DiscodPlayerSheet
import com.tanos.inami.feature.shell.uipresets.VendorPlayerTheme
import com.tanos.inami.feature.streaming.StreamingScreen
import com.tanos.inami.feature.streaming.download.DownloadsScreen
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.widget.WidgetIntents
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.playerLyricsFontScale
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.ACTION_OPEN_ROUTE_PREFIX
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.remote.android.RemoteHostService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull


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
    CompositionLocalProvider(
        LocalNowPlaying provides nowPlaying,
        LocalMiniPlayerAnchor provides miniPlayerAnchor,
        LocalCoversWait provides settings.networking.coversWait,
    ) {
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
        PlaybackNoticeHost(playerBarViewModel)
        DeviceDeleteHost()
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
    val startRoute = remember(tabs) { tabs.firstOrNull() ?: Tracks }
    val backStack = rememberTopLevelBackStack(startRoute)
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    var postFrameWorkReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        postFrameWorkReady = true
    }

    LaunchedEffect(postFrameWorkReady) {
        if (postFrameWorkReady) playerBarViewModel.connect()
    }

    LaunchedEffect(tabs) {
        if (backStack.topLevelRoute !in tabs || backStack.currentTabDepth > 1) {
            backStack.switchTo(startRoute)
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
    var showFreshMixPicker by rememberSaveable { mutableStateOf(false) }
    val openFreshMixPicker: () -> Unit = { showFreshMixPicker = true }
    var showPlayerSongOptions by remember { mutableStateOf(false) }
    var playerCardHidden by remember { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var settingsSearchActive by rememberSaveable { mutableStateOf(false) }
    var selectedSettingsCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var selectedSettingsTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsCategoryTrail by rememberSaveable { mutableStateOf(listOf<String>()) }
    fun closeSettingsCategory() {
        val previous = settingsCategoryTrail.lastOrNull()
        settingsCategoryTrail = settingsCategoryTrail.dropLast(1)
        val parts = previous?.split('|', limit = 2)
        selectedSettingsCategory = parts?.let { SettingsCategory.fromName(it[0]) }
        selectedSettingsTargetId = parts?.getOrNull(1)?.takeIf(String::isNotEmpty)
    }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val searchStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    var seenDownloadIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val hasUnseenDownloads = containsUnseenDownloads(activeDownloadIds, seenDownloadIds)
    var showProgressStyles by rememberSaveable { mutableStateOf(false) }
    var returnToPlayerLook by rememberSaveable { mutableStateOf(false) }
    var showPlayerLook by rememberSaveable { mutableStateOf(false) }
    var showLyricsAppearance by rememberSaveable { mutableStateOf(false) }
    var showNotificationStyle by rememberSaveable { mutableStateOf(false) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var showFloatingLyricsCustomizer by rememberSaveable { mutableStateOf(false) }
    var showDebug by rememberSaveable { mutableStateOf(false) }
    var showPerfLab by rememberSaveable { mutableStateOf(false) }
    var showHeadGestures by rememberSaveable { mutableStateOf(false) }
    var headGesturesTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var showBpmPredictor by rememberSaveable { mutableStateOf(false) }
    var showRecommendationAnalysis by rememberSaveable { mutableStateOf(false) }
    var showAudioIndex by rememberSaveable { mutableStateOf(false) }
    var showTelemetry by rememberSaveable { mutableStateOf(false) }
    var showLibrarySources by rememberSaveable { mutableStateOf(false) }
    var showLastFmConnect by rememberSaveable { mutableStateOf(false) }
    var showDefaultComments by rememberSaveable { mutableStateOf(false) }
    var showMetadataInspector by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var showStorage by rememberSaveable { mutableStateOf(false) }
    var showDeviceCapabilities by rememberSaveable { mutableStateOf(false) }
    var showRecyclingBin by rememberSaveable { mutableStateOf(false) }
    var settingsReturnTab by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsReturnDepth by rememberSaveable { mutableStateOf(0) }
    var searchReturnTab by rememberSaveable { mutableStateOf<String?>(null) }
    var searchReturnDepth by rememberSaveable { mutableStateOf(0) }
    var returnToSettingsAfterDownloads by rememberSaveable { mutableStateOf(false) }
    val shellChromeCovered = showSettings || showSearch || showDownloads || showLibrarySources || showLastFmConnect ||
        showRecyclingBin || showFloatingLyricsCustomizer || showMetadataInspector ||
        showEqualizer || showProgressStyles || showNotificationStyle || showPlayerLook || showLyricsAppearance ||
        showLogs || showBpmPredictor || showRecommendationAnalysis || showAudioIndex || showTelemetry || showDebug || showPerfLab ||
        showHeadGestures || showStorage || showDeviceCapabilities

    val lastFmConnectViewModel: LastFmConnectViewModel? =
        if (showLastFmConnect) hiltViewModel() else null
    val dismissLastFmConnect: () -> Unit = { showLastFmConnect = false }
    val cancelAndCloseLastFm: () -> Unit = {
        lastFmConnectViewModel?.cancelConnection()
        dismissLastFmConnect()
    }

    /** Every page that can lie above settings and search. A new one has to be listed here and in [shellChromeCovered]. */
    fun closeSubpages() {
        returnToPlayerLook = false
        returnToSettingsAfterDownloads = false
        showDownloads = false
        showLibrarySources = false
        cancelAndCloseLastFm()
        showRecyclingBin = false
        showFloatingLyricsCustomizer = false
        showMetadataInspector = false
        showEqualizer = false
        showProgressStyles = false
        showNotificationStyle = false
        showPlayerLook = false
        showLyricsAppearance = false
        showLogs = false
        showBpmPredictor = false
        showRecommendationAnalysis = false
        showAudioIndex = false
        showTelemetry = false
        showDebug = false
        showPerfLab = false
        showHeadGestures = false
        showStorage = false
        showDeviceCapabilities = false
    }

    fun closeOverlays() {
        closeSubpages()
        showSettings = false
        showSearch = false
    }

    val freshMixSurfaceVisible = !showFreshMixPicker && !showPlayerSongOptions && !shellChromeCovered &&
        (!showFullPlayer || !playerCardHidden)
    LaunchedEffect(freshMixSurfaceVisible) {
        playerBarViewModel.setFreshMixSurfaceVisible(freshMixSurfaceVisible)
    }

    LaunchedEffect(backStack.topLevelRoute) {
        showFullPlayer = false
    }

    LaunchedEffect(activeDownloadIds) {
        seenDownloadIds = retainActiveDownloadIds(seenDownloadIds, activeDownloadIds)
    }
    val openDownloads = {
        seenDownloadIds = markDownloadsSeen(seenDownloadIds, activeDownloadIds)
        closeOverlays()
        showDownloads = true
    }
    val closeDownloads: () -> Unit = {
        showDownloads = false
        if (returnToSettingsAfterDownloads) {
            returnToSettingsAfterDownloads = false
            showSettings = true
        }
    }
    val settingsSubpageOpen = showMetadataInspector || showEqualizer ||
        showStorage || showDeviceCapabilities || showRecyclingBin
    val closeSettingsSubpages: () -> Unit = {
        showMetadataInspector = false
        showEqualizer = false
        showStorage = false
        showDeviceCapabilities = false
        showRecyclingBin = false
    }

    val closeSearch: () -> Unit = {
        searchReturnTab = null
        showSearch = false
    }
    fun openFromSearch(route: NavKey) {
        searchReturnTab = keyId(backStack.topLevelRoute)
        searchReturnDepth = backStack.currentTabDepth
        closeOverlays()
        haptic.screenTransition()
        backStack.add(route)
    }
    LaunchedEffect(backStack.currentTabDepth, backStack.topLevelRoute) {
        val origin = searchReturnTab ?: return@LaunchedEffect
        if (backStack.currentTabDepth <= searchReturnDepth && keyId(backStack.topLevelRoute) == origin) {
            searchReturnTab = null
            showSearch = true
        }
    }

    fun openFromSettings(route: NavKey) {
        settingsReturnTab = keyId(backStack.topLevelRoute)
        settingsReturnDepth = backStack.currentTabDepth
        closeOverlays()
        haptic.screenTransition()
        backStack.add(route)
    }
    val openProviderRouteState = rememberUpdatedState<(NavKey) -> Unit> { route ->
        if (showSettings) {
            openFromSettings(route)
        } else {
            closeOverlays()
            showFullPlayer = false
            haptic.screenTransition()
            backStack.add(route)
        }
    }
    val openProviderRoute: (NavKey) -> Unit = remember { { route -> openProviderRouteState.value(route) } }
    val openFeatureDestination by rememberUpdatedState<(SettingsCategory) -> Unit> { category ->
        closeSubpages()
        when {
            showSettings -> {
                haptic.screenTransition()
                selectedSettingsCategory?.let { current ->
                    settingsCategoryTrail = settingsCategoryTrail + "${current.name}|${selectedSettingsTargetId.orEmpty()}"
                }
                selectedSettingsCategory = category
                selectedSettingsTargetId = null
            }
            showSearch -> openFromSearch(SettingsCategoryDetail(category))
            else -> {
                haptic.screenTransition()
                backStack.add(SettingsCategoryDetail(category))
            }
        }
    }
    val featureHealth = LocalFeatureHealth.current
    LaunchedEffect(featureHealth) {
        featureHealth.destinations.collect { destination ->
            // The player lies above every page.
            showFullPlayer = false
            when (destination) {
                FeatureDestination.LAST_FM -> {
                    haptic.screenTransition()
                    showLastFmConnect = true
                }
                FeatureDestination.YOUTUBE_MUSIC -> openFeatureDestination(SettingsCategory.YOUTUBE_MUSIC)
                FeatureDestination.SOULSEEK -> openFeatureDestination(SettingsCategory.SOULSEEK)
                FeatureDestination.AUDIO_OUTPUT -> openFeatureDestination(SettingsCategory.EXTERNAL_AUDIO)
                FeatureDestination.DATA_AND_OFFLINE -> openFeatureDestination(SettingsCategory.NETWORKING)
            }
        }
    }
    val openDownloadsNow = rememberUpdatedState(openDownloads)
    val settingsLinks = remember {
        SettingsLinks(
            librarySources = { showLibrarySources = true },
            connectLastFm = { showLastFmConnect = true },
            progressStyles = {
                returnToPlayerLook = false
                showProgressStyles = true
            },
            notificationStyle = { showNotificationStyle = true },
            downloads = {
                val fromSettings = showSettings
                openDownloadsNow.value()
                returnToSettingsAfterDownloads = fromSettings
            },
            playerLook = { showPlayerLook = true },
            corners = { openProviderRoute(CornerEditor) },
            lyricsAppearance = { showLyricsAppearance = true },
            floatingLyrics = { showFloatingLyricsCustomizer = true },
            metadataInspector = { showMetadataInspector = true },
            songInfo = { openProviderRoute(SongInfoPage(it)) },
            equalizer = { showEqualizer = true },
            storage = { showStorage = true },
            recyclingBin = { showRecyclingBin = true },
            deviceCapabilities = { showDeviceCapabilities = true },
            headGestures = { target ->
                headGesturesTarget = target
                showHeadGestures = true
            },
            taildrive = { openProviderRoute(TaildriveBrowser) },
            playlistSync = { openProviderRoute(PlaylistCrossSync(it)) },
            translationProgress = { openProviderRoute(TranslationProgress) },
            musicInsight = { openProviderRoute(MusicInsight) },
            audioIndex = { showAudioIndex = true },
            bpmPredictor = { showBpmPredictor = true },
            recommendationAnalysis = { showRecommendationAnalysis = true },
            stats = { showTelemetry = true },
            logs = { showLogs = true },
            debug = { showDebug = true },
            performanceLab = { showPerfLab = true },
        )
    }
    LaunchedEffect(backStack.currentTabDepth, backStack.topLevelRoute) {
        val origin = settingsReturnTab ?: return@LaunchedEffect
        when {
            keyId(backStack.topLevelRoute) != origin -> {
                settingsReturnTab = null
                selectedSettingsCategory = null
                selectedSettingsTargetId = null
                settingsCategoryTrail = emptyList()
            }
            backStack.currentTabDepth <= settingsReturnDepth -> {
                settingsReturnTab = null
                showSettings = true
            }
        }
    }
    // Back from a screen opened out of Settings brings Settings in over that screen first and pops it underneath
    // once covered, so the tab root never flashes between them.
    val settingsReturnScope = rememberCoroutineScope()
    DisposableEffect(backStack) {
        val returnsToSettings = {
            val origin = settingsReturnTab
            origin != null && !showSettings && keyId(backStack.topLevelRoute) == origin &&
                backStack.currentTabDepth - 1 <= settingsReturnDepth
        }
        backStack.interceptsBack = returnsToSettings
        backStack.backInterceptor = {
            val returning = returnsToSettings()
            if (returning) {
                settingsReturnTab = null
                showSettings = true
                settingsReturnScope.launch {
                    delay(SETTINGS_RETURN_COVER_MS)
                    backStack.removeLast()
                }
            }
            returning
        }
        onDispose {
            backStack.backInterceptor = null
            backStack.interceptsBack = { false }
        }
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
    LaunchedEffect(showRecyclingBin) { if (showRecyclingBin) haptic.screenTransition() }

    RuntimePermissionOnboarding(
        playbackActive = miniPlayerActive,
        onAudioPermissionGranted = onAudioPermissionGranted,
        onChooseMusicFolder = { showLibrarySources = true },
    )

    /** A notification leads to one page, whatever lies on top of the app right now. */
    fun openFromNotification(route: NavKey) {
        closeOverlays()
        showFullPlayer = false
        showProfileSheet = false
        showFreshMixPicker = false
        if (backStack.currentTop != route) backStack.add(route)
    }
    val playerReady by rememberUpdatedState(miniPlayerActive)
    LaunchedEffect(notificationAction) {
        when (notificationAction) {
            BatchMetadataWorker.ACTION_OPEN_ENRICHMENT -> openFromNotification(SettingsCategoryDetail(SettingsCategory.METADATA))
            FileWriteWorker.ACTION_OPEN_FILE_WRITE -> openFromNotification(SongInfoPage(SongInfoDestination.FILES))
            RecyclingBinRepository.ACTION_OPEN_RECYCLE_BIN -> {
                closeOverlays()
                showFullPlayer = false
                showRecyclingBin = true
            }
            TranslationBatchWorker.ACTION_OPEN_PROGRESS -> openFromNotification(TranslationProgress)
            ACTION_OPEN_DOWNLOADS -> {
                showFullPlayer = false
                openDownloads()
            }
            PluginLinkInbox.ACTION_OPEN_PLUGINS -> openFromNotification(SettingsCategoryDetail(SettingsCategory.PLUGINS))
            RemoteHostService.ACTION_OPEN_REMOTE -> openFromNotification(SettingsCategoryDetail(SettingsCategory.REMOTE))
            BackupReminder.ACTION_OPEN_BACKUP -> openFromNotification(SettingsCategoryDetail(SettingsCategory.BACKUP_SYNC))
            AmbienceIntents.ACTION_OPEN_AMBIENCE -> openFromNotification(SettingsCategoryDetail(SettingsCategory.AMBIENCE))
            WidgetIntents.ACTION_OPEN_PLAYER -> {
                showSettings = false
                val ready = withTimeoutOrNull(WIDGET_PLAYER_WAIT_MS) { snapshotFlow { playerReady }.first { it } }
                if (ready == true) {
                    haptic.playerOpen()
                    showFullPlayer = true
                }
            }
            null -> return@LaunchedEffect
            else -> if (notificationAction.startsWith(ACTION_OPEN_ROUTE_PREFIX)) {
                resolveKey(notificationAction.removePrefix(ACTION_OPEN_ROUTE_PREFIX))?.let(::openFromNotification)
            }
        }
        onNotificationActionConsumed()
    }

    val showProfileAction = settings.replaceSettingsWithProfile && profileState.isLoggedIn

    if (postFrameWorkReady) {
        val telemetryViewModel: TelemetryViewModel = hiltViewModel()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(telemetryViewModel, lifecycle) {
            // Time counts only while the app is on screen; leaving it closes the running tab span.
            var lastTab: String? = null
            var lastAt = SystemClock.elapsedRealtime()
            try {
                combine(
                    snapshotFlow { backStack.topLevelRoute::class.simpleName ?: "Tab" },
                    lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }.distinctUntilChanged(),
                ) { tab, visible -> tab.takeIf { visible } }
                    .distinctUntilChanged()
                    .collect { tab ->
                        val now = SystemClock.elapsedRealtime()
                        lastTab?.let { telemetryViewModel.tabTime(it, now - lastAt) }
                        lastTab = tab
                        lastAt = now
                    }
            } finally {
                lastTab?.let { telemetryViewModel.tabTime(it, SystemClock.elapsedRealtime() - lastAt) }
            }
        }
        LaunchedEffect(telemetryViewModel) {
            snapshotFlow { backStack.currentTop }.collect { top ->
                Log.i("InamiNav", "page: ${top?.let { it::class.simpleName }}")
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
    if (PerfDiagnostics.enabled) {
        LaunchedEffect(backStack) {
            snapshotFlow {
                when {
                    showFullPlayer -> "Player"
                    showSearch -> "Search"
                    showPerfLab -> "PerfLab"
                    showDebug -> "Debug"
                    showSettings -> "Settings"
                    else -> backStack.currentTop?.let { it::class.simpleName } ?: "Home"
                }
            }.collect(PerfDiagnostics::screen)
        }
    }
    LaunchedEffect(showSettings) {
        if (!showSettings && settingsReturnTab == null) {
            settingsSearchActive = false
            selectedSettingsCategory = null
            selectedSettingsTargetId = null
            settingsCategoryTrail = emptyList()
        }
    }
    // An offer shown over the full player is seen; swiping the player away must not pop the same
    LaunchedEffect(Unit) {
        var seenOverPlayer = false
        snapshotFlow {
            Triple(
                showFullPlayer,
                showFreshMixPicker,
                playerBarViewModel.freshMixPrompt.value,
            )
        }.collect { (open, pickerOpen, prompt) ->
            val overPlayer = open && !pickerOpen && !playerCardHidden &&
                (prompt is FreshMixPrompt.Offer || prompt is FreshMixPrompt.Failed)
            when {
                overPlayer -> seenOverPlayer = true
                prompt is FreshMixPrompt.Hidden -> seenOverPlayer = false
                !open && seenOverPlayer -> {
                    seenOverPlayer = false
                    playerBarViewModel.dismissFreshMix()
                }
            }
        }
    }
    val openFullPlayer = {
        haptic.playerOpen()
        showFullPlayer = true
    }

    val shellContent: @Composable () -> Unit = {
        TopNavShell(
            backStack = backStack,
            avatarUrl = profileState.avatarUrl,
            onOpenProfile = { showProfileSheet = true },
            profileBadgeCount = LocalProviders.current.uis.sumOf { it.profileBadgeCount() },
            modifier = modifier.fillMaxSize(),
            tabs = tabs,
            showProfileAction = showProfileAction,
            animationSpeed = settings.animationSpeed,
            tabIndicatorStyle = settings.tabIndicatorStyle,
            navRailSide = settings.navRailSide,
            onOpenSettings = { showSettings = true },
            showDownloadsAction = hasUnseenDownloads && LocalProviders.current.supports(ProviderCapability.DOWNLOAD),
            onOpenDownloads = openDownloads,
            onOpenSearch = { showSearch = true },
            miniPlayerActive = miniPlayerActive && !showLastFmConnect && !showPlayerLook,
            chromeCovered = shellChromeCovered,
            navMode = settings.navMode,
            bottomBarStyle = settings.bottomBarStyle,
            bottomBarLabels = settings.bottomBarLabels,
            bottomBarAlbumBackdrop = settings.bottomBarAlbumBackdrop,
            miniPlayer = { includeNavigationBarInset, transparent ->
                if (!showLastFmConnect && !showPlayerLook) {
                    ShellMiniPlayer(
                        viewModel = playerBarViewModel,
                        onClick = openFullPlayer,
                        includeNavigationBarInset = includeNavigationBarInset,
                        reportBounds = !shellChromeCovered,
                        transparent = transparent,
                        showSkipButton = settings.miniPlayerSkipButton,
                        playButtonFilled = settings.miniPlayerPlayButtonFilled,
                    )
                }
            },
        )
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
                modifier = Modifier.verticalScroll(rememberScrollState()),
                additionalContent = {
                    LocalProviders.current.uis.forEach { ui ->
                        ui.ProfileSection { route ->
                            showProfileSheet = false
                            openProviderRoute(route)
                        }
                    }
                },
                lastFmEnabled = settings.networking.lastFmTrackingEnabled,
                onOpenLastFm = {
                    lastFmProfileUrl(profileState.username)?.let { url ->
                        showProfileSheet = false
                        uriHandler.openUri(url)
                    }
                },
                onOpenInsights = {
                    showProfileSheet = false
                    openProviderRoute(MusicInsight)
                },
                onConfigure = {
                    showProfileSheet = false
                    showSettings = true
                },
                signedOut = {
                    SignedOutProfile(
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
                },
            )
        }
    }

    // The player can sit above search or settings, which would hide a page opened behind them.
    fun openFromPlayer(route: NavKey) {
        when {
            showSettings -> openFromSettings(route)
            showSearch -> openFromSearch(route)
            else -> {
                closeSubpages()
                haptic.screenTransition()
                backStack.add(route)
            }
        }
    }
    val defaultPlayerContent: @Composable (onBack: () -> Unit) -> Unit = { onBack ->
        PlayerArtistLinks(onOpenArtist = { name -> onBack(); openFromPlayer(artistByName(name)) }) {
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
                autoArtworkFallback = true,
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
                showAmbience = settings.ambience.showInPlayer,
                ambiencePosition = settings.ambience.playerPosition,
                onOpenAmbienceSettings = {
                    onBack()
                    openFromPlayer(SettingsCategoryDetail(SettingsCategory.AMBIENCE))
                },
                modifier = Modifier.fillMaxSize(),
            )
            val playback by playerBarViewModel.state.collectAsStateWithLifecycle()
            playback.currentSong?.takeIf { showPlayerSongOptions }?.let { song ->
                com.tanos.inami.feature.library.browse.SongActionsSheet(
                    song = song,
                    onDismiss = { showPlayerSongOptions = false },
                    onOpenArtist = { id -> onBack(); openFromPlayer(ArtistDetail(id.toString())) },
                    onOpenAlbum = { id -> onBack(); openFromPlayer(AlbumDetail(id.toString())) },
                    onOpenProperties = { id -> onBack(); openFromPlayer(SongProperties(id)) },
                    onOpenArtistByName = { name -> onBack(); openFromPlayer(artistByName(name)) },
                    fromPlayer = true,
                )
            }
        }
    }

    val vendorPlayer = settings.uiPreset != UiPreset.DEFAULT
    val inWindowPlayer = !vendorPlayer && !settings.playerFloatingCard
    val albumColorViewModel: AlbumColorViewModel = hiltViewModel()
    val closeInWindowPlayer: () -> Unit = {
        showFullPlayer = false
        showDefaultComments = false
    }
    // Screens above the shell stop short of the bar's mini player instead of drawing their own.
    val overlayChromeHeight = if (miniPlayerActive && !showFullPlayer && !showLastFmConnect && !showPlayerLook) {
        miniPlayerBarHeight()
    } else {
        0.dp
    }

    val overlayScreens: @Composable () -> Unit = {
        AnimatedScreen(visible = showSettings) {
            FullScreenOverlay(
                title = "Settings",
                onBack = {
                    when {
                        // A settings sub-page sits above this page: collapse it instead of the page beneath it.
                        settingsSubpageOpen -> closeSettingsSubpages()
                        settingsSearchActive -> settingsSearchActive = false
                        selectedSettingsCategory != null -> closeSettingsCategory()
                        else -> showSettings = false
                    }
                },
                largeTitle = true,
                actions = {
                    if (selectedSettingsCategory == null) {
                        val searchLabel = if (settingsSearchActive) "Close settings search" else "Search settings"
                        InamiTooltip(searchLabel) {
                            IconButton(
                                onClick = { haptic.quickClick(); settingsSearchActive = !settingsSearchActive },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = if (settingsSearchActive) Icons.Filled.Close else Icons.Filled.Search,
                                    contentDescription = searchLabel,
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                val openCategory: (SettingsCategory, String?) -> Unit = { category, targetSettingId ->
                    selectedSettingsCategory?.let { current ->
                        settingsCategoryTrail = settingsCategoryTrail + "${current.name}|${selectedSettingsTargetId.orEmpty()}"
                    }
                    selectedSettingsCategory = category
                    selectedSettingsTargetId = targetSettingId
                }
                SettingsRoute(
                    onConnectAccount = { openCategory(it.settingsCategory, null) },
                    contentPadding = padding,
                    searchActive = settingsSearchActive,
                    onSearchActiveChange = { settingsSearchActive = it },
                    selectedCategory = selectedSettingsCategory,
                    selectedSettingId = selectedSettingsTargetId,
                    onOpenCategory = openCategory,
                    onSelectCategory = { category, targetSettingId ->
                        settingsCategoryTrail = emptyList()
                        selectedSettingsCategory = category
                        selectedSettingsTargetId = targetSettingId
                    },
                    onNavigateUp = ::closeSettingsCategory,
                )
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

        AnimatedScreen(visible = showStorage) {
            BackHandler { showStorage = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                StorageRoute(
                    onNavigateUp = { showStorage = false },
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

        AnimatedScreen(visible = showDeviceCapabilities) {
            BackHandler { showDeviceCapabilities = false }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                DeviceCapabilitiesRoute(
                    onNavigateUp = { showDeviceCapabilities = false },
                    onOpenExternalAudio = {
                        showDeviceCapabilities = false
                        settingsCategoryTrail = emptyList()
                        selectedSettingsCategory = SettingsCategory.EXTERNAL_AUDIO
                        selectedSettingsTargetId = null
                        showSettings = true
                    },
                )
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
            FullScreenOverlay(title = "Notifications", onBack = { showNotificationStyle = false }) { padding ->
                NotificationStyleRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showLyricsAppearance) {
            FullScreenOverlay(title = "Lyrics look", onBack = { showLyricsAppearance = false }) { padding ->
                LyricsAppearanceRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showPlayerLook) {
            var simpleLook by rememberSaveable { mutableStateOf(false) }
            FullScreenOverlay(
                title = "Player look",
                onBack = {
                    if (simpleLook) simpleLook = false else showPlayerLook = false
                },
                showTopBar = !simpleLook,
            ) { padding ->
                PlayerLookRoute(
                    contentPadding = padding,
                    onSimpleModeChange = { simpleLook = it },
                    onDone = { showPlayerLook = false },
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

        AnimatedScreen(visible = showAudioIndex) {
            FullScreenOverlay(title = "Audio analysis", onBack = { showAudioIndex = false }) { padding ->
                AudioIndexRoute(contentPadding = padding)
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
            FullScreenOverlay(title = "Listening stats", onBack = { showTelemetry = false }) { padding ->
                TelemetryRoute(contentPadding = padding)
            }
        }

        if (BuildConfig.DEBUG || TestersBuild.enabled) AnimatedScreen(visible = showDebug) {
            FullScreenOverlay(title = "Debug", onBack = { showDebug = false }) { padding ->
                DebugRoute(contentPadding = padding)
            }
        }

        if (TestersBuild.enabled) AnimatedScreen(visible = showPerfLab) {
            FullScreenOverlay(title = "Performance lab", onBack = { showPerfLab = false }) { padding ->
                PerfLabRoute(contentPadding = padding)
            }
        }

        AnimatedScreen(visible = showDownloads) {
            BackHandler { closeDownloads() }
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                DownloadsScreen(
                    onNavigateUp = closeDownloads,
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

    val openArtistByName: (String) -> Unit = remember(backStack) { { name -> backStack.add(artistByName(name)) } }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalOpenProviderRoute provides openProviderRoute,
            LocalSettingsLinks provides settingsLinks,
            LocalOpenArtistByName provides openArtistByName,
            LocalPlayerSharedTransition provides if (inWindowPlayer) {
                PlayerSharedTransition(scope = this, expanded = showFullPlayer)
            } else {
                null
            },
        ) {
            shellContent()
            CompositionLocalProvider(LocalPlayerSharedTransition provides null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = overlayChromeHeight)
                        .consumeWindowInsets(PaddingValues(bottom = overlayChromeHeight)),
                ) {
                    AnimatedScreen(visible = showSearch) {
                        BackHandler { closeSearch() }
                        // Filter tab, open versions and scroll position survive closing search, like its results.
                        searchStateHolder.SaveableStateProvider(SEARCH_STATE_KEY) {
                            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                                Scaffold(
                                    topBar = {
                                        TopAppBar(
                                            title = { Text("Search") },
                                            navigationIcon = {
                                                InamiTooltip("Back") {
                                                    IconButton(onClick = { closeSearch() }, shapes = IconButtonDefaults.shapes()) {
                                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                                    }
                                                }
                                            },
                                        )
                                    },
                                ) { padding ->
                                    StreamingScreen(
                                        modifier = Modifier.fillMaxSize().padding(padding),
                                        onOpenArtist = { artist ->
                                            openFromSearch(ArtistDetail(artist.sourceId, artist.name, artist.imageUrl))
                                        },
                                        onOpenPlaylist = { playlist ->
                                            openFromSearch(
                                                OnlinePlaylistDetail(
                                                    playlist.id,
                                                    playlist.title,
                                                    playlist.thumbnailUrl,
                                                    playlist.trackCount,
                                                ),
                                            )
                                        },
                                        onOpenPlaylistLink = { link -> openFromSearch(link.toNavKey()) },
                                        onOpenDownloads = openDownloads,
                                        trackOptionsSheet = { options ->
                                            SearchTrackOptionsSheet(options) { name ->
                                                openFromSearch(ArtistDetail(artistId = "lastfm:$name", artistName = name))
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    overlayScreens()
                }
            }
            if (inWindowPlayer) {
                ExpandedPlayerOverlay(
                    visible = showFullPlayer,
                    onDismiss = closeInWindowPlayer,
                    collapsedHeight = miniPlayerBarHeight(),
                    theme = { themed ->
                        val schemes by albumColorViewModel.playerSchemes.collectAsStateWithLifecycle()
                        PlayerArtworkTheme(schemes = schemes, content = themed)
                    },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        defaultPlayerContent(closeInWindowPlayer)
                        if (settings.playerShowDragHandle) {
                            PlayerSheetPill(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        }
                        PlayerFreshMixChip(playerBarViewModel, showFreshMixPicker, openFreshMixPicker)
                    }
                }
            }
        }
    }

    if (showFullPlayer && !vendorPlayer && settings.playerFloatingCard) {
        FloatingPlayerCard(
            hidden = playerCardHidden,
            onHidden = { playerCardHidden = true },
            onReopenAfterHidden = { playerCardHidden = false },
            expandedContent = {
                Box(Modifier.fillMaxSize()) {
                    defaultPlayerContent { showFullPlayer = false; playerCardHidden = false }
                    PlayerFreshMixChip(playerBarViewModel, showFreshMixPicker || playerCardHidden, openFreshMixPicker)
                }
            },
            miniContent = {
                ShellMiniPlayer(
                    viewModel = playerBarViewModel,
                    onClick = {},
                    showSkipButton = settings.miniPlayerSkipButton,
                    playButtonFilled = settings.miniPlayerPlayButtonFilled,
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
        VendorPlayerTheme(settings) {
        ModalBottomSheet(
            onDismissRequest = { showFullPlayer = false },
            sheetState = playerSheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            contentWindowInsets = { WindowInsets(0) },
            dragHandle = null,
            sheetMaxWidth = if (isLandscape) Dp.Unspecified else BottomSheetDefaults.SheetMaxWidth,
            shape = if (isLandscape) {
                RectangleShape
            } else {
                partTopShape(CornerPart.SHEET, 16.dp)
            },
        ) {
            PlayerArtistLinks(onOpenArtist = { name -> closePlayer(); openFromPlayer(artistByName(name)) }) {
            when (settings.uiPreset) {
                UiPreset.DEFAULT -> Box(Modifier.fillMaxSize()) {
                    defaultPlayerContent(closePlayer)
                    if (settings.playerShowDragHandle) {
                        PlayerSheetPill(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
                UiPreset.CLASSIC -> ClassicPlayerSheet(
                    onClose = closePlayer,
                    modifier = Modifier.fillMaxSize(),
                    style = settings.classicPlayerStyle,
                    online = !settings.networking.isOffline,
                    progressBarStyle = settings.progressBarStyle,
                    progressBarStateStyles = settings.progressBarStateStyles,
                    fluidProgressEnabled = settings.fluidProgressEnabled,
                    showLike = settings.playerShowLike,
                    showComments = settings.playerCommentButtonEnabled,
                    autoLoadComments = settings.networking.fetchesCommentsAhead,
                    allowManualCommentFetch = !settings.networking.isOffline,
                    showCommentProfilePictures = settings.networking.showsCommentPictures,
                    showShare = settings.playerShowShare,
                    showDownload = settings.playerShowDownload,
                    showShuffle = settings.playerShowShuffle,
                    showRepeat = settings.playerShowRepeat,
                    showLyrics = settings.playerShowLyrics,
                    showQueue = settings.playerTopShowQueue,
                )
                UiPreset.DISCOD -> DiscodPlayerSheet(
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
                    shrinkCoverOnPause = settings.discodShrinkCoverOnPause,
                    onOpenEqualizer = {
                        closePlayer()
                        showEqualizer = true
                    },
                )
            }
            PlayerFreshMixChip(playerBarViewModel, showFreshMixPicker, openFreshMixPicker)
            }
        }
        }
    }

    if (showFreshMixPicker) {
        FreshMixPickerSheet(onDismiss = { showFreshMixPicker = false })
    }

    if (showFullPlayer && showDefaultComments && !vendorPlayer) {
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
            shape = partTopShape(CornerPart.SHEET, 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            DefaultCommentsOverlay(
                onBack = closeComments,
                allowNetworkFetch = !settings.networking.isOffline,
                showProfilePictures = settings.networking.showsCommentPictures,
            )
        }
    }

    LocalProviders.current.uis.forEach { it.Overlay() }

    BackgroundActivityHost(
        style = settings.activityIndicatorStyle,
        miniPlayerActive = miniPlayerActive,
        hidden = showFullPlayer,
        navBarCovered = shellChromeCovered,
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
                            ActivityKind.LYRICS_INDEX -> SettingsCategoryDetail(SettingsCategory.LYRICS)
                            ActivityKind.LAST_FM -> SettingsCategoryDetail(SettingsCategory.LAST_FM)
                            ActivityKind.METADATA_APPLY -> SongInfoPage(SongInfoDestination.FILES)
                            else -> SettingsCategoryDetail(SettingsCategory.METADATA)
                        },
                    )
                }
            }
        },
        accessory = { placement, menuOpen ->
            val freshMixPrompt by playerBarViewModel.freshMixPrompt.collectAsStateWithLifecycle()
            FreshMixChip(
                prompt = freshMixPrompt,
                hidden = showFullPlayer || menuOpen || showFreshMixPicker,
                onOpenPicker = openFreshMixPicker,
                onDismiss = playerBarViewModel::dismissFreshMix,
                modifier = placement,
            )
            if (postFrameWorkReady) {
                val hintsFit = !showFullPlayer && !menuOpen && !showFreshMixPicker && !shellChromeCovered &&
                    freshMixPrompt == FreshMixPrompt.Hidden && backStack.currentTop == backStack.topLevelRoute
                CoversHint(
                    quiet = hintsFit && !LocalBackendUiPolicy.current.remote,
                    onChooseSources = {
                        haptic.screenTransition()
                        backStack.add(SongInfoPage(SongInfoDestination.COVERS))
                    },
                    modifier = placement,
                )
                HabitQuickAction(
                    hidden = showFullPlayer || menuOpen || showFreshMixPicker || shellChromeCovered ||
                        freshMixPrompt != FreshMixPrompt.Hidden || backStack.currentTop != backStack.topLevelRoute,
                    onOpenPlaylist = { id ->
                        haptic.screenTransition()
                        backStack.add(PlaylistDetail(id))
                    },
                    modifier = placement,
                )
            }
        },
    )

    ResolvePickerHost()

    if (postFrameWorkReady) {
        NewsSheetHost(
            quiet = !showFullPlayer && !shellChromeCovered && notificationAction == null && !showProfileSheet &&
                !showFreshMixPicker && !showPlayerSongOptions && backStack.currentTop == backStack.topLevelRoute,
            onOpenPlace = { place ->
                haptic.screenTransition()
                backStack.add(SettingsCategoryDetail(place.category, place.settingId))
            },
            onSetUp = { question ->
                haptic.screenTransition()
                backStack.add(
                    when (question) {
                        is HardwareQuestion.UsbDac -> SettingsCategoryDetail(SettingsCategory.EXTERNAL_AUDIO)
                        is HardwareQuestion.GalaxyBuds -> HeadGestures()
                    },
                )
            },
        )
    }
}

/** The artist page finds the library's artist by this name itself and shows online songs when there is none. */
private fun artistByName(name: String) = ArtistDetail(artistId = "lastfm:$name", artistName = name)

/** Lets the artist line of the player inside open its artist, asking which one when the credit names several. */
@Composable
private fun PlayerArtistLinks(onOpenArtist: (String) -> Unit, content: @Composable BoxScope.() -> Unit) {
    val opener = rememberArtistCreditOpener(onOpenArtist)
    val openCredit: (String) -> Unit = remember(opener) { opener::open }
    CompositionLocalProvider(LocalPlayerArtistOpener provides openCredit) {
        Box(Modifier.fillMaxSize(), content = content)
    }
    ArtistPickerHost(opener)
}

@Composable
private fun BoxScope.PlayerFreshMixChip(viewModel: PlayerBarViewModel, hidden: Boolean, onOpenPicker: () -> Unit) {
    val prompt by viewModel.freshMixPrompt.collectAsStateWithLifecycle()
    FreshMixChip(
        prompt = prompt,
        hidden = hidden,
        onOpenPicker = onOpenPicker,
        onDismiss = viewModel::dismissFreshMix,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .abovePlayerArtwork()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
    )
}

@Composable
private fun PlayerSheetPill(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 8.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(cardShapes.extraSmall)
            .background(color),
    )
}

@Composable
private fun ShellMiniPlayer(
    viewModel: PlayerBarViewModel,
    onClick: () -> Unit,
    includeNavigationBarInset: Boolean = true,
    reportBounds: Boolean = true,
    transparent: Boolean = false,
    showSkipButton: Boolean = true,
    playButtonFilled: Boolean = true,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val livePosition = viewModel.positionState.collectAsStateWithLifecycle()
    Box(Modifier.testTag(MINI_PLAYER_TEST_TAG).reportMiniPlayerBounds(LocalMiniPlayerAnchor.current.takeIf { reportBounds })) {
        MiniPlayerBar(
            state = state,
            onPlayPause = viewModel::playPause,
            onSkipNext = viewModel::skipNext,
            onSkipPrevious = viewModel::skipPrevious,
            onRetry = viewModel::retryCurrent,
            onClick = onClick,
            livePosition = livePosition,
            includeNavigationBarInset = includeNavigationBarInset,
            containerColor = if (transparent) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            showSkipButton = showSkipButton,
            playButtonFilled = playButtonFilled,
        )
    }
}

const val MINI_PLAYER_TEST_TAG = "mini_player"

internal val LocalOverlayBottomClearance = compositionLocalOf { 0.dp }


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
    showTopBar: Boolean = true,
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val backPreview = rememberPredictiveBack(onBack = onBack)
    val collapse = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Surface(modifier = Modifier.fillMaxSize().predictiveBack(backPreview), color = MaterialTheme.colorScheme.surface) {
        Scaffold(
            modifier = if (largeTitle) Modifier.nestedScroll(collapse.nestedScrollConnection) else Modifier,
            topBar = {
                if (showTopBar) TopBarContent(
                    title = title,
                    onBack = onBack,
                    centeredTitle = centeredTitle,
                    largeTitle = largeTitle,
                    collapse = collapse,
                    actions = actions,
                )
            },
        ) { padding ->
            content(padding)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBarContent(
    title: String,
    onBack: () -> Unit,
    centeredTitle: Boolean,
    largeTitle: Boolean,
    collapse: TopAppBarScrollBehavior,
    actions: @Composable () -> Unit,
) {
                val navIcon: @Composable () -> Unit = {
                    InamiTooltip("Back") {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
                if (largeTitle) {
                    LargeFlexibleTopAppBar(
                        title = { Text(title) },
                        navigationIcon = navIcon,
                        actions = { actions() },
                        scrollBehavior = collapse,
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
}

private const val WIDGET_PLAYER_WAIT_MS = 4_000L
private const val SETTINGS_RETURN_COVER_MS = 320L

private const val SEARCH_STATE_KEY = "search"
