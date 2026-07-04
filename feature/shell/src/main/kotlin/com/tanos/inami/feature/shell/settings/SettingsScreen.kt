package com.tanos.inami.feature.shell.settings

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.lyrics.overlay.OverlayPermission
import com.tanos.inami.feature.player.SleepTimerSheet
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.streaming.download.YtDlpStatus
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.model.LyricsSource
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
    onOpenLibrarySources: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onOpenUiPresets: () -> Unit = {},
    onOpenProgressStyles: () -> Unit = {},
    onOpenPlayerPresets: () -> Unit = {},
    onOpenPlayerLook: () -> Unit = {},
    onOpenMetadataInspector: () -> Unit = {},
    onOpenEnricherSettings: () -> Unit = {},
    onOpenEnrichmentProgress: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
    onOpenFloatingLyricsCustomizer: () -> Unit = {},
    onOpenRecyclingBin: () -> Unit = {},
    onOpenCrossSyncing: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    profileViewModel: ProfileViewModel = hiltViewModel(),
    sleepTimerViewModel: SleepTimerViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()
    val soulseekState by viewModel.soulseekState.collectAsStateWithLifecycle()
    val showEnrichModal by viewModel.showEnrichModal.collectAsStateWithLifecycle()
    val showBackupSheet by viewModel.showBackupSheet.collectAsStateWithLifecycle()
    val backupUiState by viewModel.backupUiState.collectAsStateWithLifecycle()
    val lyricsExportState by viewModel.lyricsExportState.collectAsStateWithLifecycle()
    val youtubeMusicConnection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val profileState by profileViewModel.profileUiState.collectAsStateWithLifecycle()
    val sleepTimerState by sleepTimerViewModel.state.collectAsStateWithLifecycle()
    val downloadsState by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showSleepSheet by remember { mutableStateOf(false) }
    var showYouTubeMusicBrowser by remember { mutableStateOf(false) }
    var showDownloadFolderPrompt by remember { mutableStateOf(false) }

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
                .onFailure { viewModel.notify(it.message ?: "The selected cookies file could not be read.") }
        }
    }

    val youtubeMusicDiagnosticsExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri != null) viewModel.exportYouTubeMusicDiagnostics(uri.toString())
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

    var showOverlayPermissionDialog by remember { mutableStateOf(false) }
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
        SettingsScreen(
            settings = settings,
            profile = profileState,
            soulseekState = soulseekState,
            sleepTimerState = sleepTimerState,
            isStreamingEngineUpdating = downloadsState.ytDlp is YtDlpStatus.Updating,
            lyricsExportState = lyricsExportState,
            youtubeMusicConnection = youtubeMusicConnection,
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() +
                    contentPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() +
                    contentPadding.calculateBottomPadding(),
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
            onEnabledTabsChange = viewModel::setEnabledTabs,
            onOpenSleepTimer = { showSleepSheet = true },
            onOpenUiPresets = onOpenUiPresets,
            onOpenProgressStyles = onOpenProgressStyles,
            onOpenPlayerPresets = onOpenPlayerPresets,
            onOpenPlayerLook = onOpenPlayerLook,
            onOpenLogs = onOpenLogs,
            onOpenDebug = onOpenDebug,
            onOpenLibrarySources = onOpenLibrarySources,
            onOpenEnrichmentProgress = onOpenEnrichmentProgress,
            onScrobblingChange = viewModel::setScrobblingEnabled,
            onSoulseekSearchEnabledChange = viewModel::setSoulseekSearchEnabled,
            onStreamingEnabledChange = viewModel::setStreamingEnabled,
            onStrictYouTubeSearchChange = viewModel::setStrictYouTubeSearchEnabled,
            onNewPipeResolveAmountChange = viewModel::setNewPipeResolveAmount,
            onShowExtraSearchInformationChange = viewModel::setShowExtraSearchInformation,
            onDeezerArtistSearchEnabledChange = viewModel::setDeezerArtistSearchEnabled,
            onFindMissingAlbumSongsChange = viewModel::setFindMissingAlbumSongs,
            onUpdateEngine = downloadsViewModel::updateYtDlp,
            onSoulseekLogin = viewModel::loginSoulseek,
            onSoulseekSignOut = viewModel::logoutSoulseek,
            onConnectLastFm = onConnectLastFm,
            onSignOutLastFm = profileViewModel::signOut,
            onFloatingLyricsChange = onFloatingLyricsToggle,
            onOpenFloatingLyricsCustomizer = onOpenFloatingLyricsCustomizer,
            onOpenRecyclingBin = onOpenRecyclingBin,
            onOpenCrossSyncing = onOpenCrossSyncing,
            onRecycleBinRetentionChange = viewModel::setRecycleBinRetentionDays,
            onPlaylistShowCoversChange = viewModel::setPlaylistShowCovers,
            onLyricsSourceChange = viewModel::setLyricsSource,
            onLyricsLookChange = viewModel::setLyricsLook,
            onProcessLyricsChange = viewModel::setProcessLyrics,
            onTranslationProviderToggle = viewModel::setTranslationProviderEnabled,
            onConfirmMusixmatchTranslation = viewModel::enableMusixmatchTranslationWithLyrics,
            onTranslationOrderChange = viewModel::setTranslationProviderOrder,
            onTranslationTargetLanguageChange = viewModel::setTranslationTargetLanguage,
            onAutoTranslateLyricsChange = viewModel::setAutoTranslateLyrics,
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
            onOpenMetadataInspector = onOpenMetadataInspector,
            onOpenEnricherSettings = onOpenEnricherSettings,
            onExportSyncedLyrics = { lyricsExportTreePicker.launch(null) },
            onStreamLikeDownloadSourceChange = viewModel::setStreamLikeDownloadSource,
            onResolveImportDownloadsChange = viewModel::setResolveImportDownloadsEnabled,
            onPickDownloadFolder = { downloadTreePicker.launch(null) },
            onYouTubeMusicBrowserLogin = { showYouTubeMusicBrowser = true },
            onYouTubeMusicCookieFile = { youtubeMusicCookiePicker.launch(arrayOf("text/plain", "application/json", "*/*")) },
            onYouTubeMusicRefresh = viewModel::refreshYouTubeMusic,
            onYouTubeMusicDisconnect = viewModel::disconnectYouTubeMusic,
            onYouTubeMusicExportDiagnostics = {
                youtubeMusicDiagnosticsExporter.launch("inami-youtube-music-diagnostics.json")
            },
            onYouTubeMusicLightMetadataChange = viewModel::setYouTubeMusicLightMetadata,
            onYouTubeMusicAutoDownloadPlaylistsChange = viewModel::setYouTubeMusicAutoDownloadPlaylists,
            onYouTubeMusicAutoDownloadLikedChange = viewModel::setYouTubeMusicAutoDownloadLiked,
            onYouTubeMusicStartDownloads = viewModel::startAllYouTubeMusicDownloads,
            onNeedDownloadFolder = { showDownloadFolderPrompt = true },
            onExportBackup = viewModel::openBackupSheet,
            onImportBackup = { backupImporter.launch(arrayOf("application/json")) },
        )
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
                        showOverlayPermissionDialog = false
                        overlayPermissionLauncher.launch(
                            OverlayPermission.overlaySettingsIntent(context),
                        )
                    },
                ) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayPermissionDialog = false }) { Text("Cancel") }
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
                if (settings.metadataEnricherOptions.isEmpty() && settings.customMetadataProviders.none { it.enabled }) {
                    viewModel.dismissEnrichModal()
                    onOpenEnricherSettings()
                } else {
                    viewModel.confirmEnrichment()
                }
            },
            onDismiss = viewModel::dismissEnrichModal,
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
                        showDownloadFolderPrompt = false
                        downloadTreePicker.launch(null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add downloads folder") }
                TextButton(
                    onClick = { showDownloadFolderPrompt = false },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Not now") }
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
                        // The bottom sheet intercepts vertical drags; keep them for the page.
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
                    CookieManager.getInstance().flush()
                    val cookies = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                    onUseLogin(cookies)
                },
                enabled = currentUrl.contains("music.youtube.com"),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Use this login") }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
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
        onAction = { onExport(BackupExportSelection(settings, playlists, smartPlaylists, stats, metadata)) },
        onDismiss = onDismiss,
    ) {
        BackupAllControls(
            onAll = {
                settings = availableSettings.toSet()
                playlists = catalog.playlists.map { it.id }.toSet()
                smartPlaylists = catalog.smartPlaylists.map { it.id }.toSet()
                stats = true
                metadata = BackupMetadataField.entries.toSet()
            },
            onNone = { settings = emptySet(); playlists = emptySet(); smartPlaylists = emptySet(); stats = false; metadata = emptySet() },
        )
        BackupGroup(
            title = "Settings",
            subtitle = "${settings.size} of ${availableSettings.size} groups",
            selectedCount = settings.size,
            totalCount = availableSettings.size,
        ) {
            availableSettings.forEach { item ->
                BackupChoice(item.label, item in settings) { settings = settings.toggle(item) }
            }
        }
        BackupGroup(
            title = "Playlists",
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = catalog.playlists.size + catalog.smartPlaylists.size,
        ) {
            catalog.playlists.forEach { item -> BackupChoice(item.name, item.id in playlists) { playlists = playlists.toggle(item.id) } }
            catalog.smartPlaylists.forEach { item -> BackupChoice("${item.name} · Smart", item.id in smartPlaylists) { smartPlaylists = smartPlaylists.toggle(item.id) } }
            if (catalog.playlists.isEmpty() && catalog.smartPlaylists.isEmpty()) EmptyBackupGroup("No playlists yet")
        }
        BackupChoiceCard("Play statistics", "All play counts and last-played dates", stats) { stats = !stats }
        BackupGroup(
            title = "Metadata cache",
            subtitle = "${metadata.size} of ${BackupMetadataField.entries.size} types",
            selectedCount = metadata.size,
            totalCount = BackupMetadataField.entries.size,
        ) {
            BackupMetadataField.entries.forEach { item -> BackupChoice(item.label, item in metadata) { metadata = metadata.toggle(item) } }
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
        onAction = { onImport(uri, BackupImportSelection(settings, playlists, smartPlaylists, stats, metadata)) },
        onDismiss = onDismiss,
    ) {
        BackupAllControls(
            onAll = {
                settings = preview.settingsGroups
                playlists = preview.playlists.indices.toSet()
                smartPlaylists = preview.smartPlaylists.indices.toSet()
                stats = preview.hasStats
                metadata = preview.metadataFields
            },
            onNone = { settings = emptySet(); playlists = emptySet(); smartPlaylists = emptySet(); stats = false; metadata = emptySet() },
        )
        if (preview.settingsGroups.isNotEmpty()) BackupGroup(
            title = "Settings",
            subtitle = "${settings.size} selected",
            selectedCount = settings.size,
            totalCount = preview.settingsGroups.size,
        ) {
            preview.settingsGroups.forEach { item -> BackupChoice(item.label, item in settings) { settings = settings.toggle(item) } }
        }
        if (preview.playlists.isNotEmpty() || preview.smartPlaylists.isNotEmpty()) BackupGroup(
            title = "Playlists",
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = preview.playlists.size + preview.smartPlaylists.size,
        ) {
            preview.playlists.forEachIndexed { i, name -> BackupChoice(name, i in playlists) { playlists = playlists.toggle(i) } }
            preview.smartPlaylists.forEachIndexed { i, name -> BackupChoice("$name · Smart", i in smartPlaylists) { smartPlaylists = smartPlaylists.toggle(i) } }
        }
        if (preview.hasStats) BackupChoiceCard("Play statistics", "All play counts and last-played dates", stats) { stats = !stats }
        if (preview.metadataFields.isNotEmpty()) BackupGroup(
            title = "Metadata cache",
            subtitle = "${metadata.size} selected",
            selectedCount = metadata.size,
            totalCount = preview.metadataFields.size,
        ) {
            preview.metadataFields.forEach { item -> BackupChoice(item.label, item in metadata) { metadata = metadata.toggle(item) } }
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
            TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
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
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 14.dp),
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
private fun BackupChoiceCard(title: String, subtitle: String, checked: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked, onCheckedChange = { onClick() })
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

@Composable
fun SettingsScreen(
    settings: AppSettings,
    modifier: Modifier = Modifier,
    profile: ProfileUiState = ProfileUiState(),
    soulseekState: SoulseekSettingsUiState = SoulseekSettingsUiState(),
    sleepTimerState: SleepTimerState = SleepTimerState.Inactive,
    isStreamingEngineUpdating: Boolean = false,
    lyricsExportState: LyricsExportUiState = LyricsExportUiState.Idle,
    youtubeMusicConnection: YouTubeMusicConnection = YouTubeMusicConnection.Disconnected,
    contentPadding: PaddingValues = PaddingValues(),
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
    onEnabledTabsChange: (List<LibraryTab>) -> Unit = {},
    onOpenUiPresets: () -> Unit = {},
    onOpenProgressStyles: () -> Unit = {},
    onOpenPlayerPresets: () -> Unit = {},
    onOpenPlayerLook: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenLibrarySources: () -> Unit = {},
    onOpenEnrichmentProgress: () -> Unit = {},
    onScrobblingChange: (Boolean) -> Unit = {},
    onSoulseekSearchEnabledChange: (Boolean) -> Unit = {},
    onStreamingEnabledChange: (Boolean) -> Unit = {},
    onStrictYouTubeSearchChange: (Boolean) -> Unit = {},
    onNewPipeResolveAmountChange: (Int) -> Unit = {},
    onShowExtraSearchInformationChange: (Boolean) -> Unit = {},
    onDeezerArtistSearchEnabledChange: (Boolean) -> Unit = {},
    onFindMissingAlbumSongsChange: (Boolean) -> Unit = {},
    onUpdateEngine: () -> Unit = {},
    onSoulseekLogin: (String, String) -> Unit = { _, _ -> },
    onSoulseekSignOut: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onSignOutLastFm: () -> Unit = {},
    onFloatingLyricsChange: (Boolean) -> Unit = {},
    onOpenFloatingLyricsCustomizer: () -> Unit = {},
    onOpenRecyclingBin: () -> Unit = {},
    onOpenCrossSyncing: () -> Unit = {},
    onRecycleBinRetentionChange: (Int) -> Unit = {},
    onPlaylistShowCoversChange: (Boolean) -> Unit = {},
    onLyricsSourceChange: (LyricsSource) -> Unit = {},
    onLyricsLookChange: (LyricsLook) -> Unit = {},
    onProcessLyricsChange: (Boolean) -> Unit = {},
    onTranslationProviderToggle: (TranslationProvider, Boolean) -> Unit = { _, _ -> },
    onConfirmMusixmatchTranslation: () -> Unit = {},
    onTranslationOrderChange: (List<TranslationProvider>) -> Unit = {},
    onTranslationTargetLanguageChange: (String) -> Unit = {},
    onAutoTranslateLyricsChange: (Boolean) -> Unit = {},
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
    onOpenMetadataInspector: () -> Unit = {},
    onOpenEnricherSettings: () -> Unit = {},
    onExportSyncedLyrics: () -> Unit = {},
    onStreamLikeDownloadSourceChange: (StreamLikeDownloadSource) -> Unit = {},
    onResolveImportDownloadsChange: (Boolean) -> Unit = {},
    onPickDownloadFolder: () -> Unit = {},
    onYouTubeMusicBrowserLogin: () -> Unit = {},
    onYouTubeMusicCookieFile: () -> Unit = {},
    onYouTubeMusicRefresh: () -> Unit = {},
    onYouTubeMusicDisconnect: () -> Unit = {},
    onYouTubeMusicExportDiagnostics: () -> Unit = {},
    onYouTubeMusicLightMetadataChange: (Boolean) -> Unit = {},
    onYouTubeMusicAutoDownloadPlaylistsChange: (Boolean) -> Unit = {},
    onYouTubeMusicAutoDownloadLikedChange: (Boolean) -> Unit = {},
    onYouTubeMusicStartDownloads: () -> Unit = {},
    onNeedDownloadFolder: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
) {
    var showLayoutMenu by remember { mutableStateOf(false) }
    var showStreamingDialog by remember { mutableStateOf(false) }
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
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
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
            SettingsIntroCard(
                title = warning?.first ?: "Things have changed here",
                subtitle = warning?.second ?: "Getting cleaner and cleaner, Inami is entirely yours.",
                onClick = if (warning != null) onOpenEnricherSettings else null,
            )
        }
        settingsSection("Theme") {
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

        settingsSection("Personalization") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Choose the app layout and visual style.", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onOpenUiPresets) { Text("Choose") }
            }
            FontPicker(selected = settings.appFont, onSelect = onAppFontChange)
            OutlinedButton(onClick = onOpenProgressStyles, modifier = Modifier.fillMaxWidth()) {
                Text("Progress bar style")
            }
            Text("Corner radius", style = MaterialTheme.typography.titleSmall)
            CornerRadiusControl(settings.cornerRadiusDp, onCornerRadiusChange)
            Text("Tab indicator", style = MaterialTheme.typography.titleSmall)
            TabIndicatorStyleSelector(
                selected = settings.tabIndicatorStyle,
                onSelect = onTabIndicatorStyleChange,
            )
            OutlinedButton(onClick = { showLayoutMenu = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Manage tabs")
            }
        }

        settingsSection("Playback") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                OutlinedButton(onClick = onOpenSleepTimer) { Text("Set timer") }
            }
            AutomaticSleepTimerSettings(
                settings = settings,
                onEnabledChange = onAutomaticSleepTimerEnabledChange,
                onScheduleChange = onAutomaticSleepTimerScheduleChange,
                onBedtimeMinutesChange = onAutomaticSleepTimerBedtimeMinutesChange,
                onInactivityChecksChange = onAutomaticSleepTimerInactivityChecksChange,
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
                                selected = settings.crossfadeCurve == option,
                                onClick = { onCrossfadeCurveChange(option) },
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
                                selected = settings.volumeNormalizationStrength == option,
                                onClick = { onVolumeNormalizationStrengthChange(option) },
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
            }
        }

        settingsSection("Player") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Player look", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Arrange player sections, actions and lyrics behavior with a live preview.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onOpenPlayerLook) { Text("Change") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Select preset", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Start from a ready-made player layout and tweak it from there.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onOpenPlayerPresets) { Text("Presets") }
            }
            Column(Modifier.fillMaxWidth()) {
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
                        AnimatedSettingsChip(
                            selected = settings.lyricsLook == option,
                            onClick = { onLyricsLookChange(option) },
                            label = option.label,
                        )
                    }
                }
            }
        }

        settingsSection("Library") {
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
                OutlinedButton(onClick = onOpenLibrarySources) { Text("Manage") }
            }
            SwitchRow(
                title = "Auto-enrich metadata",
                subtitle = "Fetch missing artwork, lyrics and tags after a scan.",
                checked = settings.autoEnrichEnabled,
                onCheckedChange = onAutoEnrichChange,
            )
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
                OutlinedButton(onClick = onOpenEnricherSettings) { Text("Customize") }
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
                    onClick = onOpenEnrichmentProgress,
                    enabled = settings.metadataEnricherOptions.isNotEmpty() ||
                        settings.customMetadataProviders.any { it.enabled },
                ) {
                    Text("View")
                }
            }
            Text("Lyrics source", style = MaterialTheme.typography.titleSmall)
            LyricsSourceSelector(
                selected = settings.lyricsSource,
                onSelect = onLyricsSourceChange,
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
                    OutlinedButton(onClick = onOpenEnricherSettings) { Text("Change") }
                }
            }
            OutlinedButton(
                onClick = onExportSyncedLyrics,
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
            when (val exportState = lyricsExportState) {
                LyricsExportUiState.Idle, LyricsExportUiState.Exporting -> Unit
                is LyricsExportUiState.Success -> ExportStatus(
                    message = exportState.message,
                    succeeded = true,
                )
                is LyricsExportUiState.Failed -> ExportStatus(
                    message = exportState.message,
                    succeeded = false,
                )
            }
        }

        settingsSection("Translation") {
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
                onShowIconChange = onShowTranslateIconChange,
            )
        }

        settingsSection("Playlists") {
            SwitchRow(
                title = "Show album covers",
                subtitle = "Show each song's cover in playlists instead of its number.",
                checked = settings.playlistShowCovers,
                onCheckedChange = onPlaylistShowCoversChange,
            )
        }

        settingsSection("Providers") {
            SwitchRow(
                title = "Deezer Artist Searching",
                subtitle = "Find up to three online artist matches with artist artwork.",
                checked = settings.deezerArtistSearchEnabled,
                onCheckedChange = onDeezerArtistSearchEnabledChange,
            )
            SwitchRow(
                title = "Find missing album songs",
                subtitle = "Show songs from an album that are not yet in your library on the album screen.",
                checked = settings.findMissingAlbumSongs,
                onCheckedChange = onFindMissingAlbumSongsChange,
            )
            SwitchRow(
                title = "Enable Soulseek Engine",
                subtitle = "Shows Soulseek results in search and uses Soulseek for direct downloads from other users.",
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
                                onClick = { onSoulseekLogin(soulseekUsername, soulseekPassword) },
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
                    AnimatedVisibility(
                        visible = soulseekState.status != null,
                        enter = fadeIn(tween(FADE_THROUGH_ENTER_MS)),
                        exit = fadeOut(tween(FADE_THROUGH_EXIT_MS)),
                    ) {
                        Text(
                            text = soulseekState.status.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            SwitchRow(
                title = "Enable YouTube (NewPipe) engine",
                subtitle = "Required for online search and streaming. You are responsible for complying with the laws in your region.",
                checked = settings.streamingEnabled,
                onCheckedChange = { wantOn ->
                    if (wantOn) showStreamingDialog = true else onStreamingEnabledChange(false)
                },
            )
            if (settings.streamingEnabled) {
                StreamingEngineRow(
                    version = settings.ytDlpVersion,
                    updatedAtMs = settings.ytDlpUpdatedAtMs,
                    isUpdating = isStreamingEngineUpdating,
                    onUpdate = onUpdateEngine,
                )
                SwitchRow(
                    title = "Strict search",
                    subtitle = "After the first 3 results, searching becomes stricter.",
                    checked = settings.strictYouTubeSearchEnabled,
                    onCheckedChange = onStrictYouTubeSearchChange,
                )
            }
        }

        settingsSection("Cross-syncing") {
            Text(
                text = "Sync your library with your YouTube Music account playlists.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onOpenCrossSyncing, modifier = Modifier.fillMaxWidth()) {
                Text("Configure cross-syncing")
            }
        }

        settingsSection("Downloads") {
            Text("Download source", style = MaterialTheme.typography.titleSmall)
            StreamLikeDownloadSourceSelector(
                selected = settings.streamLikeDownloadSource,
                soulseekEnabled = settings.soulseekSearchEnabled,
                streamingEnabled = settings.streamingEnabled,
                onSelect = onStreamLikeDownloadSourceChange,
            )
            SwitchRow(
                title = "Download resolved songs",
                subtitle = "When resolving playlist imports, download matches into your library instead of adding online entries.",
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
                OutlinedButton(onClick = onPickDownloadFolder) { Text("Choose folder") }
            }
        }

        if (settings.streamingEnabled) {
            settingsSection("YouTube Music") {
                Text(
                    "Manage everything related to YouTube Music.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when (val connection = youtubeMusicConnection) {
                    YouTubeMusicConnection.Disconnected -> {
                        Text("Link your account to show its playlists in the Playlists tab.")
                        Button(
                            onClick = onYouTubeMusicBrowserLogin,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.PlayCircle, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Log in with browser")
                        }
                        OutlinedButton(
                            onClick = onYouTubeMusicCookieFile,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Choose cookies file") }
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
                            OutlinedButton(onClick = onYouTubeMusicRefresh) { Text("Retry") }
                            TextButton(onClick = onYouTubeMusicDisconnect) { Text("Disconnect") }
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
                            IconButton(onClick = onYouTubeMusicRefresh) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Refresh YouTube Music")
                            }
                            TextButton(onClick = onYouTubeMusicDisconnect) { Text("Disconnect") }
                        }
                    }
                }
                if (youtubeMusicConnection is YouTubeMusicConnection.Connected) {
                    Text(
                        text = "Customize the metadata enricher to get proper titles, covers and lyrics while streaming.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                Text(
                    "Downloads are started with your preferred download source.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (youtubeMusicConnection !is YouTubeMusicConnection.Disconnected) {
                    OutlinedButton(
                        onClick = onYouTubeMusicExportDiagnostics,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Export redacted diagnostics") }
                    Text(
                        "Safe to share: includes cookie names and response details, never cookie values or authorization hashes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onYouTubeMusicStartDownloads,
                    enabled = youtubeMusicConnection is YouTubeMusicConnection.Connected &&
                        !settings.downloadTreeUri.isNullOrBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Start all downloads now")
                }
            }
        }

        settingsSection("Last.fm") {
            SwitchRow(
                title = "Last.fm scrobbling",
                subtitle = "Submit plays to your Last.fm profile.",
                checked = settings.scrobblingEnabled,
                onCheckedChange = onScrobblingChange,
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
                    OutlinedButton(onClick = onSignOutLastFm) { Text("Sign out") }
                } else {
                    Button(onClick = onConnectLastFm) { Text("Connect") }
                }
            }
        }

        settingsSection("Backup & sync") {
            Text(
                text = "Export or restore your playlists, smart playlists and play stats as a " +
                    "local JSON backup. Local-first — no cloud account required.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) { Text("Export backup") }
                OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) { Text("Import backup") }
            }
        }

        settingsSection("Recycling bin") {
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
                onValueChange = { onRecycleBinRetentionChange(it.toInt()) },
                valueRange = 1f..14f,
                steps = 12,
            )
            OutlinedButton(onClick = onOpenRecyclingBin, modifier = Modifier.fillMaxWidth()) {
                Text("Open recycling bin")
            }
        }

        settingsSection("Advanced") {
            Text(
                text = "Only continue if you know what you're doing. These options can increase network, battery, and processing use.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            NewPipeResolveAmountControl(
                value = settings.newPipeResolveAmount,
                onChange = onNewPipeResolveAmountChange,
            )
            SwitchRow(
                title = "Show extra search information",
                subtitle = "Show the small playback and resolution status text below the search filter chips, such as what is playing or why playback has not started.",
                checked = settings.showExtraSearchInformation,
                onCheckedChange = onShowExtraSearchInformationChange,
            )
        }

        settingsSection("Diagnostics") {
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
                Button(onClick = onOpenMetadataInspector) { Text("Inspect") }
            }
            Text(
                text = "View verbose app logs to diagnose playback, streaming, downloads and Soulseek.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth()) {
                Text("View logs")
            }
            OutlinedButton(onClick = onOpenDebug, modifier = Modifier.fillMaxWidth()) {
                Text("Debug")
            }
        }
    }
        if (showLayoutMenu) {
            AlertDialog(
                onDismissRequest = { showLayoutMenu = false },
                title = { Text("Manage tabs") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ManageTabs(settings.enabledTabs, onEnabledTabsChange)
                    }
                },
                confirmButton = { TextButton(onClick = { showLayoutMenu = false }) { Text("Done") } },
            )
        }
        if (showStreamingDialog) {
            AlertDialog(
                onDismissRequest = { showStreamingDialog = false },
                title = { Text("Enable streaming engine") },
                text = {
                    Text(
                        "Inami does not host, bundle, or distribute any audio. The YouTube (NewPipe) " +
                            "engine is a generic extractor front-end. You are responsible for ensuring " +
                            "that what you search, stream, and download is legal in your jurisdiction.",
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onStreamingEnabledChange(true)
                            showStreamingDialog = false
                        },
                    ) { Text("I understand") }
                },
                dismissButton = {
                    TextButton(onClick = { showStreamingDialog = false }) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun ExportStatus(
    message: String,
    succeeded: Boolean,
) {
    val containerColor = if (succeeded) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (succeeded) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (succeeded) Icons.Default.Check else Icons.Default.BugReport,
                contentDescription = null,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun FontPicker(selected: AppFont, onSelect: (AppFont) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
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
                onClick = { expanded = true },
            ) {
                Text(
                    text = appFontLabel(selected),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { font ->
                    DropdownMenuItem(
                        text = { Text(appFontLabel(font)) },
                        leadingIcon = if (font == selected) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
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

private fun LazyListScope.settingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    item(key = title) {
        SettingsSection(title = title, content = content)
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = settingsSectionIcon(title),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = settingsSectionDescription(title),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer { rotationZ = if (expanded) 180f else 0f },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Row(
                modifier = Modifier.padding(start = 52.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    content()
                }
            }
        }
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
    Row(
        modifier = Modifier.fillMaxWidth(),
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
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun AnimationSpeedSelector(
    selected: AnimationSpeed,
    onSelect: (AnimationSpeed) -> Unit,
    labelFor: (AnimationSpeed) -> String = { speed ->
        when (speed) {
            AnimationSpeed.FAST -> "Fast — quick, smooth 120 Hz snaps"
            AnimationSpeed.SLOW -> "Slow — relaxed Material pace"
            AnimationSpeed.NONE -> "None — switch instantly"
        }
    },
) {
    val entries = listOf(AnimationSpeed.FAST, AnimationSpeed.SLOW, AnimationSpeed.NONE)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        entries.forEachIndexed { index, speed ->
            SegmentRow(
                shape = segmentShape(index, entries.lastIndex),
                isSelected = speed == selected,
                onClick = { onSelect(speed) },
                label = labelFor(speed),
            )
        }
    }
}

private val RadiusPresets: List<Int> = listOf(0, 4, 8, 12, 16, 20, 24, 28, 32)

@Composable
private fun TabIndicatorStyleSelector(
    selected: TabIndicatorStyle,
    onSelect: (TabIndicatorStyle) -> Unit,
) {
    val entries = listOf(TabIndicatorStyle.UNDERLINE, TabIndicatorStyle.PILL)
    Column(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        entries.forEachIndexed { index, style ->
            SegmentRow(
                shape = segmentShape(index, entries.lastIndex),
                isSelected = style == selected,
                onClick = { onSelect(style) },
                label = when (style) {
                    TabIndicatorStyle.UNDERLINE -> "Compact pill — under text (default)"
                    TabIndicatorStyle.PILL -> "Wide pill — fills the tab"
                },
            )
        }
    }
}

@Composable
private fun SettingsIntroCard(
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        onClick = onClick ?: {},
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
                        if (onClick != null) Icons.Filled.Info else Icons.Filled.Tune,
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
    "Playlists" -> Icons.Filled.QueueMusic
    "Translation" -> Icons.Filled.Translate
    "Last.fm" -> Icons.Filled.Person
    "Providers" -> Icons.Filled.Cloud
    "Downloads" -> Icons.Filled.Download
    "YouTube Music" -> Icons.Filled.PlayCircle
    "Backup & sync" -> Icons.Filled.Backup
    "Recycling bin" -> Icons.Filled.Recycling
    "Cross-syncing" -> Icons.Filled.Sync
    "Diagnostics" -> Icons.Filled.BugReport
    else -> Icons.Filled.Settings
}

private fun settingsSectionDescription(title: String): String = when (title) {
    "Theme" -> "Colours, light and dark mode, and accents"
    "Personalization" -> "Layout, fonts, motion and progress bars"
    "Playback" -> "Sleep timer and listening behaviour"
    "Player" -> "Customise the now-playing controls"
    "Library" -> "Music folders, metadata and lyrics"
    "Playlists" -> "How playlists list and show songs"
    "Translation" -> "Translate lyrics into your language"
    "Last.fm" -> "Account and scrobbling preferences"
    "Providers" -> "Online search and streaming services"
    "Downloads" -> "Download source and storage location"
    "YouTube Music" -> "Manage everything related to YouTube Music"
    "Backup & sync" -> "Export or restore your local library data"
    "Recycling bin" -> "Deleted songs and how long they are kept"
    "Cross-syncing" -> "Keep playlists in step with YouTube Music"
    "Advanced" -> "Only continue if you know what you're doing"
    "Diagnostics" -> "Logs and troubleshooting information"
    else -> "Manage $title settings"
}

@Composable
private fun AutomaticSleepTimerSettings(
    settings: AppSettings,
    onEnabledChange: (Boolean) -> Unit,
    onScheduleChange: (AutomaticSleepTimerSchedule) -> Unit,
    onBedtimeMinutesChange: (Int) -> Unit,
    onInactivityChecksChange: (Set<AutomaticSleepTimerInactivityCheck>) -> Unit,
) {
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
            Text(
                text = "The sleep timer will be toggled back on every day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text("Activate from", style = MaterialTheme.typography.titleSmall)
            Column(modifier = Modifier.fillMaxWidth()) {
                AutomaticSleepTimerSchedule.entries.forEachIndexed { index, schedule ->
                    SegmentRow(
                        shape = segmentShape(index, AutomaticSleepTimerSchedule.entries.lastIndex),
                        isSelected = settings.automaticSleepTimerSchedule == schedule,
                        onClick = { onScheduleChange(schedule) },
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
                contentKey = { it },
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
                                onBedtimeMinutesChange(rounded)
                            },
                            valueRange = 0f..(23 * 60 + 59).toFloat(),
                            steps = 95,
                        )
                    }
                    AutomaticSleepTimerSchedule.PHONE_INACTIVITY -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Inactive when", style = MaterialTheme.typography.titleSmall)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AutomaticSleepTimerInactivityCheck.entries.forEach { check ->
                                CheckboxSettingRow(
                                    checked = check in settings.automaticSleepTimerInactivityChecks,
                                    onCheckedChange = {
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
            IconButton(onClick = { showCustomDialog = true }) {
                Icon(Icons.Filled.Edit, contentDescription = "Custom radius in px")
            }
            if (valueDp != null) {
                TextButton(onClick = { onChange(null) }) { Text("Reset") }
            }
        }
        Slider(
            value = (valueDp ?: 16).toFloat(),
            onValueChange = { raw -> onChange(raw.roundToInt().coerceIn(0, 32)) },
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
                        text.toIntOrNull()?.let { onChange(it.coerceIn(0, 48)) }
                        showCustomDialog = false
                    },
                    enabled = text.toIntOrNull() != null,
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) { Text("Cancel") }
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
    Column(modifier = Modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, (source, label) ->
            SegmentRow(
                shape = segmentShape(index, entries.lastIndex),
                isSelected = effectiveSelected == source,
                onClick = { onSelect(source) },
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
    Column(modifier = Modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, (source, label) ->
            SegmentRow(
                shape = segmentShape(index, entries.lastIndex),
                isSelected = selected == source,
                onClick = { onSelect(source) },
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
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Streaming engine", style = MaterialTheme.typography.bodyLarge)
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
            onClick = onUpdate,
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
private fun ManageTabs(enabled: List<LibraryTab>, onChange: (List<LibraryTab>) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        LibraryTab.entries.forEach { tab ->
            val isOn = tab in enabled
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = isOn,
                    onCheckedChange = { on ->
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
        Text(
            text = "At least one tab stays enabled. New tabs appear in the top navigation in this order.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        label = "Segment background",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
        label = "Segment content",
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
        label = "$label chip background",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(SELECTOR_COLOR_MOTION_MS),
        label = "$label chip content",
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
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
            onClick = { onSelect(mode) },
        ) {
            Box(modifier = Modifier.padding(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                                .background(if (isDark) Color(0xFFE3E3E7) else Color(0xFFDADDE0)),
                        )
                        Box(
                            Modifier.fillMaxWidth().height(9.dp).clip(CircleShape)
                                .background(if (isDark) Color(0xFFD7D7DB) else Color(0xFFC9CDD1)),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                                .background(if (isDark) Color(0xFFE3E3E7) else Color(0xFFDADDE0)),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Box(
                                Modifier.fillMaxWidth().height(9.dp).clip(CircleShape)
                                    .background(if (isDark) Color(0xFFD7D7DB) else Color(0xFFC9CDD1)),
                            )
                            Box(
                                Modifier.fillMaxWidth(0.55f).height(7.dp).clip(CircleShape)
                                    .background(if (isDark) Color(0xFFD7D7DB) else Color(0xFFC9CDD1)),
                            )
                        }
                    }
                }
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
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(presets, key = { it.id.name }) { preset ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (preset.id == selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                onClick = { onSelect(preset.id) },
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
private fun NewPipeResolveAmountControl(
    value: Int,
    onChange: (Int) -> Unit,
) {
    var sliderValue by remember(value) { mutableFloatStateOf(value.coerceIn(1, 24).toFloat()) }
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
        Text(
            text = "Choose how many online search results are resolved in advance for faster playback. Higher values use more network, battery, and processing power.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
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
    val previewProgress = remember { Animatable(0f) }
    var testRun by remember { mutableStateOf(0) }
    val outgoingColor = MaterialTheme.colorScheme.primary
    val incomingColor = MaterialTheme.colorScheme.tertiary
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    val markerColor = MaterialTheme.colorScheme.onSurface

    LaunchedEffect(testRun) {
        if (testRun > 0) {
            previewProgress.snapTo(0f)
            previewProgress.animateTo(1f, tween(durationMillis = 2_000, easing = LinearEasing))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Shape: ${String.format("%.2f", strength)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Slider(
            value = strength.coerceIn(0.25f, 4f),
            onValueChange = onStrengthChange,
            valueRange = 0.25f..4f,
            steps = 14,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(12.dp),
        ) {
            drawLine(guideColor, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 2f)
            var previousOut = Offset(0f, 0f)
            var previousIn = Offset(0f, size.height)
            for (step in 1..60) {
                val fraction = step / 60f
                val x = fraction * size.width
                val fadeOut = (1f - fraction).pow(strength)
                val fadeIn = fraction.pow(strength)
                val nextOut = Offset(x, size.height * (1f - fadeOut))
                val nextIn = Offset(x, size.height * (1f - fadeIn))
                drawLine(outgoingColor, previousOut, nextOut, strokeWidth = 5f)
                drawLine(incomingColor, previousIn, nextIn, strokeWidth = 5f)
                previousOut = nextOut
                previousIn = nextIn
            }
            val markerX = previewProgress.value * size.width
            drawLine(
                color = markerColor,
                start = Offset(markerX, 0f),
                end = Offset(markerX, size.height),
                strokeWidth = 3f,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Outgoing", color = outgoingColor, style = MaterialTheme.typography.labelMedium)
            OutlinedButton(onClick = { testRun += 1 }) { Text("Test curve") }
            Text("Incoming", color = incomingColor, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun AccentPicker(selected: Long?, onSelect: (Long?) -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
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
                text = selected?.let {
                    "Theme accent from ${String.format("#%06X", 0xFFFFFF and it.toInt())}"
                }
                    ?: "No custom accent — using preset colors",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (selected != null) {
                TextButton(onClick = { onSelect(null) }) { Text("Reset") }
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
    var fraction by remember { mutableFloatStateOf(selected?.let(::hueFraction) ?: 0f) }
    val accentGradient = remember(isDark) {
        List(13) { index ->
            resolvedAccentColor(colorAtFraction(index / 12f), isDark)
        }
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
                    fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    onSelect(colorAtFraction(fraction))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    fraction = (change.position.x / size.width).coerceIn(0f, 1f)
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
