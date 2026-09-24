package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tanos.inami.data.SettingsRuntime
import com.tanos.inami.data.LibraryManagementState
import com.tanos.inami.data.LyricsExportService
import com.tanos.inami.data.StreamingService
import com.tanos.inami.data.LyricsIndexService
import androidx.compose.foundation.layout.Box
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.TranslationBatchService
import com.tanos.inami.data.TranslationBatchState
import com.tanos.inami.data.DesktopSettingsActions
import com.tanos.inami.data.CrossSyncActionState
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.app.FolderContent
import com.tanos.inami.feature.player.SleepTimerSheet
import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsController
import com.tanos.inami.feature.shell.settings.remote.RemoteSettingsContent
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.SyncProvider
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.feature.streaming.download.DownloadItem
import com.tanos.inami.playback.SleepTimerState
import com.tanos.inami.platform.PathRef
import kotlinx.coroutines.launch

@Composable
fun StatefulSettingsScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    selectedCategory: SettingsCategory?,
    onSelectedCategoryChange: (SettingsCategory?) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    searchActive: Boolean = false,
    onSearchActiveChange: (Boolean) -> Unit = {},
    allowTwoPane: Boolean = true,
    settingsRuntime: SettingsRuntime? = null,
    lyricsExportService: LyricsExportService? = null,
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
    /** "Control other devices"; null where this app cannot control others. */
    remoteClientSettings: RemoteClientSettingsController? = null,
    /** "Allow this device to be controlled"; null where hosting is not available (Windows today). */
    remoteHostSettings: RemoteHostSettingsController? = null,
    layoutMode: InamiLayoutMode = InamiLayoutMode.Expanded,
) {
    var sleepTimerVisible by remember { mutableStateOf(false) }
    var floatingLyricsCustomizerVisible by remember { mutableStateOf(false) }
    var playerPanel by remember { mutableStateOf<PlayerSettingsPanel?>(null) }
    var playerUndoSnapshot by remember { mutableStateOf<AppSettings?>(null) }
    var librarySourcesVisible by remember { mutableStateOf(false) }
    var metadataPanel by remember { mutableStateOf<MetadataPanel?>(null) }
    var downloadsVisible by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val desktopCallbacks = remember(desktopSettingsActions, settings, onSettingsChange, coroutineScope) {
        DesktopSettingsUiActions(desktopSettingsActions, settings, onSettingsChange, coroutineScope)
    }
    val mutations = remember(settings, onSettingsChange) { SettingsMutations(settings, onSettingsChange) }
    var metadataSelection by remember(settings.metadataEnricherOptions) { mutableStateOf(settings.metadataEnricherOptions) }
    fun updatePlayer(transform: AppSettings.() -> AppSettings) {
        if (playerUndoSnapshot == null) playerUndoSnapshot = settings
        onSettingsChange(settings.transform())
    }
    val sleepTimerState by settingsRuntime?.sleepTimerState?.collectAsState()
        ?: remember { mutableStateOf<SleepTimerState>(SleepTimerState.Inactive) }
    val lyricsExportState by lyricsExportService?.state?.collectAsState()
        ?: remember { mutableStateOf<LyricsExportUiState>(LyricsExportUiState.Idle) }
    val streamingEngine by streamingService?.engineState?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.data.StreamingEngineState()) }
    val soulseekConnection by streamingService?.soulseekState?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.data.SoulseekConnectionState()) }
    val downloadItems by streamingService?.downloads?.collectAsState()
        ?: remember { mutableStateOf(emptyList<com.tanos.inami.data.DesktopDownloadItem>()) }
    val lyricsIndexState by lyricsIndexService?.state?.collectAsState()
        ?: remember { mutableStateOf<com.tanos.inami.data.IndexState>(com.tanos.inami.data.IndexState.Idle) }
    val metadataState by metadataService?.state?.collectAsState()
        ?: remember { mutableStateOf<EnrichmentStatus>(EnrichmentStatus.Idle) }
    val translationBatchState by translationBatchService?.state?.collectAsState()
        ?: remember { mutableStateOf<TranslationBatchState>(TranslationBatchState.Idle) }
    val desktopAction by desktopSettingsActions?.actionState?.collectAsState()
        ?: remember { mutableStateOf<com.tanos.inami.data.DesktopActionState?>(null) }
    val youtubeConnection by desktopSettingsActions?.youtubeMusicConnection?.collectAsState()
        ?: remember { mutableStateOf<com.tanos.inami.data.YouTubeMusicConnection>(com.tanos.inami.data.YouTubeMusicConnection.Disconnected) }
    val profile by desktopSettingsActions?.profile?.collectAsState()
        ?: remember { mutableStateOf(com.tanos.inami.model.ProfileUiState()) }
    val crossSyncState by desktopSettingsActions?.crossSyncState?.collectAsState()
        ?: remember { mutableStateOf<CrossSyncActionState>(CrossSyncActionState.Idle) }
    val localPlaylists by desktopSettingsActions?.playlists?.collectAsState()
        ?: remember { mutableStateOf(emptyList()) }
    val crossSyncLinks by desktopSettingsActions?.crossSyncLinks?.collectAsState()
        ?: remember { mutableStateOf(emptyList()) }
    val qualityCandidates by metadataService?.higherQualityCandidates?.collectAsState()
        ?: remember { mutableStateOf(emptyList()) }
    val inspectorItems by metadataService?.inspectorItems?.collectAsState()
        ?: remember { mutableStateOf(emptyList()) }
    val presentedSettings = settings.copy(
        ytDlpVersion = streamingEngine.version,
        ytDlpUpdatedAtMs = if (streamingEngine.version != null) settings.ytDlpUpdatedAtMs ?: 1L else null,
    )
    SettingsScreen(
        settings = presentedSettings,
        profile = profile,
        modifier = modifier,
        contentPadding = contentPadding,
        searchActive = searchActive,
        onSearchActiveChange = onSearchActiveChange,
        selectedCategory = selectedCategory,
        onOpenCategory = { category, _ -> onSelectedCategoryChange(category) },
        onNavigateUp = { onSelectedCategoryChange(null) },
        allowTwoPane = allowTwoPane,
        dynamicColorSupported = false,
        showAndroidOnlySettings = false,
        allowAutomaticFont = false,
        sleepTimerState = sleepTimerState,
        lyricsExportState = lyricsExportState,
        canCancelLyricsExport = lyricsExportService != null,
        soulseekState = SoulseekSettingsUiState(
            connectedUsername = soulseekConnection.username,
            isLoggingIn = soulseekConnection.connecting,
            status = soulseekConnection.status,
        ),
        isStreamingEngineUpdating = streamingEngine.updating,
        downloadItems = downloadItems.map { DownloadItem(it.id, it.track.title, it.state) },
        lyricsIndexState = lyricsIndexState,
        youtubeMusicConnection = youtubeConnection,
        crossSyncingContent = {
            DesktopCrossSyncSection(
                actions = desktopSettingsActions,
                settings = settings,
                state = crossSyncState,
                localPlaylists = localPlaylists,
                remotePlaylists = (youtubeConnection as? com.tanos.inami.data.YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty(),
                links = crossSyncLinks,
                onSettingsChange = onSettingsChange,
            )
        },
        lastFmHistoryContent = {
            DesktopLastFmHistory(profile = profile, onRefresh = { desktopSettingsActions?.refreshLastFm() })
        },
        remoteContent = {
            RemoteSettingsContent(client = remoteClientSettings, host = remoteHostSettings, layoutMode = layoutMode)
        },
        translationBatchState = translationBatchState,
        onOpenSleepTimer = { if (settingsRuntime != null) sleepTimerVisible = true },
        onOpenPlayerPresets = { playerPanel = PlayerSettingsPanel.PRESETS },
        onOpenPlayerLook = { playerPanel = PlayerSettingsPanel.LOOK },
        onOpenProgressStyles = { playerPanel = PlayerSettingsPanel.PROGRESS },
        onOpenLibrarySources = { librarySourcesVisible = true },
        onExportSyncedLyrics = { lyricsExportService?.exportSyncedLyrics() },
        onCancelLyricsExport = { lyricsExportService?.cancel() },
        onUpdateEngine = { streamingService?.updateEngine() },
        onSoulseekLogin = { username, password -> streamingService?.loginSoulseek(username, password) },
        onSoulseekSignOut = { streamingService?.logoutSoulseek() },
        onStartLyricsIndex = { lyricsIndexService?.start(rebuild = true) },
        onPauseLyricsIndex = { lyricsIndexService?.pause() },
        onResumeLyricsIndex = { lyricsIndexService?.resume() },
        onCancelLyricsIndex = { lyricsIndexService?.cancel() },
        onClearLyricsIndex = { lyricsIndexService?.clear() },
        onSaveAllTranslations = { translationBatchService?.start() },
        onCancelTranslations = { translationBatchService?.cancel() },
        onRetryTranslations = { translationBatchService?.retry() },
        onOpenEnricherSettings = { metadataSelection = settings.metadataEnricherOptions; metadataPanel = MetadataPanel.CUSTOMIZE },
        onOpenSpecificEnrichment = { metadataSelection = settings.metadataEnricherOptions; metadataPanel = MetadataPanel.SPECIFIC },
        onOpenEnrichmentProgress = { onSelectedCategoryChange(SettingsCategory.METADATA_PROGRESS) },
        onApplyEnrichedFiles = { metadataService?.applyToFiles(); onSelectedCategoryChange(SettingsCategory.METADATA_PROGRESS) },
        onOpenHigherQualitySongs = { metadataService?.scanHigherQuality(); metadataPanel = MetadataPanel.HIGHER_QUALITY },
        onOpenMetadataInspector = { metadataService?.refreshInspector(); metadataPanel = MetadataPanel.INSPECTOR },
        onOpenDownloads = { downloadsVisible = true },
        onOpenTrueSongs = desktopCallbacks::showTrueSongs,
        onPickDownloadFolder = desktopCallbacks::pickDownloadFolder,
        onYouTubeMusicBrowserLogin = desktopCallbacks::browserYouTubeMusicLogin,
        onYouTubeMusicCookieFile = desktopCallbacks::importYouTubeMusicCookies,
        onYouTubeMusicRefresh = desktopCallbacks::refreshYouTubeMusic,
        onYouTubeMusicDisconnect = desktopCallbacks::disconnectYouTubeMusic,
        onYouTubeMusicStartDownloads = desktopCallbacks::startYouTubeMusicDownloads,
        onNeedDownloadFolder = desktopCallbacks::pickDownloadFolder,
        onConnectLastFm = desktopCallbacks::connectLastFm,
        onSignOutLastFm = desktopCallbacks::disconnectLastFm,
        onExportBackup = desktopCallbacks::exportBackup,
        onImportBackup = desktopCallbacks::importBackup,
        onOpenLogs = desktopCallbacks::showLogs,
        onOpenDebug = desktopCallbacks::showDebug,
        onOpenBpmPredictor = desktopCallbacks::showBpmAnalysis,
        onOpenRecommendationAnalysis = desktopCallbacks::showRecommendationAnalysis,
        onOpenTelemetry = desktopCallbacks::showTelemetry,
        enrichmentProgressContent = {
            if (metadataService != null && libraryRepository != null) {
                val settingsFlow = remember(settingsRepository, settings) {
                    settingsRepository?.observeSettings() ?: kotlinx.coroutines.flow.flowOf(settings)
                }
                val viewModel = remember(metadataService, settingsFlow, libraryRepository) {
                    EnrichmentProgressViewModel(
                        metadataService = metadataService,
                        settings = settingsFlow,
                        libraryRepository = libraryRepository,
                    )
                }
                EnrichmentProgressScreen(
                    onNavigateUp = { onSelectedCategoryChange(null) },
                    viewModel = viewModel,
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Metadata service is unavailable.")
                }
            }
        },
        onThemeModeChange = mutations::themeMode,
        onThemePresetChange = mutations::themePreset,
        onUseDynamicColorChange = mutations::dynamicColor,
        onAmoledDarkChange = mutations::amoled,
        onCustomSeedChange = mutations::customSeed,
        onSyncThemeToAlbumChange = mutations::syncTheme,
        onAutomaticSleepTimerEnabledChange = mutations::automaticTimer,
        onAutomaticSleepTimerScheduleChange = mutations::automaticTimerSchedule,
        onAutomaticSleepTimerBedtimeMinutesChange = mutations::automaticTimerMinutes,
        onAutomaticSleepTimerInactivityChecksChange = mutations::automaticTimerChecks,
        onGaplessPlaybackEnabledChange = mutations::gapless,
        onSmartShuffleEnabledChange = mutations::smartShuffle,
        onCrossfadeEnabledChange = mutations::crossfade,
        onCrossfadeDurationChange = mutations::crossfadeDuration,
        onCrossfadeCurveChange = mutations::crossfadeCurve,
        onCustomCrossfadeCurveStrengthChange = mutations::crossfadeStrength,
        onVolumeNormalizationEnabledChange = mutations::normalization,
        onVolumeNormalizationStrengthChange = mutations::normalizationStrength,
        onAppFontChange = mutations::font,
        onAnimationSpeedChange = mutations::animationSpeed,
        onVendorAnimationSpeedChange = mutations::vendorAnimationSpeed,
        onCornerRadiusChange = mutations::cornerRadius,
        onTabIndicatorStyleChange = mutations::tabIndicator,
        onExpressiveVibrationsEnabledChange = mutations::vibration,
        onEnabledTabsChange = mutations::enabledTabs,
        onScrobblingChange = mutations::scrobbling,
        onReplaceSettingsWithProfileChange = mutations::replaceProfile,
        onSoulseekSearchEnabledChange = mutations::soulseek,
        onSoundCloudSearchEnabledChange = mutations::soundCloud,
        onStreamingEnabledChange = mutations::streaming,
        onOfflineModeChange = mutations::offline,
        onLastFmTrackingChange = mutations::lastFmTracking,
        onAutomaticCommentFetchChange = mutations::commentFetch,
        onCommentProfilePicturesChange = mutations::commentPictures,
        onTranslationsEnabledChange = mutations::translations,
        onSingleTranslationEngineChange = mutations::singleTranslator,
        onOnlineSongPreloadingChange = mutations::preloading,
        onAutoplaySimilarSongsChange = mutations::autoplay,
        onLastFmRecommendationImprovementChange = mutations::lastFmRecommendations,
        onStrictYouTubeSearchChange = mutations::strictSearch,
        onEnsureYouTubeMusicResultsChange = mutations::ensureMusic,
        onNewPipeResolveAmountChange = mutations::newPipeAmount,
        onYtDlpCustomArgumentsChange = mutations::ytDlpArguments,
        onShowExtraSearchInformationChange = mutations::extraSearchInfo,
        onDeezerArtistSearchEnabledChange = mutations::deezerArtists,
        onFindMissingAlbumSongsChange = mutations::missingAlbumSongs,
        onSearchByLyricsChange = mutations::searchLyrics,
        onLyricsPreIndexChange = mutations::preIndexLyrics,
        onFloatingLyricsChange = mutations::floatingLyrics,
        onOpenFloatingLyricsCustomizer = { floatingLyricsCustomizerVisible = true },
        onRecycleBinRetentionChange = mutations::recycleDays,
        onPlaylistShowCoversChange = mutations::playlistCovers,
        onLyricsSourceChange = mutations::lyricsSource,
        onLyricsLookChange = mutations::lyricsLook,
        onPlayerLyricsFontScaleChange = mutations::lyricsFontScale,
        onProcessLyricsChange = mutations::processLyrics,
        onTranslationProviderToggle = mutations::translationProvider,
        onConfirmMusixmatchTranslation = mutations::confirmMusixmatch,
        onTranslationOrderChange = mutations::translationOrder,
        onTranslationTargetLanguageChange = mutations::translationLanguage,
        onAutoTranslateLyricsChange = mutations::autoTranslateLyrics,
        onAutoTranslateCommentsChange = mutations::autoTranslateComments,
        onAutoSaveTranslationsChange = mutations::autoSaveTranslations,
        onPlayerSwipeModeChange = mutations::playerSwipe,
        onHideDuplicatesChange = mutations::hideDuplicates,
        onTelemetryChange = mutations::telemetry,
        onShowTranslateIconChange = mutations::translateIcon,
        onPlayerCommentButtonChange = mutations::commentButton,
        onPlayerTopShowBackChange = mutations::topBack,
        onPlayerTopShowSleepTimerChange = mutations::topSleep,
        onPlayerTopShowLyricsChange = mutations::topLyrics,
        onPlayerTopShowQueueChange = mutations::topQueue,
        onPlayerShowShuffleChange = mutations::showShuffle,
        onPlayerShowRepeatChange = mutations::showRepeat,
        onPlayerShowLikeChange = mutations::showLike,
        onPlayerShowShareChange = mutations::showShare,
        onPlayerShowDownloadChange = mutations::showDownload,
        onPlayerShowLyricsChange = mutations::showLyrics,
        onSamsungShrinkCoverOnPauseChange = mutations::samsungShrink,
        onImproveStreamedAlbumCoversChange = { onSettingsChange(settings.copy(improveStreamedAlbumCovers = it)) },
        onAutoEnrichChange = mutations::autoEnrich,
        onAutoEnrichOnlineOnlyChange = mutations::autoEnrichOnline,
        onMinimalQuickFilterChange = mutations::minimalFilter,
        onStreamLikeDownloadSourceChange = mutations::downloadSource,
        onMaxConcurrentDownloadsChange = mutations::downloadConcurrency,
        onResolveImportDownloadsChange = mutations::resolveDownloads,
        onYouTubeMusicLightMetadataChange = mutations::ytmLightMetadata,
        onYouTubeMusicAutoDownloadPlaylistsChange = mutations::ytmDownloadPlaylists,
        onYouTubeMusicAutoDownloadLikedChange = mutations::ytmDownloadLiked,
    )
    if (sleepTimerVisible && settingsRuntime != null) SleepTimerDialog(settingsRuntime, sleepTimerState) { sleepTimerVisible = false }
    desktopAction?.let { DesktopActionDialog(it, desktopSettingsActions) }
    if (downloadsVisible && streamingService != null) DownloadsDialog(downloadItems, settings, streamingService) { downloadsVisible = false }
    if (floatingLyricsCustomizerVisible) FloatingLyricsDialog(settings, onSettingsChange) { floatingLyricsCustomizerVisible = false }
    playerPanel?.let { panel -> PlayerSettingsDialog(
        panel, settings, playerUndoSnapshot, onSettingsChange,
        onDismiss = { playerPanel = null },
        onPanelChange = { playerPanel = it },
        onUndoConsumed = { playerUndoSnapshot = null },
        updatePlayer = ::updatePlayer,
    ) }
    if (librarySourcesVisible) LibrarySourcesDialog(libraryManagement, onAddLibraryRoot, onRemoveLibraryRoot, onRescanLibrary) { librarySourcesVisible = false }
    metadataPanel?.let { panel -> MetadataPanelDialog(
        panel = panel,
        settings = settings,
        selection = metadataSelection,
        state = metadataState,
        qualityCandidates = qualityCandidates,
        inspectorItems = inspectorItems,
        service = metadataService,
        settingsRepository = settingsRepository,
        libraryRepository = libraryRepository,
        onSettingsChange = onSettingsChange,
        onSelectionChange = { metadataSelection = it },
        onPanelChange = { metadataPanel = it },
    ) }
}

@Composable
private fun SleepTimerDialog(runtime: SettingsRuntime, state: SleepTimerState, onDismiss: () -> Unit) = SleepTimerSheet(
    state = state,
    onStartDuration = runtime::startSleepTimer,
    onStartEndOfTrack = runtime::startSleepTimerAtEndOfTrack,
    onExtend = runtime::extendSleepTimer,
    onCancel = runtime::cancelSleepTimer,
    onDismiss = onDismiss,
    onPause = runtime::pauseSleepTimer,
    onResume = runtime::resumeSleepTimer,
)

@Composable
private fun DesktopLastFmHistory(profile: ProfileUiState, onRefresh: () -> Unit) {
    if (!profile.isLoggedIn) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(profile.realName.ifBlank { profile.username }, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${profile.totalScrobbles} scrobbles · ${profile.scrobblesToday} today",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRefresh) { Text("Refresh") }
        }
        profile.recentTracks.take(5).forEach { track ->
            Text(
                "${track.artist} — ${track.name}${if (track.isNowPlaying) " · now playing" else ""}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FloatingLyricsDialog(settings: AppSettings, onChange: (AppSettings) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(Modifier.widthIn(max = 620.dp).heightIn(max = 760.dp), shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column {
                DialogTitle("Floating lyrics", onDismiss)
                FloatingLyricsCustomizerScreen(
                    settings = settings,
                    modifier = Modifier.weight(1f),
                    onBgColorChange = { onChange(settings.copy(floatingLyricsBgColor = it)) },
                    onTextColorChange = { onChange(settings.copy(floatingLyricsTextColor = it)) },
                    onFontChange = { onChange(settings.copy(floatingLyricsFont = it)) },
                    onFontSizeChange = { onChange(settings.copy(floatingLyricsFontSizeSp = it)) },
                    onCornerRadiusChange = { onChange(settings.copy(floatingLyricsCornerRadiusDp = it)) },
                    onPaddingChange = { onChange(settings.copy(floatingLyricsPaddingDp = it)) },
                    onLineCountChange = { onChange(settings.copy(floatingLyricsLineCount = it)) },
                    onLockedChange = { onChange(settings.copy(floatingLyricsLocked = it)) },
                    onAnimationChange = { onChange(settings.copy(floatingLyricsAnimation = it)) },
                    onOpacityChange = { onChange(settings.copy(floatingLyricsOpacity = it)) },
                    onNoBackgroundChange = { onChange(settings.copy(floatingLyricsNoBackground = it)) },
                    onAutoContrastChange = { onChange(settings.copy(floatingLyricsAutoContrast = it)) },
                )
            }
        }
    }
}

@Composable
private fun PlayerSettingsDialog(
    panel: PlayerSettingsPanel,
    settings: AppSettings,
    undo: AppSettings?,
    onChange: (AppSettings) -> Unit,
    onDismiss: () -> Unit,
    onPanelChange: (PlayerSettingsPanel) -> Unit,
    onUndoConsumed: () -> Unit,
    updatePlayer: (AppSettings.() -> AppSettings) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(Modifier.widthIn(max = 900.dp).heightIn(min = 560.dp, max = 780.dp), shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column {
                DialogTitle(panel.title, onDismiss)
                when (panel) {
                    PlayerSettingsPanel.PRESETS -> PlayerPresetScreen(settings, { layout, options -> onChange(settings.applyPlayerCustomization(layout, options)); onDismiss() }, Modifier.weight(1f))
                    PlayerSettingsPanel.PROGRESS -> ProgressBarStyleScreen(
                        settings.progressBarStyle, settings.progressBarStateStyles, settings.fluidProgressEnabled,
                        { updatePlayer { copy(progressBarStyle = it) } }, { updatePlayer { copy(progressBarStateStyles = it) } },
                        { updatePlayer { copy(fluidProgressEnabled = it) } }, PaddingValues(bottom = 20.dp),
                    )
                    PlayerSettingsPanel.LOOK -> PlayerLookScreen(
                        settings = settings,
                        songTitle = "The Disappearance",
                        songArtist = "Hatsune Miku",
                        artworkUri = null,
                        onOpenProgressStyles = { onPanelChange(PlayerSettingsPanel.PROGRESS) },
                        canUndo = undo != null,
                        onUndo = { undo?.let(onChange); onUndoConsumed() },
                        onTopBarStyleChange = { updatePlayer { copy(playerTopBarStyle = it) } },
                        onActionPositionChange = { action, position -> updatePlayer { withPlayerActionPosition(action, position) } },
                        onMoveAction = { action, direction -> updatePlayer { movePlayerAction(action, direction) } },
                        onArtworkTapLyricsChange = { updatePlayer { copy(playerArtworkTapShowsLyrics = it) } },
                        onAlwaysLyricsChange = { updatePlayer { copy(playerAlwaysShowLyrics = it) } },
                        onCenterTrackInfoChange = { updatePlayer { copy(playerCenterTrackInfo = it) } },
                        onPlayCornerRadiusChange = { updatePlayer { copy(playerPlayButtonCornerRadiusDp = it) } },
                        onPlayWideChange = { updatePlayer { copy(playerPlayButtonWide = it) } },
                        onPlayAnimateRadiusChange = { updatePlayer { copy(playerPlayButtonAnimateRadius = it) } },
                        onPlayPlayingRadiusChange = { updatePlayer { copy(playerPlayButtonPlayingRadiusDp = it) } },
                        onOneLineLyricChange = { updatePlayer { copy(playerShowOneLineLyric = it) } },
                        onShowSeparatorChange = { updatePlayer { copy(playerShowSectionSeparator = it) } },
                        onBackChange = { updatePlayer { copy(playerTopShowBack = it) } },
                        onSongPropertiesChange = { updatePlayer { copy(playerTopShowSongProperties = it) } },
                        onFallbackChange = { updatePlayer { copy(playerBottomPrefAutoArtworkFallback = it) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibrarySourcesDialog(
    state: LibraryManagementState?,
    onAdd: () -> Unit,
    onRemove: (PathRef) -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(Modifier.widthIn(max = 720.dp).heightIn(min = 420.dp, max = 680.dp), shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column {
                DialogTitle("Music folders", onDismiss)
                FolderContent(state, onAdd, onRemove, onRescan, PaddingValues(bottom = 20.dp))
            }
        }
    }
}

@Composable
private fun DialogTitle(title: String, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close") }
    }
}

@Composable
private fun MetadataPanelDialog(
    panel: MetadataPanel,
    settings: AppSettings,
    selection: Set<MetadataEnricherOption>,
    state: EnrichmentStatus,
    qualityCandidates: List<com.tanos.inami.model.Song>,
    inspectorItems: List<com.tanos.inami.data.MetadataInspectorItem>,
    service: MetadataService?,
    settingsRepository: com.tanos.inami.data.SettingsRepository?,
    libraryRepository: com.tanos.inami.data.LibraryRepository?,
    onSettingsChange: (AppSettings) -> Unit,
    onSelectionChange: (Set<MetadataEnricherOption>) -> Unit,
    onPanelChange: (MetadataPanel?) -> Unit,
) {
    Dialog(onDismissRequest = { onPanelChange(null) }) {
        Surface(Modifier.widthIn(max = 760.dp).heightIn(min = 420.dp, max = 720.dp), shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(Modifier.fillMaxSize()) {
                DialogTitle(panel.title) { onPanelChange(null) }
                when (panel) {
                    MetadataPanel.CUSTOMIZE, MetadataPanel.SPECIFIC -> MetadataProviderPicker(panel, settings, selection, service, onSettingsChange, onSelectionChange, onPanelChange)
                    MetadataPanel.PROGRESS -> {
                        if (service != null && libraryRepository != null) {
                            val settingsFlow = remember(settingsRepository, settings) {
                                settingsRepository?.observeSettings() ?: kotlinx.coroutines.flow.flowOf(settings)
                            }
                            val viewModel = remember(service, settingsFlow, libraryRepository) {
                                EnrichmentProgressViewModel(
                                    metadataService = service,
                                    settings = settingsFlow,
                                    libraryRepository = libraryRepository,
                                )
                            }
                            EnrichmentProgressScreen(
                                onNavigateUp = { onPanelChange(null) },
                                viewModel = viewModel,
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Metadata service is unavailable.")
                            }
                        }
                    }
                    MetadataPanel.HIGHER_QUALITY -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                        item { Text(if (qualityCandidates.isEmpty()) "No lower-quality local files found." else "${qualityCandidates.size} files can be upgraded through Soulseek downloads.") }
                        items(qualityCandidates, key = { it.id }) { song -> Column(Modifier.padding(vertical = 6.dp)) { Text(song.title); Text("${song.artist} · ${song.bitrate?.div(1000)?.let { "$it kbps" } ?: "unknown bitrate"}") } }
                    }
                    MetadataPanel.INSPECTOR -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                        items(inspectorItems, key = { it.song.id }) { item -> Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.fillMaxWidth().padding(14.dp)) { Text(item.song.title); item.details.forEach { (key, value) -> Text("$key: $value", style = MaterialTheme.typography.bodySmall) } } } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.MetadataProviderPicker(
    panel: MetadataPanel,
    settings: AppSettings,
    selection: Set<MetadataEnricherOption>,
    service: MetadataService?,
    onSettingsChange: (AppSettings) -> Unit,
    onSelectionChange: (Set<MetadataEnricherOption>) -> Unit,
    onPanelChange: (MetadataPanel?) -> Unit,
) {
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
        enricherGroups.forEach { group ->
            item(group.title) { Text(group.title, style = MaterialTheme.typography.titleMedium) }
            items(group.options, key = { it.first.name }) { (option, label) -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(option in selection, { enabled -> onSelectionChange(if (enabled) selection + option else selection - option) }); Text(label) } }
        }
    }
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        TextButton(onClick = { onPanelChange(null) }) { Text("Cancel") }
        Button(onClick = {
            if (panel == MetadataPanel.CUSTOMIZE) { onSettingsChange(settings.copy(metadataEnricherOptions = selection)); onPanelChange(null) }
            else { service?.enrich(settings, selection); onPanelChange(MetadataPanel.PROGRESS) }
        }, enabled = panel == MetadataPanel.CUSTOMIZE || selection.isNotEmpty()) { Text(if (panel == MetadataPanel.CUSTOMIZE) "Save" else "Enrich") }
    }
}


private enum class PlayerSettingsPanel(val title: String) {
    PRESETS("Player presets"),
    LOOK("Player look"),
    PROGRESS("Progress bar style"),
}

private enum class MetadataPanel(val title: String) {
    CUSTOMIZE("Customize enricher"),
    SPECIFIC("Enrich specific category"),
    PROGRESS("Enrichment progress"),
    HIGHER_QUALITY("Higher-quality songs"),
    INSPECTOR("Metadata inspector"),
}

private class SettingsMutations(private val s: AppSettings, private val change: (AppSettings) -> Unit) {
    fun themeMode(v: com.tanos.inami.model.ThemeMode) = change(s.copy(themeMode = v))
    fun themePreset(v: com.tanos.inami.model.ThemePresetId) = change(s.copy(themePresetId = v))
    fun dynamicColor(v: Boolean) = change(s.copy(useDynamicColor = v))
    fun amoled(v: Boolean) = change(s.copy(amoledDark = v))
    fun customSeed(v: Long?) = change(s.copy(customSeedColor = v))
    fun syncTheme(v: Boolean) = change(s.copy(syncThemeToAlbum = v))
    fun automaticTimer(v: Boolean) = change(s.copy(automaticSleepTimerEnabled = v))
    fun automaticTimerSchedule(v: com.tanos.inami.model.AutomaticSleepTimerSchedule) = change(s.copy(automaticSleepTimerSchedule = v))
    fun automaticTimerMinutes(v: Int) = change(s.copy(automaticSleepTimerBedtimeMinutes = v))
    fun automaticTimerChecks(v: Set<com.tanos.inami.model.AutomaticSleepTimerInactivityCheck>) = change(s.copy(automaticSleepTimerInactivityChecks = v))
    fun gapless(v: Boolean) = change(s.copy(gaplessPlaybackEnabled = v))
    fun smartShuffle(v: Boolean) = change(s.copy(smartShuffleEnabled = v))
    fun crossfade(v: Boolean) = change(s.copy(crossfadeEnabled = v))
    fun crossfadeDuration(v: Int) = change(s.copy(crossfadeDurationMs = v))
    fun crossfadeCurve(v: com.tanos.inami.model.CrossfadeCurve) = change(s.copy(crossfadeCurve = v))
    fun crossfadeStrength(v: Float) = change(s.copy(customCrossfadeCurveStrength = v))
    fun normalization(v: Boolean) = change(s.copy(volumeNormalizationEnabled = v))
    fun normalizationStrength(v: com.tanos.inami.model.VolumeNormalizationStrength) = change(s.copy(volumeNormalizationStrength = v))
    fun font(v: com.tanos.inami.model.AppFont) = change(s.copy(appFont = v))
    fun animationSpeed(v: com.tanos.inami.model.AnimationSpeed) = change(s.copy(animationSpeed = v))
    fun vendorAnimationSpeed(v: com.tanos.inami.model.AnimationSpeed) = change(s.copy(vendorAnimationSpeed = v))
    fun cornerRadius(v: Int?) = change(s.copy(cornerRadiusDp = v))
    fun tabIndicator(v: com.tanos.inami.model.TabIndicatorStyle) = change(s.copy(tabIndicatorStyle = v))
    fun vibration(v: Boolean) = change(s.copy(expressiveVibrationsEnabled = v))
    fun enabledTabs(v: List<com.tanos.inami.model.LibraryTab>) = change(s.copy(enabledTabs = v))
    fun scrobbling(v: Boolean) = change(s.copy(scrobblingEnabled = v))
    fun replaceProfile(v: Boolean) = change(s.copy(replaceSettingsWithProfile = v))
    fun soulseek(v: Boolean) = change(s.copy(soulseekSearchEnabled = v))
    fun soundCloud(v: Boolean) = change(s.copy(soundCloudSearchEnabled = v))
    fun streaming(v: Boolean) = change(s.copy(streamingEnabled = v))
    fun offline(v: Boolean) = change(s.copy(networking = s.networking.copy(offlineMode = v)))
    fun lastFmTracking(v: Boolean) = change(s.copy(networking = s.networking.copy(lastFmTrackingEnabled = v)))
    fun commentFetch(v: Boolean) = change(s.copy(networking = s.networking.copy(automaticCommentFetchEnabled = v)))
    fun commentPictures(v: Boolean) = change(s.copy(networking = s.networking.copy(commentProfilePicturesEnabled = v)))
    fun translations(v: Boolean) = change(s.copy(networking = s.networking.copy(translationsEnabled = v)))
    fun singleTranslator(v: Boolean) = change(s.copy(networking = s.networking.copy(singleTranslationEngine = v)))
    fun preloading(v: Boolean) = change(s.copy(networking = s.networking.copy(onlineSongPreloadingEnabled = v)))
    fun autoplay(v: Boolean) = change(s.copy(autoplaySimilarSongs = v))
    fun lastFmRecommendations(v: Boolean) = change(s.copy(lastFmRecommendationImprovementEnabled = v))
    fun strictSearch(v: Boolean) = change(s.copy(strictYouTubeSearchEnabled = v))
    fun ensureMusic(v: Boolean) = change(s.copy(ensureYouTubeMusicResults = v))
    fun newPipeAmount(v: Int) = change(s.copy(newPipeResolveAmount = v))
    fun ytDlpArguments(v: String) = change(s.copy(ytDlpCustomArguments = v))
    fun extraSearchInfo(v: Boolean) = change(s.copy(showExtraSearchInformation = v))
    fun deezerArtists(v: Boolean) = change(s.copy(deezerArtistSearchEnabled = v))
    fun missingAlbumSongs(v: Boolean) = change(s.copy(findMissingAlbumSongs = v))
    fun searchLyrics(v: Boolean) = change(s.copy(searchByLyricsEnabled = v))
    fun preIndexLyrics(v: Boolean) = change(s.copy(lyricsPreIndexEnabled = v))
    fun floatingLyrics(v: Boolean) = change(s.copy(floatingLyricsEnabled = v))
    fun recycleDays(v: Int) = change(s.copy(recycleBinRetentionDays = v))
    fun playlistCovers(v: Boolean) = change(s.copy(playlistShowCovers = v))
    fun lyricsSource(v: com.tanos.inami.model.LyricsSource) = change(s.copy(lyricsSource = v))
    fun lyricsLook(v: com.tanos.inami.model.LyricsLook) = change(s.copy(lyricsLook = v))
    fun lyricsFontScale(v: Int) = change(s.copy(playerLyricsFontScalePercent = v))
    fun processLyrics(v: Boolean) = change(s.copy(processLyrics = v))
    fun translationProvider(v: com.tanos.inami.model.TranslationProvider, enabled: Boolean) = change(s.copy(translationProvidersEnabled = if (enabled) s.translationProvidersEnabled + v else s.translationProvidersEnabled - v))
    fun confirmMusixmatch() = change(s.copy(translationProvidersEnabled = s.translationProvidersEnabled + com.tanos.inami.model.TranslationProvider.MUSIXMATCH))
    fun translationOrder(v: List<com.tanos.inami.model.TranslationProvider>) = change(s.copy(translationProviderOrder = v))
    fun translationLanguage(v: String) = change(s.copy(translationTargetLanguage = v))
    fun autoTranslateLyrics(v: Boolean) = change(s.copy(autoTranslateLyrics = v))
    fun autoTranslateComments(v: Boolean) = change(s.copy(autoTranslateComments = v))
    fun autoSaveTranslations(v: Boolean) = change(s.copy(autoSaveTranslations = v))
    fun playerSwipe(v: com.tanos.inami.model.PlayerSwipeMode) = change(s.copy(playerSwipeMode = v))
    fun hideDuplicates(v: Boolean) = change(s.copy(hideDuplicatesEnabled = v))
    fun telemetry(v: Boolean) = change(s.copy(telemetryEnabled = v))
    fun translateIcon(v: Boolean) = change(s.copy(showTranslateIconOnLyrics = v))
    fun commentButton(v: Boolean) = change(s.copy(playerCommentButtonEnabled = v))
    fun topBack(v: Boolean) = change(s.copy(playerTopShowBack = v))
    fun topSleep(v: Boolean) = change(s.copy(playerTopShowSleepTimer = v))
    fun topLyrics(v: Boolean) = change(s.copy(playerTopShowLyrics = v))
    fun topQueue(v: Boolean) = change(s.copy(playerTopShowQueue = v))
    fun showShuffle(v: Boolean) = change(s.copy(playerShowShuffle = v))
    fun showRepeat(v: Boolean) = change(s.copy(playerShowRepeat = v))
    fun showLike(v: Boolean) = change(s.copy(playerShowLike = v))
    fun showShare(v: Boolean) = change(s.copy(playerShowShare = v))
    fun showDownload(v: Boolean) = change(s.copy(playerShowDownload = v))
    fun showLyrics(v: Boolean) = change(s.copy(playerShowLyrics = v))
    fun samsungShrink(v: Boolean) = change(s.copy(samsungShrinkCoverOnPause = v))
    fun autoEnrich(v: Boolean) = change(s.copy(autoEnrichEnabled = v))
    fun autoEnrichOnline(v: Boolean) = change(s.copy(autoEnrichOnlineOnly = v))
    fun minimalFilter(v: Boolean) = change(s.copy(minimalQuickFilterEnabled = v))
    fun downloadSource(v: com.tanos.inami.model.StreamLikeDownloadSource) = change(s.copy(streamLikeDownloadSource = v))
    fun downloadConcurrency(v: Int) = change(s.copy(maxConcurrentDownloads = v))
    fun resolveDownloads(v: Boolean) = change(s.copy(resolveImportDownloadsEnabled = v))
    fun ytmLightMetadata(v: Boolean) = change(s.copy(youtubeMusicLightMetadata = v))
    fun ytmDownloadPlaylists(v: Boolean) = change(s.copy(youtubeMusicAutoDownloadPlaylists = v))
    fun ytmDownloadLiked(v: Boolean) = change(s.copy(youtubeMusicAutoDownloadLiked = v))
}

private class DesktopSettingsUiActions(
    private val actions: DesktopSettingsActions?,
    private val settings: AppSettings,
    private val onSettingsChange: (AppSettings) -> Unit,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    fun openDownloads() = actions?.showDownloads() ?: Unit
    fun pickDownloadFolder() { scope.launch { actions?.pickDownloadFolder()?.onSuccess { onSettingsChange(settings.copy(downloadTreeUri = it)) } } }
    fun browserYouTubeMusicLogin() = actions?.browserYouTubeMusicLogin() ?: Unit
    fun importYouTubeMusicCookies() = actions?.importYouTubeMusicCookies() ?: Unit
    fun refreshYouTubeMusic() = actions?.refreshYouTubeMusic() ?: Unit
    fun disconnectYouTubeMusic() = actions?.disconnectYouTubeMusic() ?: Unit
    fun startYouTubeMusicDownloads() = actions?.startYouTubeMusicDownloads(settings) ?: Unit
    fun connectLastFm() = actions?.connectLastFm() ?: Unit
    fun disconnectLastFm() = actions?.disconnectLastFm() ?: Unit
    fun exportBackup() = actions?.exportBackup(settings) ?: Unit
    fun importBackup() = actions?.importBackup() ?: Unit
    fun showLogs() = actions?.showLogs() ?: Unit
    fun showDebug() = actions?.showDebug() ?: Unit
    fun showBpmAnalysis() = actions?.showBpmAnalysis() ?: Unit
    fun showRecommendationAnalysis() = actions?.showRecommendationAnalysis() ?: Unit
    fun showTelemetry() = actions?.showTelemetry() ?: Unit
    fun showTrueSongs() = actions?.showTrueSongs(settings) ?: Unit
}

@Composable
private fun DesktopActionDialog(
    current: com.tanos.inami.data.DesktopActionState,
    actions: DesktopSettingsActions?,
) {
    Dialog(onDismissRequest = { actions?.dismissAction() }) {
        Surface(
            modifier = Modifier.widthIn(min = 420.dp, max = 780.dp).heightIn(max = 720.dp),
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(current.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { actions?.dismissAction() }) { Icon(Icons.Filled.Close, "Close") }
                }
                if (current.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(current.message, color = if (current.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(current.details) { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (current.canClear) OutlinedButton(onClick = { actions?.clearCurrentData() }) { Text("Clear") }
                    if (current.canExport) OutlinedButton(onClick = { actions?.exportCurrentData() }) { Text("Export") }
                    current.primaryActionLabel?.let { label ->
                        Button(onClick = { actions?.runPrimaryAction() }, enabled = !current.running) { Text(label) }
                    }
                    Button(onClick = { actions?.dismissAction() }) { Text(if (current.running) "Cancel" else "Close") }
                }
            }
        }
    }
}

@Composable
private fun DownloadsDialog(
    items: List<com.tanos.inami.data.DesktopDownloadItem>,
    settings: AppSettings,
    service: StreamingService,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(min = 460.dp, max = 820.dp).heightIn(min = 320.dp, max = 720.dp),
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DialogTitle("Downloads", onDismiss)
                val running = items.filter { it.state is com.tanos.inami.model.DownloadState.Running }
                if (running.isNotEmpty()) {
                    val progress = running.map { (it.state as com.tanos.inami.model.DownloadState.Running).progress }.average().toFloat()
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("${running.size} active · ${(progress * 100).toInt()}% overall", style = MaterialTheme.typography.bodySmall)
                }
                if (items.isEmpty()) {
                    Text("No downloads queued.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(items, key = { it.id }) { item ->
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(item.track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(downloadStateLabel(item.state), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                (item.state as? com.tanos.inami.model.DownloadState.Running)?.let { state ->
                                    LinearProgressIndicator(progress = { state.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    when (item.state) {
                                        com.tanos.inami.model.DownloadState.Queued,
                                        is com.tanos.inami.model.DownloadState.Running -> {
                                            OutlinedButton(onClick = { service.pauseDownload(item.id) }) { Text("Pause") }
                                            OutlinedButton(onClick = { service.cancelDownload(item.id) }) { Text("Cancel") }
                                        }
                                        com.tanos.inami.model.DownloadState.Cancelled ->
                                            OutlinedButton(onClick = { service.resumeDownload(item.id, settings) }) { Text("Resume") }
                                        is com.tanos.inami.model.DownloadState.Failed,
                                        is com.tanos.inami.model.DownloadState.WaitingForPermission ->
                                            OutlinedButton(onClick = { service.retryDownload(item.id, settings) }) { Text("Retry") }
                                        is com.tanos.inami.model.DownloadState.Completed -> Unit
                                    }
                                    if (item.state !is com.tanos.inami.model.DownloadState.Running && item.state !is com.tanos.inami.model.DownloadState.Queued) {
                                        TextButton(onClick = { service.removeDownload(item.id) }) { Text("Remove") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun downloadStateLabel(state: com.tanos.inami.model.DownloadState): String = when (state) {
    com.tanos.inami.model.DownloadState.Queued -> "Queued"
    is com.tanos.inami.model.DownloadState.Running -> state.line.ifBlank { "Downloading ${(state.progress * 100).toInt()}%" }
    is com.tanos.inami.model.DownloadState.WaitingForPermission -> state.reason
    is com.tanos.inami.model.DownloadState.Completed -> "Completed · ${state.libraryUri}"
    is com.tanos.inami.model.DownloadState.Failed -> "Failed · ${state.reason}"
    com.tanos.inami.model.DownloadState.Cancelled -> "Paused"
}

@Composable
private fun DesktopCrossSyncSection(
    actions: DesktopSettingsActions?,
    settings: AppSettings,
    state: CrossSyncActionState,
    localPlaylists: List<com.tanos.inami.model.Playlist>,
    remotePlaylists: List<com.tanos.inami.model.YouTubeMusicPlaylist>,
    links: List<com.tanos.inami.data.CrossSyncPlaylistLink>,
    onSettingsChange: (AppSettings) -> Unit,
) = DesktopCrossSyncContent(
    settings = settings,
    state = state,
    localPlaylists = localPlaylists,
    remotePlaylists = remotePlaylists,
    links = links,
    onSettingsChange = onSettingsChange,
    onSync = { actions?.syncNow(settings) },
    onCancelSync = { actions?.cancelCrossSync() },
    onLink = { local, remote, primary, policy -> actions?.linkPlaylists(local, remote, primary, policy) },
    onUnlink = { actions?.unlinkPlaylist(it) },
)

@Composable
private fun DesktopCrossSyncContent(
    settings: AppSettings,
    state: CrossSyncActionState,
    localPlaylists: List<com.tanos.inami.model.Playlist>,
    remotePlaylists: List<com.tanos.inami.model.YouTubeMusicPlaylist>,
    links: List<com.tanos.inami.data.CrossSyncPlaylistLink>,
    onSettingsChange: (AppSettings) -> Unit,
    onSync: () -> Unit,
    onCancelSync: () -> Unit,
    onLink: (Long, String, CrossSyncPrimary, CrossSyncMissingTrackPolicy) -> Unit,
    onUnlink: (Long) -> Unit,
) {
    var selectedLocal by remember { mutableStateOf<Long?>(null) }
    var selectedRemote by remember { mutableStateOf<String?>(null) }
    var primary by remember { mutableStateOf(CrossSyncPrimary.YOUTUBE_MUSIC) }
    var policy by remember { mutableStateOf(CrossSyncMissingTrackPolicy.SHOW_ONLINE) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (state) {
            CrossSyncActionState.Idle -> Text(if (links.isEmpty()) "Link a local and YouTube Music playlist to begin." else "${links.size} linked playlists ready.")
            is CrossSyncActionState.Running -> {
                LinearProgressIndicator(progress = { state.completed.toFloat() / state.total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
                Text("${state.completed}/${state.total} · ${state.current}")
            }
            is CrossSyncActionState.Complete -> Text("${state.report.playlistsSynced} playlists · ${state.report.tracksMatched} matched · ${state.report.tracksNotFound} missing")
            is CrossSyncActionState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
        }
        SwitchRow(
            title = "Enable cross-syncing",
            subtitle = "Keep linked local and online playlists aligned.",
            checked = settings.crossSyncEnabled,
            onCheckedChange = { onSettingsChange(settings.copy(crossSyncEnabled = it)) },
        )
        if (!settings.crossSyncEnabled) return@Column
        FilterChip(
            selected = SyncProvider.YOUTUBE_MUSIC in settings.crossSyncProviders,
            onClick = {
                val next = if (SyncProvider.YOUTUBE_MUSIC in settings.crossSyncProviders) emptySet() else setOf(SyncProvider.YOUTUBE_MUSIC)
                onSettingsChange(settings.copy(crossSyncProviders = next))
            },
            label = { Text("YouTube Music") },
        )
        Text("Schedule", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrossSyncTrigger.entries.forEach { trigger ->
                FilterChip(
                    selected = settings.crossSyncTrigger == trigger,
                    onClick = { onSettingsChange(settings.copy(crossSyncTrigger = trigger)) },
                    label = { Text(trigger.name.lowercase().replace('_', ' ')) },
                )
            }
        }
        Text("Conflict strategy", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrossSyncStrategy.entries.forEach { strategy ->
                FilterChip(
                    selected = settings.crossSyncStrategy == strategy,
                    onClick = { onSettingsChange(settings.copy(crossSyncStrategy = strategy)) },
                    label = { Text(strategy.name.lowercase().replace('_', ' ')) },
                )
            }
        }
        Text("Sync method", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrossSyncMethod.entries.forEach { method ->
                FilterChip(
                    selected = settings.crossSyncMethod == method,
                    onClick = { onSettingsChange(settings.copy(crossSyncMethod = method)) },
                    label = { Text(method.name.lowercase().replace('_', ' ')) },
                )
            }
        }
        links.forEach { link ->
            val local = localPlaylists.firstOrNull { it.id == link.localPlaylistId }?.name ?: "Local ${link.localPlaylistId}"
            val remote = remotePlaylists.firstOrNull { it.id == link.remotePlaylistId }?.title ?: link.remotePlaylistId
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$local ↔ $remote")
                    Text("${link.primary.name} · ${link.missingTrackPolicy.name.lowercase().replace('_', ' ')}", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { onUnlink(link.localPlaylistId) }) { Text("Unlink") }
            }
        }
        Text("Link playlists", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            localPlaylists.filter { candidate -> links.none { it.localPlaylistId == candidate.id } }.forEach { playlist ->
                FilterChip(selected = selectedLocal == playlist.id, onClick = { selectedLocal = playlist.id }, label = { Text(playlist.name) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            remotePlaylists.filter { candidate -> links.none { it.remotePlaylistId == candidate.id } }.forEach { playlist ->
                FilterChip(selected = selectedRemote == playlist.id, onClick = { selectedRemote = playlist.id }, label = { Text(playlist.title) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrossSyncPrimary.entries.forEach { item -> FilterChip(selected = primary == item, onClick = { primary = item }, label = { Text(item.name.lowercase()) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrossSyncMissingTrackPolicy.entries.forEach { item -> FilterChip(selected = policy == item, onClick = { policy = item }, label = { Text(item.name.lowercase().replace('_', ' ')) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = selectedLocal != null && selectedRemote != null,
                onClick = {
                    onLink(requireNotNull(selectedLocal), requireNotNull(selectedRemote), primary, policy)
                    selectedLocal = null; selectedRemote = null
                },
            ) { Text("Link") }
            Button(onClick = onSync, enabled = links.isNotEmpty() && state !is CrossSyncActionState.Running) { Text("Sync now") }
            if (state is CrossSyncActionState.Running) OutlinedButton(onClick = onCancelSync) { Text("Cancel") }
        }
    }
}
