package com.tanos.inami.feature.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.feature.streaming.search.SearchViewModel
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.predictiveBack
import com.tanos.inami.designsystem.component.rememberPredictiveBack
import com.tanos.inami.feature.library.picker.FolderPickerScreen
import com.tanos.inami.feature.profile.screen.LastFmConnectScreen
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel
import com.tanos.inami.feature.shell.device.DeviceCapabilitiesRoute
import com.tanos.inami.feature.shell.headgestures.HeadGesturesRoute
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.DetachBackHandlersWhile
import com.tanos.inami.feature.shell.nav.Lyrics
import com.tanos.inami.feature.shell.nav.OnlinePlaylistDetail
import com.tanos.inami.feature.shell.nav.passTouchesThroughWhile
import com.tanos.inami.feature.shell.nav.toNavKey
import com.tanos.inami.feature.shell.perflab.PerfLabRoute
import com.tanos.inami.feature.shell.settings.AudioIndexRoute
import com.tanos.inami.feature.shell.settings.BpmPredictorRoute
import com.tanos.inami.feature.shell.settings.DebugRoute
import com.tanos.inami.feature.shell.settings.FloatingLyricsCustomizerRoute
import com.tanos.inami.feature.shell.settings.LogViewerPage
import com.tanos.inami.feature.shell.settings.LyricsAppearanceRoute
import com.tanos.inami.feature.shell.settings.MetadataInspectorScreen
import com.tanos.inami.feature.shell.settings.NotificationStyleRoute
import com.tanos.inami.feature.shell.settings.PlayerLookModeSheet
import com.tanos.inami.feature.shell.settings.PlayerLookRoute
import com.tanos.inami.feature.shell.settings.ProgressBarStyleRoute
import com.tanos.inami.feature.shell.settings.RecommendationAnalysisRoute
import com.tanos.inami.feature.shell.settings.RecyclingBinScreen
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsRoute
import com.tanos.inami.feature.shell.settings.TelemetryRoute
import com.tanos.inami.feature.shell.settings.equalizer.EqualizerRoute
import com.tanos.inami.feature.shell.settings.settingsCategory
import com.tanos.inami.feature.shell.storage.StorageRoute
import com.tanos.inami.feature.streaming.StreamingScreen
import com.tanos.inami.feature.streaming.download.DownloadsScreen
import com.tanos.inami.feature.streaming.download.DownloadsViewModel

/** Every page that opens above the tabs, except search and the player. */
@Composable
internal fun ShellOverlayPages(
    pages: ShellPages,
    downloadsViewModel: DownloadsViewModel?,
    lastFmConnectViewModel: LastFmConnectViewModel?,
    onCloseDownloads: () -> Unit,
    onCancelLastFm: () -> Unit,
) {
    val haptic = LocalHapticController.current
    AnimatedScreen(
        visible = pages.showSettings,
        leaving = pages.handingOver,
        onCoversChange = { pages.settingsCovers = it },
    ) {
        FullScreenOverlay(
            title = "Settings",
            onBack = {
                when {
                    // A settings sub-page sits above this page: collapse it instead of the page beneath it.
                    pages.settingsSubpageOpen -> pages.closeSettingsSubpages()
                    pages.settingsSearchActive -> pages.settingsSearchActive = false
                    pages.selectedSettingsCategory != null -> pages.closeSettingsCategory()
                    else -> pages.showSettings = false
                }
            },
            largeTitle = true,
            actions = {
                if (pages.selectedSettingsCategory == null) {
                    val searchLabel = if (pages.settingsSearchActive) "Close settings search" else "Search settings"
                    InamiTooltip(searchLabel) {
                        IconButton(
                            onClick = { haptic.quickClick(); pages.settingsSearchActive = !pages.settingsSearchActive },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = if (pages.settingsSearchActive) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = searchLabel,
                            )
                        }
                    }
                }
            },
        ) { padding ->
            SettingsRoute(
                onConnectAccount = { pages.openSettingsCategory(it.settingsCategory, null) },
                contentPadding = padding,
                searchActive = pages.settingsSearchActive,
                onSearchActiveChange = { pages.settingsSearchActive = it },
                selectedCategory = pages.selectedSettingsCategory,
                selectedSettingId = pages.selectedSettingsTargetId,
                onOpenCategory = pages::openSettingsCategory,
                onSelectCategory = { category, targetSettingId ->
                    pages.settingsCategoryTrail = emptyList()
                    pages.selectedSettingsCategory = category
                    pages.selectedSettingsTargetId = targetSettingId
                },
                onNavigateUp = pages::closeSettingsCategory,
            )
        }
    }

    AnimatedScreen(visible = pages.showFloatingLyricsCustomizer) {
        FullScreenOverlay(
            title = "Customize floating lyrics",
            onBack = { pages.showFloatingLyricsCustomizer = false },
        ) { padding ->
            FloatingLyricsCustomizerRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showMetadataInspector) {
        BackHandler { pages.showMetadataInspector = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            MetadataInspectorScreen(onNavigateUp = { pages.showMetadataInspector = false })
        }
    }

    AnimatedScreen(visible = pages.showHeadGestures) {
        BackHandler { pages.showHeadGestures = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            HeadGesturesRoute(onNavigateUp = { pages.showHeadGestures = false }, targetSettingId = pages.headGesturesTarget)
        }
    }

    AnimatedScreen(visible = pages.showEqualizer) {
        BackHandler { pages.showEqualizer = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            EqualizerRoute(onNavigateUp = { pages.showEqualizer = false })
        }
    }

    AnimatedScreen(visible = pages.showStorage) {
        BackHandler { pages.showStorage = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            StorageRoute(
                onNavigateUp = { pages.showStorage = false },
                onOpenRecyclingBin = { pages.showRecyclingBin = true },
            )
        }
    }

    AnimatedScreen(visible = pages.showRecyclingBin) {
        BackHandler { pages.showRecyclingBin = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            RecyclingBinScreen(onNavigateUp = { pages.showRecyclingBin = false })
        }
    }

    AnimatedScreen(visible = pages.showDeviceCapabilities) {
        BackHandler { pages.showDeviceCapabilities = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            DeviceCapabilitiesRoute(
                onNavigateUp = { pages.showDeviceCapabilities = false },
                onOpenExternalAudio = {
                    pages.showDeviceCapabilities = false
                    pages.settingsCategoryTrail = emptyList()
                    pages.selectedSettingsCategory = SettingsCategory.EXTERNAL_AUDIO
                    pages.selectedSettingsTargetId = null
                    pages.showSettings = true
                },
            )
        }
    }

    AnimatedScreen(visible = pages.showProgressStyles) {
        FullScreenOverlay(title = "Progress bar style", onBack = {
            pages.showProgressStyles = false
            if (pages.returnToPlayerLook) pages.showPlayerLook = true
            pages.returnToPlayerLook = false
        }) { padding ->
            ProgressBarStyleRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showNotificationStyle) {
        FullScreenOverlay(title = "Notifications", onBack = { pages.showNotificationStyle = false }) { padding ->
            NotificationStyleRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showLyricsAppearance) {
        FullScreenOverlay(title = "Lyrics look", onBack = { pages.showLyricsAppearance = false }) { padding ->
            LyricsAppearanceRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showPlayerLook) {
        // The other editor was opened from this one, so back leads there first.
        val back = {
            if (pages.playerLookAdvanced != pages.playerLookOpenedAdvanced) {
                pages.playerLookAdvanced = pages.playerLookOpenedAdvanced
            } else {
                pages.showPlayerLook = false
            }
        }
        FullScreenOverlay(
            title = "Player look",
            onBack = back,
            showTopBar = pages.playerLookAdvanced,
        ) { padding ->
            PlayerLookRoute(
                advanced = pages.playerLookAdvanced,
                onAdvancedChange = { pages.playerLookAdvanced = it },
                onBack = back,
                onClose = { pages.showPlayerLook = false },
                contentPadding = padding,
                onOpenProgressStyles = {
                    pages.showPlayerLook = false
                    pages.returnToPlayerLook = true
                    pages.showProgressStyles = true
                },
            )
        }
    }

    if (pages.showPlayerLookModes) {
        PlayerLookModeSheet(
            onChoose = { advanced ->
                pages.playerLookAdvanced = advanced
                pages.playerLookOpenedAdvanced = advanced
                pages.showPlayerLook = true
            },
            onDismiss = { pages.showPlayerLookModes = false },
        )
    }

    AnimatedScreen(visible = pages.showLogs) {
        LogViewerPage(onBack = { pages.showLogs = false })
    }

    AnimatedScreen(visible = pages.showBpmPredictor) {
        FullScreenOverlay(title = "BPM predictor", onBack = { pages.showBpmPredictor = false }) { padding ->
            BpmPredictorRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showAudioIndex) {
        FullScreenOverlay(title = "Audio analysis", onBack = { pages.showAudioIndex = false }) { padding ->
            AudioIndexRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showRecommendationAnalysis) {
        FullScreenOverlay(
            title = "Recommendation analysis",
            onBack = { pages.showRecommendationAnalysis = false },
        ) { padding ->
            RecommendationAnalysisRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showTelemetry) {
        FullScreenOverlay(title = "Listening stats", onBack = { pages.showTelemetry = false }) { padding ->
            TelemetryRoute(contentPadding = padding)
        }
    }

    if (BuildConfig.DEBUG || TestersBuild.enabled) AnimatedScreen(visible = pages.showDebug) {
        FullScreenOverlay(title = "Debug", onBack = { pages.showDebug = false }) { padding ->
            DebugRoute(contentPadding = padding)
        }
    }

    if (TestersBuild.enabled) AnimatedScreen(visible = pages.showPerfLab) {
        FullScreenOverlay(title = "Performance lab", onBack = { pages.showPerfLab = false }) { padding ->
            PerfLabRoute(contentPadding = padding)
        }
    }

    AnimatedScreen(visible = pages.showDownloads) {
        BackHandler { onCloseDownloads() }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            DownloadsScreen(
                onNavigateUp = onCloseDownloads,
                viewModel = downloadsViewModel ?: hiltViewModel(),
            )
        }
    }

    AnimatedScreen(visible = pages.showLibrarySources) {
        BackHandler { pages.showLibrarySources = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            FolderPickerScreen(onNavigateUp = { pages.showLibrarySources = false })
        }
    }

    AnimatedScreen(visible = pages.showLastFmConnect) {
        lastFmConnectViewModel?.let { viewModel ->
            BackHandler { onCancelLastFm() }
            LastFmConnectScreen(
                modifier = Modifier.fillMaxSize(),
                onConnected = { pages.showLastFmConnect = false },
                onCancelled = { pages.showLastFmConnect = false },
                viewModel = viewModel,
            )
        }
    }
}

@Composable
internal fun ShellSearchPage(
    stateHolder: SaveableStateHolder,
    onClose: () -> Unit,
    onOpen: (NavKey) -> Unit,
    onOpenDownloads: () -> Unit,
    words: String?,
    onWordsUsed: () -> Unit,
    searchViewModel: SearchViewModel = hiltViewModel(),
) {
    BackHandler { onClose() }
    LaunchedEffect(words) {
        if (words != null) {
            searchViewModel.onQueryChange(words)
            onWordsUsed()
        }
    }
    // Filter tab, open versions and scroll position survive closing search, like its results.
    stateHolder.SaveableStateProvider(SEARCH_STATE_KEY) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Search") },
                        navigationIcon = {
                            InamiTooltip("Back") {
                                IconButton(onClick = { onClose() }, shapes = IconButtonDefaults.shapes()) {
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
                        onOpen(ArtistDetail(artist.sourceId, artist.name, artist.imageUrl))
                    },
                    onOpenPlaylist = { playlist ->
                        onOpen(
                            OnlinePlaylistDetail(
                                playlist.id,
                                playlist.title,
                                playlist.thumbnailUrl,
                                playlist.trackCount,
                            ),
                        )
                    },
                    onOpenPlaylistLink = { link -> onOpen(link.toNavKey()) },
                    onOpenDownloads = onOpenDownloads,
                    trackOptionsSheet = { options ->
                        SearchTrackOptionsSheet(options, onOpen) { name ->
                            onOpen(ArtistDetail(artistId = "lastfm:$name", artistName = name))
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun AnimatedScreen(
    visible: Boolean,
    leaving: Boolean = false,
    onCoversChange: ((Boolean) -> Unit)? = null,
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
        if (onCoversChange != null) {
            val covers = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
            val report by rememberUpdatedState(onCoversChange)
            DisposableEffect(covers) {
                report(covers)
                onDispose { report(false) }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .passTouchesThroughWhile { transition.targetState == EnterExitState.PostExit }
                .background(MaterialTheme.colorScheme.surface)
                .padding(bottom = bottomClearance)
                .consumeWindowInsets(PaddingValues(bottom = bottomClearance)),
        ) {
            DetachBackHandlersWhile(
                exiting = leaving || transition.targetState == EnterExitState.PostExit,
                content = content,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FullScreenOverlay(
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
internal fun TopBarContent(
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

internal val LocalOverlayBottomClearance = compositionLocalOf { 0.dp }

private const val SEARCH_STATE_KEY = "search"
