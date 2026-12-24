@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.State
import com.tanos.inami.feature.shell.settings.accounts.AccountsSettings
import com.tanos.inami.feature.shell.settings.accounts.FallbackSettings
import com.tanos.inami.feature.shell.settings.accounts.SpotifySettings
import com.tanos.inami.feature.shell.settings.accounts.YouTubeSettings
import com.tanos.inami.feature.shell.settings.backup.BackupSettings
import com.tanos.inami.feature.shell.settings.directory.SettingsDirectoryViewModel
import com.tanos.inami.feature.shell.settings.explore.FeaturePlace
import com.tanos.inami.feature.shell.settings.explore.exploreFeatures
import com.tanos.inami.feature.shell.settings.explore.explorePage
import com.tanos.inami.feature.shell.settings.explore.exploreSearchKey
import com.tanos.inami.feature.shell.settings.help.DeveloperTools
import com.tanos.inami.feature.shell.settings.help.HelpSettings
import com.tanos.inami.feature.shell.settings.home.HomeTabsSettings
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoSettings
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import java.util.Calendar
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.DownloadFolderProblem
import androidx.compose.ui.graphics.Shape
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.PullSearchState
import com.tanos.inami.designsystem.component.rememberPullSearchState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import androidx.compose.material3.LinearWavyProgressIndicator
import com.tanos.inami.designsystem.delayedBy
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.AnimatedContentTransitionScope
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SubtitlesOff
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.Icons
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import com.tanos.inami.data.TranslationBatchState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.streaming.download.DownloadItem
import com.tanos.inami.model.AnimationSpeed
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
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.rememberFeatureStatus
import com.tanos.inami.designsystem.health.thumbIcon
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.StreamLikeDownloadSource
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

internal fun readableTreeUri(uri: String): String {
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
    onBottomBarAlbumBackdropChange: (Boolean) -> Unit = {},
    onMiniPlayerSkipButtonChange: (Boolean) -> Unit = {},
    onMiniPlayerPlayButtonFilledChange: (Boolean) -> Unit = {},
    onExpressiveVibrationsEnabledChange: (Boolean) -> Unit = {},
    onReduceMotionChange: (com.tanos.inami.model.ReduceMotion) -> Unit = {},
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
    onScrobblingChange: (Boolean) -> Unit = {},
    onReplaceSettingsWithProfileChange: (Boolean) -> Unit = {},
    onOfflineModeChange: (Boolean) -> Unit = {},
    onLastFmTrackingChange: (Boolean) -> Unit = {},
    onAutomaticCommentFetchChange: (Boolean) -> Unit = {},
    onCommentProfilePicturesChange: (Boolean) -> Unit = {},
    onTranslationsEnabledChange: (Boolean) -> Unit = {},
    onSingleTranslationEngineChange: (Boolean) -> Unit = {},
    onOnlineSongPreloadingChange: (Boolean) -> Unit = {},
    onAutoplaySimilarSongsChange: (Boolean) -> Unit = {},
    onFreshMixSuggestionsChange: (Boolean) -> Unit = {},
    onLastFmRecommendationImprovementChange: (Boolean) -> Unit = {},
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
    onAutoEnrichOnlineOnlyChange: (Boolean) -> Unit = {},
    onMinimalQuickFilterChange: (Boolean) -> Unit = {},
    onOpenMetadataInspector: () -> Unit = {},
    onOpenSongInfo: (SongInfoDestination) -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenTaildrive: () -> Unit = {},
    onExportSyncedLyrics: () -> Unit = {},
    onCancelLyricsExport: () -> Unit = {},
    onStreamLikeDownloadSourceChange: (StreamLikeDownloadSource) -> Unit = {},
    onMaxConcurrentDownloadsChange: (Int) -> Unit = {},
    onDownloadOnWifiOnlyChange: (Boolean) -> Unit = {},
    onResolveImportDownloadsChange: (Boolean) -> Unit = {},
    onPickDownloadFolder: () -> Unit = {},
    accountActions: (OnlineService) -> OnlineAccountActions,
    onYouTubeMusicAutoDownloadPlaylistsChange: (Boolean) -> Unit = {},
    onYouTubeMusicAutoDownloadLikedChange: (Boolean) -> Unit = {},
    onYouTubeMusicStartDownloads: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onRunSetupAgain: () -> Unit = {},
) {
    val motion = InamiMotion.current
    var settingsSearchQuery by rememberSaveable { mutableStateOf("") }
    val directoryListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val haptic = LocalHapticController.current

    LaunchedEffect(searchActive) {
        if (!searchActive) settingsSearchQuery = ""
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
                val openPage = LocalOpenProviderRoute.current
                SettingsSearchActionRow(
                    title = entry.title,
                    description = entry.description,
                    actionLabel = "Open",
                    onClick = {
                        onSearchActiveChange(false)
                        when (val place = exploreFeatures.firstOrNull { exploreSearchKey(it) == entry.key }?.place) {
                            is FeaturePlace.Page -> openPage(place.route)
                            is FeaturePlace.Setting -> onOpenCategory(place.page, place.key)
                            FeaturePlace.SleepSheet, null -> onOpenCategory(entry.category, entry.key)
                        }
                    },
                )
            }
        } else {
            val selectedSettingTitle = remember(selectedSettingId) {
                settingsSearchEntries.firstOrNull { it.key == selectedSettingId }?.title
            }
            val settingsPane: @Composable (SettingsCategory?, Modifier, Boolean) -> Unit =
                { visibleCategory, paneModifier, showBack ->
                    CompositionLocalProvider(
                        LocalSettingsSearchTargetTitle provides selectedSettingTitle.takeIf {
                            visibleCategory == selectedCategory
                        },
                    ) {
                    val paneListState = if (visibleCategory == null) directoryListState else rememberLazyListState()
                    val providers = LocalProviders.current
                    val directory = if (visibleCategory == null) hiltViewModel<SettingsDirectoryViewModel>() else null
                    val directoryLines = directory?.lines?.collectAsStateWithLifecycle() ?: NoDirectoryLines
                    val budsSeen = directory?.galaxyBudsSeen?.collectAsStateWithLifecycle()?.value == true
                    val directoryRows = remember(providers, budsSeen) { settingsDirectoryRows(providers, budsSeen) }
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
        }
                            }
                            item(key = "adaptive-directory") {
                                val onSectionOpened = LocalSettingsSectionTelemetry.current
                                AdaptiveDirectoryItems(
                                    showPendingCard = downloadItems.activeDownloads().isEmpty(),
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
                                rows = directoryRows,
                                lines = directoryLines,
                                selected = selectedCategory.takeIf { allowTwoPane },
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
    if (visibleCategory == SettingsCategory.EXPLORE) explorePage(providers, onOpenSetting = onOpenCategory)

    settingsSection(SettingsCategory.PERSONALIZATION, visibleCategory, providers) {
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
        RunningTasksSettings(settings = settings, viewModel = hiltViewModel())
        AdaptiveSettingsSection()
    }

    settingsSection(SettingsCategory.HOME, visibleCategory, providers) {
        HomeTabsSettings(settings = settings, onOpenCategory = onOpenCategory)
    }

    settingsSection(SettingsCategory.WIDGETS, visibleCategory, providers) {}

    settingsSection(SettingsCategory.NOTIFICATIONS, visibleCategory, providers) {
        NotificationsCategoryContent()
    }

    settingsSection(SettingsCategory.PLAYBACK, visibleCategory, providers) {
        SettingsSubheader("Sound")
        SettingsNavigationRow(
            icon = settingsIconFor("Equalizer"),
            title = "Equalizer",
            subtitle = if (settings.equalizer.enabled) "On" else "Off",
            onClick = onOpenEqualizer,
        )
        SettingsFeatureLine(FeatureId.EQUALIZER)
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
                subtitle = "Similar songs when the queue ends",
                checked = settings.autoplaySimilarSongs && online,
                onCheckedChange = onAutoplaySimilarSongsChange,
                feature = FeatureId.AUTOPLAY,
            )
            SwitchRow(
                title = "Fresh mix suggestions",
                subtitle = "Offer a new mix after a few skips or a long break",
                checked = settings.freshMixSuggestions && settings.autoplaySimilarSongs && online,
                onCheckedChange = onFreshMixSuggestionsChange,
                feature = FeatureId.FRESH_MIX,
            )
        }
        SwitchRow(
            title = "Improve Song Radio with Last.fm",
            subtitle = "Reorder radio picks with your profile",
            checked = settings.lastFmRecommendationImprovementEnabled && profile.isLoggedIn,
            onCheckedChange = onLastFmRecommendationImprovementChange,
            feature = FeatureId.LAST_FM_RADIO,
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

    settingsSection(SettingsCategory.PLAYER, visibleCategory, providers) {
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
        SettingsSubheader("Mini player")
        SwitchRow(
            title = "Skip button",
            subtitle = "Next to the play button",
            checked = settings.miniPlayerSkipButton,
            onCheckedChange = onMiniPlayerSkipButtonChange,
        )
        SwitchRow(
            title = "Play circle",
            subtitle = "Round circle behind the play button",
            checked = settings.miniPlayerPlayButtonFilled,
            onCheckedChange = onMiniPlayerPlayButtonFilledChange,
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
            feature = FeatureId.LIKE_DOWNLOADS,
        )
        SwitchRow(
            title = "Love on Last.fm",
            subtitle = "Also add to Last.fm",
            checked = com.tanos.inami.model.LikeAction.LAST_FM_LOVE in settings.likeActions,
            onCheckedChange = { onLikeActionChange(com.tanos.inami.model.LikeAction.LAST_FM_LOVE, it) },
            feature = FeatureId.LAST_FM_LOVE,
        )
        SettingsSubheader("Notification")
        SettingsNavigationRow(
            icon = settingsCategoryIcon(SettingsCategory.NOTIFICATIONS),
            title = "Notifications",
            subtitle = "Status bar icon and notification buttons",
            onClick = { onOpenCategory(SettingsCategory.NOTIFICATIONS, null) },
        )
    }

    settingsSection(SettingsCategory.LYRICS, visibleCategory, providers) {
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
            onOpenLyricsSources = { onOpenSongInfo(SongInfoDestination.LYRICS) },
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
            onOpenTranslation = { onOpenCategory(SettingsCategory.TRANSLATION, null) },
        )
    }

    settingsSection(SettingsCategory.AMBIENCE, visibleCategory, providers) {
        AmbienceCategoryContent(onOpenNotificationStyle = onOpenNotificationStyle)
    }

    settingsSection(SettingsCategory.EXTERNAL_AUDIO, visibleCategory, providers) {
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

    settingsSection(SettingsCategory.HEAD_GESTURES, visibleCategory, providers) {}

    settingsSection(SettingsCategory.DEVICE_CAPABILITIES, visibleCategory, providers) {}

    settingsSection(SettingsCategory.LIBRARY, visibleCategory, providers) {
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

    settingsSection(SettingsCategory.METADATA, visibleCategory, providers) {
        SongInfoSettings(
            settings = settings,
            onOpen = onOpenSongInfo,
            onOpenCategory = { onOpenCategory(it, null) },
            onOpenInspector = onOpenMetadataInspector,
            onOnlineOnlyChange = onAutoEnrichOnlineOnlyChange,
            onBetterCoversChange = onImproveStreamedAlbumCoversChange,
        )
    }

    settingsSection(SettingsCategory.STORAGE, visibleCategory, providers) {}

    settingsSection(SettingsCategory.PLUGINS, visibleCategory, providers) {
        PluginsSettings()
    }

    settingsSection(SettingsCategory.PROVIDERS, visibleCategory, providers) {
        AccountsSettings(
            settings = settings,
            profile = profile,
            youTube = youtubeMusicConnection,
            spotify = spotifyConnection,
            accountActions = accountActions,
            onConnectLastFm = onConnectLastFm,
            onOpen = { onOpenCategory(it, null) },
        )
    }

    settingsSection(SettingsCategory.YOUTUBE_MUSIC, visibleCategory, providers) {
        YouTubeSettings(
            settings = settings,
            connection = youtubeMusicConnection,
            account = accountActions(OnlineService.YOUTUBE_MUSIC),
            onOpen = onOpenCategory,
        )
    }

    settingsSection(SettingsCategory.SPOTIFY, visibleCategory, providers) {
        SpotifySettings(
            settings = settings,
            connection = spotifyConnection,
            account = accountActions(OnlineService.SPOTIFY),
            onOpen = { onOpenCategory(it, null) },
        )
    }

    settingsSection(SettingsCategory.TAILDRIVE, visibleCategory, providers) {
        TaildriveSettings(onOpenTaildrive = onOpenTaildrive)
    }

    settingsSection(SettingsCategory.FALLBACKS, visibleCategory, providers) {
        FallbackSettings(settings = settings, onOpenSources = { onOpenCategory(SettingsCategory.PROVIDERS, null) })
    }

    settingsSection(SettingsCategory.SOULSEEK, visibleCategory, providers) {
        LocalProviders.current.uis.forEach { it.SettingsPage() }
    }

    settingsSection(SettingsCategory.DOWNLOADS, visibleCategory, providers) {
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
            onOpenSources = { onOpenCategory(SettingsCategory.PROVIDERS, null) },
            onSelect = onStreamLikeDownloadSourceChange,
        )
        SettingsSubheader("Automatic downloads")
        SwitchRow(
            title = "Download resolved songs",
            subtitle = "Save resolved online songs to your library",
            checked = settings.resolveImportDownloadsEnabled,
            onCheckedChange = onResolveImportDownloadsChange,
            feature = FeatureId.RESOLVED_DOWNLOADS,
        )
        if (providers.has(ProviderIds.YOUTUBE)) {
            YouTubeMusicAutoDownloadRows(
                settings = settings,
                connection = youtubeMusicConnection,
                autoDownload = youtubeMusicAutoDownloadState,
                actions = YouTubeMusicDownloadActions(
                    onAutoDownloadPlaylistsChange = onYouTubeMusicAutoDownloadPlaylistsChange,
                    onAutoDownloadLikedChange = onYouTubeMusicAutoDownloadLikedChange,
                    onStartDownloads = onYouTubeMusicStartDownloads,
                ),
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

    settingsSection(SettingsCategory.LAST_FM, visibleCategory, providers) {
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

    settingsSection(SettingsCategory.DISCORD, visibleCategory, providers) {
        DiscordSettingsContent(onOpenCoverSources = { onOpenSongInfo(SongInfoDestination.COVERS) })
    }

    settingsSection(SettingsCategory.NETWORKING, visibleCategory, providers) {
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

    settingsSection(SettingsCategory.CROSS_SYNCING, visibleCategory, providers) {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) { crossSyncingContent() }
    }

    settingsSection(SettingsCategory.TRANSLATION, visibleCategory, providers) {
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

    settingsSection(SettingsCategory.BACKUP_SYNC, visibleCategory, providers) {
        BackupSettings(onBackUp = onExportBackup, onRestore = onImportBackup)
    }

    settingsSection(SettingsCategory.REMOTE, visibleCategory, providers) {
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) { remoteContent() }
    }

    settingsSection(SettingsCategory.DIAGNOSTICS, visibleCategory, providers) {
        HelpSettings(
            statsOn = settings.telemetryEnabled,
            onStatsChange = onTelemetryChange,
            onOpenStats = onOpenTelemetry,
            onOpenLogs = onOpenLogs,
            tools = DeveloperTools(
                openMetadataInspector = onOpenMetadataInspector,
                openRecommendationAnalysis = onOpenRecommendationAnalysis,
                openPerformanceLab = onOpenPerfLab,
                openDebug = onOpenDebug,
            ),
        )
    }

    settingsSection(SettingsCategory.ABOUT, visibleCategory, providers) {
        AboutSettings(onRunSetupAgain = onRunSetupAgain, onOpenCategory = onOpenCategory)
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
    category: SettingsCategory,
    visibleCategory: SettingsCategory?,
    providers: ProviderEnvironment,
    content: @Composable () -> Unit,
) {
    if (visibleCategory != category || !category.isAvailable(providers)) return
    item(key = "content-${category.name}") {
        CompositionLocalProvider(LocalSettingsGroupTint provides category.groupTint()) {
            SettingsGroupedColumn {
                if (category in OnlinePages) OfflineNotice()
                content()
            }
        }
    }
}

private fun List<DownloadItem>.activeDownloads(): List<DownloadItem> = filter {
    it.state is DownloadState.Queued || it.state is DownloadState.Running
}

private val NoDirectoryLines: State<Map<SettingsCategory, String?>> = mutableStateOf(emptyMap())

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

/**
 * With a [feature], turning the switch on first asks for whatever that feature still lacks, and a line under the row
 * says what is missing if it breaks later.
 */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    optimistic: Boolean = true,
    icon: ImageVector? = null,
    feature: FeatureId? = null,
) {
    val haptic = LocalHapticController.current
    val health = LocalFeatureHealth.current
    val status = feature?.let { rememberFeatureStatus(it).value }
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
                if (optimistic && (feature == null || !value)) pending = value
                health.toggle(feature, value) { onCheckedChange(value) }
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
            checkedIcon = status.thumbIcon,
        )
    }
    if (feature != null) SettingsFeatureLine(feature)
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
            Text("Start it", style = MaterialTheme.typography.titleSmall)
            Column(modifier = Modifier.fillMaxWidth()) {
                schedules.forEachIndexed { index, schedule ->
                    SegmentRow(
                        shape = segmentShape(index, schedules.lastIndex),
                        isSelected = selectedSchedule == schedule,
                        onClick = { haptic.quickClick(); onScheduleChange(schedule) },
                        label = when (schedule) {
                            AutomaticSleepTimerSchedule.MIDNIGHT -> "Every night"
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
                        val context = LocalContext.current
                        SettingsSliderRow(
                            title = "Bedtime",
                            value = settings.automaticSleepTimerBedtimeMinutes.toFloat(),
                            valueRange = 0f..LastBedtimeMinutes.toFloat(),
                            steps = LastBedtimeMinutes / BedtimeStepMinutes - 1,
                            valueLabel = { formatClockTime(context, it.roundToInt()) },
                            onValueCommit = { onBedtimeMinutesChange(it.roundToInt()) },
                            icon = settingsIconFor("Automatic sleep timer"),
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

private const val BedtimeStepMinutes = 15
private const val LastBedtimeMinutes = 23 * 60 + 45

/** Follows the phone's 12 or 24 hour clock. */
private fun formatClockTime(context: Context, minutesOfDay: Int): String {
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
        set(Calendar.MINUTE, minutesOfDay % 60)
    }
    return DateFormat.getTimeFormat(context).format(time.time)
}

@Composable
private fun StreamLikeDownloadSourceSelector(
    selected: StreamLikeDownloadSource,
    soulseekEnabled: Boolean,
    streamingEnabled: Boolean,
    onOpenSources: () -> Unit,
    onSelect: (StreamLikeDownloadSource) -> Unit,
) {
    val entries = buildList {
        if (soulseekEnabled) add(StreamLikeDownloadSource.SOULSEEK to "Prefer Soulseek (lossless)")
        if (streamingEnabled) add(StreamLikeDownloadSource.YOUTUBE_MUSIC to "YouTube Music (yt-dlp)")
    }
    if (entries.isEmpty()) {
        SettingsActionRow(
            title = "Nothing to download from yet",
            subtitle = "Turn on a music source first",
            actionLabel = "Choose",
            onClick = onOpenSources,
            icon = settingsIconFor("Download source"),
        )
        return
    }
    val effectiveSelected = entries.firstOrNull { it.first == selected }?.first ?: entries.first().first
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
private fun VolumeNormalizationSettings(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    SwitchRow(
        title = "Volume normalization",
        subtitle = "Even out loudness between songs",
        checked = enabled,
        onCheckedChange = onEnabledChange,
        feature = FeatureId.VOLUME_LEVELLING,
    )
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
