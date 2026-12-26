package com.tanos.inami.feature.shell

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.ambience.AmbienceIntents
import com.tanos.inami.data.ACTION_OPEN_DOWNLOADS
import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.data.PluginLinkInbox
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.metadata.BatchMetadataWorker
import com.tanos.inami.data.work.BackupReminder
import com.tanos.inami.data.work.FileWriteWorker
import com.tanos.inami.data.work.TranslationBatchWorker
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.LocalCoversWait
import com.tanos.inami.designsystem.component.LocalMiniPlayerStretch
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.designsystem.component.LocalPlayerSharedTransition
import com.tanos.inami.designsystem.component.MiniPlayerStretchState
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.PlayerArtworkTheme
import com.tanos.inami.designsystem.component.PlayerSharedTransition
import com.tanos.inami.designsystem.component.ProfileSheetContent
import com.tanos.inami.designsystem.component.makeWayForMiniPlayer
import com.tanos.inami.designsystem.component.miniPlayerBarHeight
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.library.browse.LocalOpenArtistByName
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.feature.shell.activity.LocalMiniPlayerAnchor
import com.tanos.inami.feature.shell.activity.MiniPlayerAnchor
import com.tanos.inami.feature.shell.freshmix.FreshMixPickerSheet
import com.tanos.inami.feature.shell.nav.MusicInsight
import com.tanos.inami.feature.shell.nav.PlayerLook
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.nav.SongInfoPage
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.TranslationProgress
import com.tanos.inami.feature.shell.nav.keyId
import com.tanos.inami.feature.shell.nav.rememberTopLevelBackStack
import com.tanos.inami.feature.shell.nav.resolveKey
import com.tanos.inami.feature.shell.nav.topNavRoutes
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.shell.profile.lastFmProfileUrl
import com.tanos.inami.feature.shell.settings.LASTFM_KEY_TARGET
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.feature.shell.shells.TopNavShell
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.widget.WidgetIntents
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.UiPreset
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.ACTION_OPEN_ROUTE_PREFIX
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.remote.android.RemoteHostService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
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
    val pages = rememberShellPages()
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

    val openFreshMixPicker: () -> Unit = { pages.showFreshMixPicker = true }
    val searchStateHolder = rememberSaveableStateHolder()
    var seenDownloadIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val hasUnseenDownloads = containsUnseenDownloads(activeDownloadIds, seenDownloadIds)

    val lastFmConnectViewModel: LastFmConnectViewModel? =
        if (pages.showLastFmConnect) hiltViewModel() else null
    val dismissLastFmConnect: () -> Unit = { pages.showLastFmConnect = false }
    val cancelAndCloseLastFm: () -> Unit = {
        lastFmConnectViewModel?.cancelConnection()
        dismissLastFmConnect()
    }

    fun closeSubpages() {
        lastFmConnectViewModel?.cancelConnection()
        pages.closeSubpages()
    }

    fun closeOverlays() {
        closeSubpages()
        pages.showSettings = false
        pages.showSearch = false
    }

    val freshMixSurfaceVisible = !pages.showFreshMixPicker && !pages.showPlayerSongOptions && !pages.coverTabs &&
        (!pages.showFullPlayer || !pages.playerCardHidden)
    LaunchedEffect(freshMixSurfaceVisible) {
        playerBarViewModel.setFreshMixSurfaceVisible(freshMixSurfaceVisible)
    }

    // The tab that is already open is not a change, or rotating the phone would close the player.
    LaunchedEffect(backStack) {
        snapshotFlow { backStack.topLevelRoute }.drop(1).collect { pages.showFullPlayer = false }
    }

    LaunchedEffect(activeDownloadIds) {
        seenDownloadIds = retainActiveDownloadIds(seenDownloadIds, activeDownloadIds)
    }
    val openDownloads = {
        seenDownloadIds = markDownloadsSeen(seenDownloadIds, activeDownloadIds)
        closeOverlays()
        pages.showDownloads = true
    }
    val closeDownloads: () -> Unit = {
        pages.showDownloads = false
        if (pages.returnToSettingsAfterDownloads) {
            pages.returnToSettingsAfterDownloads = false
            pages.showSettings = true
        }
    }

    val closeSearch: () -> Unit = {
        pages.searchReturnTab = null
        pages.showSearch = false
    }
    fun openFromSearch(route: NavKey) {
        pages.searchReturnTab = keyId(backStack.topLevelRoute)
        pages.searchReturnDepth = backStack.currentTabDepth
        closeOverlays()
        haptic.screenTransition()
        backStack.add(route)
    }
    LaunchedEffect(backStack.currentTabDepth, backStack.topLevelRoute) {
        val origin = pages.searchReturnTab ?: return@LaunchedEffect
        if (backStack.currentTabDepth <= pages.searchReturnDepth && keyId(backStack.topLevelRoute) == origin) {
            pages.searchReturnTab = null
            pages.showSearch = true
        }
    }

    fun openFromSettings(route: NavKey) {
        pages.settingsReturnTab = keyId(backStack.topLevelRoute)
        pages.settingsReturnDepth = backStack.currentTabDepth
        closeOverlays()
        haptic.screenTransition()
        backStack.add(route)
    }
    val openProviderRouteState = rememberUpdatedState<(NavKey) -> Unit> { route ->
        if (route == PlayerLook) {
            pages.showPlayerLookModes = true
        } else if (pages.showSettings) {
            openFromSettings(route)
        } else {
            closeOverlays()
            pages.showFullPlayer = false
            haptic.screenTransition()
            backStack.add(route)
        }
    }
    val openProviderRoute: (NavKey) -> Unit = remember { { route -> openProviderRouteState.value(route) } }
    val openFeatureDestination by rememberUpdatedState<(SettingsCategory, String?) -> Unit> { category, targetId ->
        closeSubpages()
        when {
            pages.showSettings -> {
                haptic.screenTransition()
                pages.openSettingsCategory(category, targetId)
            }
            pages.showSearch -> openFromSearch(SettingsCategoryDetail(category, targetId))
            else -> {
                haptic.screenTransition()
                backStack.add(SettingsCategoryDetail(category, targetId))
            }
        }
    }
    val featureHealth = LocalFeatureHealth.current
    LaunchedEffect(featureHealth) {
        featureHealth.destinations.collect { destination ->
            // The player lies above every page.
            pages.showFullPlayer = false
            when (destination) {
                FeatureDestination.LAST_FM -> {
                    haptic.screenTransition()
                    pages.showLastFmConnect = true
                }
                FeatureDestination.YOUTUBE_MUSIC -> openFeatureDestination(SettingsCategory.YOUTUBE_MUSIC, null)
                FeatureDestination.SOULSEEK -> openFeatureDestination(SettingsCategory.SOULSEEK, null)
                FeatureDestination.AUDIO_OUTPUT -> openFeatureDestination(SettingsCategory.EXTERNAL_AUDIO, null)
                FeatureDestination.DATA_AND_OFFLINE -> openFeatureDestination(SettingsCategory.NETWORKING, null)
                FeatureDestination.LAST_FM_KEY -> openFeatureDestination(SettingsCategory.LAST_FM, LASTFM_KEY_TARGET)
            }
        }
    }
    val settingsLinks = rememberSettingsLinks(pages, openDownloads, openProviderRoute)
    LaunchedEffect(backStack.currentTabDepth, backStack.topLevelRoute) {
        val origin = pages.settingsReturnTab ?: return@LaunchedEffect
        when {
            keyId(backStack.topLevelRoute) != origin -> {
                pages.settingsReturnTab = null
                pages.selectedSettingsCategory = null
                pages.selectedSettingsTargetId = null
                pages.settingsCategoryTrail = emptyList()
            }
            backStack.currentTabDepth <= pages.settingsReturnDepth -> {
                pages.settingsReturnTab = null
                pages.showSettings = true
            }
        }
    }
    // Back from a screen opened out of Settings brings Settings in over that screen first and pops it underneath
    // once covered, so the tab root never flashes between them.
    val settingsReturnScope = rememberCoroutineScope()
    DisposableEffect(backStack) {
        val returnsToSettings = {
            val origin = pages.settingsReturnTab
            origin != null && !pages.showSettings && keyId(backStack.topLevelRoute) == origin &&
                backStack.currentTabDepth - 1 <= pages.settingsReturnDepth
        }
        backStack.interceptsBack = returnsToSettings
        backStack.backInterceptor = {
            val returning = returnsToSettings()
            if (returning) {
                pages.settingsReturnTab = null
                pages.showSettings = true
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

    LaunchedEffect(pages.showSettings) {
        if (pages.showSettings) {
            haptic.screenTransition()
            pages.showFullPlayer = false
        }
    }
    LaunchedEffect(pages.showSearch) {
        if (pages.showSearch) {
            haptic.screenTransition()
            pages.showFullPlayer = false
        }
    }
    LaunchedEffect(pages.showProfileSheet) {
        if (pages.showProfileSheet) {
            haptic.screenTransition()
            pages.showFullPlayer = false
        }
    }
    LaunchedEffect(pages.showLibrarySources) { if (pages.showLibrarySources) haptic.screenTransition() }
    LaunchedEffect(pages.showMetadataInspector) { if (pages.showMetadataInspector) haptic.screenTransition() }
    LaunchedEffect(pages.showRecyclingBin) { if (pages.showRecyclingBin) haptic.screenTransition() }

    RuntimePermissionOnboarding(
        playbackActive = miniPlayerActive,
        onAudioPermissionGranted = onAudioPermissionGranted,
        onChooseMusicFolder = { pages.showLibrarySources = true },
    )

    /** A notification leads to one page, whatever lies on top of the app right now. */
    fun openFromNotification(route: NavKey) {
        closeOverlays()
        pages.showFullPlayer = false
        pages.showProfileSheet = false
        pages.showFreshMixPicker = false
        if (backStack.currentTop != route) backStack.add(route)
    }
    val playerReady by rememberUpdatedState(miniPlayerActive)
    LaunchedEffect(notificationAction) {
        when (notificationAction) {
            BatchMetadataWorker.ACTION_OPEN_ENRICHMENT -> openFromNotification(SettingsCategoryDetail(SettingsCategory.METADATA))
            FileWriteWorker.ACTION_OPEN_FILE_WRITE -> openFromNotification(SongInfoPage(SongInfoDestination.FILES))
            RecyclingBinRepository.ACTION_OPEN_RECYCLE_BIN -> {
                closeOverlays()
                pages.showFullPlayer = false
                pages.showRecyclingBin = true
            }
            TranslationBatchWorker.ACTION_OPEN_PROGRESS -> openFromNotification(TranslationProgress)
            ACTION_OPEN_DOWNLOADS -> {
                pages.showFullPlayer = false
                openDownloads()
            }
            PluginLinkInbox.ACTION_OPEN_PLUGINS -> openFromNotification(SettingsCategoryDetail(SettingsCategory.PLUGINS))
            RemoteHostService.ACTION_OPEN_REMOTE -> openFromNotification(SettingsCategoryDetail(SettingsCategory.REMOTE))
            BackupReminder.ACTION_OPEN_BACKUP -> openFromNotification(SettingsCategoryDetail(SettingsCategory.BACKUP_SYNC))
            AmbienceIntents.ACTION_OPEN_AMBIENCE -> openFromNotification(SettingsCategoryDetail(SettingsCategory.AMBIENCE))
            LauncherShortcuts.ACTION_SEARCH -> {
                closeOverlays()
                pages.showFullPlayer = false
                pages.showSearch = true
            }
            LauncherShortcuts.ACTION_SHUFFLE_ALL -> libraryHandoffViewModel.shuffleAll()
            WidgetIntents.ACTION_OPEN_PLAYER -> {
                pages.showSettings = false
                val ready = withTimeoutOrNull(WIDGET_PLAYER_WAIT_MS) { snapshotFlow { playerReady }.first { it } }
                if (ready == true) {
                    haptic.playerOpen()
                    pages.showFullPlayer = true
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

    TrackShellUse(pages, backStack, ready = postFrameWorkReady)
    LaunchedEffect(pages.showSettings) {
        if (!pages.showSettings && pages.settingsReturnTab == null) {
            pages.settingsSearchActive = false
            pages.selectedSettingsCategory = null
            pages.selectedSettingsTargetId = null
            pages.settingsCategoryTrail = emptyList()
        }
    }
    // An offer shown over the full player is seen; swiping the player away must not pop the same
    LaunchedEffect(Unit) {
        var seenOverPlayer = false
        snapshotFlow {
            Triple(
                pages.showFullPlayer,
                pages.showFreshMixPicker,
                playerBarViewModel.freshMixPrompt.value,
            )
        }.collect { (open, pickerOpen, prompt) ->
            val overPlayer = open && !pickerOpen && !pages.playerCardHidden &&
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
        pages.showFullPlayer = true
    }

    val shellContent: @Composable () -> Unit = {
        TopNavShell(
            backStack = backStack,
            avatarUrl = profileState.avatarUrl,
            onOpenProfile = { pages.showProfileSheet = true },
            profileBadgeCount = LocalProviders.current.uis.sumOf { it.profileBadgeCount() },
            modifier = modifier.fillMaxSize(),
            tabs = tabs,
            showProfileAction = showProfileAction,
            animationSpeed = settings.animationSpeed,
            tabIndicatorStyle = settings.tabIndicatorStyle,
            navRailSide = settings.navRailSide,
            onOpenSettings = { pages.showSettings = true },
            showDownloadsAction = hasUnseenDownloads && LocalProviders.current.supports(ProviderCapability.DOWNLOAD),
            onOpenDownloads = openDownloads,
            onOpenSearch = { pages.showSearch = true },
            miniPlayerActive = miniPlayerActive && !pages.showLastFmConnect && !pages.showPlayerLook,
            chromeCovered = pages.coverTabs,
            navMode = settings.navMode,
            bottomBarStyle = settings.bottomBarStyle,
            bottomBarLabels = settings.bottomBarLabels,
            bottomBarAlbumBackdrop = settings.bottomBarAlbumBackdrop,
            miniPlayer = { includeNavigationBarInset, transparent ->
                if (!pages.showLastFmConnect && !pages.showPlayerLook) {
                    ShellMiniPlayer(
                        viewModel = playerBarViewModel,
                        onClick = openFullPlayer,
                        includeNavigationBarInset = includeNavigationBarInset,
                        reportBounds = !pages.coverTabs,
                        transparent = transparent,
                        showSkipButton = settings.miniPlayerSkipButton,
                        playButtonFilled = settings.miniPlayerPlayButtonFilled,
                    )
                }
            },
        )
    }

    // After a restart the open sheet waits for the stored account.
    if (pages.showProfileSheet && showProfileAction) {
        ModalBottomSheet(
            onDismissRequest = { pages.showProfileSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            ProfileSheetContent(
                state = profileState,
                modifier = Modifier.verticalScroll(rememberScrollState()),
                additionalContent = {
                    LocalProviders.current.uis.forEach { ui ->
                        ui.ProfileSection { route ->
                            pages.showProfileSheet = false
                            openProviderRoute(route)
                        }
                    }
                },
                lastFmEnabled = settings.networking.lastFmTrackingEnabled,
                onOpenLastFm = {
                    lastFmProfileUrl(profileState.username)?.let { url ->
                        pages.showProfileSheet = false
                        uriHandler.openUri(url)
                    }
                },
                onOpenInsights = {
                    pages.showProfileSheet = false
                    openProviderRoute(MusicInsight)
                },
                onConfigure = {
                    pages.showProfileSheet = false
                    pages.showSettings = true
                },
            )
        }
    }

    // The player can sit above search or settings, which would hide a page opened behind them.
    fun openFromPlayer(route: NavKey) {
        when {
            pages.showSettings -> openFromSettings(route)
            pages.showSearch -> openFromSearch(route)
            else -> {
                closeSubpages()
                haptic.screenTransition()
                backStack.add(route)
            }
        }
    }
    val defaultPlayerContent: @Composable (onBack: () -> Unit) -> Unit = { onBack ->
        DefaultPlayer(settings, pages, playerBarViewModel, onBack = onBack, onOpen = ::openFromPlayer)
    }

    val vendorPlayer = settings.uiPreset != UiPreset.DEFAULT
    val inWindowPlayer = !vendorPlayer && !settings.playerFloatingCard
    val albumColorViewModel: AlbumColorViewModel = hiltViewModel()
    val closeInWindowPlayer: () -> Unit = {
        pages.showFullPlayer = false
        pages.showDefaultComments = false
    }
    // Screens above the shell stop short of the bar's mini player instead of drawing their own.
    val overlayChromeHeight = if (miniPlayerActive && !pages.showFullPlayer && !pages.showLastFmConnect && !pages.showPlayerLook) {
        miniPlayerBarHeight()
    } else {
        0.dp
    }

    val openArtistByName: (String) -> Unit = remember(backStack) { { name -> backStack.add(artistByName(name)) } }
    val miniPlayerStretch = remember { MiniPlayerStretchState() }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalOpenProviderRoute provides openProviderRoute,
            LocalSettingsLinks provides settingsLinks,
            LocalOpenArtistByName provides openArtistByName,
            LocalMiniPlayerStretch provides miniPlayerStretch,
            LocalPlayerSharedTransition provides if (inWindowPlayer) {
                PlayerSharedTransition(scope = this, expanded = pages.showFullPlayer)
            } else {
                null
            },
        ) {
            shellContent()
            CompositionLocalProvider(LocalPlayerSharedTransition provides null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .makeWayForMiniPlayer(miniPlayerStretch)
                        .padding(bottom = overlayChromeHeight)
                        .consumeWindowInsets(PaddingValues(bottom = overlayChromeHeight)),
                ) {
                    AnimatedScreen(visible = pages.showSearch) {
                        ShellSearchPage(
                            stateHolder = searchStateHolder,
                            onClose = closeSearch,
                            onOpen = ::openFromSearch,
                            onOpenDownloads = openDownloads,
                        )
                    }
                    ShellOverlayPages(
                        pages = pages,
                        downloadsViewModel = downloadsViewModel,
                        lastFmConnectViewModel = lastFmConnectViewModel,
                        onCloseDownloads = closeDownloads,
                        onCancelLastFm = cancelAndCloseLastFm,
                    )
                }
            }
            if (inWindowPlayer) {
                ExpandedPlayerOverlay(
                    visible = pages.showFullPlayer,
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
                        PlayerFreshMixChip(playerBarViewModel, pages.showFreshMixPicker, openFreshMixPicker)
                    }
                }
            }
        }
    }

    if (pages.showFullPlayer && !vendorPlayer && settings.playerFloatingCard) {
        FloatingPlayerCard(
            hidden = pages.playerCardHidden,
            onHidden = { pages.playerCardHidden = true },
            onReopenAfterHidden = { pages.playerCardHidden = false },
            expandedContent = {
                Box(Modifier.fillMaxSize()) {
                    defaultPlayerContent { pages.showFullPlayer = false; pages.playerCardHidden = false }
                    PlayerFreshMixChip(playerBarViewModel, pages.showFreshMixPicker || pages.playerCardHidden, openFreshMixPicker)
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
    } else if (pages.showFullPlayer && !inWindowPlayer) {
        VendorPlayerSheet(settings, pages, playerBarViewModel, onOpen = ::openFromPlayer, defaultPlayer = defaultPlayerContent)
    }

    if (pages.showFreshMixPicker) {
        FreshMixPickerSheet(onDismiss = { pages.showFreshMixPicker = false })
    }

    if (pages.showFullPlayer && pages.showDefaultComments && !vendorPlayer) {
        PlayerCommentsSheet(settings, pages)
    }

    LocalProviders.current.uis.forEach { it.Overlay() }

    ShellNotices(
        settings = settings,
        pages = pages,
        backStack = backStack,
        playerBarViewModel = playerBarViewModel,
        miniPlayerActive = miniPlayerActive,
        ready = postFrameWorkReady,
        fromNotification = notificationAction != null,
        onOpenDownloads = openDownloads,
        onCloseOverlays = ::closeOverlays,
    )
}

private const val WIDGET_PLAYER_WAIT_MS = 4_000L

private const val SETTINGS_RETURN_COVER_MS = 320L
