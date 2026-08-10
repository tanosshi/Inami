package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.lyrics.overlay.OverlayPermission
import com.tanos.inami.feature.player.SleepTimerSheet
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
import com.tanos.inami.feature.shell.shells.animationDurationMillis
import com.tanos.inami.feature.streaming.download.DownloadItem
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.streaming.download.YtDlpStatus
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DEFAULT_YT_DLP_CUSTOM_ARGUMENTS
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.TranslationProvider
import androidx.compose.foundation.horizontalScroll
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.CrossfadeCurve
import com.tanos.inami.model.VolumeNormalizationStrength
import com.tanos.inami.model.UiPreset
import com.tanos.inami.playback.SleepTimerState
import kotlin.math.roundToInt
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    searchActive: Boolean = false,
    onSearchActiveChange: (Boolean) -> Unit = {},
    onOpenLibrarySources: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onOpenUiPresets: () -> Unit = {},
    onOpenProgressStyles: () -> Unit = {},
    onOpenPlayerPresets: () -> Unit = {},
    onOpenNotificationStyle: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPlayerLook: () -> Unit = {},
    onOpenMetadataInspector: () -> Unit = {},
    onOpenEnricherSettings: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenExternalAudio: () -> Unit = {},
    onOpenHigherQualitySongs: () -> Unit = {},
    onOpenEnrichmentProgress: () -> Unit = {},
    onOpenTranslationProgress: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
    onOpenBpmPredictor: () -> Unit = {},
    onOpenRecommendationAnalysis: () -> Unit = {},
    onOpenTelemetry: () -> Unit = {},
    onOpenFloatingLyricsCustomizer: () -> Unit = {},
    onOpenRecyclingBin: () -> Unit = {},
    onOpenTrueSongs: () -> Unit = {},
    openYouTubeMusicLoginInitially: Boolean = false,
    selectedCategory: SettingsCategory? = null,
    selectedSettingId: String? = null,
    onOpenCategory: (SettingsCategory, String?) -> Unit = { _, _ -> },
    onNavigateUp: () -> Unit = {},
    allowTwoPane: Boolean = true,
    viewModel: SettingsViewModel = hiltViewModel(),
    profileViewModel: ProfileViewModel = hiltViewModel(),
    sleepTimerViewModel: SleepTimerViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()
    val soulseekState by viewModel.soulseekState.collectAsStateWithLifecycle()
    val showEnrichModal by viewModel.showEnrichModal.collectAsStateWithLifecycle()
    val metadataFileApplyState by viewModel.metadataFileApplyState.collectAsStateWithLifecycle()
    val showBackupSheet by viewModel.showBackupSheet.collectAsStateWithLifecycle()
    val backupUiState by viewModel.backupUiState.collectAsStateWithLifecycle()
    val lyricsExportState by viewModel.lyricsExportState.collectAsStateWithLifecycle()
    val lyricsIndexState by viewModel.lyricsIndexState.collectAsStateWithLifecycle()
    val youtubeMusicConnection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val profileState by profileViewModel.profileUiState.collectAsStateWithLifecycle()
    val sleepTimerState by sleepTimerViewModel.state.collectAsStateWithLifecycle()
    val downloadsState by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticController.current

    LaunchedEffect(Unit) {
        haptic.screenTransition()
    }

    var showSleepSheet by remember { mutableStateOf(false) }
    var showYouTubeMusicBrowser by remember(openYouTubeMusicLoginInitially) {
        mutableStateOf(openYouTubeMusicLoginInitially)
    }
    var showDownloadFolderPrompt by remember { mutableStateOf(false) }
    var showLastFmLogout by remember { mutableStateOf(false) }

    LaunchedEffect(showSleepSheet) { if (showSleepSheet) haptic.sectionOpen() }
    LaunchedEffect(showYouTubeMusicBrowser) { if (showYouTubeMusicBrowser) haptic.sectionOpen() }
    LaunchedEffect(showDownloadFolderPrompt) { if (showDownloadFolderPrompt) haptic.sectionOpen() }
    LaunchedEffect(showLastFmLogout) { if (showLastFmLogout) haptic.sectionOpen() }
    LaunchedEffect(showEnrichModal) { if (showEnrichModal) haptic.sectionOpen() }
    LaunchedEffect(showBackupSheet) { if (showBackupSheet) haptic.sectionOpen() }

    val downloadTreePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            viewModel.setDownloadTreeUri(uri.toString())
        }
    }

    val lyricsExportTreePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.exportSyncedLyrics(uri.toString())
        }
    }

    val youtubeMusicCookiePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("The selected cookies file could not be read.")
                }
            }.onSuccess(viewModel::connectYouTubeMusic)
                .onFailure { viewModel.notify(it.userMessage ?: "The selected cookies file could not be read.") }
        }
    }


    var backupOptions by remember { mutableStateOf(BackupExportSelection()) }

    val backupExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportBackup(
                destDocumentUri = uri.toString(),
                selection = backupOptions,
            )
        }
    }
    val backupImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? -> if (uri != null) viewModel.inspectBackup(uri.toString()) }

    var showApplyFilesSheet by rememberSaveable { mutableStateOf(false) }
    var showSpecificEnrichmentSheet by remember { mutableStateOf(false) }
    var selectedEnrichmentCategories by remember { mutableStateOf(emptySet<CustomProviderCategory>()) }
    val enabledEnricherGroups = remember(settings.metadataEnricherOptions, settings.customMetadataProviders) {
        enricherGroups.filter { group: EnricherGroup ->
            group.options.any { it.first in settings.metadataEnricherOptions } ||
                settings.customMetadataProviders.any { it.enabled && it.category == group.customProviderCategory }
        }
    }

    var showOverlayPermissionDialog by remember { mutableStateOf(false) }
    val settingsModalVisible = showSleepSheet ||
        showYouTubeMusicBrowser ||
        showDownloadFolderPrompt ||
        showLastFmLogout ||
        showApplyFilesSheet ||
        showSpecificEnrichmentSheet ||
        showOverlayPermissionDialog ||
        showEnrichModal ||
        showBackupSheet
    LaunchedEffect(settingsModalVisible) {
        if (settingsModalVisible) focusManager.clearFocus(force = true)
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        if (OverlayPermission.canDrawOverlays(context)) {
            viewModel.setFloatingLyricsEnabled(true)
        }
    }
    val onFloatingLyricsToggle: (Boolean) -> Unit = { enabled ->
        if (enabled) {
            if (OverlayPermission.canDrawOverlays(context)) {
                viewModel.setFloatingLyricsEnabled(true)
            } else {
                showOverlayPermissionDialog = true
            }
        } else {
            viewModel.setFloatingLyricsEnabled(false)
        }
    }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeUserMessage()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        CompositionLocalProvider(
            LocalSettingsSectionTelemetry provides viewModel::recordSectionOpened,
        ) {
        SettingsScreen(
            settings = settings,
            profile = profileState,
            soulseekState = soulseekState,
            sleepTimerState = sleepTimerState,
            isStreamingEngineUpdating = downloadsState.ytDlp is YtDlpStatus.Updating,
            downloadItems = downloadsState.items,
            lyricsExportState = lyricsExportState,
            lyricsIndexState = lyricsIndexState,
            youtubeMusicConnection = youtubeMusicConnection,
            searchActive = searchActive,
            onSearchActiveChange = onSearchActiveChange,
            selectedCategory = selectedCategory,
            selectedSettingId = selectedSettingId,
            onOpenCategory = onOpenCategory,
            onNavigateUp = onNavigateUp,
            allowTwoPane = allowTwoPane,
            contentPadding = PaddingValues(
                top = maxOf(
                    innerPadding.calculateTopPadding(),
                    contentPadding.calculateTopPadding(),
                ),
                bottom = maxOf(
                    innerPadding.calculateBottomPadding(),
                    contentPadding.calculateBottomPadding(),
                ),
            ),
            onThemeModeChange = viewModel::setThemeMode,
            onThemePresetChange = viewModel::setThemePreset,
            onUseDynamicColorChange = viewModel::setUseDynamicColor,
            onAmoledDarkChange = viewModel::setAmoledDark,
            onCustomSeedChange = viewModel::setCustomSeedColor,
            onSyncThemeToAlbumChange = viewModel::setSyncThemeToAlbum,
            onAutomaticSleepTimerEnabledChange = viewModel::setAutomaticSleepTimerEnabled,
            onAutomaticSleepTimerScheduleChange = viewModel::setAutomaticSleepTimerSchedule,
            onAutomaticSleepTimerBedtimeMinutesChange = viewModel::setAutomaticSleepTimerBedtimeMinutes,
            onAutomaticSleepTimerInactivityChecksChange = viewModel::setAutomaticSleepTimerInactivityChecks,
            onGaplessPlaybackEnabledChange = viewModel::setGaplessPlaybackEnabled,
            onSmartShuffleEnabledChange = viewModel::setSmartShuffleEnabled,
            onCrossfadeEnabledChange = viewModel::setCrossfadeEnabled,
            onCrossfadeDurationChange = viewModel::setCrossfadeDurationMs,
            onCrossfadeCurveChange = viewModel::setCrossfadeCurve,
            onCustomCrossfadeCurveStrengthChange = viewModel::setCustomCrossfadeCurveStrength,
            onVolumeNormalizationEnabledChange = viewModel::setVolumeNormalizationEnabled,
            onVolumeNormalizationStrengthChange = viewModel::setVolumeNormalizationStrength,
            onAppFontChange = viewModel::setAppFont,
            onAnimationSpeedChange = viewModel::setAnimationSpeed,
            onVendorAnimationSpeedChange = viewModel::setVendorAnimationSpeed,
            onCornerRadiusChange = viewModel::setCornerRadiusDp,
            onTabIndicatorStyleChange = viewModel::setTabIndicatorStyle,
            onExpressiveVibrationsEnabledChange = viewModel::setExpressiveVibrationsEnabled,
            onEnabledTabsChange = viewModel::setEnabledTabs,
            onOpenSleepTimer = { haptic.quickClick(); showSleepSheet = true },
            onOpenUiPresets = onOpenUiPresets,
            onOpenProgressStyles = onOpenProgressStyles,
            onOpenPlayerPresets = onOpenPlayerPresets,
            onOpenNotificationStyle = onOpenNotificationStyle,
            onOpenDownloads = onOpenDownloads,
            onOpenPlayerLook = onOpenPlayerLook,
            onOpenLogs = onOpenLogs,
            onOpenDebug = onOpenDebug,
            onOpenBpmPredictor = onOpenBpmPredictor,
            onOpenRecommendationAnalysis = onOpenRecommendationAnalysis,
            onOpenTelemetry = onOpenTelemetry,
            onTelemetryChange = viewModel::setTelemetryEnabled,
            onOpenLibrarySources = onOpenLibrarySources,
            onOpenEnrichmentProgress = {
                haptic.screenTransition()
                onOpenEnrichmentProgress()
            },
            onApplyEnrichedFiles = { showApplyFilesSheet = true },
            onOpenSpecificEnrichment = {
                haptic.quickClick()
                selectedEnrichmentCategories = emptySet()
                showSpecificEnrichmentSheet = true
            },
            onScrobblingChange = viewModel::setScrobblingEnabled,
            onReplaceSettingsWithProfileChange = viewModel::setReplaceSettingsWithProfile,
            onSoulseekSearchEnabledChange = viewModel::setSoulseekSearchEnabled,
            onSoundCloudSearchEnabledChange = viewModel::setSoundCloudSearchEnabled,
            onStreamingEnabledChange = viewModel::setStreamingEnabled,
            onOfflineModeChange = viewModel::setOfflineMode,
            onLastFmTrackingChange = viewModel::setLastFmTrackingEnabled,
            onAutomaticCommentFetchChange = viewModel::setAutomaticCommentFetchEnabled,
            onCommentProfilePicturesChange = viewModel::setCommentProfilePicturesEnabled,
            onTranslationsEnabledChange = viewModel::setTranslationsEnabled,
            onSingleTranslationEngineChange = viewModel::setSingleTranslationEngine,
            onOnlineSongPreloadingChange = viewModel::setOnlineSongPreloadingEnabled,
            onAutoplaySimilarSongsChange = viewModel::setAutoplaySimilarSongs,
            onLastFmRecommendationImprovementChange = viewModel::setLastFmRecommendationImprovementEnabled,
            onStrictYouTubeSearchChange = viewModel::setStrictYouTubeSearchEnabled,
            onEnsureYouTubeMusicResultsChange = viewModel::setEnsureYouTubeMusicResults,
            onNewPipeResolveAmountChange = viewModel::setNewPipeResolveAmount,
            onYtDlpCustomArgumentsChange = viewModel::setYtDlpCustomArguments,
            onShowExtraSearchInformationChange = viewModel::setShowExtraSearchInformation,
            onDeezerArtistSearchEnabledChange = viewModel::setDeezerArtistSearchEnabled,
            onFindMissingAlbumSongsChange = viewModel::setFindMissingAlbumSongs,
            onUpdateEngine = downloadsViewModel::updateYtDlp,
            onSoulseekLogin = viewModel::loginSoulseek,
            onSoulseekSignOut = viewModel::logoutSoulseek,
            onConnectLastFm = onConnectLastFm,
            onSignOutLastFm = { showLastFmLogout = true },
            onFloatingLyricsChange = onFloatingLyricsToggle,
            onOpenFloatingLyricsCustomizer = { haptic.quickClick(); onOpenFloatingLyricsCustomizer() },
            onOpenRecyclingBin = { haptic.quickClick(); onOpenRecyclingBin() },
            onOpenTrueSongs = { haptic.quickClick(); onOpenTrueSongs() },
            onRecycleBinRetentionChange = viewModel::setRecycleBinRetentionDays,
            onPlaylistShowCoversChange = viewModel::setPlaylistShowCovers,
            onLyricsSourceChange = viewModel::setLyricsSource,
            onLyricsLookChange = viewModel::setLyricsLook,
            onPlayerLyricsFontScaleChange = viewModel::setPlayerLyricsFontScalePercent,
            onProcessLyricsChange = viewModel::setProcessLyrics,
            onSearchByLyricsChange = viewModel::setSearchByLyricsEnabled,
            onLyricsPreIndexChange = viewModel::setLyricsPreIndexEnabled,
            onStartLyricsIndex = viewModel::startIndexing,
            onPauseLyricsIndex = viewModel::pauseIndexing,
            onResumeLyricsIndex = viewModel::resumeIndexing,
            onCancelLyricsIndex = viewModel::cancelIndexing,
            onClearLyricsIndex = viewModel::clearLyricsIndex,
            onTranslationProviderToggle = viewModel::setTranslationProviderEnabled,
            onConfirmMusixmatchTranslation = viewModel::enableMusixmatchTranslationWithLyrics,
            onTranslationOrderChange = viewModel::setTranslationProviderOrder,
            onTranslationTargetLanguageChange = viewModel::setTranslationTargetLanguage,
            onAutoTranslateLyricsChange = viewModel::setAutoTranslateLyrics,
            onAutoTranslateCommentsChange = viewModel::setAutoTranslateComments,
            onAutoSaveTranslationsChange = viewModel::setAutoSaveTranslations,
            onPlayerSwipeModeChange = viewModel::setPlayerSwipeMode,
            onHideDuplicatesChange = viewModel::setHideDuplicatesEnabled,
            onSaveAllTranslations = {
                viewModel.startBatchTranslation()
                onOpenTranslationProgress()
            },
            onShowTranslateIconChange = viewModel::setShowTranslateIconOnLyrics,
            onPlayerCommentButtonChange = viewModel::setPlayerCommentButtonEnabled,
            onPlayerTopShowBackChange = viewModel::setPlayerTopShowBack,
            onPlayerTopShowSleepTimerChange = viewModel::setPlayerTopShowSleepTimer,
            onPlayerTopShowLyricsChange = viewModel::setPlayerTopShowLyrics,
            onPlayerTopShowQueueChange = viewModel::setPlayerTopShowQueue,
            onPlayerShowShuffleChange = viewModel::setPlayerShowShuffle,
            onPlayerShowRepeatChange = viewModel::setPlayerShowRepeat,
            onPlayerShowLikeChange = viewModel::setPlayerShowLike,
            onPlayerShowShareChange = viewModel::setPlayerShowShare,
            onPlayerShowDownloadChange = viewModel::setPlayerShowDownload,
            onPlayerShowLyricsChange = viewModel::setPlayerShowLyrics,
            onSamsungShrinkCoverOnPauseChange = viewModel::setSamsungShrinkCoverOnPause,
            onAutoEnrichChange = viewModel::setAutoEnrichEnabled,
            onAutoEnrichOnlineOnlyChange = viewModel::setAutoEnrichOnlineOnly,
            onMinimalQuickFilterChange = viewModel::setMinimalQuickFilterEnabled,
            onOpenMetadataInspector = { haptic.quickClick(); onOpenMetadataInspector() },
            onOpenEnricherSettings = { haptic.quickClick(); onOpenEnricherSettings() },
            onOpenEqualizer = { haptic.quickClick(); onOpenEqualizer() },
            onOpenExternalAudio = { haptic.quickClick(); onOpenExternalAudio() },
            onOpenHigherQualitySongs = { haptic.quickClick(); onOpenHigherQualitySongs() },
            onExportSyncedLyrics = { haptic.quickClick(); lyricsExportTreePicker.launch(null) },
            onStreamLikeDownloadSourceChange = viewModel::setStreamLikeDownloadSource,
            onMaxConcurrentDownloadsChange = viewModel::setMaxConcurrentDownloads,
            onResolveImportDownloadsChange = viewModel::setResolveImportDownloadsEnabled,
            onPickDownloadFolder = { haptic.quickClick(); downloadTreePicker.launch(null) },
            onYouTubeMusicBrowserLogin = { haptic.quickClick(); showYouTubeMusicBrowser = true },
            onYouTubeMusicCookieFile = { haptic.quickClick(); youtubeMusicCookiePicker.launch(arrayOf("text/plain", "application/json", "*/*")) },
            onYouTubeMusicRefresh = { haptic.quickClick(); viewModel.refreshYouTubeMusic() },
            onYouTubeMusicDisconnect = { haptic.quickClick(); viewModel.disconnectYouTubeMusic() },
            onYouTubeMusicLightMetadataChange = viewModel::setYouTubeMusicLightMetadata,
            onYouTubeMusicAutoDownloadPlaylistsChange = viewModel::setYouTubeMusicAutoDownloadPlaylists,
            onYouTubeMusicAutoDownloadLikedChange = viewModel::setYouTubeMusicAutoDownloadLiked,
            onYouTubeMusicStartDownloads = { haptic.quickClick(); viewModel.startAllYouTubeMusicDownloads() },
            onNeedDownloadFolder = { showDownloadFolderPrompt = true },
            onExportBackup = { haptic.quickClick(); viewModel.openBackupSheet() },
            onImportBackup = { haptic.quickClick(); backupImporter.launch(arrayOf("application/json")) },
        )
        }
    }

    if (showSpecificEnrichmentSheet) {
        SpecificEnrichmentSheet(
            enabledGroups = enabledEnricherGroups,
            selectedCategories = selectedEnrichmentCategories,
            onSelectedCategoriesChange = { selectedEnrichmentCategories = it },
            onDismiss = { showSpecificEnrichmentSheet = false },
            onStart = {
                if (selectedEnrichmentCategories.isNotEmpty()) {
                    showSpecificEnrichmentSheet = false
                    viewModel.startCategoryEnrichment(selectedEnrichmentCategories)
                    haptic.screenTransition()
                    onOpenEnrichmentProgress()
                }
            },
        )
    }

    if (showApplyFilesSheet) {
        ModalBottomSheet(onDismissRequest = { showApplyFilesSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (metadataFileApplyState.availableSongs.isEmpty()) {
                    Text(
                        "There is no enriched metadata available",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Run metadata enrichment first. Only songs with completed enrichment can be written back to local files.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            haptic.screenTransition()
                            showApplyFilesSheet = false
                            onOpenEnrichmentProgress()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Run metadata enrichment")
                    }
                } else {
                    Text(
                        "Apply enrichment to files?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "This will overwrite the embedded metadata in ${metadataFileApplyState.availableSongs.size} local music files. This cannot be undone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            haptic.quickClick()
                            showApplyFilesSheet = false
                            viewModel.applyEnrichedMetadataToFiles()
                            onOpenEnrichmentProgress()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Yes, I understand")
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showOverlayPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayPermissionDialog = false },
            title = { Text("Show lyrics over other apps") },
            text = {
                Text(
                    "Floating lyrics draw a small overlay window on top of whatever you are doing. " +
                        "Android requires the \"Display over other apps\" permission for this. " +
                        "Tap Allow to open the system settings and grant it.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        showOverlayPermissionDialog = false
                        overlayPermissionLauncher.launch(
                            OverlayPermission.overlaySettingsIntent(context),
                        )
                    },
                ) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { haptic.quickClick(); showOverlayPermissionDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            state = sleepTimerState,
            onStartDuration = { sleepTimerViewModel.start(it); showSleepSheet = false },
            onStartEndOfTrack = { sleepTimerViewModel.startEndOfTrack(); showSleepSheet = false },
            onExtend = sleepTimerViewModel::extend,
            onCancel = { sleepTimerViewModel.cancel(); showSleepSheet = false },
            onDismiss = { showSleepSheet = false },
        )
    }

    if (showEnrichModal) {
        BatchEnrichmentSheet(
            onConfirm = {
                haptic.quickClick()
                if (settings.metadataEnricherOptions.isEmpty() && settings.customMetadataProviders.none { it.enabled }) {
                    viewModel.dismissEnrichModal()
                    onOpenEnricherSettings()
                } else {
                    viewModel.confirmEnrichment()
                }
            },
            onDismiss = { haptic.quickClick(); viewModel.dismissEnrichModal() },
        )
    }

    if (showBackupSheet) {
        BackupSelectionSheet(
            state = backupUiState,
            onDismiss = viewModel::dismissBackupSheet,
            onExport = { selection -> backupOptions = selection; backupExporter.launch("inami-backup.json") },
            onImport = viewModel::importBackup,
        )
    }

    if (showYouTubeMusicBrowser) {
        YouTubeMusicLoginSheet(
            onDismiss = { showYouTubeMusicBrowser = false },
            onUseLogin = { cookies ->
                showYouTubeMusicBrowser = false
                viewModel.connectYouTubeMusic(cookies)
            },
        )
    }

    if (showDownloadFolderPrompt) {
        ModalBottomSheet(onDismissRequest = { showDownloadFolderPrompt = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Choose a downloads folder", style = MaterialTheme.typography.headlineSmall)
                Text("Automatic YouTube Music downloads remain off until a writable folder is selected.")
                Button(
                    onClick = {
                        haptic.quickClick()
                        showDownloadFolderPrompt = false
                        downloadTreePicker.launch(null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add downloads folder") }
                TextButton(
                    onClick = { haptic.quickClick(); showDownloadFolderPrompt = false },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Not now") }
            }
        }
    }

    if (showLastFmLogout) {
        ModalBottomSheet(
            onDismissRequest = { showLastFmLogout = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Logout of Last.fm?", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Profile data and scrobbling will disconnect from this device.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        haptic.quickClick()
                        showLastFmLogout = false
                        profileViewModel.signOut()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Logout")
                }
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        showLastFmLogout = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun YouTubeMusicLoginSheet(
    onDismiss: () -> Unit,
    onUseLogin: (String) -> Unit,
) {
    var currentUrl by remember { mutableStateOf("https://music.youtube.com") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        val haptic = LocalHapticController.current
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Log in to YouTube Music", style = MaterialTheme.typography.titleLarge)
            Text(
                "Complete sign-in below, open YouTube Music, then tap Use this login. Cookies are encrypted on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(520.dp),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                currentUrl = url.orEmpty()
                            }
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        setOnTouchListener { view, _ ->
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                            false
                        }
                        loadUrl(currentUrl)
                    }
                },
            )
            Button(
                onClick = {
                    haptic.quickClick()
                    CookieManager.getInstance().flush()
                    val cookies = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                    onUseLogin(cookies)
                },
                enabled = currentUrl.contains("music.youtube.com"),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Use this login") }
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}

@Composable
fun BackupSelectionSheet(
    state: BackupUiState,
    onDismiss: () -> Unit,
    onExport: (BackupExportSelection) -> Unit,
    onImport: (String, BackupImportSelection) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        when (state) {
            BackupUiState.Idle, BackupUiState.LoadingExport, BackupUiState.LoadingImport -> {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is BackupUiState.Export -> ExportBackupContent(state.catalog, onExport, onDismiss)
            is BackupUiState.Import -> ImportBackupContent(state.uri, state.preview, onImport, onDismiss)
        }
    }
}

@Composable
private fun ExportBackupContent(
    catalog: BackupCatalog,
    onExport: (BackupExportSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val availableSettings = remember(catalog) {
        BackupSettingsGroup.entries.filterNot {
            it == BackupSettingsGroup.CUSTOM_PROVIDERS && !catalog.hasCustomProviders
        }
    }
    var settings by remember(catalog) { mutableStateOf(availableSettings.toSet()) }
    var playlists by remember(catalog) { mutableStateOf(catalog.playlists.map { it.id }.toSet()) }
    var smartPlaylists by remember(catalog) { mutableStateOf(catalog.smartPlaylists.map { it.id }.toSet()) }
    var stats by remember(catalog) { mutableStateOf(true) }
    var metadata by remember(catalog) { mutableStateOf(emptySet<BackupMetadataField>()) }
    val any = settings.isNotEmpty() || playlists.isNotEmpty() || smartPlaylists.isNotEmpty() || stats || metadata.isNotEmpty()

    BackupSheetFrame(
        icon = Icons.Filled.Backup,
        title = "Create a backup",
        subtitle = "Pick exactly what travels with this file.",
        action = "Export JSON",
        actionEnabled = any,
        onAction = { 
            haptic.quickClick()
            onExport(BackupExportSelection(settings, playlists, smartPlaylists, stats, metadata)) 
        },
        onDismiss = onDismiss,
    ) {
        BackupAllControls(
            onAll = {
                haptic.quickClick()
                settings = availableSettings.toSet()
                playlists = catalog.playlists.map { it.id }.toSet()
                smartPlaylists = catalog.smartPlaylists.map { it.id }.toSet()
                stats = true
                metadata = BackupMetadataField.entries.toSet()
            },
            onNone = { 
                haptic.quickClick()
                settings = emptySet(); playlists = emptySet(); smartPlaylists = emptySet(); stats = false; metadata = emptySet() 
            },
        )
        BackupGroup(
            title = "Settings",
            subtitle = "${settings.size} of ${availableSettings.size} groups",
            selectedCount = settings.size,
            totalCount = availableSettings.size,
        ) {
            availableSettings.forEach { item ->
                BackupChoice(item.label, item in settings) { 
                    haptic.microDialPrecision()
                    settings = settings.toggle(item) 
                }
            }
        }
        BackupGroup(
            title = "Playlists",
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = catalog.playlists.size + catalog.smartPlaylists.size,
        ) {
            catalog.playlists.forEach { item -> BackupChoice(item.name, item.id in playlists) { haptic.microDialPrecision(); playlists = playlists.toggle(item.id) } }
            catalog.smartPlaylists.forEach { item -> BackupChoice("${item.name} • Smart", item.id in smartPlaylists) { haptic.microDialPrecision(); smartPlaylists = smartPlaylists.toggle(item.id) } }
            if (catalog.playlists.isEmpty() && catalog.smartPlaylists.isEmpty()) EmptyBackupGroup("No playlists yet")
        }
        BackupGroup(
            title = "Telemetry data",
            subtitle = if (stats) "Included" else "Not included",
            selectedCount = if (stats) 1 else 0,
            totalCount = 1,
        ) {
            BackupChoice("Counters, listening history and play statistics", stats) {
                haptic.microDialPrecision()
                stats = !stats
            }
        }
        BackupGroup(
            title = "Metadata cache",
            subtitle = "${metadata.size} of ${BackupMetadataField.entries.size} types",
            selectedCount = metadata.size,
            totalCount = BackupMetadataField.entries.size,
        ) {
            BackupMetadataField.entries.forEach { item -> BackupChoice(item.label, item in metadata) { haptic.microDialPrecision(); metadata = metadata.toggle(item) } }
        }
    }
}

@Composable
private fun ImportBackupContent(
    uri: String,
    preview: BackupPreview,
    onImport: (String, BackupImportSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var settings by remember(preview) { mutableStateOf(preview.settingsGroups) }
    var playlists by remember(preview) { mutableStateOf(preview.playlists.indices.toSet()) }
    var smartPlaylists by remember(preview) { mutableStateOf(preview.smartPlaylists.indices.toSet()) }
    var stats by remember(preview) { mutableStateOf(preview.hasStats) }
    var metadata by remember(preview) { mutableStateOf(preview.metadataFields) }
    val any = settings.isNotEmpty() || playlists.isNotEmpty() || smartPlaylists.isNotEmpty() || stats || metadata.isNotEmpty()

    BackupSheetFrame(
        icon = Icons.Filled.Restore,
        title = "Restore a backup",
        subtitle = "Everything is selected. Turn off anything you want to keep unchanged.",
        action = "Import selected",
        actionEnabled = any,
        onAction = { 
            haptic.quickClick()
            onImport(uri, BackupImportSelection(settings, playlists, smartPlaylists, stats, metadata)) 
        },
        onDismiss = onDismiss,
    ) {
        BackupAllControls(
            onAll = {
                haptic.quickClick()
                settings = preview.settingsGroups
                playlists = preview.playlists.indices.toSet()
                smartPlaylists = preview.smartPlaylists.indices.toSet()
                stats = preview.hasStats
                metadata = preview.metadataFields
            },
            onNone = { 
                haptic.quickClick()
                settings = emptySet(); playlists = emptySet(); smartPlaylists = emptySet(); stats = false; metadata = emptySet() 
            },
        )
        if (preview.settingsGroups.isNotEmpty()) BackupGroup(
            title = "Settings",
            subtitle = "${settings.size} selected",
            selectedCount = settings.size,
            totalCount = preview.settingsGroups.size,
        ) {
            preview.settingsGroups.forEach { item -> BackupChoice(item.label, item in settings) { haptic.microDialPrecision(); settings = settings.toggle(item) } }
        }
        if (preview.playlists.isNotEmpty() || preview.smartPlaylists.isNotEmpty()) BackupGroup(
            title = "Playlists",
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = preview.playlists.size + preview.smartPlaylists.size,
        ) {
            preview.playlists.forEachIndexed { i, name -> BackupChoice(name, i in playlists) { haptic.microDialPrecision(); playlists = playlists.toggle(i) } }
            preview.smartPlaylists.forEachIndexed { i, name -> BackupChoice("$name • Smart", i in smartPlaylists) { haptic.microDialPrecision(); smartPlaylists = smartPlaylists.toggle(i) } }
        }
        if (preview.hasStats) BackupGroup(
            title = "Telemetry data",
            subtitle = if (stats) "Included" else "Not included",
            selectedCount = if (stats) 1 else 0,
            totalCount = 1,
        ) {
            BackupChoice("Counters, listening history and play statistics", stats) {
                haptic.microDialPrecision()
                stats = !stats
            }
        }
        if (preview.metadataFields.isNotEmpty()) BackupGroup(
            title = "Metadata cache",
            subtitle = "${metadata.size} selected",
            selectedCount = metadata.size,
            totalCount = preview.metadataFields.size,
        ) {
            preview.metadataFields.forEach { item -> BackupChoice(item.label, item in metadata) { haptic.microDialPrecision(); metadata = metadata.toggle(item) } }
        }
    }
}

@Composable
private fun BackupSheetFrame(
    icon: ImageVector,
    title: String,
    subtitle: String,
    action: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(onClick = onAction, enabled = actionEnabled, modifier = Modifier.weight(1f)) { Text(action) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun BackupAllControls(onAll: () -> Unit, onNone: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onNone) { Text("Clear") }
        TextButton(onClick = onAll) { Text("Select all") }
    }
}

@Composable
private fun BackupGroup(
    title: String,
    subtitle: String,
    selectedCount: Int,
    totalCount: Int,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { 
                    if (expanded) haptic.sectionClose() else haptic.sectionOpen()
                    expanded = !expanded 
                }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TriStateCheckbox(
                    state = when {
                        totalCount == 0 || selectedCount == 0 -> ToggleableState.Off
                        selectedCount >= totalCount -> ToggleableState.On
                        else -> ToggleableState.Indeterminate
                    },
                    onClick = null,
                )
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Filled.ExpandMore, null, Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f })
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                    Spacer(Modifier.height(6.dp))
                    content()
                }
            }
        }
    }
}


@Composable
private fun BackupChoice(label: String, checked: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = { onClick() })
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun EmptyBackupGroup(text: String) { Text(text, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
private fun LyricsIndexCard(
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
            transitionSpec = { fadeThroughTransition() },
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
                        Text("Index not built", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Build the lyrics index once to keep search results fast and persistent.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Build index now") }
                    }

                    is IndexState.Indexing -> {
                        LinearProgressIndicator(
                            progress = { displayedState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Processing ${displayedState.indexedCount} of ${displayedState.totalCount} songs",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        AnimatedContent(
                            targetState = displayedState.currentSong,
                            transitionSpec = { fadeThroughTransition() },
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
                            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) { Text("Pause") }
                            Button(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        }
                    }

                    is IndexState.Paused -> {
                        LinearProgressIndicator(
                            progress = { displayedState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Paused at ${displayedState.indexedCount} of ${displayedState.totalCount} songs",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onResume, modifier = Modifier.weight(1f)) { Text("Resume") }
                            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        }
                    }

                    is IndexState.Completed -> {
                        Text("Index built successfully", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${displayedState.indexedCount} songs indexed • Took ${formatDurationMs(displayedState.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onStart, modifier = Modifier.weight(1f)) { Text("Rebuild") }
                            OutlinedButton(onClick = onClear, modifier = Modifier.weight(1f)) { Text("Clear index") }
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
                            Button(onClick = onStart, modifier = Modifier.weight(1f)) { Text("Try again") }
                            OutlinedButton(onClick = onClear, modifier = Modifier.weight(1f)) { Text("Clear index") }
                        }
                    }
                }
            }
        }
    }
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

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
    soulseekState: SoulseekSettingsUiState = SoulseekSettingsUiState(),
    sleepTimerState: SleepTimerState = SleepTimerState.Inactive,
    isStreamingEngineUpdating: Boolean = false,
    downloadItems: List<DownloadItem> = emptyList(),
    lyricsExportState: LyricsExportUiState = LyricsExportUiState.Idle,
    lyricsIndexState: IndexState = IndexState.Idle,
    youtubeMusicConnection: YouTubeMusicConnection = YouTubeMusicConnection.Disconnected,
    contentPadding: PaddingValues = PaddingValues(),
    searchActive: Boolean = false,
    onSearchActiveChange: (Boolean) -> Unit = {},
    selectedCategory: SettingsCategory? = null,
    selectedSettingId: String? = null,
    onOpenCategory: (SettingsCategory, String?) -> Unit = { _, _ -> },
    onNavigateUp: () -> Unit = {},
    allowTwoPane: Boolean = true,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onThemePresetChange: (ThemePresetId) -> Unit = {},
    onUseDynamicColorChange: (Boolean) -> Unit = {},
    onAmoledDarkChange: (Boolean) -> Unit = {},
    onCustomSeedChange: (Long?) -> Unit = {},
    onSyncThemeToAlbumChange: (Boolean) -> Unit = {},
    onAutomaticSleepTimerEnabledChange: (Boolean) -> Unit = {},
    onAutomaticSleepTimerScheduleChange: (AutomaticSleepTimerSchedule) -> Unit = {},
    onAutomaticSleepTimerBedtimeMinutesChange: (Int) -> Unit = {},
    onAutomaticSleepTimerInactivityChecksChange: (Set<AutomaticSleepTimerInactivityCheck>) -> Unit = {},
    onGaplessPlaybackEnabledChange: (Boolean) -> Unit = {},
    onSmartShuffleEnabledChange: (Boolean) -> Unit = {},
    onCrossfadeEnabledChange: (Boolean) -> Unit = {},
    onCrossfadeDurationChange: (Int) -> Unit = {},
    onCrossfadeCurveChange: (CrossfadeCurve) -> Unit = {},
    onCustomCrossfadeCurveStrengthChange: (Float) -> Unit = {},
    onVolumeNormalizationEnabledChange: (Boolean) -> Unit = {},
    onVolumeNormalizationStrengthChange: (VolumeNormalizationStrength) -> Unit = {},
    onAppFontChange: (AppFont) -> Unit = {},
    onAnimationSpeedChange: (AnimationSpeed) -> Unit = {},
    onVendorAnimationSpeedChange: (AnimationSpeed) -> Unit = {},
    onCornerRadiusChange: (Int?) -> Unit = {},
    onTabIndicatorStyleChange: (TabIndicatorStyle) -> Unit = {},
    onExpressiveVibrationsEnabledChange: (Boolean) -> Unit = {},
    onEnabledTabsChange: (List<LibraryTab>) -> Unit = {},
    onOpenUiPresets: () -> Unit = {},
    onOpenProgressStyles: () -> Unit = {},
    onOpenPlayerPresets: () -> Unit = {},
    onOpenNotificationStyle: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPlayerLook: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
    onOpenBpmPredictor: () -> Unit = {},
    onOpenRecommendationAnalysis: () -> Unit = {},
    onOpenTelemetry: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenLibrarySources: () -> Unit = {},
    onOpenEnrichmentProgress: () -> Unit = {},
    onApplyEnrichedFiles: () -> Unit = {},
    onOpenSpecificEnrichment: () -> Unit = {},
    onOpenTrueSongs: () -> Unit = {},
    onScrobblingChange: (Boolean) -> Unit = {},
    onReplaceSettingsWithProfileChange: (Boolean) -> Unit = {},
    onSoulseekSearchEnabledChange: (Boolean) -> Unit = {},
    onSoundCloudSearchEnabledChange: (Boolean) -> Unit = {},
    onStreamingEnabledChange: (Boolean) -> Unit = {},
    onOfflineModeChange: (Boolean) -> Unit = {},
    onLastFmTrackingChange: (Boolean) -> Unit = {},
    onAutomaticCommentFetchChange: (Boolean) -> Unit = {},
    onCommentProfilePicturesChange: (Boolean) -> Unit = {},
    onTranslationsEnabledChange: (Boolean) -> Unit = {},
    onSingleTranslationEngineChange: (Boolean) -> Unit = {},
    onOnlineSongPreloadingChange: (Boolean) -> Unit = {},
    onAutoplaySimilarSongsChange: (Boolean) -> Unit = {},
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
    onUpdateEngine: () -> Unit = {},
    onSoulseekLogin: (String, String) -> Unit = { _, _ -> },
    onSoulseekSignOut: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onSignOutLastFm: () -> Unit = {},
    onFloatingLyricsChange: (Boolean) -> Unit = {},
    onOpenFloatingLyricsCustomizer: () -> Unit = {},
    onOpenRecyclingBin: () -> Unit = {},
    onRecycleBinRetentionChange: (Int) -> Unit = {},
    onPlaylistShowCoversChange: (Boolean) -> Unit = {},
    onLyricsSourceChange: (LyricsSource) -> Unit = {},
    onLyricsLookChange: (LyricsLook) -> Unit = {},
    onPlayerLyricsFontScaleChange: (Int) -> Unit = {},
    onProcessLyricsChange: (Boolean) -> Unit = {},
    onTranslationProviderToggle: (TranslationProvider, Boolean) -> Unit = { _, _ -> },
    onConfirmMusixmatchTranslation: () -> Unit = {},
    onTranslationOrderChange: (List<TranslationProvider>) -> Unit = {},
    onTranslationTargetLanguageChange: (String) -> Unit = {},
    onAutoTranslateLyricsChange: (Boolean) -> Unit = {},
    onAutoTranslateCommentsChange: (Boolean) -> Unit = {},
    onAutoSaveTranslationsChange: (Boolean) -> Unit = {},
    onPlayerSwipeModeChange: (PlayerSwipeMode) -> Unit = {},
    onHideDuplicatesChange: (Boolean) -> Unit = {},
    onTelemetryChange: (Boolean) -> Unit = {},
    onSaveAllTranslations: () -> Unit = {},
    onShowTranslateIconChange: (Boolean) -> Unit = {},
    onPlayerCommentButtonChange: (Boolean) -> Unit = {},
    onPlayerTopShowBackChange: (Boolean) -> Unit = {},
    onPlayerTopShowSleepTimerChange: (Boolean) -> Unit = {},
    onPlayerTopShowLyricsChange: (Boolean) -> Unit = {},
    onPlayerTopShowQueueChange: (Boolean) -> Unit = {},
    onPlayerShowShuffleChange: (Boolean) -> Unit = {},
    onPlayerShowRepeatChange: (Boolean) -> Unit = {},
    onPlayerShowLikeChange: (Boolean) -> Unit = {},
    onPlayerShowShareChange: (Boolean) -> Unit = {},
    onPlayerShowDownloadChange: (Boolean) -> Unit = {},
    onPlayerShowLyricsChange: (Boolean) -> Unit = {},
    onSamsungShrinkCoverOnPauseChange: (Boolean) -> Unit = {},
    onAutoEnrichChange: (Boolean) -> Unit = {},
    onAutoEnrichOnlineOnlyChange: (Boolean) -> Unit = {},
    onMinimalQuickFilterChange: (Boolean) -> Unit = {},
    onOpenMetadataInspector: () -> Unit = {},
    onOpenEnricherSettings: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenExternalAudio: () -> Unit = {},
    onOpenHigherQualitySongs: () -> Unit = {},
    onExportSyncedLyrics: () -> Unit = {},
    onStreamLikeDownloadSourceChange: (StreamLikeDownloadSource) -> Unit = {},
    onMaxConcurrentDownloadsChange: (Int) -> Unit = {},
    onResolveImportDownloadsChange: (Boolean) -> Unit = {},
    onPickDownloadFolder: () -> Unit = {},
    onYouTubeMusicBrowserLogin: () -> Unit = {},
    onYouTubeMusicCookieFile: () -> Unit = {},
    onYouTubeMusicRefresh: () -> Unit = {},
    onYouTubeMusicDisconnect: () -> Unit = {},
    onYouTubeMusicLightMetadataChange: (Boolean) -> Unit = {},
    onYouTubeMusicAutoDownloadPlaylistsChange: (Boolean) -> Unit = {},
    onYouTubeMusicAutoDownloadLikedChange: (Boolean) -> Unit = {},
    onYouTubeMusicStartDownloads: () -> Unit = {},
    onNeedDownloadFolder: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
) {
    var showManageTabs by rememberSaveable { mutableStateOf(false) }
    var showStreamingDialog by remember { mutableStateOf(false) }
    var settingsSearchQuery by rememberSaveable { mutableStateOf("") }
    val haptic = LocalHapticController.current

    BackHandler(enabled = searchActive) { onSearchActiveChange(false) }
    BackHandler(enabled = !searchActive && selectedCategory != null) { onNavigateUp() }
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
                ) {
                    Text("Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStreamingDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    var soulseekUsername by rememberSaveable(settings.soulseekUsername) {
        mutableStateOf(settings.soulseekUsername)
    }
    var soulseekPassword by remember { mutableStateOf("") }
    var showSoulseekLogin by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(soulseekState.connectedUsername) {
        if (soulseekState.connectedUsername != null) {
            soulseekPassword = ""
            showSoulseekLogin = false
        }
    }
    LaunchedEffect(settings.soulseekSearchEnabled) {
        if (!settings.soulseekSearchEnabled) showSoulseekLogin = false
    }
    CompositionLocalProvider(
        LocalSettingsSectionStyle provides settings.uiPreset,
    ) {
        AnimatedContent(
            targetState = searchActive,
            transitionSpec = { fadeThroughTransition() },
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
                            haptic.quickClick()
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
                        CompositionLocalProvider(
                            LocalSettingsSearchTargetTitle provides selectedSettingTitle.takeIf {
                                visibleCategory == selectedCategory
                            },
                        ) {
                        LazyColumn(
                            state = rememberLazyListState(),
                            modifier = paneModifier
                                .fillMaxWidth()
                                .padding(contentPadding)
                                .padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (visibleCategory == null) {
                                item(key = "settings-intro") {
            val enricherCustomized = settings.metadataEnricherOptions.isNotEmpty()
            val hasCommentsSource = settings.metadataEnricherOptions.any { it.name.startsWith("COMMENTS_") }
            val warning = when {
                (settings.streamingEnabled || settings.soulseekSearchEnabled) && !enricherCustomized ->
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
            val activeDownloads = downloadItems.filter {
                it.state is DownloadState.Queued || it.state is DownloadState.Running
            }
            val downloadProgress = activeDownloads.map { item ->
                (item.state as? DownloadState.Running)?.progress?.coerceIn(0f, 1f) ?: 0f
            }.average().let { if (it.isNaN()) 0f else it.toFloat() }
            SettingsIntroCard(
                modifier = Modifier.padding(top = 8.dp),
                title = if (activeDownloads.isNotEmpty()) {
                    "Downloads are in progress"
                } else {
                    warning?.first ?: "Make Inami yours"
                },
                subtitle = if (activeDownloads.isNotEmpty()) {
                    "${activeDownloads.size} active · ${(downloadProgress * 100).toInt()}% overall"
                } else {
                    warning?.second ?: "Adjust the player, library and online experience"
                },
                onClick = if (activeDownloads.isNotEmpty()) {
                    onOpenDownloads
                } else if (warning != null) {
                    onOpenEnricherSettings
                } else {
                    null
                },
                progress = downloadProgress.takeIf { activeDownloads.isNotEmpty() },
            )
                                }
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
        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Theme") {
            Text("App theme", style = MaterialTheme.typography.titleMedium)
            ThemeModeSelector(selected = settings.themeMode, onSelect = onThemeModeChange)
            SwitchRow(
                title = "Material You dynamic color",
                subtitle = if (isDynamicColorSupported) {
                    "Use the system wallpaper accent (Android 12+)."
                } else {
                    "Not supported on this device."
                },
                checked = settings.useDynamicColor && isDynamicColorSupported,
                enabled = isDynamicColorSupported,
                onCheckedChange = onUseDynamicColorChange,
            )
            SwitchRow(
                title = "AMOLED dark (pure black)",
                subtitle = "Use true black surfaces in dark mode to save power on OLED screens.",
                checked = settings.amoledDark,
                enabled = settings.themeMode != ThemeMode.LIGHT,
                onCheckedChange = onAmoledDarkChange,
            )
            Text("Preset", style = MaterialTheme.typography.titleSmall)
            PresetPicker(
                selected = settings.themePresetId.takeIf { settings.customSeedColor == null },
                onSelect = onThemePresetChange,
            )
            Text("Custom accent", style = MaterialTheme.typography.titleSmall)
            AccentPicker(selected = settings.customSeedColor, onSelect = onCustomSeedChange)
            SwitchRow(
                title = "Sync theme to album cover",
                subtitle = "Morph the app colors to match the current song's artwork.",
                checked = settings.syncThemeToAlbum,
                onCheckedChange = onSyncThemeToAlbumChange,
            )
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Personalization") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Choose the app layout and visual style.", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { haptic.quickClick(); onOpenUiPresets() }) { Text("Choose") }
            }
            FontPicker(selected = settings.appFont, onSelect = onAppFontChange)
            SwitchRow(
                title = "Expressive Vibrations",
                subtitle = "Enable high-fidelity haptic feedback for almost every interaction.",
                checked = settings.expressiveVibrationsEnabled,
                onCheckedChange = onExpressiveVibrationsEnabledChange,
            )
            Text("Corner radius", style = MaterialTheme.typography.titleSmall)
            CornerRadiusControl(settings.cornerRadiusDp, onCornerRadiusChange)
            Text("Tab indicator", style = MaterialTheme.typography.titleSmall)
            TabIndicatorStyleSelector(
                selected = settings.tabIndicatorStyle,
                onSelect = onTabIndicatorStyleChange,
            )
            OutlinedButton(
                onClick = {
                    haptic.quickClick()
                    showManageTabs = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Manage tabs")
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Playback") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Equalizer", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Shape your sound with parametric filters, presets and live testing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (settings.equalizer.enabled) "On" else "Off",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenEqualizer() }) { Text("Open") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Sleep timer", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = when (sleepTimerState) {
                            SleepTimerState.Inactive -> "Off"
                            is SleepTimerState.Running ->
                                "${(sleepTimerState.remainingMs / 60_000) + 1} min left"
                            SleepTimerState.EndOfTrack -> "Stopping after the current track"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenSleepTimer() }) { Text("Set timer") }
            }
            AutomaticSleepTimerSettings(
                settings = settings,
                onEnabledChange = onAutomaticSleepTimerEnabledChange,
                onScheduleChange = onAutomaticSleepTimerScheduleChange,
                onBedtimeMinutesChange = onAutomaticSleepTimerBedtimeMinutesChange,
                onInactivityChecksChange = onAutomaticSleepTimerInactivityChecksChange,
            )
            SwitchRow(
                title = "Gapless playback",
                subtitle = "Play queued tracks without added silence between them.",
                checked = settings.gaplessPlaybackEnabled,
                enabled = !settings.crossfadeEnabled,
                onCheckedChange = onGaplessPlaybackEnabledChange,
            )
            SwitchRow(
                title = "Smart shuffle",
                subtitle = "Use local metadata and listening patterns to create a more related shuffle order. Works offline.",
                checked = settings.smartShuffleEnabled,
                onCheckedChange = onSmartShuffleEnabledChange,
            )
            SwitchRow(
                title = "Crossfade",
                subtitle = "Overlap tracks: the ending song fades out as the next fades in.",
                checked = settings.crossfadeEnabled,
                onCheckedChange = onCrossfadeEnabledChange,
            )
            AnimatedVisibility(
                visible = settings.crossfadeEnabled,
                enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                    expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
                exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                    shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Crossfade duration: ${settings.crossfadeDurationMs / 1000}s",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Slider(
                        value = settings.crossfadeDurationMs.toFloat().coerceIn(1000f, 12000f),
                        onValueChange = { onCrossfadeDurationChange(it.toInt()) },
                        valueRange = 1000f..12000f,
                        steps = 10,
                    )
                    Text("Curve", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(CrossfadeCurve.EQUAL_POWER, CrossfadeCurve.SMOOTH, CrossfadeCurve.CUSTOM).forEach { option ->
                            FilterChip(
                                shape = RoundedCornerShape(32.dp),
                                selected = settings.crossfadeCurve == option,
                                onClick = { 
                                    haptic.quickClick()
                                    onCrossfadeCurveChange(option) 
                                },
                                label = {
                                    Text(
                                        when (option) {
                                            CrossfadeCurve.LINEAR -> "Linear"
                                            CrossfadeCurve.EQUAL_POWER -> "Equal power"
                                            CrossfadeCurve.SMOOTH -> "Smooth"
                                            CrossfadeCurve.CUSTOM -> "Custom"
                                        },
                                    )
                                },
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = settings.crossfadeCurve == CrossfadeCurve.CUSTOM,
                        enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                            expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                            shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
                    ) {
                        CustomCrossfadeCurveEditor(
                            strength = settings.customCrossfadeCurveStrength,
                            onStrengthChange = onCustomCrossfadeCurveStrengthChange,
                        )
                    }
                }
            }
            SwitchRow(
                title = "Volume normalizing",
                subtitle = "Stop new songs from starting too loud by lowering the player's level.",
                checked = settings.volumeNormalizationEnabled,
                onCheckedChange = onVolumeNormalizationEnabledChange,
            )
            AnimatedVisibility(
                visible = settings.volumeNormalizationEnabled,
                enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                    expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
                exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                    shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Strength", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VolumeNormalizationStrength.entries.forEach { option ->
                            FilterChip(
                                shape = RoundedCornerShape(32.dp),
                                selected = settings.volumeNormalizationStrength == option,
                                onClick = { 
                                    haptic.quickClick()
                                    onVolumeNormalizationStrengthChange(option) 
                                },
                                label = {
                                    Text(
                                        when (option) {
                                            VolumeNormalizationStrength.SOFTLY -> "Softly"
                                            VolumeNormalizationStrength.ROUGH -> "Rough"
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }
            SwitchRow(
                title = "Floating lyrics",
                subtitle = "Show synced lyrics in an overlay window.",
                checked = settings.floatingLyricsEnabled,
                onCheckedChange = onFloatingLyricsChange,
            )
            AnimatedVisibility(
                visible = settings.floatingLyricsEnabled,
                enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                    expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
                exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                    shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenFloatingLyricsCustomizer() }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Customize floating lyric", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Background, font, colors, size, radius, padding, lock, line count",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Change notification style", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Pick notification actions and arrange their order.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenNotificationStyle() }) { Text("Change") }
            }
            }
        }

        settingsSection(
            visibleCategory = visibleCategory,
            onOpenCategory = onOpenCategory,
            title = "External Audio",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("USB DAC", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Detect, inspect and safely probe connected USB audio devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenExternalAudio() }) {
                    Text("Open")
                }
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Player") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Select preset", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Start from a premade player layout and tweak it from there.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenPlayerPresets() }) { Text("Presets") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Player look", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Arrange player sections, actions and lyrics behavior.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenPlayerLook() }) { Text("Change") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Progress bar style", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Choose how playback progress is drawn throughout the player.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenProgressStyles() }) { Text("Change") }
            }
            Column(Modifier.fillMaxWidth()) {
                var lyricsFontScaleSlider by remember(settings.playerLyricsFontScalePercent) {
                    mutableFloatStateOf(settings.playerLyricsFontScalePercent.toFloat())
                }
                Text("Lyrics look", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "How synced lyrics appear in the player. Swipe them left on the player to reveal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LyricsLook.entries.forEach { option ->
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = settings.lyricsLook == option,
                            onClick = { 
                                haptic.quickClick()
                                onLyricsLookChange(option) 
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Lyrics font size", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${lyricsFontScaleSlider.roundToInt()}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = lyricsFontScaleSlider,
                    onValueChange = { raw ->
                        val stepped = ((raw / 5f).roundToInt() * 5)
                            .coerceIn(
                                PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT,
                                PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
                            )
                            .toFloat()
                        if (stepped != lyricsFontScaleSlider) haptic.infiniteScrollTick()
                        lyricsFontScaleSlider = stepped
                    },
                    onValueChangeFinished = {
                        onPlayerLyricsFontScaleChange(lyricsFontScaleSlider.roundToInt())
                    },
                    valueRange = PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT.toFloat()..
                        PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT.toFloat(),
                    steps = (
                        PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT - PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT
                    ) / 5 - 1,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(Modifier.fillMaxWidth()) {
                Text("Swipe to change song", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Where a left or right swipe skips to the next or previous song.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                PlayerSwipeModeSelector(
                    selected = settings.playerSwipeMode,
                    onSelect = onPlayerSwipeModeChange,
                )
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Library") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Music folders", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Add or remove the folders Inami scans for music.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenLibrarySources() }) { Text("Manage") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("True songs", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Find local songs whose duration does not match iTunes or YouTube Music.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenTrueSongs() }) { Text("Check") }
            }
            SwitchRow(
                title = "Remove duplicates",
                subtitle = "Automatically hide duplicate copies of songs, keeping the best version.",
                checked = settings.hideDuplicatesEnabled,
                onCheckedChange = onHideDuplicatesChange,
            )
            Text("Lyrics source", style = MaterialTheme.typography.titleSmall)
            LyricsSourceSelector(
                selected = settings.lyricsSource,
                onSelect = { haptic.quickClick(); onLyricsSourceChange(it) },
            )
            SwitchRow(
                title = "Process lyrics",
                subtitle = "Clean up lyrics by removing credit lines and section markers.",
                checked = settings.processLyrics,
                onCheckedChange = onProcessLyricsChange,
            )
            AnimatedVisibility(
                visible = settings.lyricsSource == LyricsSource.PREFER_LOCAL ||
                    settings.lyricsSource == LyricsSource.PREFER_ONLINE,
                enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                    expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
                exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                    shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Lyrics sources", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Choose the built-in and custom providers used to fetch online lyrics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = { haptic.quickClick(); onOpenEnricherSettings() }) { Text("Change") }
                }
            }
            OutlinedButton(
                onClick = { haptic.quickClick(); onExportSyncedLyrics() },
                enabled = lyricsExportState !is LyricsExportUiState.Exporting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (lyricsExportState is LyricsExportUiState.Exporting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Download, contentDescription = null)
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    if (lyricsExportState is LyricsExportUiState.Exporting) {
                        "Exporting synced lyrics…"
                    } else {
                        "Export synced lyrics to .lrc"
                    },
                )
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Metadata") {
            SwitchRow(
                title = "Minimal quick filter",
                subtitle = "Hide corrupted artists and remove release suffixes such as '- EP'",
                checked = settings.minimalQuickFilterEnabled,
                onCheckedChange = onMinimalQuickFilterChange,
            )
            SwitchRow(
                title = "Auto-enrich metadata",
                subtitle = "Fetch missing artwork, lyrics and tags after a scan.",
                checked = settings.autoEnrichEnabled,
                onCheckedChange = onAutoEnrichChange,
            )
            SwitchRow(
                title = "Only enrich online songs",
                subtitle = "Limit automatic enrichment to app downloads and songs being streamed.",
                checked = settings.autoEnrichOnlineOnly,
                enabled = settings.autoEnrichEnabled,
                onCheckedChange = onAutoEnrichOnlineOnlyChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Redownload songs in a higher quality", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Find lower-quality files and replace them with enriched lossless Soulseek downloads.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenHigherQualitySongs() }) {
                    Text("Scan")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Customize enricher", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = if (settings.metadataEnricherOptions.isEmpty() && settings.customMetadataProviders.none { it.enabled }) {
                            "Nothing selected"
                        } else {
                            val selectedCount = settings.metadataEnricherOptions.size +
                                settings.customMetadataProviders.count { it.enabled }
                            "$selectedCount options selected"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenEnricherSettings() }) { Text("Customize") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Enrich specific category", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Run enrichment using only the enabled categories you select.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = onOpenSpecificEnrichment,
                    enabled = enricherGroups.any { group: EnricherGroup ->
                        group.options.any { it.first in settings.metadataEnricherOptions } ||
                            settings.customMetadataProviders.any {
                                it.enabled && it.category == group.customProviderCategory
                            }
                    },
                ) {
                    Text("Enrich")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Enrichment progress", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "See the status of artwork, lyrics, and metadata updates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { haptic.quickClick(); onOpenEnrichmentProgress() },
                    enabled = settings.metadataEnricherOptions.isNotEmpty() ||
                        settings.customMetadataProviders.any { it.enabled },
                ) {
                    Text("View")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Apply to files", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Write enriched artwork, lyrics, and tags into local music files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        onApplyEnrichedFiles()
                    },
                ) {
                    Text("Apply")
                }
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Search") {
            if (settings.streamingEnabled) {
                SwitchRow(
                    title = "Strict search",
                    subtitle = "After the first 3 results, searching becomes stricter.",
                    checked = settings.strictYouTubeSearchEnabled,
                    onCheckedChange = onStrictYouTubeSearchChange,
                )
                SwitchRow(
                    title = "Ensure results are music",
                    subtitle = "Hide YouTube Music results marked as videos or non-song categories.",
                    checked = settings.ensureYouTubeMusicResults,
                    onCheckedChange = onEnsureYouTubeMusicResultsChange,
                )
            }
            SwitchRow(
                title = "Search by lyrics",
                subtitle = "Search through cached lyrics to find songs by their words",
                checked = settings.searchByLyricsEnabled,
                onCheckedChange = onSearchByLyricsChange,
            )
            AnimatedVisibility(
                visible = settings.searchByLyricsEnabled,
                enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                    expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
                exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                    shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
            ) {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    SwitchRow(
                        title = "Pre-index lyrics",
                        subtitle = "Build a search index for faster lyrics search (uses more storage)",
                        checked = settings.lyricsPreIndexEnabled,
                        onCheckedChange = onLyricsPreIndexChange,
                    )
                    AnimatedVisibility(visible = settings.lyricsPreIndexEnabled) {
                        LyricsIndexCard(
                            state = lyricsIndexState,
                            onStart = onStartLyricsIndex,
                            onPause = onPauseLyricsIndex,
                            onResume = onResumeLyricsIndex,
                            onCancel = onCancelLyricsIndex,
                            onClear = onClearLyricsIndex,
                        )
                    }
                }
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Translation") {
            val translationContext = LocalContext.current
            val deviceLanguage = remember { deviceLanguageCode(translationContext) }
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
                onShowIconChange = onShowTranslateIconChange,
            )
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Playlists") {
            SwitchRow(
                title = "Show album covers",
                subtitle = "Show each song's cover in playlists instead of its number.",
                checked = settings.playlistShowCovers,
                onCheckedChange = onPlaylistShowCoversChange,
            )
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Providers") {
            SwitchRow(
                title = "Deezer Artist Searching",
                subtitle = "Find up to three online artist matches with artist artwork.",
                checked = settings.deezerArtistSearchEnabled,
                onCheckedChange = onDeezerArtistSearchEnabledChange,
            )
            SwitchRow(
                title = "Enable SoundCloud",
                subtitle = "Shows the SoundCloud search chip and streams tracks without an API key.",
                checked = settings.soundCloudSearchEnabled,
                onCheckedChange = onSoundCloudSearchEnabledChange,
            )
            SwitchRow(
                title = "Enable Soulseek Engine",
                subtitle = "Shows the Soulseek search chip and uses Soulseek for direct downloads from other users.",
                checked = settings.soulseekSearchEnabled,
                onCheckedChange = onSoulseekSearchEnabledChange,
            )
            AnimatedVisibility(
                visible = settings.soulseekSearchEnabled,
                enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                    expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
                exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                    shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AnimatedContent(
                        targetState = soulseekState.connectedUsername,
                        transitionSpec = { fadeThroughTransition() },
                        contentKey = { it ?: "logged-out" },
                        label = "Soulseek account state",
                    ) { connectedUsername ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = connectedUsername?.let { "Signed in as $it" } ?: "Logged out",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = if (connectedUsername == null) "Log in" else "Sign out",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable {
                                    haptic.quickClick()
                                    if (connectedUsername == null) {
                                        showSoulseekLogin = true
                                    } else {
                                        showSoulseekLogin = false
                                        onSoulseekSignOut()
                                    }
                                },
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = showSoulseekLogin && soulseekState.connectedUsername == null,
                        enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
                            expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top) +
                            slideInVertically(tween(FADE_THROUGH_ENTER_MS)) { it / 10 },
                        exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
                            shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top) +
                            slideOutVertically(tween(FADE_THROUGH_EXIT_MS)) { -it / 12 },
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = soulseekUsername,
                                onValueChange = { soulseekUsername = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Soulseek username") },
                                singleLine = true,
                                enabled = !soulseekState.isLoggingIn,
                            )
                            OutlinedTextField(
                                value = soulseekPassword,
                                onValueChange = { soulseekPassword = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Soulseek password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                enabled = !soulseekState.isLoggingIn,
                            )
                            Button(
                                onClick = { 
                                    haptic.quickClick()
                                    onSoulseekLogin(soulseekUsername, soulseekPassword) 
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = soulseekUsername.isNotBlank() &&
                                    soulseekPassword.isNotEmpty() &&
                                    !soulseekState.isLoggingIn,
                            ) {
                                AnimatedContent(
                                    targetState = soulseekState.isLoggingIn,
                                    transitionSpec = { fadeThroughTransition() },
                                    label = "Soulseek login progress",
                                ) { loggingIn ->
                                    Text(if (loggingIn) "Logging in..." else "Log in")
                                }
                            }
                        }
                    }
                }
            }
            SwitchRow(
                title = "Enable YouTube (NewPipe) engine",
                subtitle = "Shows the YTM search chip and enables online search/streaming. You are responsible for complying with the laws in your region.",
                checked = settings.streamingEnabled,
                onCheckedChange = { wantOn ->
                    if (wantOn) showStreamingDialog = true else onStreamingEnabledChange(false)
                },
            )
            YtDlpCustomArgumentsField(
                value = settings.ytDlpCustomArguments,
                onValueChange = onYtDlpCustomArgumentsChange,
            )
            if (settings.streamingEnabled) {
                StreamingEngineRow(
                    version = settings.ytDlpVersion,
                    updatedAtMs = settings.ytDlpUpdatedAtMs,
                    isUpdating = isStreamingEngineUpdating,
                    onUpdate = onUpdateEngine,
                )
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Networking") {
            val networking = settings.networking
            val onlineControlsEnabled = !networking.offlineMode

            SwitchRow(
                title = "Offline mode",
                subtitle = if (networking.offlineMode) {
                    "All outgoing network requests are blocked. Local music, cached artwork and downloaded content remain available."
                } else {
                    "Turn off every network path while keeping your individual preferences saved."
                },
                checked = networking.offlineMode,
                onCheckedChange = onOfflineModeChange,
            )
            SwitchRow(
                title = "Disable checking for missing album songs",
                subtitle = "Do not check for or show album tracks that are not in your library.",
                checked = !settings.findMissingAlbumSongs,
                onCheckedChange = { disabled -> onFindMissingAlbumSongsChange(!disabled) },
            )

            Text("Background activity", style = MaterialTheme.typography.titleSmall)
            SwitchRow(
                title = "Last.fm tracking",
                subtitle = "Refresh profile data in the background and submit enabled scrobbles. Turning this off prevents Last.fm fetching at app start.",
                checked = networking.lastFmTrackingEnabled,
                enabled = onlineControlsEnabled,
                onCheckedChange = onLastFmTrackingChange,
            )
            SwitchRow(
                title = "Automatic comment fetching",
                subtitle = "Fetch comments shortly after an online song starts. Comments can still be loaded manually.",
                checked = networking.automaticCommentFetchEnabled,
                enabled = onlineControlsEnabled,
                onCheckedChange = onAutomaticCommentFetchChange,
            )
            SwitchRow(
                title = "Comment profile pictures",
                subtitle = "Load remote profile pictures beside comments. Initials are shown when disabled.",
                checked = networking.commentProfilePicturesEnabled,
                enabled = onlineControlsEnabled,
                onCheckedChange = onCommentProfilePicturesChange,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Translations", style = MaterialTheme.typography.titleSmall)
            SwitchRow(
                title = "Online translations",
                subtitle = "Allow manual and automatic lyric or comment translation requests.",
                checked = networking.translationsEnabled,
                enabled = onlineControlsEnabled,
                onCheckedChange = onTranslationsEnabledChange,
            )
            SwitchRow(
                title = "Use one translation engine",
                subtitle = "Use only the first enabled engine instead of contacting all enabled engines in parallel.",
                checked = networking.singleTranslationEngine,
                enabled = onlineControlsEnabled && networking.translationsEnabled,
                onCheckedChange = onSingleTranslationEngineChange,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Streaming", style = MaterialTheme.typography.titleSmall)
            SwitchRow(
                title = "Preload upcoming online songs",
                subtitle = "Resolve upcoming online queue items in advance for faster transitions.",
                checked = networking.onlineSongPreloadingEnabled,
                enabled = onlineControlsEnabled,
                onCheckedChange = onOnlineSongPreloadingChange,
            )
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Cross-syncing") {
            CrossSyncingSettingsContent(modifier = Modifier.fillMaxWidth())
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Downloads") {
            var concurrencySlider by remember(settings.maxConcurrentDownloads) {
                mutableFloatStateOf(settings.maxConcurrentDownloads.toFloat())
            }
            Text("Concurrent downloads", style = MaterialTheme.typography.titleSmall)
            Text(
                "${concurrencySlider.roundToInt()} downloads at once · default is 4",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = concurrencySlider,
                onValueChange = { concurrencySlider = it },
                valueRange = com.tanos.inami.model.MIN_CONCURRENT_DOWNLOADS.toFloat()..
                    com.tanos.inami.model.MAX_CONCURRENT_DOWNLOADS.toFloat(),
                steps = com.tanos.inami.model.MAX_CONCURRENT_DOWNLOADS -
                    com.tanos.inami.model.MIN_CONCURRENT_DOWNLOADS - 1,
                onValueChangeFinished = {
                    haptic.quickClick()
                    onMaxConcurrentDownloadsChange(concurrencySlider.roundToInt())
                },
            )
            Text("Download source", style = MaterialTheme.typography.titleSmall)
            StreamLikeDownloadSourceSelector(
                selected = settings.streamLikeDownloadSource,
                soulseekEnabled = settings.soulseekSearchEnabled,
                streamingEnabled = settings.streamingEnabled,
                onSelect = { haptic.quickClick(); onStreamLikeDownloadSourceChange(it) },
            )
            SwitchRow(
                title = "Download resolved songs",
                subtitle = "Download resolved online songs into your library and replace their temporary online entries.",
                checked = settings.resolveImportDownloadsEnabled,
                onCheckedChange = onResolveImportDownloadsChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Download folder", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = settings.downloadTreeUri ?: "No folder chosen yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onPickDownloadFolder() }) { Text("Choose folder") }
            }
        }

        settingsSection(
            visibleCategory = visibleCategory,
            onOpenCategory = onOpenCategory,
            title = "YouTube Music",
            enabled = settings.streamingEnabled,
            description = if (settings.streamingEnabled) null else "YouTube Music engine is not enabled",
        ) {
                Text(
                    "Link your account, tune recommendations and manage automatic downloads.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchRow(
                    title = "Autoplay online recommendations",
                    subtitle = "Automatically continue with similar online songs after playing a song.",
                    checked = settings.autoplaySimilarSongs,
                    onCheckedChange = onAutoplaySimilarSongsChange,
                )
                when (val connection = youtubeMusicConnection) {
                    YouTubeMusicConnection.Disconnected -> {
                        Text("Link your account to show its playlists in the Playlists tab.")
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Button(
                                onClick = { haptic.quickClick(); onYouTubeMusicBrowserLogin() },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.PlayCircle, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("Log in with browser")
                            }
                            OutlinedButton(
                                onClick = { haptic.quickClick(); onYouTubeMusicCookieFile() },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Choose cookies file") }
                        }
                    }
                    YouTubeMusicConnection.Loading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Loading your YouTube Music library…")
                    }
                    is YouTubeMusicConnection.Error -> {
                        Text(connection.message, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { haptic.quickClick(); onYouTubeMusicRefresh() }) { Text("Retry") }
                            TextButton(onClick = { haptic.quickClick(); onYouTubeMusicDisconnect() }) { Text("Disconnect") }
                        }
                    }
                    is YouTubeMusicConnection.Connected -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Account linked", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${connection.library.playlists.size} playlists available",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { haptic.quickClick(); onYouTubeMusicRefresh() }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Refresh YouTube Music")
                            }
                            TextButton(onClick = { haptic.quickClick(); onYouTubeMusicDisconnect() }) { Text("Disconnect") }
                        }
                    }
                }
                SwitchRow(
                    title = "Download all playlist songs",
                    subtitle = "Automatically queue every song in your YouTube Music playlists.",
                    checked = settings.youtubeMusicAutoDownloadPlaylists,
                    enabled = youtubeMusicConnection is YouTubeMusicConnection.Connected,
                    onCheckedChange = { enabled ->
                        if (enabled && settings.downloadTreeUri.isNullOrBlank()) onNeedDownloadFolder()
                        else onYouTubeMusicAutoDownloadPlaylistsChange(enabled)
                    },
                )
                SwitchRow(
                    title = "Download all liked songs",
                    subtitle = "Treat Liked songs as a playlist and download it too.",
                    checked = settings.youtubeMusicAutoDownloadLiked,
                    enabled = youtubeMusicConnection is YouTubeMusicConnection.Connected,
                    onCheckedChange = { enabled ->
                        if (enabled && settings.downloadTreeUri.isNullOrBlank()) onNeedDownloadFolder()
                        else onYouTubeMusicAutoDownloadLikedChange(enabled)
                    },
                )
                Button(
                    onClick = { haptic.quickClick(); onYouTubeMusicStartDownloads() },
                    enabled = youtubeMusicConnection is YouTubeMusicConnection.Connected &&
                        !settings.downloadTreeUri.isNullOrBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Start all downloads now")
                }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Last.fm") {
            LastFmHistorySettings(
                username = profile.username.takeIf { profile.isLoggedIn },
                connected = profile.isLoggedIn,
            )
            SwitchRow(
                title = "Improve Song Radio with Last.fm",
                subtitle = "Uses cached listening profile data to lightly reorder related tracks.",
                checked = settings.lastFmRecommendationImprovementEnabled,
                enabled = profile.isLoggedIn,
                onCheckedChange = onLastFmRecommendationImprovementChange,
            )
            SwitchRow(
                title = "Last.fm scrobbling",
                subtitle = "Submit plays to your Last.fm profile.",
                checked = settings.scrobblingEnabled,
                onCheckedChange = onScrobblingChange,
            )
            SwitchRow(
                title = "Replace settings with profile",
                subtitle = "Replace the top-bar settings button with your Last.fm profile button.",
                checked = settings.replaceSettingsWithProfile,
                onCheckedChange = onReplaceSettingsWithProfileChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (profile.isLoggedIn) "Signed in as ${profile.username}" else "Not connected",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = if (profile.isLoggedIn) {
                            "Your plays are linked to this Last.fm account."
                        } else {
                            "Sign in to scrobble and show your profile in the top bar."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (profile.isLoggedIn) {
                    OutlinedButton(onClick = { haptic.quickClick(); onSignOutLastFm() }) { Text("Logout") }
                } else {
                    Button(onClick = { haptic.quickClick(); onConnectLastFm() }) { Text("Connect") }
                }
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Backup & sync") {
            Text(
                text = "Export or restore your playlists, smart playlists and play stats as a " +
                    "local JSON backup.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = { haptic.quickClick(); onExportBackup() }, modifier = Modifier.weight(1f)) {
                    Text("Export", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                OutlinedButton(onClick = { haptic.quickClick(); onImportBackup() }, modifier = Modifier.weight(1f)) {
                    Text("Import", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Recycling bin") {
            Text(
                text = "Deleted songs are kept here before being removed for good.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Keep deleted songs for ${settings.recycleBinRetentionDays} " +
                    if (settings.recycleBinRetentionDays == 1) "day" else "days",
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = settings.recycleBinRetentionDays.toFloat().coerceIn(1f, 14f),
                onValueChange = {
                    if (it.toInt() != settings.recycleBinRetentionDays) haptic.infiniteScrollTick()
                    onRecycleBinRetentionChange(it.toInt())
                },
                valueRange = 1f..14f,
                steps = 12,
            )
            OutlinedButton(onClick = { haptic.quickClick(); onOpenRecyclingBin() }, modifier = Modifier.fillMaxWidth()) {
                Text("Open recycling bin")
            }
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Advanced") {
            Text(
                text = "Technical options can affect search quality, diagnostics and app stability.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            NewPipeResolveAmountControl(
                value = settings.newPipeResolveAmount,
                onChange = onNewPipeResolveAmountChange,
            )
            TelemetrySettingRow(
                checked = settings.telemetryEnabled,
                onChange = onTelemetryChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("View Telemetry", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "The local behavioural data Inami has collected on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); onOpenTelemetry() }) { Text("View") }
            }
            SwitchRow(
                title = "Show extra search information",
                subtitle = "Show the small playback and resolution status text.",
                checked = settings.showExtraSearchInformation,
                onCheckedChange = onShowExtraSearchInformationChange,
            )
        }

        settingsSection(visibleCategory = visibleCategory, onOpenCategory = onOpenCategory, title = "Diagnostics") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Metadata inspector", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "See which fields each song has and refresh them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = { haptic.quickClick(); onOpenMetadataInspector() }) { Text("Inspect") }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { haptic.quickClick(); onOpenBpmPredictor() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Predict song BPM")
                }
                OutlinedButton(
                    onClick = { haptic.quickClick(); onOpenRecommendationAnalysis() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Recommendation analysis")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("External audio", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Inspect current backend, connected DAC, engine state, underruns and exported diagnostics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = { haptic.quickClick(); onOpenExternalAudio() }) {
                        Text("Open")
                    }
                }
                DiagnosticsSplitButton(
                    onOpenLogs = onOpenLogs,
                    onOpenDebug = onOpenDebug,
                )
            }
        }
                    }
                        }
                    }

                val twoPane = allowTwoPane && supportsTwoPane()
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
                    val navigationDuration = animationDurationMillis(
                        settings.vendorAnimationSpeed,
                        fastDurationMillis = 240,
                    )
                    AnimatedContent(
                        targetState = selectedCategory,
                        transitionSpec = {
                            if (targetState != null) {
                                (
                                    slideInHorizontally(tween(navigationDuration)) { it / 4 } +
                                        fadeIn(tween(navigationDuration))
                                    ) togetherWith (
                                    slideOutHorizontally(tween(navigationDuration)) { -it / 6 } +
                                        fadeOut(tween(navigationDuration / 2))
                                    )
                            } else {
                                (
                                    slideInHorizontally(tween(navigationDuration)) { -it / 6 } +
                                        fadeIn(tween(navigationDuration))
                                    ) togetherWith (
                                    slideOutHorizontally(tween(navigationDuration)) { it / 4 } +
                                        fadeOut(tween(navigationDuration / 2))
                                    )
                            }
                        },
                        contentKey = { it?.name ?: "settings-directory" },
                        label = "Settings category navigation",
                    ) { category ->
                        settingsPane(category, modifier, category != null)
                    }
                }
            }
        }
    }
}

internal enum class DiagnosticsAction(val label: String) {
    VIEW_LOGS("View logs"),
    DEBUG("Debug"),
}

@Composable
private fun DiagnosticsSplitButton(
    onOpenLogs: () -> Unit,
    onOpenDebug: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val runAction: (DiagnosticsAction) -> Unit = { action ->
        expanded = false
        haptic.quickClick()
        when (action) {
            DiagnosticsAction.VIEW_LOGS -> onOpenLogs()
            DiagnosticsAction.DEBUG -> onOpenDebug()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        OutlinedButton(
            onClick = { runAction(DiagnosticsAction.VIEW_LOGS) },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            shape = RoundedCornerShape(
                topStart = 24.dp,
                bottomStart = 24.dp,
                topEnd = 4.dp,
                bottomEnd = 4.dp,
            ),
        ) {
            Text(DiagnosticsAction.VIEW_LOGS.label)
        }
        Box {
            OutlinedButton(
                onClick = {
                    haptic.quickClick()
                    expanded = true
                },
                modifier = Modifier.width(56.dp).heightIn(min = 48.dp),
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(
                    topStart = 4.dp,
                    bottomStart = 4.dp,
                    topEnd = 24.dp,
                    bottomEnd = 24.dp,
                ),
            ) {
                Icon(Icons.Filled.ExpandMore, contentDescription = "Open diagnostics menu")
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                DiagnosticsAction.entries.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        onClick = { runAction(action) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun FontPicker(selected: AppFont, onSelect: (AppFont) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val options = AppFont.entries.filterNot { it == AppFont.DEFAULT_SANS }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Font Style",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Box {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                onClick = { haptic.quickClick(); expanded = true },
            ) {
                Text(
                    text = appFontLabel(selected),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = appFontFamily(selected)),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { font ->
                    val label = appFontLabel(font)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = appFontFamily(font)),
                            )
                        },
                        leadingIcon = if (font == selected) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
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

private fun appFontLabel(font: AppFont): String = when (font) {
    AppFont.AUTO -> "Automatic"
    AppFont.SYSTEM, AppFont.DEFAULT_SANS -> "System"
    AppFont.GOOGLE_SANS -> "Google Sans"
    AppFont.SPOTIFY_AVENIR_NEXT -> "Avenir Next"
    AppFont.SPOTIFY_CIRCULAR -> "Circular"
    AppFont.YOUTUBE_ROBOTO -> "Roboto"
    AppFont.SAMSUNG_SANS -> "One UI Sans"
}

internal val LocalSettingsSectionStyle =
    compositionLocalOf { UiPreset.DEFAULT }

private val RadiusPresets = listOf(0, 4, 8, 12, 16, 20, 24, 28, 32)

private fun LazyListScope.settingsSection(
    title: String,
    visibleCategory: SettingsCategory?,
    onOpenCategory: (SettingsCategory, String?) -> Unit,
    enabled: Boolean = true,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    val category = checkNotNull(SettingsCategory.fromTitle(title)) {
        "Unknown settings category: $title"
    }
    when {
        visibleCategory == null -> item(key = title) {
            SettingsSection(
                category = category,
                enabled = enabled,
                description = description,
                onClick = { onOpenCategory(category, null) },
            )
        }
        visibleCategory == category -> item(key = "content-${category.name}") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                content()
            }
        }
    }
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
        subtitle = "Extends the local-only logs of your listening behaviour used for stats. " +
            "Nothing ever leaves your device.",
        checked = checked,
        onCheckedChange = { enabled ->
            if (enabled) onChange(true) else showDisableDialog = true
        },
    )
    if (showDisableDialog) {
        AlertDialog(
            onDismissRequest = { showDisableDialog = false },
            title = { Text("Turn off telemetry?") },
            text = {
                Text(
                    "Turning telemetry off won't delete the data already collected — " +
                        "to wipe it, scroll down to Diagnostics and open View Telemetry.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisableDialog = false
                        onChange(false)
                    },
                ) { Text("Turn off") }
            },
            dismissButton = {
                TextButton(onClick = { showDisableDialog = false }) { Text("Cancel") }
            },
        )
    }
}

/** "Most opened settings section" telemetry hook; a no-op unless the route provides it. */
internal val LocalSettingsSectionTelemetry = staticCompositionLocalOf<(String) -> Unit> { {} }
private val LocalSettingsSearchTargetTitle = staticCompositionLocalOf<String?> { null }

@Composable
private fun SettingsSection(
    category: SettingsCategory,
    enabled: Boolean,
    description: String?,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val onSectionOpened = LocalSettingsSectionTelemetry.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.62f)
            .clip(RoundedCornerShape(20.dp))
            .clickable {
                haptic.screenTransition()
                onSectionOpened(category.title)
                onClick()
            }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = settingsSectionIcon(category.title),
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description ?: category.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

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
            IconButton(onClick = onNavigateUp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to settings",
                )
            }
        }
        Surface(
            modifier = Modifier.size(44.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = settingsSectionIcon(category.title),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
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
        Icon(
            imageVector = Icons.Filled.Tune,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.primary,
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
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticController.current
    val isSearchTarget = title.equals(LocalSettingsSearchTargetTitle.current, ignoreCase = true)
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val targetContainerColor by animateColorAsState(
        targetValue = if (isSearchTarget) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(180),
        label = "Settings search target",
    )
    LaunchedEffect(isSearchTarget) {
        if (isSearchTarget) bringIntoViewRequester.bringIntoView()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .clip(RoundedCornerShape(8.dp))
            .background(targetContainerColor)
            .padding(
                horizontal = if (isSearchTarget) 10.dp else 0.dp,
                vertical = if (isSearchTarget) 8.dp else 0.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                haptic.toggleSwitch()
                onCheckedChange(it)
            },
            enabled = enabled
        )
    }
}

@Composable
internal fun PlayerSwipeModeSelector(
    selected: PlayerSwipeMode,
    onSelect: (PlayerSwipeMode) -> Unit,
) {
    val entries = listOf(PlayerSwipeMode.ARTWORK, PlayerSwipeMode.FULL_PAGE)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = entries.size,
                ),
                modifier = Modifier.weight(1f),
                label = {
                    Text(
                        when (mode) {
                            PlayerSwipeMode.ARTWORK -> "Album art"
                            PlayerSwipeMode.FULL_PAGE -> "Whole page"
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun TabIndicatorStyleSelector(
    selected: TabIndicatorStyle,
    onSelect: (TabIndicatorStyle) -> Unit,
) {
    val entries = listOf(TabIndicatorStyle.UNDERLINE, TabIndicatorStyle.PILL)
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        entries.forEachIndexed { index, style ->
            TabIndicatorStyleRow(
                shape = segmentShape(index, entries.lastIndex),
                isSelected = style == selected,
                onClick = { haptic.quickClick(); onSelect(style) },
                label = when (style) {
                    TabIndicatorStyle.UNDERLINE -> "Under pill"
                    TabIndicatorStyle.PILL -> "Filled indicator"
                },
                style = style,
            )
        }
    }
}

@Composable
private fun TabIndicatorStyleRow(
    shape: RoundedCornerShape,
    isSelected: Boolean,
    onClick: () -> Unit,
    label: String,
    style: TabIndicatorStyle,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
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
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                color = contentColor,
            )
            TabIndicatorSample(style = style, color = contentColor)
        }
    }
}

@Composable
private fun TabIndicatorSample(style: TabIndicatorStyle, color: Color) {
    when (style) {
        TabIndicatorStyle.UNDERLINE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Tab", style = MaterialTheme.typography.labelLarge, color = color)
            Spacer(Modifier.height(3.dp))
            Box(
                Modifier
                    .size(width = 34.dp, height = 3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color),
            )
        }
        TabIndicatorStyle.PILL -> Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Tab", style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun SettingsIntroCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    progress: Float? = null,
) {
    val haptic = LocalHapticController.current
    Surface (
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        onClick = { if (onClick != null) { haptic.quickClick(); onClick() } },
        enabled = onClick != null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        when {
                            progress != null -> Icons.Filled.Download
                            onClick != null -> Icons.Filled.Info
                            else -> Icons.Filled.Tune
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

private fun settingsSectionIcon(title: String): ImageVector = when (title) {
    "Personalization" -> Icons.Filled.Palette
    "Theme" -> Icons.Filled.Tune
    "Playback" -> Icons.Filled.Bedtime
    "Player" -> Icons.Filled.PlayArrow
    "Library" -> Icons.Filled.LibraryMusic
    "Metadata" -> Icons.Filled.AutoFixHigh
    "Search" -> Icons.Filled.Search
    "Playlists" -> Icons.AutoMirrored.Filled.QueueMusic
    "Translation" -> Icons.Filled.Translate
    "Last.fm" -> Icons.Filled.Person
    "Providers" -> Icons.Filled.Cloud
    "Networking" -> Icons.Filled.Wifi
    "Downloads" -> Icons.Filled.Download
    "YouTube Music" -> Icons.Filled.PlayCircle
    "Backup & sync" -> Icons.Filled.Backup
    "Recycling bin" -> Icons.Filled.Recycling
    "Cross-syncing" -> Icons.Filled.Sync
    "Diagnostics" -> Icons.Filled.BugReport
    else -> Icons.Filled.Settings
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
    SwitchRow(
        title = "Automatic sleep timer",
        subtitle = "Schedule the sleep timer to turn itself on again.",
        checked = settings.automaticSleepTimerEnabled,
        onCheckedChange = onEnabledChange,
    )
    AnimatedVisibility(
        visible = settings.automaticSleepTimerEnabled,
        enter = fadeIn(tween(FADE_THROUGH_ENTER_MS, delayMillis = FADE_THROUGH_DELAY_MS)) +
            expandVertically(tween(FADE_THROUGH_ENTER_MS), expandFrom = Alignment.Top),
        exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
            shrinkVertically(tween(FADE_THROUGH_EXIT_MS), shrinkTowards = Alignment.Top),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Activate from", style = MaterialTheme.typography.titleSmall)
            Column(modifier = Modifier.fillMaxWidth()) {
                AutomaticSleepTimerSchedule.entries.forEachIndexed { index, schedule ->
                    SegmentRow(
                        shape = segmentShape(index, AutomaticSleepTimerSchedule.entries.lastIndex),
                        isSelected = settings.automaticSleepTimerSchedule == schedule,
                        onClick = { haptic.quickClick(); onScheduleChange(schedule) },
                        label = when (schedule) {
                            AutomaticSleepTimerSchedule.MIDNIGHT -> "Midnight"
                            AutomaticSleepTimerSchedule.PHONE_INACTIVITY -> "Phone inactivity"
                        },
                    )
                }
            }
            AnimatedContent(
                targetState = settings.automaticSleepTimerSchedule,
                transitionSpec = { fadeThroughTransition() },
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
private fun CornerRadiusControl(valueDp: Int?, onChange: (Int?) -> Unit) {
    var showCustomDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = valueDp?.let { "$it px" } ?: "Preset default",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { haptic.quickClick(); showCustomDialog = true }) {
                Icon(Icons.Filled.Edit, contentDescription = "Custom radius in px")
            }
            if (valueDp != null) {
                TextButton(onClick = { haptic.quickClick(); onChange(null) }) { Text("Reset") }
            }
        }
        Slider(
            value = (valueDp ?: 16).toFloat(),
            onValueChange = { raw ->
                val rounded = raw.roundToInt().coerceIn(0, 32)
                if (rounded != (valueDp ?: 16)) haptic.infiniteScrollTick()
                onChange(rounded)
            },
            valueRange = 0f..32f,
            steps = RadiusPresets.size - 2,
        )
    }

    if (showCustomDialog) {
        var text by remember { mutableStateOf(valueDp?.toString() ?: "") }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("Custom corner radius") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(3) },
                    label = { Text("Radius (px)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        text.toIntOrNull()?.let { onChange(it.coerceIn(0, 48)) }
                        showCustomDialog = false
                    },
                    enabled = text.toIntOrNull() != null,
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { haptic.quickClick(); showCustomDialog = false }) { Text("Cancel") }
            },
        )
    }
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
private fun LyricsSourceSelector(
    selected: LyricsSource,
    onSelect: (LyricsSource) -> Unit,
) {
    val entries = listOf(
        LyricsSource.LOCAL_ONLY to "Local only",
        LyricsSource.PREFER_ONLINE to "Prefer online",
        LyricsSource.PREFER_LOCAL to "Prefer local",
        LyricsSource.NONE to "None",
    )
    val haptic = LocalHapticController.current
    Column(modifier = Modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, (source, label) ->
            SegmentRow(
                shape = segmentShape(index, entries.lastIndex),
                isSelected = selected == source,
                onClick = { haptic.quickClick(); onSelect(source) },
                label = label,
            )
        }
    }
}

@Composable
private fun StreamingEngineRow(
    version: String?,
    updatedAtMs: Long?,
    isUpdating: Boolean,
    onUpdate: () -> Unit,
    description: String? = null,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Streaming engine", style = MaterialTheme.typography.bodyLarge)
            description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = if (version != null && updatedAtMs != null) {
                    "yt-dlp v$version • updated ${relativeTime(updatedAtMs)}"
                } else {
                    "Engine not updated yet"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = { haptic.quickClick(); onUpdate() },
            enabled = !isUpdating,
        ) {
            if (isUpdating) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text("Update")
            }
        }
    }
}

private fun relativeTime(epochMs: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - epochMs
    if (diff < 0) return "just now"
    val minutes = diff / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days < 30 -> "${days}d ago"
        else -> "${days / 30L}mo ago"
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
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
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
                enter = fadeIn(tween(SELECTOR_COLOR_MOTION_MS)) + scaleIn(tween(SELECTOR_COLOR_MOTION_MS)),
                exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)) + scaleOut(tween(FADE_THROUGH_EXIT_MS)),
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
private fun AnimatedSettingsChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(32.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

internal fun fadeThroughTransition(): ContentTransform =
    (fadeIn(
        animationSpec = tween(
            durationMillis = FADE_THROUGH_ENTER_MS,
            delayMillis = FADE_THROUGH_DELAY_MS,
        ),
    ) + slideInVertically(tween(FADE_THROUGH_ENTER_MS)) { it / 10 }) togetherWith
        (fadeOut(tween(FADE_THROUGH_EXIT_MS)) +
            slideOutVertically(tween(FADE_THROUGH_EXIT_MS)) { -it / 12 })

internal const val FADE_THROUGH_ENTER_MS = 420
internal const val FADE_THROUGH_EXIT_MS = 260
internal const val FADE_THROUGH_DELAY_MS = 60
private const val SELECTOR_COLOR_MOTION_MS = 300

@Composable
private fun ThemeModeSelector(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ThemeModeCard(
                mode = ThemeMode.LIGHT,
                label = "Light mode",
                selected = selected == ThemeMode.LIGHT,
                modifier = Modifier.weight(1f),
                onSelect = onSelect,
            )
            ThemeModeCard(
                mode = ThemeMode.DARK,
                label = "Dark mode",
                selected = selected == ThemeMode.DARK,
                modifier = Modifier.weight(1f),
                onSelect = onSelect,
            )
        }
        SwitchRow(
            title = "Follow system theme",
            subtitle = "Match your device's light or dark appearance.",
            checked = selected == ThemeMode.SYSTEM,
            onCheckedChange = { followSystem ->
                onSelect(if (followSystem) ThemeMode.SYSTEM else ThemeMode.LIGHT)
            },
        )
    }
}

@Composable
private fun ThemeModeCard(
    mode: ThemeMode,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (ThemeMode) -> Unit,
) {
    val isDark = mode == ThemeMode.DARK
    val haptic = LocalHapticController.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(24.dp),
                ),
            shape = RoundedCornerShape(24.dp),
            color = if (isDark) Color.Black else Color(0xFFFFF8F7),
            onClick = { haptic.quickClick(); onSelect(mode) },
        ) {
            Box(modifier = Modifier.padding(18.dp)) {
                if (selected) {
                    Surface(
                        modifier = Modifier.align(Alignment.Center).size(44.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PresetPicker(selected: ThemePresetId?, onSelect: (ThemePresetId) -> Unit) {
    val presets = ThemePresets.all
    val haptic = LocalHapticController.current
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(presets, key = { it.id.name }) { preset ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (preset.id == selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                onClick = { haptic.quickClick(); onSelect(preset.id) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape),
                        color = preset.darkScheme.primary,
                    ) {}
                    Text(preset.name, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun YtDlpCustomArgumentsField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    var showResetConfirmation by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            label = { Text("Custom yt-dlp flags") },
            supportingText = {
                Text("Applied to streams and downloads. Linked YouTube Music cookies are used automatically for age-restricted tracks.")
            },
            minLines = 2,
            maxLines = 4,
        )
        IconButton(
            onClick = {
                haptic.quickClick()
                showResetConfirmation = true
            },
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "Reset yt-dlp flags",
            )
        }
    }

    if (showResetConfirmation) {
        AlertDialog(
            onDismissRequest = { showResetConfirmation = false },
            title = { Text("Reset custom yt-dlp flags?") },
            text = { Text("Are you sure you want to reset the custom yt-dlp flags to their defaults?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onValueChange(DEFAULT_YT_DLP_CUSTOM_ARGUMENTS)
                        showResetConfirmation = false
                    },
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmation = false }) {
                    Text("Cancel")
                }
            },
        )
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
        ) {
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
private fun CustomCrossfadeCurveEditor(
    strength: Float,
    onStrengthChange: (Float) -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Shape: ${String.format("%.2f", strength)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Slider(
            value = strength.coerceIn(0.25f, 4f),
            onValueChange = { 
                if (it != strength) haptic.infiniteScrollTick()
                onStrengthChange(it) 
            },
            valueRange = 0.25f..4f,
            steps = 14,
        )
    }
}

@Composable
internal fun AccentPicker(selected: Long?, onSelect: (Long?) -> Unit) {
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
                TextButton(onClick = { haptic.quickClick(); onSelect(null) }) { Text("Reset") }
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
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb.toInt(), hsv)
    return (hsv[0] / 359.9f).coerceIn(0f, 1f)
}

@Composable
private fun RgbSliderBox(selected: Long?, isDark: Boolean, onSelect: (Long?) -> Unit) {
    val shape = RoundedCornerShape(20.dp)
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

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    InamiTheme {
        SettingsScreen(
            settings = AppSettings(),
            profile = ProfileUiState(username = "tanos", isLoggedIn = true),
            sleepTimerState = SleepTimerState.Inactive
        )
    }
}
