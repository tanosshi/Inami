@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.DownloadFolderProblem
import androidx.compose.ui.graphics.Shape
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.PullSearchState
import com.tanos.inami.designsystem.component.rememberPullSearchState
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import androidx.compose.material3.LinearWavyProgressIndicator
import com.tanos.inami.designsystem.delayedBy
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.AnimatedContentTransitionScope
import com.tanos.inami.feature.shell.BuildConfig
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.LocalIndication
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.shell.nav.passTouchesThroughWhile
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Science
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.diagnostics.ProfiledDiagnostics
import androidx.compose.material.icons.filled.SubtitlesOff
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import com.tanos.inami.data.TranslationBatchState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.streaming.download.DownloadItem
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.StreamFallbackSource
import com.tanos.inami.designsystem.LocalCustomFont
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ProviderEnvironment
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ActivityIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.playback.SleepTimerState
import kotlin.math.roundToInt


@Composable
internal fun LyricsIndexCard(
    state: IndexState,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        AnimatedContent(
            targetState = state,
            transitionSpec = fadeThroughSpec(),
            contentKey = { it::class },
            modifier = Modifier.fillMaxWidth(),
            label = "Lyrics index state",
        ) { displayedState ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (displayedState) {
                    IndexState.Idle -> {
                        SettingsTitleRow(
                            title = "Index not built",
                            subtitle = "Build once for fast search",
                            icon = settingsIconFor("Lyrics index"),
                        )
                        Button(onClick = onStart, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Build index now") }
                    }

                    is IndexState.Indexing -> {
                        LinearWavyProgressIndicator(
                            progress = { displayedState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Processing ${displayedState.indexedCount} of ${displayedState.totalCount} songs",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        AnimatedContent(
                            targetState = displayedState.currentSong,
                            transitionSpec = fadeThroughSpec(),
                            contentKey = { it },
                            modifier = Modifier.fillMaxWidth(),
                            label = "Current indexed song",
                        ) { currentSong ->
                            if (currentSong.isNotBlank()) {
                                Text(
                                    "Current: $currentSong",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            "Estimated time: ${formatDurationMs(displayedState.estimatedTimeRemainingMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Pause") }
                            Button(onClick = onCancel, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                        }
                    }

                    is IndexState.Paused -> {
                        LinearWavyProgressIndicator(
                            progress = { displayedState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Paused at ${displayedState.indexedCount} of ${displayedState.totalCount} songs",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onResume, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Resume") }
                            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                        }
                    }

                    is IndexState.Completed -> {
                        SettingsTitleRow(
                            title = "Index built successfully",
                            subtitle = "${displayedState.indexedCount} songs indexed • Took ${formatDurationMs(displayedState.durationMs)}",
                            icon = Icons.Filled.Check,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onStart, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Rebuild") }
                            OutlinedButton(onClick = onClear, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Clear index") }
                        }
                    }

                    is IndexState.Error -> {
                        Text("Indexing failed", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            displayedState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onStart, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Try again") }
                            OutlinedButton(onClick = onClear, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Clear index") }
                        }
                    }
                }
            }
        }
    }
}

private fun readableTreeUri(uri: String): String {
    val documentId = android.net.Uri.decode(uri.substringAfter("/tree/", uri).substringBefore("/document/"))
    val volume = documentId.substringBefore(':', missingDelimiterValue = "")
    val path = documentId.substringAfter(':')
    return when {
        volume.isEmpty() -> documentId
        volume == "primary" -> path.ifEmpty { "Internal storage" }
        else -> "$volume/$path".trimEnd('/')
    }
}

private fun formatDurationMs(durationMs: Long): String {
    val totalSec = (durationMs / 1_000L).coerceAtLeast(0)
    val minutes = totalSec / 60
    val seconds = totalSec % 60
    return when {
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    modifier: Modifier = Modifier,
    profile: ProfileUiState = ProfileUiState(),
    sleepTimerState: SleepTimerState = SleepTimerState.Inactive,
    downloadItems: List<DownloadItem> = emptyList(),
    lyricsExportState: LyricsExportUiState = LyricsExportUiState.Idle,
    canCancelLyricsExport: Boolean = false,
    lyricsIndexState: IndexState = IndexState.Idle,
    translationBatchState: TranslationBatchState = TranslationBatchState.Idle,
    youtubeMusicConnection: YouTubeMusicConnection = YouTubeMusicConnection.Disconnected,
    spotifyConnection: YouTubeMusicConnection = YouTubeMusicConnection.Disconnected,
    downloadFolderProblem: DownloadFolderProblem? = null,
    youtubeMusicAutoDownloadState: YouTubeMusicAutoDownloadState = YouTubeMusicAutoDownloadState(),
    contentPadding: PaddingValues = PaddingValues(),
    searchActive: Boolean = false,
    onSearchActiveChange: (Boolean) -> Unit = {},
    selectedCategory: SettingsCategory? = null,
    selectedSettingId: String? = null,
    onOpenCategory: (SettingsCategory, String?) -> Unit = { _, _ -> },
    onSelectCategory: (SettingsCategory, String?) -> Unit = onOpenCategory,
    onNavigateUp: () -> Unit = {},
    allowTwoPane: Boolean = true,
    dynamicColorSupported: Boolean = false,
    allowAutomaticFont: Boolean = true,
    deviceLanguage: String = "en",
    crossSyncingContent: @Composable () -> Unit = {},
    remoteContent: @Composable () -> Unit = {},
    lastFmHistoryContent: @Composable () -> Unit = {},
    enrichmentProgressContent: @Composable () -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onThemePresetChange: (ThemePresetId) -> Unit = {},
    onUseDynamicColorChange: (Boolean) -> Unit = {},
    onAmoledDarkChange: (Boolean) -> Unit = {},
    onCustomSeedChange: (Long?) -> Unit = {},
    onSyncThemeToAlbumChange: (Boolean) -> Unit = {},
    onCoverTintedBackgroundsChange: (Boolean) -> Unit = {},
    onCoverTintedPlayerChange: (Boolean) -> Unit = {},
    onAutomaticSleepTimerEnabledChange: (Boolean) -> Unit = {},
    onAutomaticSleepTimerScheduleChange: (AutomaticSleepTimerSchedule) -> Unit = {},
    onAutomaticSleepTimerBedtimeMinutesChange: (Int) -> Unit = {},
    onAutomaticSleepTimerInactivityChecksChange: (Set<AutomaticSleepTimerInactivityCheck>) -> Unit = {},
    onGaplessPlaybackEnabledChange: (Boolean) -> Unit = {},
    onSmartShuffleEnabledChange: (Boolean) -> Unit = {},
    onOpenAudioIndex: () -> Unit = {},
    onCrossfadeEnabledChange: (Boolean) -> Unit = {},
    onCrossfadeDurationChange: (Int) -> Unit = {},
    onVolumeNormalizationEnabledChange: (Boolean) -> Unit = {},
    onAppFontChange: (AppFont) -> Unit = {},
    onAnimationSpeedChange: (AnimationSpeed) -> Unit = {},
    onCornerRadiusChange: (Int?) -> Unit = {},
    onTabIndicatorStyleChange: (TabIndicatorStyle) -> Unit = {},
    onNavRailSideChange: (com.tanos.inami.model.NavRailSide) -> Unit = {},
    onNavModeChange: (com.tanos.inami.model.NavMode) -> Unit = {},
    onBottomBarStyleChange: (com.tanos.inami.model.BottomBarStyle) -> Unit = {},
    onBottomBarLabelsChange: (Boolean) -> Unit = {},
    onBottomBarAlbumBackdropChange: (Boolean) -> Unit = {},
    onMiniPlayerSkipButtonChange: (Boolean) -> Unit = {},
    onMiniPlayerPlayButtonFilledChange: (Boolean) -> Unit = {},
    onActivityIndicatorStyleChange: (ActivityIndicatorStyle) -> Unit = {},
    onUnmuteActivity: () -> Unit = {},
    onExpressiveVibrationsEnabledChange: (Boolean) -> Unit = {},
    onReduceMotionChange: (com.tanos.inami.model.ReduceMotion) -> Unit = {},
    onEnabledTabsChange: (List<LibraryTab>) -> Unit = {},
    onOpenProgressStyles: () -> Unit = {},
    onOpenNotificationStyle: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPlayerLook: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
    onOpenPerfLab: () -> Unit = {},
    onOpenBpmPredictor: () -> Unit = {},
    onOpenMusicInsight: () -> Unit = {},
    onOpenRecommendationAnalysis: () -> Unit = {},
    onOpenTelemetry: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenLibrarySources: () -> Unit = {},
    onOpenEnrichmentProgress: () -> Unit = {},
    onApplyEnrichedFiles: () -> Unit = {},
    onOpenSpecificEnrichment: () -> Unit = {},
    onScrobblingChange: (Boolean) -> Unit = {},
    onReplaceSettingsWithProfileChange: (Boolean) -> Unit = {},
    onStreamingEnabledChange: (Boolean) -> Unit = {},
    onOfflineModeChange: (Boolean) -> Unit = {},
    onLastFmTrackingChange: (Boolean) -> Unit = {},
    onAutomaticCommentFetchChange: (Boolean) -> Unit = {},
    onCommentProfilePicturesChange: (Boolean) -> Unit = {},
    onTranslationsEnabledChange: (Boolean) -> Unit = {},
    onSingleTranslationEngineChange: (Boolean) -> Unit = {},
    onOnlineSongPreloadingChange: (Boolean) -> Unit = {},
    onStreamingFallbacksChange: ((StreamingFallbackSettings) -> StreamingFallbackSettings) -> Unit = {},
    onAutoplaySimilarSongsChange: (Boolean) -> Unit = {},
    onFreshMixSuggestionsChange: (Boolean) -> Unit = {},
    onLastFmRecommendationImprovementChange: (Boolean) -> Unit = {},
    onStrictYouTubeSearchChange: (Boolean) -> Unit = {},
    onEnsureYouTubeMusicResultsChange: (Boolean) -> Unit = {},
    onNewPipeResolveAmountChange: (Int) -> Unit = {},
    onYtDlpCustomArgumentsChange: (String) -> Unit = {},
    onShowExtraSearchInformationChange: (Boolean) -> Unit = {},
    onDeezerArtistSearchEnabledChange: (Boolean) -> Unit = {},
    onFindMissingAlbumSongsChange: (Boolean) -> Unit = {},
    onSearchByLyricsChange: (Boolean) -> Unit = {},
    onLyricsPreIndexChange: (Boolean) -> Unit = {},
    onStartLyricsIndex: () -> Unit = {},
    onPauseLyricsIndex: () -> Unit = {},
    onResumeLyricsIndex: () -> Unit = {},
    onCancelLyricsIndex: () -> Unit = {},
    onClearLyricsIndex: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onSignOutLastFm: () -> Unit = {},
    onFloatingLyricsChange: (Boolean) -> Unit = {},
    onOpenFloatingLyricsCustomizer: () -> Unit = {},
    onPlaylistShowCoversChange: (Boolean) -> Unit = {},
    onLyricsSourceChange: (LyricsSource) -> Unit = {},
    onLyricsLookChange: (LyricsLook) -> Unit = {},
    onPlayerLyricsFontScaleChange: (Int) -> Unit = {},
    onLyricsTimingOffsetChange: (Int) -> Unit = {},
    onLyricsLooseFileMatchingChange: (Boolean) -> Unit = {},
    onOpenLyricsAppearance: () -> Unit = {},
    onProcessLyricsChange: (Boolean) -> Unit = {},
    onWordSyncedLyricsChange: (Boolean) -> Unit = {},
    onPredictiveWordLyricsChange: (Boolean) -> Unit = {},
    onTranslationProviderToggle: (TranslationProvider, Boolean) -> Unit = { _, _ -> },
    onConfirmMusixmatchTranslation: () -> Unit = {},
    onTranslationOrderChange: (List<TranslationProvider>) -> Unit = {},
    onTranslationTargetLanguageChange: (String) -> Unit = {},
    onAutoTranslateLyricsChange: (Boolean) -> Unit = {},
    onAutoTranslateCommentsChange: (Boolean) -> Unit = {},
    onAutoSaveTranslationsChange: (Boolean) -> Unit = {},
    onPlayerSwipeModeChange: (PlayerSwipeMode) -> Unit = {},
    onLikeActionChange: (com.tanos.inami.model.LikeAction, Boolean) -> Unit = { _, _ -> },
    onHideDuplicatesChange: (Boolean) -> Unit = {},
    onTelemetryChange: (Boolean) -> Unit = {},
    onSaveAllTranslations: () -> Unit = {},
    onCancelTranslations: () -> Unit = {},
    onRetryTranslations: () -> Unit = {},
    onShowTranslateIconChange: (Boolean) -> Unit = {},
    onImproveStreamedAlbumCoversChange: (Boolean) -> Unit = {},
    onAutoEnrichChange: (Boolean) -> Unit = {},
    onAutoEnrichOnlineOnlyChange: (Boolean) -> Unit = {},
    onMinimalQuickFilterChange: (Boolean) -> Unit = {},
    onOpenMetadataInspector: () -> Unit = {},
    onOpenEnricherSettings: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenHigherQualitySongs: () -> Unit = {},
    onOpenTaildrive: () -> Unit = {},
    onExportSyncedLyrics: () -> Unit = {},
    onCancelLyricsExport: () -> Unit = {},
    onStreamLikeDownloadSourceChange: (StreamLikeDownloadSource) -> Unit = {},
    onMaxConcurrentDownloadsChange: (Int) -> Unit = {},
    onDownloadOnWifiOnlyChange: (Boolean) -> Unit = {},
    onResolveImportDownloadsChange: (Boolean) -> Unit = {},
    onPickDownloadFolder: () -> Unit = {},
    accountActions: (OnlineService) -> OnlineAccountActions,
    onYouTubeMusicLightMetadataChange: (Boolean) -> Unit = {},
    onYouTubeMusicAutoDownloadPlaylistsChange: (Boolean) -> Unit = {},
    onYouTubeMusicAutoDownloadLikedChange: (Boolean) -> Unit = {},
    onYouTubeMusicStartDownloads: () -> Unit = {},
    onNeedDownloadFolder: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onRunSetupAgain: () -> Unit = {},
) {
    val motion = InamiMotion.current
    var showManageTabs by rememberSaveable { mutableStateOf(false) }
    var showStreamingDialog by remember { mutableStateOf(false) }
    var settingsSearchQuery by rememberSaveable { mutableStateOf("") }
    val directoryListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val haptic = LocalHapticController.current

    LaunchedEffect(searchActive) {
        if (!searchActive) settingsSearchQuery = ""
    }
    LaunchedEffect(showManageTabs) { if (showManageTabs) haptic.sectionOpen() }
    LaunchedEffect(showStreamingDialog) { if (showStreamingDialog) haptic.sectionOpen() }


    if (showManageTabs) {
        ModalBottomSheet(
            onDismissRequest = { showManageTabs = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            ManageTabs(
                enabled = settings.enabledTabs,
                onChange = onEnabledTabsChange,
                onDismiss = { showManageTabs = false },
            )
        }
    }

    if (showStreamingDialog) {
        AlertDialog(
            onDismissRequest = { showStreamingDialog = false },
            title = { Text("Enable YouTube engine?") },
            text = {
                Text(
                    "Online search and streaming use YouTube through NewPipe. " +
                        "Only enable this where your use complies with applicable laws and YouTube's terms.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        showStreamingDialog = false
                        onStreamingEnabledChange(true)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStreamingDialog = false }, shapes = ButtonDefaults.shapes()) {
                    Text("Cancel")
                }
            },
        )
    }

    AnimatedContent(
        targetState = searchActive,
        transitionSpec = fadeThroughSpec(),
        contentKey = { if (it) "search" else "sections" },
        label = "Settings search transition",
    ) { searching ->
        if (searching) {
            SettingsSearchContent(
                query = settingsSearchQuery,
                onQueryChange = { settingsSearchQuery = it },
                contentPadding = contentPadding,
                modifier = modifier,
            ) { entry ->
                SettingsSearchActionRow(
                    title = entry.title,
                    description = entry.description,
                    actionLabel = "Open",
                    onClick = {
                        onSearchActiveChange(false)
                        onOpenCategory(entry.category, entry.id.name)
                    },
                )
            }
        } else {
            val selectedSettingTitle = remember(selectedSettingId) {
                settingsSearchEntries.firstOrNull { it.id.name == selectedSettingId }?.title
            }
            val settingsPane: @Composable (SettingsCategory?, Modifier, Boolean) -> Unit =
                { visibleCategory, paneModifier, showBack ->
                    if (visibleCategory == SettingsCategory.METADATA_PROGRESS) {
                        Box(paneModifier.fillMaxSize()) { enrichmentProgressContent() }
                    } else {
                    CompositionLocalProvider(
                        LocalSettingsSearchTargetTitle provides selectedSettingTitle.takeIf {
                            visibleCategory == selectedCategory
                        },
                    ) {
                    val paneListState = if (visibleCategory == null) directoryListState else rememberLazyListState()
                    val providers = LocalProviders.current
                    val pullSearch = rememberPullSearchState(
                        gate = { visibleCategory == null && !paneListState.canScrollBackward },
                    ) { onSearchActiveChange(true) }
                    Box(modifier = paneModifier) {
                    LazyColumn(
                        state = paneListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .nestedScroll(pullSearch)
                            .padding(contentPadding)
                            .padding(horizontal = 16.dp)
                            .then(if (visibleCategory == null) Modifier else Modifier.scrollTopFade(paneListState)),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(if (visibleCategory == null) 0.dp else 16.dp),
                    ) {
                        if (visibleCategory == null) {
                            item(key = "settings-intro") {
        val warning = rootSettingsWarning(settings)
        val activeDownloads = downloadItems.activeDownloads()
        val downloadProgress = activeDownloads.map { item ->
            (item.state as? DownloadState.Running)?.progress?.coerceIn(0f, 1f) ?: 0f
        }.average().let { if (it.isNaN()) 0f else it.toFloat() }
        if (activeDownloads.isNotEmpty()) {
            InamiSettingsIntroCard(
                modifier = Modifier.padding(top = 8.dp),
                title = "Downloads are in progress",
                subtitle = "${activeDownloads.size} active · ${(downloadProgress * 100).toInt()}% overall",
                onClick = onOpenDownloads,
                progress = downloadProgress,
            )
        } else if (warning != null) {
            InamiSettingsIntroCard(
                modifier = Modifier.padding(top = 8.dp),
                title = warning.first,
                subtitle = warning.second,
                onClick = onOpenEnricherSettings,
            )
        }
                            }
                            item(key = "adaptive-directory") {
                                val onSectionOpened = LocalSettingsSectionTelemetry.current
                                AdaptiveDirectoryItems(
                                    showPendingCard = downloadItems.activeDownloads().isEmpty() &&
                                        rootSettingsWarning(settings) == null,
                                    onOpenAdaptive = {
                                        onOpenCategory(SettingsCategory.PERSONALIZATION, SettingsSearchId.ADAPTIVE.name)
                                    },
                                    onOpenCategory = { category ->
                                        onSectionOpened(category.title)
                                        onSelectCategory(category, null)
                                    },
                                )
                            }
                            settingsDirectory(
                                providers = providers,
                                selected = selectedCategory.takeIf { allowTwoPane },
                                rowState = {
                                    directoryRowState(
                                        category = it,
                                        settings = settings,
                                        profile = profile,
                                        downloadItems = downloadItems,
                                        youtubeMusicConnection = youtubeMusicConnection,
                                        spotifyConnection = spotifyConnection,
                                        sleepTimerState = sleepTimerState,
                                    )
                                },
                                onOpenCategory = { onSelectCategory(it, null) },
                            )
                        }
                        if (visibleCategory != null) {
                            item(key = "category-header-${visibleCategory.name}") {
                                SettingsCategoryHeader(
                                    category = visibleCategory,
                                    showBack = showBack,
                                    onNavigateUp = onNavigateUp,
                                )
                            }
                        }
    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Look & feel") {
        SettingsSubheader("Colours")
        ThemeModeSelector(selected = settings.themeMode, onSelect = onThemeModeChange)
        SwitchRow(
            title = "AMOLED dark",
            subtitle = "True black in dark mode",
            checked = settings.amoledDark,
            enabled = settings.themeMode != ThemeMode.LIGHT,
            onCheckedChange = onAmoledDarkChange,
        )
        SwitchRow(
            title = "Material You dynamic color",
            subtitle = if (dynamicColorSupported) "Colours from your wallpaper" else "Not supported on this device",
            checked = settings.useDynamicColor && dynamicColorSupported,
            enabled = dynamicColorSupported,
            onCheckedChange = onUseDynamicColorChange,
        )
        SwitchRow(
            title = "Sync theme to album cover",
            subtitle = "Colours follow the current artwork",
            checked = settings.syncThemeToAlbum,
            onCheckedChange = onSyncThemeToAlbumChange,
        )
        SwitchRow(
            title = "Cover-tinted backgrounds",
            subtitle = if (settings.syncThemeToAlbum) {
                "Backgrounds take a faint wash of the cover's colour"
            } else {
                "Turn on Sync theme to album cover first"
            },
            checked = settings.coverTintedBackgrounds && settings.syncThemeToAlbum,
            enabled = settings.syncThemeToAlbum,
            onCheckedChange = onCoverTintedBackgroundsChange,
        )
        AnimatedVisibility(
            visible = settings.syncThemeToAlbum && settings.coverTintedBackgrounds,
            enter = fadeIn(InamiMotion.current.fadeThroughEnter()) +
                expandVertically(InamiMotion.current.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(InamiMotion.current.effects()) +
                shrinkVertically(InamiMotion.current.spatial(), shrinkTowards = Alignment.Top),
        ) {
            SwitchRow(
                title = "Tint the player too",
                subtitle = "The now playing screen takes the same wash",
                checked = settings.coverTintedPlayer,
                onCheckedChange = onCoverTintedPlayerChange,
            )
        }
        SwitchRow(
            title = "Match album cover",
            subtitle = "Mini player takes the cover's colours",
            checked = settings.bottomBarAlbumBackdrop,
            onCheckedChange = onBottomBarAlbumBackdropChange,
        )
        SettingsSubheader("Accent")
        val pluginThemesViewModel: PluginThemesViewModel = hiltViewModel()
        val pluginThemes by pluginThemesViewModel.themes.collectAsStateWithLifecycle()
        AccentPaletteGrid(
            selectedPreset = settings.themePresetId,
            customSeed = settings.customSeedColor,
            onSelectPreset = onThemePresetChange,
            onCustomSeedChange = onCustomSeedChange,
            pluginThemes = pluginThemes,
            onSelectPluginTheme = pluginThemesViewModel::apply,
        )
        LookAndFeelSettingsContent(
            appFont = settings.appFont,
            allowAutomaticFont = allowAutomaticFont,
            cornerRadiusDp = settings.cornerRadiusDp,
            expressiveVibrations = settings.expressiveVibrationsEnabled,
            reduceMotion = settings.reduceMotion,
            onAppFontChange = onAppFontChange,
            onCornerRadiusChange = onCornerRadiusChange,
            onExpressiveVibrationsChange = onExpressiveVibrationsEnabledChange,
            onReduceMotionChange = onReduceMotionChange,
        )
        AdaptiveSettingsSection()
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Navigation") {
        NavigationSettingsContent(
            navMode = settings.navMode,
            bottomBarStyle = settings.bottomBarStyle,
            bottomBarLabels = settings.bottomBarLabels,
            miniPlayerSkipButton = settings.miniPlayerSkipButton,
            miniPlayerPlayButtonFilled = settings.miniPlayerPlayButtonFilled,
            tabIndicatorStyle = settings.tabIndicatorStyle,
            activityIndicatorStyle = settings.activityIndicatorStyle,
            navRailSide = settings.navRailSide,
            onNavRailSideChange = onNavRailSideChange,
            onNavModeChange = onNavModeChange,
            onBottomBarStyleChange = onBottomBarStyleChange,
            onBottomBarLabelsChange = onBottomBarLabelsChange,
            onMiniPlayerSkipButtonChange = onMiniPlayerSkipButtonChange,
            onMiniPlayerPlayButtonFilledChange = onMiniPlayerPlayButtonFilledChange,
            onTabIndicatorStyleChange = onTabIndicatorStyleChange,
            onActivityIndicatorStyleChange = onActivityIndicatorStyleChange,
            onManageTabs = { showManageTabs = true },
            activityMutedUntilMs = settings.activityIndicatorMutedUntilMs,
            onUnmuteActivity = onUnmuteActivity,
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Home") {
        HomeSettingsContent(onOpenCategory = onOpenCategory)
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Widgets") {}

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Notifications") {
        NotificationsCategoryContent()
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Playback") {
        SettingsSubheader("Sound")
        SettingsNavigationRow(
            icon = settingsIconFor("Equalizer"),
            title = "Equalizer",
            subtitle = if (settings.equalizer.enabled) "On" else "Off",
            onClick = onOpenEqualizer,
        )
        VolumeNormalizationSettings(
            enabled = settings.volumeNormalizationEnabled,
            onEnabledChange = onVolumeNormalizationEnabledChange,
        )
        SettingsSubheader("Transitions")
        SwitchRow(
            title = "Gapless playback",
            subtitle = if (settings.crossfadeEnabled) "Off while crossfade is on" else "No silence between tracks",
            checked = settings.gaplessPlaybackEnabled,
            enabled = !settings.crossfadeEnabled,
            onCheckedChange = onGaplessPlaybackEnabledChange,
        )
        SwitchRow(
            title = "Crossfade",
            subtitle = "Fade between songs, shaped by how each one ends",
            checked = settings.crossfadeEnabled,
            onCheckedChange = onCrossfadeEnabledChange,
        )
        AnimatedVisibility(
            visible = settings.crossfadeEnabled,
            enter = fadeIn(InamiMotion.current.fadeThroughEnter()) +
                expandVertically(InamiMotion.current.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(InamiMotion.current.effects()) +
                shrinkVertically(InamiMotion.current.spatial(), shrinkTowards = Alignment.Top),
        ) {
            SettingsSliderRow(
                title = "Crossfade duration",
                value = settings.crossfadeDurationMs.toFloat(),
                valueRange = 1000f..12000f,
                steps = 10,
                valueLabel = { "${(it / 1000f).roundToInt()} s" },
                onValueCommit = { onCrossfadeDurationChange(it.roundToInt()) },
            )
        }
        SettingsSubheader("Shuffle & radio")
        SwitchRow(
            title = "Smart shuffle",
            subtitle = "Shuffle songs that fit together",
            checked = settings.smartShuffleEnabled,
            onCheckedChange = onSmartShuffleEnabledChange,
        )
        SmartShuffleOnlineMixSettings()
        if (providers.has(ProviderIds.YOUTUBE)) {
            val online = settings.streamingEnabled
            SwitchRow(
                title = "Autoplay online recommendations",
                subtitle = if (online) "Similar songs when the queue ends" else "Needs YouTube in Music sources",
                checked = settings.autoplaySimilarSongs && online,
                enabled = online,
                onCheckedChange = onAutoplaySimilarSongsChange,
            )
            SwitchRow(
                title = "Fresh mix suggestions",
                subtitle = when {
                    !online -> "Needs YouTube in Music sources"
                    settings.autoplaySimilarSongs -> "Offer a new mix after a few skips or a long break"
                    else -> "Needs online recommendations"
                },
                checked = settings.freshMixSuggestions && settings.autoplaySimilarSongs && online,
                enabled = online && settings.autoplaySimilarSongs,
                onCheckedChange = onFreshMixSuggestionsChange,
            )
        }
        SwitchRow(
            title = "Improve Song Radio with Last.fm",
            subtitle = if (profile.isLoggedIn) "Reorder radio picks with your profile" else "Needs Last.fm",
            checked = settings.lastFmRecommendationImprovementEnabled && profile.isLoggedIn,
            enabled = profile.isLoggedIn,
            onCheckedChange = onLastFmRecommendationImprovementChange,
        )
        SettingsSubheader("Sleep timer")
        SettingsActionRow(
            title = "Sleep timer",
            subtitle = when (sleepTimerState) {
                SleepTimerState.Inactive -> "Off"
                is SleepTimerState.Running -> "${(sleepTimerState.remainingMs / 60_000) + 1} min left"
                is SleepTimerState.Paused -> "Paused · ${(sleepTimerState.remainingMs / 60_000) + 1} min left"
                SleepTimerState.EndOfTrack -> "Stopping after this track"
            },
            actionLabel = "Set timer",
            onClick = onOpenSleepTimer,
        )
        AutomaticSleepTimerSettings(
            settings = settings,
            onEnabledChange = onAutomaticSleepTimerEnabledChange,
            onScheduleChange = onAutomaticSleepTimerScheduleChange,
            onBedtimeMinutesChange = onAutomaticSleepTimerBedtimeMinutesChange,
            onInactivityChecksChange = onAutomaticSleepTimerInactivityChecksChange,
        )
        SettingsAdvancedSection(stateKey = "playback", titles = setOf("Audio analysis")) {
            AudioIndexSummaryRow(onOpen = onOpenAudioIndex)
        }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Player") {
        SettingsSubheader("Appearance")
        SettingsNavigationRow(
            icon = settingsIconFor("Player look"),
            title = "Player look",
            subtitle = "Style, layout and controls",
            onClick = onOpenPlayerLook,
        )
        ManagePlayerStyleRow()
        SettingsNavigationRow(
            icon = settingsIconFor("Progress bar style"),
            title = "Progress bar style",
            subtitle = settings.progressBarStyle.displayName(),
            onClick = onOpenProgressStyles,
        )
        SettingsSubheader("Gestures")
        Column(Modifier.fillMaxWidth()) {
            SettingsTitleRow(title = "Swipe to change song")
            Spacer(Modifier.height(8.dp))
            PlayerSwipeModeSelector(
                selected = settings.playerSwipeMode,
                onSelect = onPlayerSwipeModeChange,
            )
        }
        SettingsSubheader("Like button")
        if (providers.supports(ProviderCapability.DOWNLOAD)) SwitchRow(
            title = "Download liked songs",
            subtitle = "Save online songs you like to your library",
            checked = com.tanos.inami.model.LikeAction.DOWNLOAD in settings.likeActions,
            onCheckedChange = { onLikeActionChange(com.tanos.inami.model.LikeAction.DOWNLOAD, it) },
        )
        SwitchRow(
            title = "Love on Last.fm",
            subtitle = "Also add to Last.fm",
            checked = com.tanos.inami.model.LikeAction.LAST_FM_LOVE in settings.likeActions,
            onCheckedChange = { onLikeActionChange(com.tanos.inami.model.LikeAction.LAST_FM_LOVE, it) },
        )
        SettingsSubheader("Notification")
        SettingsNavigationRow(
            icon = settingsCategoryIcon(SettingsCategory.NOTIFICATIONS),
            title = "Notifications",
            subtitle = "Status bar icon and notification buttons",
            onClick = { onOpenCategory(SettingsCategory.NOTIFICATIONS, null) },
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Lyrics") {
        LyricsSettingsContent(
            settings = settings,
            lyricsExportState = lyricsExportState,
            canCancelLyricsExport = canCancelLyricsExport,
            lyricsIndexState = lyricsIndexState,
            onOpenLyricsAppearance = onOpenLyricsAppearance,
            onLyricsLookChange = onLyricsLookChange,
            onTimingOffsetChange = onLyricsTimingOffsetChange,
            onWordSyncedLyricsChange = onWordSyncedLyricsChange,
            onPredictiveWordLyricsChange = onPredictiveWordLyricsChange,
            onLyricsSourceChange = onLyricsSourceChange,
            onOpenLyricsProviders = onOpenEnricherSettings,
            onLooseFileMatchingChange = onLyricsLooseFileMatchingChange,
            onProcessLyricsChange = onProcessLyricsChange,
            onFloatingLyricsChange = onFloatingLyricsChange,
            onOpenFloatingLyricsCustomizer = onOpenFloatingLyricsCustomizer,
            onSearchByLyricsChange = onSearchByLyricsChange,
            onLyricsPreIndexChange = onLyricsPreIndexChange,
            onStartLyricsIndex = onStartLyricsIndex,
            onPauseLyricsIndex = onPauseLyricsIndex,
            onResumeLyricsIndex = onResumeLyricsIndex,
            onCancelLyricsIndex = onCancelLyricsIndex,
            onClearLyricsIndex = onClearLyricsIndex,
            onExportSyncedLyrics = onExportSyncedLyrics,
            onCancelLyricsExport = onCancelLyricsExport,
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Ambience") {
        AmbienceCategoryContent(onOpenNotificationStyle = onOpenNotificationStyle)
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Audio output") {
        SettingsNavigationRow(
            icon = settingsCategoryIcon(SettingsCategory.DEVICE_CAPABILITIES),
            title = "Device capabilities",
            subtitle = "Formats, outputs and hi-res readiness on this phone",
            onClick = { onOpenCategory(SettingsCategory.DEVICE_CAPABILITIES, null) },
        )
        SettingsNavigationRow(
            icon = settingsCategoryIcon(SettingsCategory.HEAD_GESTURES),
            title = "Head gestures",
            subtitle = "Nod or tilt with Galaxy Buds to control music",
            onClick = { onOpenCategory(SettingsCategory.HEAD_GESTURES, null) },
        )
        ExternalAudioCategoryContent()
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Head gestures") {}

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Device capabilities") {}

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Library") {
        SettingsSubheader("Your listening")
        SettingsNavigationRow(
            icon = settingsIconFor("Music Insight"),
            title = "Music Insight",
            subtitle = "Listening time, top songs, streaks and habits",
            onClick = onOpenMusicInsight,
        )
        SettingsSubheader("Folders")
        SettingsNavigationRow(
            icon = settingsIconFor("Music folders"),
            title = "Music folders",
            subtitle = "Folders Inami scans",
            onClick = onOpenLibrarySources,
        )
        TaildriveSettings(onOpenTaildrive = onOpenTaildrive)
        SettingsSubheader("Playlists")
        AutoPlaylistsSettings(onOpenLastFm = { onOpenCategory(SettingsCategory.LAST_FM, null) })
        SoundPlaylistsSettings()
        SettingsSubheader("Cleanup")
        SwitchRow(
            title = "Remove duplicates",
            subtitle = "Hide extra copies. Nothing is deleted.",
            checked = settings.hideDuplicatesEnabled,
            onCheckedChange = onHideDuplicatesChange,
        )
        if (settings.hideDuplicatesEnabled) DuplicateRulesSettings(rules = settings.duplicateRules)
        if (providers.supports(ProviderCapability.LIBRARY_UPGRADE)) {
            SettingsNavigationRow(
                icon = settingsIconFor("Upgrade to lossless"),
                title = "Upgrade to lossless",
                subtitle = "Replace lossy files with Soulseek copies",
                onClick = onOpenHigherQualitySongs,
            )
        }
        if (providers.supports(ProviderCapability.SEARCH)) {
            SettingsSubheader("Search")
            SwitchRow(
                title = "Deezer artist search",
                subtitle = if (settings.hasPlayableOnlineSource) {
                    "Up to three online artist matches"
                } else {
                    "Turn on YouTube, SoundCloud or Soulseek first"
                },
                checked = settings.deezerArtistSearchActive,
                onCheckedChange = onDeezerArtistSearchEnabledChange,
                enabled = settings.hasPlayableOnlineSource,
            )
            SwitchRow(
                title = "Show resolving status",
                subtitle = "What Search is resolving or playing",
                checked = settings.showExtraSearchInformation,
                onCheckedChange = onShowExtraSearchInformationChange,
            )
        }
        SettingsSubheader("Listening habits")
        UsuallyPlayedNowStatus(onOpenLastFm = { onOpenCategory(SettingsCategory.LAST_FM, null) })
        SettingsSubheader("Tools")
        SettingsNavigationRow(
            icon = Icons.Filled.Speed,
            title = "Predict song BPM",
            subtitle = "Estimate the tempo of your songs",
            onClick = onOpenBpmPredictor,
        )
        SettingsAdvancedSection(
            stateKey = "library",
            titles = setOf("Tidy artist list", "Skip-aware ranking"),
        ) {
            SwitchRow(
                title = "Tidy artist list",
                subtitle = "Hide broken artists and '- EP' suffixes in quick filters",
                checked = settings.minimalQuickFilterEnabled,
                onCheckedChange = onMinimalQuickFilterChange,
            )
            SkipAwareRankingRow()
        }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Collections") {
        SettingsSubheader("Tabs")
        LibraryLayoutSettings()
        SettingsSubheader("Pages")
        PlaylistDisplaySettings(
            showCovers = settings.playlistShowCovers,
            onShowCoversChange = onPlaylistShowCoversChange,
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Metadata") {
        val selectedEnricherCount = settings.metadataEnricherOptions.size +
            settings.customMetadataProviders.count { it.enabled }
        val hasEnricherSources = selectedEnricherCount > 0
        val enrichmentContexts = com.tanos.inami.model.EnrichmentContext.entries.size
        SettingsSubheader("Song info")
        SettingsNavigationRow(
            icon = Icons.Filled.Tune,
            title = "Info sources",
            subtitle = if (hasEnricherSources) "$selectedEnricherCount sources selected" else "Nothing selected",
            onClick = onOpenEnricherSettings,
        )
        var showEnricherBehavior by rememberSaveable { mutableStateOf(false) }
        SettingsNavigationRow(
            icon = Icons.Filled.Schedule,
            title = "When to look up info",
            subtitle = settings.enricherBehavior.contexts.size.let { on ->
                if (on == enrichmentContexts) "Everywhere" else "In $on of $enrichmentContexts places"
            },
            onClick = { showEnricherBehavior = true },
        )
        if (showEnricherBehavior) EnricherBehaviorDialog(onDismiss = { showEnricherBehavior = false })
        SwitchRow(
            title = "Auto-enrich metadata",
            subtitle = "Fetch missing artwork, lyrics and tags after a scan",
            checked = settings.autoEnrichEnabled,
            onCheckedChange = onAutoEnrichChange,
        )
        AnimatedVisibility(
            visible = settings.autoEnrichEnabled && providers.supports(ProviderCapability.STREAM),
            enter = fadeIn(InamiMotion.current.fadeThroughEnter()) +
                expandVertically(InamiMotion.current.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(InamiMotion.current.effects()) +
                shrinkVertically(InamiMotion.current.spatial(), shrinkTowards = Alignment.Top),
        ) {
            SwitchRow(
                title = "Only enrich online songs",
                subtitle = "Downloads and streams only",
                checked = settings.autoEnrichOnlineOnly,
                onCheckedChange = onAutoEnrichOnlineOnlyChange,
            )
        }
        if (providers.supports(ProviderCapability.STREAM)) SwitchRow(
            title = "Improve streamed album covers",
            subtitle = "Better artwork for streams, tags unchanged",
            checked = settings.improveStreamedAlbumCovers,
            onCheckedChange = onImproveStreamedAlbumCoversChange,
        )
        SettingsNavigationRow(
            icon = Icons.Filled.Sync,
            title = "Enrichment progress",
            subtitle = if (hasEnricherSources) "Artwork, lyrics and tag updates" else "No sources selected",
            onClick = onOpenEnrichmentProgress,
            enabled = hasEnricherSources,
        )
        SettingsNavigationRow(
            icon = settingsCategoryIcon(SettingsCategory.PLUGINS),
            title = "Plugins",
            subtitle = "Add your own info and lyrics sources",
            onClick = { onOpenCategory(SettingsCategory.PLUGINS, null) },
        )
        SettingsAdvancedSection(
            stateKey = "metadata",
            titles = setOf("Test sources", "Enrich specific category", "Apply metadata"),
        ) {
            var showEnricherTest by rememberSaveable { mutableStateOf(false) }
            SettingsNavigationRow(
                icon = Icons.Filled.NetworkCheck,
                title = "Test sources",
                subtitle = if (hasEnricherSources) "Check each source responds" else "No sources selected",
                onClick = { showEnricherTest = true },
                enabled = hasEnricherSources,
            )
            if (showEnricherTest) EnricherTestDialog(onDismiss = { showEnricherTest = false })
            SettingsActionRow(
                title = "Enrich specific category",
                subtitle = "Enrich chosen categories only",
                actionLabel = "Enrich",
                onClick = onOpenSpecificEnrichment,
                enabled = enricherGroups(providers.metadataLabels).any { group: EnricherGroup ->
                    group.options.any { it.first in settings.metadataEnricherOptions } ||
                        settings.customMetadataProviders.any {
                            it.enabled && it.category == group.customProviderCategory
                        }
                },
            )
            SettingsActionRow(
                title = "Apply metadata",
                subtitle = "Write enriched tags, artwork and lyrics to files",
                actionLabel = "Apply",
                onClick = onApplyEnrichedFiles,
            )
        }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Storage") {}

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Plugins") {
        PluginsSettings()
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Music sources") {
        val hasYouTube = providers.has(ProviderIds.YOUTUBE)
        val youTubeOn = hasYouTube && settings.streamingEnabled
        if (hasYouTube) SwitchRow(
            title = "YouTube",
            subtitle = "Search, stream and download",
            checked = settings.streamingEnabled,
            onCheckedChange = { wantOn ->
                if (wantOn) showStreamingDialog = true else onStreamingEnabledChange(false)
            },
            optimistic = false,
        )
        if (youTubeOn) OpenYouTubeLinksRow()
        LocalProviders.current.uis.forEach { it.ProviderSettings() }
        if (youTubeOn) {
            SettingsSubheader("Search results")
            SwitchRow(
                title = "Strict search",
                subtitle = "Stricter matching after the top 3 results",
                checked = settings.strictYouTubeSearchEnabled,
                onCheckedChange = onStrictYouTubeSearchChange,
            )
            SwitchRow(
                title = "Ensure results are music",
                subtitle = "Hide videos and non-songs",
                checked = settings.ensureYouTubeMusicResults,
                onCheckedChange = onEnsureYouTubeMusicResultsChange,
            )
            SponsorBlockSettingsRows(settings.sponsorBlock)
        }
        val showFallbacks = hasYouTube && (settings.streamingEnabled || settings.soundCloudSearchEnabled)
        if (youTubeOn || showFallbacks) {
            SettingsAdvancedSection(
                stateKey = "musicSources",
                titles = buildSet {
                    if (youTubeOn) addAll(listOf("yt-dlp", "yt-dlp flags", "NewPipe resolve amount"))
                    if (showFallbacks) {
                        addAll(
                            listOf(
                                "Use fallbacks",
                                "Alternate YouTube client",
                                "YouTube Music search fallback",
                                "SoundCloud fallback",
                                "Invidious fallback",
                                "YouTube fallback for SoundCloud",
                                "Skip songs that can't play",
                            ),
                        )
                    }
                },
            ) {
                if (youTubeOn) {
                    YtDlpUpdateRow()
                    YtDlpCustomFlagsRow(
                        value = settings.ytDlpCustomArguments,
                        onValueChange = onYtDlpCustomArgumentsChange,
                    )
                    NewPipeResolveAmountControl(
                        value = settings.newPipeResolveAmount,
                        onChange = onNewPipeResolveAmountChange,
                    )
                }
                if (showFallbacks) {
                    StreamingFallbackSettingsRows(
                        settings = settings,
                        onChange = onStreamingFallbacksChange,
                    )
                }
            }
        }
    }

    val youTubeMusicActions = YouTubeMusicSettingsActions(
        account = accountActions(OnlineService.YOUTUBE_MUSIC),
        onAutoplaySimilarChange = onAutoplaySimilarSongsChange,
        onFreshMixSuggestionsChange = onFreshMixSuggestionsChange,
        onAutoDownloadPlaylistsChange = onYouTubeMusicAutoDownloadPlaylistsChange,
        onAutoDownloadLikedChange = onYouTubeMusicAutoDownloadLikedChange,
        onStartDownloads = onYouTubeMusicStartDownloads,
        onNeedDownloadFolder = onNeedDownloadFolder,
        onOpenCrossSync = { onOpenCategory(SettingsCategory.CROSS_SYNCING, null) },
        onOpenDownloads = { onOpenCategory(SettingsCategory.DOWNLOADS, SettingsSearchId.AUTO_DOWNLOAD_PLAYLISTS.name) },
        onOpenPlayback = { onOpenCategory(SettingsCategory.PLAYBACK, SettingsSearchId.AUTOPLAY_ONLINE_RECOMMENDATIONS.name) },
    )

    settingsSection(
        providers = providers,
        visibleCategory = visibleCategory,
        title = "YouTube Music",
    ) {
        YouTubeMusicSettingsContent(
            settings = settings,
            connection = youtubeMusicConnection,
            autoDownload = youtubeMusicAutoDownloadState,
            actions = youTubeMusicActions,
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Spotify") {
        SpotifySettingsContent(
            settings = settings,
            connection = spotifyConnection,
            actions = accountActions(OnlineService.SPOTIFY),
            onOpenCrossSync = { onOpenCategory(SettingsCategory.CROSS_SYNCING, null) },
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Soulseek") {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
            LocalProviders.current.uis.forEach { it.SettingsPage() }
        }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Downloads") {
        SettingsActionRow(
            title = "Download folder",
            subtitle = settings.downloadTreeUri?.let(::readableTreeUri)
                ?.let { folder -> downloadFolderProblem?.let { "$folder. ${it.reason} Choose it again." } ?: folder }
                ?: "No folder chosen",
            subtitleColor = if (settings.downloadTreeUri == null || downloadFolderProblem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            actionLabel = "Choose",
            onClick = onPickDownloadFolder,
            icon = settingsIconFor("Download folder"),
        )
        SwitchRow(
            title = "Download on Wi-Fi only",
            subtitle = "Queued downloads wait for Wi-Fi",
            checked = settings.downloadOnWifiOnly,
            onCheckedChange = onDownloadOnWifiOnlyChange,
        )
        SettingsSubheader("Download source")
        StreamLikeDownloadSourceSelector(
            selected = settings.streamLikeDownloadSource,
            soulseekEnabled = settings.soulseekEnabled,
            streamingEnabled = settings.streamingEnabled,
            onSelect = onStreamLikeDownloadSourceChange,
        )
        SettingsSubheader("Automatic downloads")
        SwitchRow(
            title = "Download resolved songs",
            subtitle = "Save resolved online songs to your library",
            checked = settings.resolveImportDownloadsEnabled,
            onCheckedChange = onResolveImportDownloadsChange,
        )
        if (providers.has(ProviderIds.YOUTUBE)) {
            YouTubeMusicAutoDownloadRows(
                settings = settings,
                hasFolder = !settings.downloadTreeUri.isNullOrBlank() && downloadFolderProblem == null,
                connection = youtubeMusicConnection,
                autoDownload = youtubeMusicAutoDownloadState,
                actions = youTubeMusicActions,
            )
        }
        SettingsAdvancedSection(stateKey = "downloads", titles = setOf("Concurrent downloads")) {
            SettingsSliderRow(
                title = "Concurrent downloads",
                value = settings.maxConcurrentDownloads.toFloat(),
                valueRange = com.tanos.inami.model.MIN_CONCURRENT_DOWNLOADS.toFloat()..
                    com.tanos.inami.model.MAX_CONCURRENT_DOWNLOADS.toFloat(),
                steps = com.tanos.inami.model.MAX_CONCURRENT_DOWNLOADS -
                    com.tanos.inami.model.MIN_CONCURRENT_DOWNLOADS - 1,
                valueLabel = { "${it.roundToInt()} at once" },
                onValueCommit = { onMaxConcurrentDownloadsChange(it.roundToInt()) },
                icon = settingsIconFor("Concurrent downloads"),
            )
        }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Last.fm") {
        LastFmSettingsContent(
            settings = settings,
            profile = profile,
            actions = LastFmSettingsActions(
                onConnect = onConnectLastFm,
                onSignOut = onSignOutLastFm,
                onTrackingChange = onLastFmTrackingChange,
                onScrobblingChange = onScrobblingChange,
                onReplaceSettingsWithProfileChange = onReplaceSettingsWithProfileChange,
            ),
            historyContent = lastFmHistoryContent,
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Discord") {
        DiscordSettingsContent(onOpenCoverSources = onOpenEnricherSettings)
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Data & offline") {
        SwitchRow(
            title = "Offline mode",
            subtitle = if (settings.networking.offlineMode) "All network access blocked" else "Block all network access",
            checked = settings.networking.offlineMode,
            onCheckedChange = onOfflineModeChange,
        )
        SettingsExplainer(
            "Local music, cached artwork and downloads stay available offline. " +
                "The settings below are kept for when you go back online.",
        )
        val online = !settings.networking.offlineMode
        val offlineNote = "Off while offline mode is on"
        val hasComments = providers.supports(ProviderCapability.COMMENTS)
        val hasStreaming = providers.supports(ProviderCapability.STREAM)
        if (hasStreaming) {
            SettingsSubheader("Streaming")
            SwitchRow(
                title = "Preload upcoming online songs",
                subtitle = if (online) "Faster transitions, uses data ahead of time" else offlineNote,
                checked = settings.networking.onlineSongPreloadingEnabled,
                enabled = online,
                onCheckedChange = onOnlineSongPreloadingChange,
            )
        }
        if (hasComments || hasStreaming) SettingsSubheader("Background activity")
        if (hasStreaming) SwitchRow(
            title = "Show missing album songs",
            subtitle = if (online) "Check albums for songs you don't have" else offlineNote,
            checked = settings.findMissingAlbumSongs,
            enabled = online,
            onCheckedChange = onFindMissingAlbumSongsChange,
        )
        if (hasComments) {
            SwitchRow(
                title = "Automatic comment fetching",
                subtitle = if (online) "Load comments when an online song starts" else offlineNote,
                checked = settings.networking.automaticCommentFetchEnabled,
                enabled = online,
                onCheckedChange = onAutomaticCommentFetchChange,
            )
            SwitchRow(
                title = "Comment profile pictures",
                subtitle = if (online) "Initials when off" else offlineNote,
                checked = settings.networking.commentProfilePicturesEnabled,
                enabled = online,
                onCheckedChange = onCommentProfilePicturesChange,
            )
        }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Playlist sync") {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) { crossSyncingContent() }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Translation") {
        TranslationSettingsSection(
            settings = settings,
            deviceLanguage = deviceLanguage,
            onProviderToggle = onTranslationProviderToggle,
            onConfirmMusixmatch = onConfirmMusixmatchTranslation,
            onOrderChange = onTranslationOrderChange,
            onTargetLanguageChange = onTranslationTargetLanguageChange,
            onAutoTranslateChange = onAutoTranslateLyricsChange,
            onAutoTranslateCommentsChange = onAutoTranslateCommentsChange,
            onAutoSaveChange = onAutoSaveTranslationsChange,
            onSaveAll = onSaveAllTranslations,
            batchState = translationBatchState,
            onCancel = onCancelTranslations,
            onRetry = onRetryTranslations,
            onShowIconChange = onShowTranslateIconChange,
            onOnlineTranslationsChange = onTranslationsEnabledChange,
            onSingleEngineChange = onSingleTranslationEngineChange,
        )
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Backup & sync") {
        SettingsNote("Back up settings, playlists and stats to a file")
        BackupButtonGroup(onExport = onExportBackup, onImport = onImportBackup)
        LoginTransferSettings()
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Remote") {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) { remoteContent() }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "Diagnostics") {
        SettingsSubheader("Telemetry")
        TelemetrySettingRow(
            checked = settings.telemetryEnabled,
            onChange = onTelemetryChange,
        )
        SettingsNavigationRow(
            icon = Icons.Filled.QueryStats,
            title = "View telemetry",
            subtitle = "Local usage data",
            onClick = onOpenTelemetry,
        )
        SettingsSubheader("Inspect")
        if (ProfiledDiagnostics.available) {
            SettingsNavigationRow(
                icon = Icons.Filled.MonitorHeart,
                title = "Profiled diagnostics",
                subtitle = "Recording session, sampling and ZIP export",
                onClick = { ProfiledDiagnostics.openScreen() },
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
        SettingsNavigationRow(
            icon = Icons.AutoMirrored.Filled.ManageSearch,
            title = "Metadata inspector",
            subtitle = "Fields per song, with refresh",
            onClick = onOpenMetadataInspector,
        )
        if (providers.supports(ProviderCapability.RECOMMENDATIONS)) {
            SettingsNavigationRow(
                icon = Icons.Filled.Insights,
                title = "Recommendation analysis",
                subtitle = "How related songs are scored and picked",
                onClick = onOpenRecommendationAnalysis,
            )
        }
        if (TestersBuild.enabled) {
            SettingsSubheader("Testers")
            SettingsNavigationRow(
                icon = Icons.Filled.Science,
                title = "Performance lab",
                subtitle = "Fake 10,000+ song libraries, query benchmarks, frame HUD and stress tools",
                onClick = onOpenPerfLab,
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
        SettingsSubheader("Logs & debugging")
        SettingsNavigationRow(
            icon = Icons.AutoMirrored.Filled.Article,
            title = "View logs",
            subtitle = "App logs and crash reports",
            onClick = onOpenLogs,
        )
        if (BuildConfig.DEBUG || TestersBuild.enabled) {
            SettingsNavigationRow(
                icon = Icons.Filled.BugReport,
                title = "Debug",
                subtitle = "Internal state and developer tools",
                onClick = onOpenDebug,
            )
            ActivityDemoSettings()
        }
    }

    settingsSection(providers = providers, visibleCategory = visibleCategory, title = "About") {
        AboutSettings(onRunSetupAgain = onRunSetupAgain)
    }
                }
                    PullSearchHint(
                        state = pullSearch,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp),
                    )
                    }
                }
            }
            }

            val twoPane = allowTwoPane
            if (twoPane) {
                Row(modifier = modifier.fillMaxSize()) {
                    settingsPane(
                        null,
                        Modifier.weight(0.42f).fillMaxSize(),
                        false,
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box(modifier = Modifier.weight(0.58f).fillMaxSize()) {
                        if (selectedCategory == null) {
                            SettingsCategoryPlaceholder(
                                modifier = Modifier.align(Alignment.Center),
                            )
                        } else {
                            settingsPane(
                                selectedCategory,
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .widthIn(max = 720.dp)
                                    .fillMaxSize(),
                                false,
                            )
                        }
                    }
                }
            } else {
                val motionScheme = MaterialTheme.motionScheme
                val navigationMotion = remember(motionScheme, settings.vendorAnimationSpeed) {
                    InamiMotion(motionScheme, settings.vendorAnimationSpeed)
                }
                AnimatedContent(
                    targetState = selectedCategory,
                    transitionSpec = {
                        if (targetState != null) {
                            (
                                slideInHorizontally(navigationMotion.spatial()) { it / 4 } +
                                    fadeIn(navigationMotion.effects())
                                ) togetherWith (
                                slideOutHorizontally(navigationMotion.spatial()) { -it / 6 } +
                                    fadeOut(navigationMotion.effects())
                                )
                        } else {
                            (
                                slideInHorizontally(navigationMotion.spatial()) { -it / 6 } +
                                    fadeIn(navigationMotion.effects())
                                ) togetherWith (
                                slideOutHorizontally(navigationMotion.spatial()) { it / 4 } +
                                    fadeOut(navigationMotion.effects())
                                )
                        }
                    },
                    contentKey = { it?.name ?: "settings-directory" },
                    label = "Settings category navigation",
                ) { category ->
                    settingsPane(
                        category,
                        modifier.passTouchesThroughWhile { transition.targetState == EnterExitState.PostExit },
                        category != null,
                    )
                }
            }
        }
    }
}

@Composable
private fun PullSearchHint(state: PullSearchState, modifier: Modifier = Modifier) {
    val progress = state.progress
    val alpha = ((progress - 0.25f) / 0.65f).coerceIn(0f, 1f)
    if (alpha <= 0f) return
    val motion = InamiMotion.current
    val container by animateColorAsState(
        targetValue = if (state.armed) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = motion.effects(),
        label = "PullSearch container",
    )
    val content by animateColorAsState(
        targetValue = if (state.armed) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motion.effects(),
        label = "PullSearch content",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                this.alpha = alpha
                val scale = 0.85f + 0.15f * progress
                this.scaleX = scale
                this.scaleY = scale
            }
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(18.dp),
        )
        Text("Search settings", color = content, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun FontPicker(
    selected: AppFont,
    onSelect: (AppFont) -> Unit,
    allowAutomatic: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val customAvailable = LocalCustomFont.current != null
    val options = AppFont.entries.filterNot {
        it == AppFont.DEFAULT_SANS || !allowAutomatic && it == AppFont.AUTO || it == AppFont.CUSTOM && !customAvailable
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = "Font Style")
        Text(
            text = "Font Style",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Box {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                onClick = { haptic.quickClick(); expanded = true },
            ) {
                Text(
                    text = appFontDisplayName(selected),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = appFontFamily(selected)),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
            InamiDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { font ->
                    val label = appFontDisplayName(font)
                    InamiDropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = appFontFamily(font)),
                            )
                        },
                        selected = font == selected,
                        onClick = {
                            haptic.quickClick()
                            onSelect(font)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

internal fun appFontLabel(font: AppFont): String = when (font) {
    AppFont.AUTO -> "Automatic (Google Sans Flex)"
    AppFont.SYSTEM, AppFont.DEFAULT_SANS -> "System"
    AppFont.GOOGLE_SANS_FLEX -> "Google Sans Flex"
    AppFont.FIGTREE -> "Figtree"
    AppFont.NUNITO_SANS -> "Nunito Sans"
    AppFont.INTER -> "Inter"
    AppFont.ROBOTO -> "Roboto"
    AppFont.CUSTOM -> "Your font"
}

@Composable
internal fun appFontDisplayName(font: AppFont): String =
    if (font == AppFont.CUSTOM) LocalCustomFont.current?.name ?: appFontLabel(font) else appFontLabel(font)

private fun LazyListScope.settingsSection(
    providers: ProviderEnvironment,
    title: String,
    visibleCategory: SettingsCategory?,
    content: @Composable () -> Unit,
) {
    val category = checkNotNull(SettingsCategory.fromTitle(title)) {
        "Unknown settings category: $title"
    }
    if (visibleCategory != category || !category.isAvailable(providers)) return
    item(key = "content-${category.name}") {
        CompositionLocalProvider(LocalSettingsGroupTint provides category.groupTint()) {
            SettingsGroupedColumn { content() }
        }
    }
}

private fun accountRowState(settings: AppSettings, connection: YouTubeMusicConnection): SettingsDirectoryRowState = when {
    !settings.streamingEnabled -> SettingsDirectoryRowState(
        enabled = false,
        description = "Turn on YouTube in Music sources first",
    )
    connection is YouTubeMusicConnection.Connected -> {
        val playlists = connection.library.playlists.size
        SettingsDirectoryRowState(description = "Signed in · $playlists ${if (playlists == 1) "playlist" else "playlists"}")
    }
    connection is YouTubeMusicConnection.Error -> SettingsDirectoryRowState(description = "Sign-in needs attention")
    else -> SettingsDirectoryRowState()
}

private fun directoryRowState(
    category: SettingsCategory,
    settings: AppSettings,
    profile: ProfileUiState,
    downloadItems: List<DownloadItem>,
    youtubeMusicConnection: YouTubeMusicConnection,
    spotifyConnection: YouTubeMusicConnection,
    sleepTimerState: SleepTimerState,
): SettingsDirectoryRowState = when (category) {
    SettingsCategory.YOUTUBE_MUSIC -> accountRowState(settings, youtubeMusicConnection)
    SettingsCategory.SPOTIFY -> accountRowState(settings, spotifyConnection)
    SettingsCategory.LAST_FM -> SettingsDirectoryRowState(
        description = when {
            !profile.isLoggedIn || profile.username.isBlank() -> null
            settings.scrobblingEnabled -> "Scrobbling as ${profile.username}"
            else -> "Signed in as ${profile.username} · scrobbling off"
        },
    )
    SettingsCategory.DOWNLOADS -> {
        val active = downloadItems.activeDownloads().size
        SettingsDirectoryRowState(description = if (active > 0) "$active in progress" else null)
    }
    SettingsCategory.PLAYBACK -> SettingsDirectoryRowState(
        description = when (sleepTimerState) {
            is SleepTimerState.Running -> "Sleep timer is running"
            is SleepTimerState.Paused -> "Sleep timer is paused"
            SleepTimerState.EndOfTrack -> "Sleep timer stops after this song"
            SleepTimerState.Inactive -> null
        },
    )
    SettingsCategory.NETWORKING -> SettingsDirectoryRowState(
        description = if (settings.networking.offlineMode) "Offline mode is on" else null,
    )
    SettingsCategory.TRANSLATION -> SettingsDirectoryRowState(
        description = when {
            settings.networking.offlineMode -> "Off while offline mode is on"
            !settings.networking.translationsEnabled -> "Off"
            settings.autoTranslateLyrics -> "Translates lyrics automatically"
            else -> null
        },
    )
    else -> SettingsDirectoryRowState()
}

private fun rootSettingsWarning(settings: AppSettings): Pair<String, String>? {
    val enricherCustomized = settings.metadataEnricherOptions.isNotEmpty()
    val hasCommentsSource = settings.metadataEnricherOptions.any { it.name.startsWith("COMMENTS_") }
    return when {
        (settings.streamingEnabled || settings.soulseekEnabled) && !enricherCustomized ->
            "Online playing missing data" to
                "The metadata enricher must be customized for a full online experience"
        settings.autoEnrichEnabled && !enricherCustomized ->
            "Metadata Enricher could not be started" to
                "The metadata enricher must be customized for songs to be enriched"
        settings.playerCommentButtonEnabled && !hasCommentsSource ->
            "Comments will not load" to
                "The metadata enricher must be customized for comments to be loaded"
        else -> null
    }
}

private fun List<DownloadItem>.activeDownloads(): List<DownloadItem> = filter {
    it.state is DownloadState.Queued || it.state is DownloadState.Running
}

/**
 * Telemetry toggle with the "turning it off won't delete anything" warning dialog.
 * Data is only wiped from Diagnostics → View Telemetry.
 */
@Composable
private fun TelemetrySettingRow(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    var showDisableDialog by remember { mutableStateOf(false) }
    SwitchRow(
        title = "Telemetry",
        subtitle = "Local usage stats. Never leaves your device.",
        checked = checked,
        onCheckedChange = { enabled ->
            if (enabled) onChange(true) else showDisableDialog = true
        },
        optimistic = false,
    )
    if (showDisableDialog) {
        TelemetryOffDialog(
            onConfirm = {
                showDisableDialog = false
                onChange(false)
            },
            onDismiss = { showDisableDialog = false },
        )
    }
}

val LocalSettingsSectionTelemetry = staticCompositionLocalOf<(String) -> Unit> { {} }
internal val LocalSettingsSearchTargetTitle = staticCompositionLocalOf<String?> { null }

@Composable
private fun SettingsCategoryHeader(
    category: SettingsCategory,
    showBack: Boolean,
    onNavigateUp: () -> Unit,
) {
    val searchTargetTitle = LocalSettingsSearchTargetTitle.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showBack) {
            InamiTooltip("Back to settings") {
                IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to settings",
                    )
                }
            }
        }
        val (tileContainer, tileTint) = settingsToneColors(category.groupTint())
        SettingsIconTile(settingsCategoryIcon(category), tileContainer, tileTint)
        Column(Modifier.weight(1f)) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                text = category.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (searchTargetTitle != null) {
                Text(
                    text = "Opened at $searchTargetTitle",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun SettingsCategoryPlaceholder(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp).widthIn(max = 420.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsIconTile(
            Icons.Filled.Settings,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Text(
            text = "Choose a settings category",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Its controls will stay visible here while you browse the directory.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    optimistic: Boolean = true,
    icon: ImageVector? = null,
) {
    val haptic = LocalHapticController.current
    var pending by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(checked) {
        if (pending == checked) pending = null
    }
    LaunchedEffect(pending) {
        if (pending != null) {
            delay(PendingSwitchTimeoutMillis)
            pending = null
        }
    }
    val shown = pending ?: checked
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, SwitchRowStandaloneShape)
            .then(searchTargetModifier(title, SwitchRowStandaloneShape))
            .toggleable(
                value = shown,
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Switch,
            ) { value ->
                haptic.toggleSwitch()
                if (optimistic) pending = value
                onCheckedChange(value)
            }
            .settingsCardPadding(surface),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon, enabled = enabled)
        SettingsRowText(title = title, subtitle = subtitle, enabled = enabled, modifier = Modifier.weight(1f))
        InamiSwitch(
            checked = shown,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
}

private val SwitchRowStandaloneShape: Shape
    @Composable get() = MaterialTheme.shapes.small

private const val PendingSwitchTimeoutMillis = 2_000L

@Composable
internal fun PlayerSwipeModeSelector(
    selected: PlayerSwipeMode,
    onSelect: (PlayerSwipeMode) -> Unit,
) {
    val entries = listOf(PlayerSwipeMode.ARTWORK, PlayerSwipeMode.FULL_PAGE)
    InamiConnectedChoiceGroup(
        options = entries,
        selected = selected,
        onSelect = onSelect,
        label = { mode ->
            when (mode) {
                PlayerSwipeMode.ARTWORK -> "Album art"
                PlayerSwipeMode.FULL_PAGE -> "Whole page"
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AutomaticSleepTimerSettings(
    settings: AppSettings,
    onEnabledChange: (Boolean) -> Unit,
    onScheduleChange: (AutomaticSleepTimerSchedule) -> Unit,
    onBedtimeMinutesChange: (Int) -> Unit,
    onInactivityChecksChange: (Set<AutomaticSleepTimerInactivityCheck>) -> Unit,
) {
    val haptic = LocalHapticController.current
    val schedules = AutomaticSleepTimerSchedule.entries
    val selectedSchedule = settings.automaticSleepTimerSchedule
    SwitchRow(
        title = "Automatic sleep timer",
        subtitle = "Start the timer on a schedule",
        checked = settings.automaticSleepTimerEnabled,
        onCheckedChange = onEnabledChange,
    )
    AnimatedVisibility(
        visible = settings.automaticSleepTimerEnabled,
        enter = fadeIn(InamiMotion.current.fadeThroughEnter()) +
            expandVertically(InamiMotion.current.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(InamiMotion.current.effects()) +
            shrinkVertically(InamiMotion.current.spatial(), shrinkTowards = Alignment.Top),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Activate from", style = MaterialTheme.typography.titleSmall)
            Column(modifier = Modifier.fillMaxWidth()) {
                schedules.forEachIndexed { index, schedule ->
                    SegmentRow(
                        shape = segmentShape(index, schedules.lastIndex),
                        isSelected = selectedSchedule == schedule,
                        onClick = { haptic.quickClick(); onScheduleChange(schedule) },
                        label = when (schedule) {
                            AutomaticSleepTimerSchedule.MIDNIGHT -> "Midnight"
                            AutomaticSleepTimerSchedule.PHONE_INACTIVITY -> "Phone inactivity"
                        },
                    )
                }
            }
            AnimatedContent(
                targetState = selectedSchedule,
                transitionSpec = fadeThroughSpec(),
            ) { schedule ->
                when (schedule) {
                    AutomaticSleepTimerSchedule.MIDNIGHT -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val bedtime = settings.automaticSleepTimerBedtimeMinutes.coerceIn(0, 23 * 60 + 59)
                        Text(
                            text = "Everyday bedtime: ${formatSleepTimerClockTime(bedtime)}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Slider(
                            value = bedtime.toFloat(),
                            onValueChange = { raw ->
                                val rounded = ((raw / 15f).roundToInt() * 15).coerceIn(0, 23 * 60 + 59)
                                if (rounded != bedtime) haptic.infiniteScrollTick()
                                onBedtimeMinutesChange(rounded)
                            },
                            valueRange = 0f..(23 * 60 + 59).toFloat(),
                            steps = 95,
                        )
                    }
                    AutomaticSleepTimerSchedule.PHONE_INACTIVITY -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Activate when any selected condition is met", style = MaterialTheme.typography.titleSmall)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AutomaticSleepTimerInactivityCheck.entries.forEach { check ->
                                CheckboxSettingRow(
                                    checked = check in settings.automaticSleepTimerInactivityChecks,
                                    onCheckedChange = {
                                        haptic.microDialPrecision()
                                        onInactivityChecksChange(
                                            settings.automaticSleepTimerInactivityChecks.toggle(check),
                                        )
                                    },
                                    title = automaticSleepTimerCheckLabel(check),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckboxSettingRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun automaticSleepTimerCheckLabel(check: AutomaticSleepTimerInactivityCheck): String = when (check) {
    AutomaticSleepTimerInactivityCheck.WIFI_DISABLED -> "Wi-Fi disabled"
    AutomaticSleepTimerInactivityCheck.PHONE_LOCKED_5_MIN -> "Phone locked for more than 5 minutes"
    AutomaticSleepTimerInactivityCheck.NO_MANUAL_TRACK_CHANGE_3_SONGS ->
        "Song not manually changed for 3 songs"
    AutomaticSleepTimerInactivityCheck.SCREEN_OFF_10_MIN -> "Screen off for more than 10 minutes"
    AutomaticSleepTimerInactivityCheck.NO_TOUCH_INPUT_15_MIN -> "No touch input for 15 minutes"
    AutomaticSleepTimerInactivityCheck.LOW_MOTION -> "Device has stayed still"
    AutomaticSleepTimerInactivityCheck.DO_NOT_DISTURB_ON -> "Do Not Disturb enabled"
    AutomaticSleepTimerInactivityCheck.NOT_CHARGING -> "Phone is not charging"
    AutomaticSleepTimerInactivityCheck.HEADPHONES_DISCONNECTED -> "Headphones disconnected"
}

private fun formatSleepTimerClockTime(minutesOfDay: Int): String {
    val minutes = minutesOfDay.coerceIn(0, 23 * 60 + 59)
    val hour = minutes / 60
    val minute = minutes % 60
    val displayHour = (hour % 12).takeIf { it != 0 } ?: 12
    val period = if (hour < 12) "AM" else "PM"
    return "$displayHour:${minute.toString().padStart(2, '0')} $period"
}

@Composable
private fun StreamLikeDownloadSourceSelector(
    selected: StreamLikeDownloadSource,
    soulseekEnabled: Boolean,
    streamingEnabled: Boolean,
    onSelect: (StreamLikeDownloadSource) -> Unit,
) {
    val entries = buildList {
        if (soulseekEnabled) add(StreamLikeDownloadSource.SOULSEEK to "Prefer Soulseek (lossless)")
        if (streamingEnabled) add(StreamLikeDownloadSource.YOUTUBE_MUSIC to "YouTube Music (yt-dlp)")
    }
    if (entries.isEmpty()) {
        Text(
            text = "Enable a provider above",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val effectiveSelected = entries.firstOrNull { it.first == selected }?.first ?: entries.first().first
    LaunchedEffect(effectiveSelected) {
        if (effectiveSelected != selected) onSelect(effectiveSelected)
    }
    val haptic = LocalHapticController.current
    Column(modifier = Modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, (source, label) ->
            SegmentRow(
                shape = segmentShape(index, entries.lastIndex),
                isSelected = effectiveSelected == source,
                onClick = { haptic.quickClick(); onSelect(source) },
                label = label,
            )
        }
    }
}

@Composable
internal fun LyricsSourceSelector(
    selected: LyricsSource,
    onSelect: (LyricsSource) -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        LyricsSourceOptions.forEachIndexed { index, option ->
            LyricsSourceOptionRow(
                option = option,
                selected = selected == option.source,
                first = index == 0,
                last = index == LyricsSourceOptions.lastIndex,
                onClick = {
                    if (selected != option.source) {
                        haptic.quickClick()
                        onSelect(option.source)
                    }
                },
            )
        }
    }
}

private class LyricsSourceOption(
    val source: LyricsSource,
    val label: String,
    val description: String,
    val icon: ImageVector,
)

private val LyricsSourceOptions = listOf(
    LyricsSourceOption(
        LyricsSource.PREFER_ONLINE,
        "Prefer online",
        "Use synced lyrics from your files, otherwise fetch synced lyrics online.",
        Icons.Filled.Cloud,
    ),
    LyricsSourceOption(
        LyricsSource.PREFER_LOCAL,
        "Prefer local",
        "Use lyrics from your files first and fetch online only when none exist.",
        Icons.Filled.PhoneAndroid,
    ),
    LyricsSourceOption(
        LyricsSource.LOCAL_ONLY,
        "Local only",
        "Only use lyrics stored in or next to your music files.",
        Icons.Filled.CloudOff,
    ),
    LyricsSourceOption(
        LyricsSource.NONE,
        "None",
        "Don't load lyrics for any song.",
        Icons.Filled.SubtitlesOff,
    ),
)

@Composable
private fun LyricsSourceOptionRow(
    option: LyricsSourceOption,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spatial = InamiMotion.current.spatial<Dp>()
    val topCorner by animateDpAsState(if (selected || first) 24.dp else 6.dp, spatial)
    val bottomCorner by animateDpAsState(if (selected || last) 24.dp else 6.dp, spatial)
    val containerColor by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        InamiMotion.current.effects(),
    )
    val contentColor by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurface,
        InamiMotion.current.effects(),
    )
    val iconContainer by animateColorAsState(
        if (selected) colors.primary else colors.secondaryContainer,
        InamiMotion.current.effects(),
    )
    val iconTint by animateColorAsState(
        if (selected) colors.onPrimary else colors.onSecondaryContainer,
        InamiMotion.current.effects(),
    )
    val top = topCorner.coerceAtLeast(0.dp)
    val bottom = bottomCorner.coerceAtLeast(0.dp)
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsIconTile(option.icon, iconContainer, iconTint, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(option.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    option.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) contentColor else colors.onSurfaceVariant,
                )
            }
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(InamiMotion.current.effects()) + scaleIn(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.effects()) + scaleOut(InamiMotion.current.spatial()),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null)
            }
        }
    }
}

@Composable
private fun ManageTabs(
    enabled: List<LibraryTab>,
    onChange: (List<LibraryTab>) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Manage tabs",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "Choose which tabs appear in your library.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            LibraryTab.entries.forEach { tab ->
                val isOn = tab in enabled
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = isOn,
                        enabled = !isOn || enabled.size > 1,
                        onCheckedChange = { on ->
                            haptic.microDialPrecision()
                            val next = if (on) enabled + tab else enabled - tab
                            if (next.isNotEmpty()) onChange(next)
                        },
                    )
                    Text(
                        text = tab.name.lowercase().replaceFirstChar(Char::uppercase),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
        OutlinedButton(
            onClick = {
                haptic.quickClick()
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Done")
        }
    }
}

private fun segmentShape(index: Int, lastIndex: Int): RoundedCornerShape = when {
    index == 0 && index == lastIndex -> RoundedCornerShape(16.dp)
    index == 0 -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    index == lastIndex -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
    else -> RoundedCornerShape(0.dp)
}

@Composable
private fun SegmentRow(
    shape: RoundedCornerShape,
    isSelected: Boolean,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    label: String,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = InamiMotion.current.effects(),
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = InamiMotion.current.effects(),
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            leading?.invoke()
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                color = contentColor,
            )
            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn(InamiMotion.current.effects()) + scaleIn(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.effects()) + scaleOut(InamiMotion.current.spatial()),
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}


@Composable
fun <S> fadeThroughSpec(): AnimatedContentTransitionScope<S>.() -> ContentTransform {
    val motion = InamiMotion.current
    return { fadeThroughTransition(motion) }
}

internal fun InamiMotion.fadeThroughEnter(): FiniteAnimationSpec<Float> = effects<Float>().delayedBy(FADE_THROUGH_DELAY_MS)

fun fadeThroughTransition(motion: InamiMotion): ContentTransform =
    (fadeIn(motion.fadeThroughEnter()) + slideInVertically(motion.spatial()) { it / 10 }) togetherWith
        (fadeOut(motion.effects()) +
            slideOutVertically(motion.spatial()) { -it / 12 })

private const val FADE_THROUGH_DELAY_MS = 60

@Composable
private fun StreamingFallbackSettingsRows(
    settings: AppSettings,
    onChange: ((StreamingFallbackSettings) -> StreamingFallbackSettings) -> Unit,
) {
    val fallbacks = settings.streamingFallbacks
    val on = fallbacks.enabled
    val adaptive = hiltViewModel<AdaptiveViewModel>()
    val adaptiveUi by adaptive.ui.collectAsStateWithLifecycle()
    val adaptiveBusy = adaptiveUi?.busy.orEmpty()
    val streamSources = adaptiveUi?.sourceAreas
        ?.firstOrNull { it.area == StreamFallbackSource.AREA }
        ?.sources
        .orEmpty()
    val alternateClient = streamSources.firstOrNull { it.name == StreamFallbackSource.ALTERNATE_CLIENT }
    val soundCloudSource = streamSources.firstOrNull { it.name == StreamFallbackSource.SOUNDCLOUD }
    val invidiousSource = streamSources.firstOrNull { it.name == StreamFallbackSource.INVIDIOUS }
    val youTubeSource = streamSources.firstOrNull { it.name == StreamFallbackSource.YOUTUBE }
    SettingsSubheader("Fallbacks")
    SwitchRow(
        title = "Use fallbacks",
        subtitle = if (on) "Try other sources when one fails" else "Own source only",
        checked = on,
        onCheckedChange = { enabled -> onChange { it.copy(enabled = enabled) } },
    )
    if (settings.streamingEnabled) {
        FallbackRowVisibility(on) {
            Column {
                SwitchRow(
                    title = "Alternate YouTube client",
                    subtitle = "Faster starts, skips bot checks",
                    checked = fallbacks.directClientFallback,
                    onCheckedChange = { enabled -> onChange { it.copy(directClientFallback = enabled) } },
                )
                StreamFallbackStatus(
                    source = alternateClient,
                    busy = alternateClient?.key?.let { it in adaptiveBusy } == true,
                    onAlwaysUse = { alternateClient?.let { adaptive.restoreSource(it, keepOn = true) } },
                )
            }
        }
        FallbackRowVisibility(on) {
            SwitchRow(
                title = "YouTube Music search fallback",
                subtitle = "Repeat a refused YouTube search on YouTube Music.",
                checked = fallbacks.youTubeMusicSearchFallback,
                onCheckedChange = { enabled -> onChange { it.copy(youTubeMusicSearchFallback = enabled) } },
            )
        }
        FallbackRowVisibility(on) {
            Column {
                SwitchRow(
                    title = "SoundCloud fallback",
                    subtitle = "Play an exact SoundCloud match when YouTube fails",
                    checked = fallbacks.soundCloudFallback,
                    onCheckedChange = { enabled -> onChange { it.copy(soundCloudFallback = enabled) } },
                )
                StreamFallbackStatus(
                    source = soundCloudSource,
                    busy = soundCloudSource?.key?.let { it in adaptiveBusy } == true,
                    onAlwaysUse = { soundCloudSource?.let { adaptive.restoreSource(it, keepOn = true) } },
                )
            }
        }
        FallbackRowVisibility(on) {
            Column {
                SwitchRow(
                    title = "Invidious fallback",
                    subtitle = "Hides your address from YouTube. The instance sees what you play.",
                    checked = fallbacks.invidiousFallback,
                    onCheckedChange = { enabled -> onChange { it.copy(invidiousFallback = enabled) } },
                )
                StreamFallbackStatus(
                    source = invidiousSource,
                    busy = invidiousSource?.key?.let { it in adaptiveBusy } == true,
                    onAlwaysUse = { invidiousSource?.let { adaptive.restoreSource(it, keepOn = true) } },
                )
            }
        }
        FallbackRowVisibility(on && fallbacks.invidiousFallback) {
            InvidiousInstancesField(
                value = fallbacks.invidiousInstances,
                onValueChange = { instances -> onChange { it.copy(invidiousInstances = instances) } },
            )
        }
        FallbackRowVisibility(on) {
            ParallelFallbacksRow(
                value = fallbacks.parallelFallbacks,
                onValueChange = { count -> onChange { it.copy(parallelFallbacks = count) } },
            )
        }
    }
    if (settings.streamingEnabled && settings.soundCloudSearchEnabled) {
        FallbackRowVisibility(on) {
            Column {
                SwitchRow(
                    title = "YouTube fallback for SoundCloud",
                    subtitle = "Find it on YouTube when SoundCloud fails",
                    checked = fallbacks.youTubeFallbackForSoundCloud,
                    onCheckedChange = { enabled -> onChange { it.copy(youTubeFallbackForSoundCloud = enabled) } },
                )
                StreamFallbackStatus(
                    source = youTubeSource,
                    busy = youTubeSource?.key?.let { it in adaptiveBusy } == true,
                    onAlwaysUse = { youTubeSource?.let { adaptive.restoreSource(it, keepOn = true) } },
                )
            }
        }
    }
    SwitchRow(
        title = "Skip songs that can't play",
        subtitle = "Skip instead of stopping",
        checked = fallbacks.skipUnplayable,
        onCheckedChange = { enabled -> onChange { it.copy(skipUnplayable = enabled) } },
    )
    if (on && settings.streamingEnabled) {
        SettingsExplainer(
            "The alternate YouTube client asks YouTube once, without a bot check; NewPipe and yt-dlp take over when it's refused. " +
                "SoundCloud fallback only plays uploads with the same title, artist and length. " +
                "Parallel fallbacks start alongside the song's own source, which still wins if it answers within two seconds. " +
                "Adapt Inami to me watches these too: one that keeps failing while another plays starts 1 s late, then sits out for a week. " +
                "A song a fallback cannot match never counts against it.",
        )
    }
}

@Composable
internal fun FallbackRowVisibility(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        content()
    }
}

@Composable
private fun InvidiousInstancesField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    var draft by remember(value) { mutableStateOf(value) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null) },
            modifier = Modifier.weight(1f),
            label = { Text("Invidious instances") },
            supportingText = {
                Text("Comma or line separated. Empty uses the public list.")
            },
            minLines = 1,
            maxLines = 4,
        )
        TextButton(
            onClick = { onValueChange(draft.trim()) },
            enabled = draft.trim() != value,
            shapes = ButtonDefaults.shapes(),
        ) { Text("Apply") }
    }
}

@Composable
private fun NewPipeResolveAmountControl(
    value: Int,
    onChange: (Int) -> Unit,
) {
    var sliderValue by remember(value) { mutableFloatStateOf(value.coerceIn(1, 24).toFloat()) }
    val haptic = LocalHapticController.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsRowIcon(title = "NewPipe resolve amount")
            Text(
                text = "NewPipe resolve amount",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = sliderValue.roundToInt().toString(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = sliderValue,
            onValueChange = {
                if (it.roundToInt() != sliderValue.roundToInt()) haptic.infiniteScrollTick()
                sliderValue = it
            },
            onValueChangeFinished = { onChange(sliderValue.roundToInt()) },
            valueRange = 1f..24f,
            steps = 22,
        )
    }
}

@Composable
private fun VolumeNormalizationSettings(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    SwitchRow(
        title = "Volume normalization",
        subtitle = "Even out loudness between songs",
        checked = enabled,
        onCheckedChange = onEnabledChange,
    )
}

@Composable
fun AccentPicker(selected: Long?, onSelect: (Long?) -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptic = LocalHapticController.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RgbSliderBox(selected = selected, isDark = isDark, onSelect = onSelect)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        selected?.let { resolvedAccentColor(it, isDark) }
                            ?: MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
            Text(
                text = selected?.let { "Custom accent" } ?: "No custom accent",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (selected != null) {
                TextButton(onClick = { haptic.quickClick(); onSelect(null) }, shapes = ButtonDefaults.shapes()) { Text("Reset") }
            }
        }
    }
}

private fun colorAtFraction(fraction: Float): Long {
    val hue = (fraction.coerceIn(0f, 1f) * 359.9f)
    val color = Color.hsv(hue, 1f, 1f)
    return color.toArgb().toLong() and 0xFFFFFFFFL
}

private fun resolvedAccentColor(seed: Long, isDark: Boolean): Color =
    ThemePresets.schemeFromSeed(seed, dark = isDark).primary

private fun hueFraction(argb: Long): Float {
    val color = Color(argb)
    val max = maxOf(color.red, color.green, color.blue)
    val min = minOf(color.red, color.green, color.blue)
    val delta = max - min
    if (delta == 0f) return 0f
    val hue = when (max) {
        color.red -> 60f * (((color.green - color.blue) / delta) % 6f)
        color.green -> 60f * (((color.blue - color.red) / delta) + 2f)
        else -> 60f * (((color.red - color.green) / delta) + 4f)
    }
    return ((hue + 360f) % 360f / 359.9f).coerceIn(0f, 1f)
}

internal fun ytDlpArgumentsError(value: String): String? = runCatching {
    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var escaping = false
    value.forEach { char ->
        when {
            escaping -> { current.append(char); escaping = false }
            char == '\\' && quote == '"' -> escaping = true
            quote != null && char == quote -> quote = null
            quote == null && (char == '\'' || char == '"') -> quote = char
            quote == null && char.isWhitespace() -> if (current.isNotEmpty()) { tokens += current.toString(); current.clear() }
            else -> current.append(char)
        }
    }
    require(quote == null) { "Close the quoted argument" }
    if (current.isNotEmpty()) tokens += current.toString()
    val forbidden = setOf("--exec", "--exec-before-download", "--output", "-o", "--paths", "-P", "--config-locations")
    require(tokens.none { it.substringBefore('=') in forbidden }) { "File, output, config and command flags are managed by Inami" }
    require(tokens.none { it.startsWith("http://") || it.startsWith("https://") }) { "URLs are not allowed in custom flags" }
}.exceptionOrNull()?.message

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

@Composable
private fun RgbSliderBox(selected: Long?, isDark: Boolean, onSelect: (Long?) -> Unit) {
    val shape = MaterialTheme.shapes.largeIncreased
    val haptic = LocalHapticController.current
    var fraction by remember { mutableFloatStateOf(selected?.let(::hueFraction) ?: 0f) }
    val accentGradient = remember(isDark) {
        List(13) { index -> resolvedAccentColor(colorAtFraction(index / 12f), isDark) }
    }
    LaunchedEffect(selected) { selected?.let { fraction = hueFraction(it) } }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(accentGradient))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    haptic.microDialPrecision()
                    fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    onSelect(colorAtFraction(fraction))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val newFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    if ((newFraction * 100).toInt() != (fraction * 100).toInt()) haptic.infiniteScrollTick()
                    fraction = newFraction
                    onSelect(colorAtFraction(fraction))
                }
            },
    ) {
        val thumbOffset = 4.dp + (maxWidth - 18.dp) * fraction
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = thumbOffset)
                .size(14.dp)
                .clip(CircleShape)
                .background(resolvedAccentColor(colorAtFraction(fraction), isDark))
                .border(3.dp, Color.White, CircleShape),
        )
    }
}
