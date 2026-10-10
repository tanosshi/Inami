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
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ButtonDefaults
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
import com.tanos.inami.feature.shell.settings.remote.AndroidRemoteSettings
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
    onOpenNotificationStyle: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPlayerLook: () -> Unit = {},
    onOpenMetadataInspector: () -> Unit = {},
    onOpenEnricherSettings: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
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
    onOpenHeadGestures: (String?) -> Unit = {},
    openYouTubeMusicLoginInitially: Boolean = false,
    selectedCategory: SettingsCategory? = null,
    selectedSettingId: String? = null,
    onOpenCategory: (SettingsCategory, String?) -> Unit = { _, _ -> },
    onNavigateUp: () -> Unit = {},
    allowTwoPane: Boolean = supportsTwoPane(),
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
            // Head gestures is a full screen of its own rather than a category list.
            onOpenCategory = { category, targetSettingId ->
                if (category == SettingsCategory.HEAD_GESTURES) {
                    onOpenHeadGestures(targetSettingId)
                } else {
                    onOpenCategory(category, targetSettingId)
                }
            },
            onNavigateUp = onNavigateUp,
            allowTwoPane = allowTwoPane,
            dynamicColorSupported = isDynamicColorSupported,
            deviceLanguage = deviceLanguageCode(context),
            crossSyncingContent = {
                CrossSyncingSettingsContent(modifier = Modifier.fillMaxWidth())
            },
            remoteContent = {
                if (com.tanos.inami.remote.RemoteFeatures.ENABLED) {
                    AndroidRemoteSettings(modifier = Modifier.fillMaxWidth())
                }
            },
            lastFmHistoryContent = {
                LastFmHistorySettings(
                    username = profileState.username.takeIf { profileState.isLoggedIn },
                    connected = profileState.isLoggedIn,
                )
            },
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
            onActivityIndicatorStyleChange = viewModel::setActivityIndicatorStyle,
            onTabIndicatorStyleChange = viewModel::setTabIndicatorStyle,
            onExpressiveVibrationsEnabledChange = viewModel::setExpressiveVibrationsEnabled,
            onReduceMotionChange = viewModel::setReduceMotion,
            onEnabledTabsChange = viewModel::setEnabledTabs,
            onOpenSleepTimer = { haptic.quickClick(); showSleepSheet = true },
            onOpenUiPresets = onOpenUiPresets,
            onOpenProgressStyles = onOpenProgressStyles,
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
            onStreamingFallbacksChange = viewModel::updateStreamingFallbacks,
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
            onRecycleBinRetentionChange = viewModel::setRecycleBinRetentionDays,
            onPlaylistShowCoversChange = viewModel::setPlaylistShowCovers,
            onLyricsSourceChange = viewModel::setLyricsSource,
            onLyricsLookChange = viewModel::setLyricsLook,
            onPlayerLyricsFontScaleChange = viewModel::setPlayerLyricsFontScalePercent,
            onProcessLyricsChange = viewModel::setProcessLyrics,
            onWordSyncedLyricsChange = viewModel::setWordSyncedLyrics,
            onPredictiveWordLyricsChange = viewModel::setPredictiveWordLyrics,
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
            onImproveStreamedAlbumCoversChange = viewModel::setImproveStreamedAlbumCovers,
            onAutoEnrichChange = viewModel::setAutoEnrichEnabled,
            onAutoEnrichOnlineOnlyChange = viewModel::setAutoEnrichOnlineOnly,
            onMinimalQuickFilterChange = viewModel::setMinimalQuickFilterEnabled,
            onOpenMetadataInspector = { haptic.quickClick(); onOpenMetadataInspector() },
            onOpenEnricherSettings = { haptic.quickClick(); onOpenEnricherSettings() },
            onOpenEqualizer = { haptic.quickClick(); onOpenEqualizer() },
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
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text("Run metadata enrichment")
                    }
                } else {
                    Text(
                        "Apply enriched metadata?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Apply metadata to ${metadataFileApplyState.availableSongs.size} tracks. Online entries are updated in your library; embedded tags in local music files will be overwritten.",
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
                        shapes = ButtonDefaults.shapes(),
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
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { haptic.quickClick(); showOverlayPermissionDialog = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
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
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Add downloads folder") }
                TextButton(
                    onClick = { haptic.quickClick(); showDownloadFolderPrompt = false },
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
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
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Logout")
                }
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        showLastFmLogout = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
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
                shapes = ButtonDefaults.shapes(),
            ) { Text("Use this login") }
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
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
                    LoadingIndicator()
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
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            Button(onClick = onAction, enabled = actionEnabled, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(action) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun BackupAllControls(onAll: () -> Unit, onNone: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onNone, shapes = ButtonDefaults.shapes()) { Text("Clear") }
        TextButton(onClick = onAll, shapes = ButtonDefaults.shapes()) { Text("Select all") }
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
                        Text("Index not built", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Build the lyrics index once to keep search results fast and persistent.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onStart, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Build index now") }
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
                        LinearProgressIndicator(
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
                        Text("Index built successfully", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${displayedState.indexedCount} songs indexed • Took ${formatDurationMs(displayedState.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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

