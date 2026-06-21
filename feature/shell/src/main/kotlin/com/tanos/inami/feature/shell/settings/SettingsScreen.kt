package com.tanos.inami.feature.shell.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.player.SleepTimerSheet
import com.tanos.inami.feature.shell.profile.ProfileViewModel
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.streaming.download.YtDlpStatus
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset
import com.tanos.inami.playback.SleepTimerState
import kotlin.math.roundToInt

@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenLibrarySources: () -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    onOpenUiPresets: () -> Unit = {},
    onOpenProgressStyles: () -> Unit = {},
    onOpenPlayerPresets: () -> Unit = {},
    onOpenMetadataInspector: () -> Unit = {},
    onOpenEnricherSettings: () -> Unit = {},
    onOpenEnrichmentProgress: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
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
    val lyricsExportState by viewModel.lyricsExportState.collectAsStateWithLifecycle()
    val profileState by profileViewModel.profileUiState.collectAsStateWithLifecycle()
    val sleepTimerState by sleepTimerViewModel.state.collectAsStateWithLifecycle()
    val downloadsState by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var showSleepSheet by remember { mutableStateOf(false) }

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

    var backupOptions by remember {
        mutableStateOf(
            BackupOptions(
                settings = true,
                playlists = true,
                stats = true,
                metadata = false,
            ),
        )
    }

    val backupExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportBackup(
                destDocumentUri = uri.toString(),
                includeSettings = backupOptions.settings,
                includePlaylists = backupOptions.playlists,
                includeStats = backupOptions.stats,
                includeMetadata = backupOptions.metadata,
            )
        }
    }
    val backupImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? -> if (uri != null) viewModel.importBackup(uri.toString()) }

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
            onOpenLogs = onOpenLogs,
            onOpenDebug = onOpenDebug,
            onOpenLibrarySources = onOpenLibrarySources,
            onOpenEnrichmentProgress = onOpenEnrichmentProgress,
            onScrobblingChange = viewModel::setScrobblingEnabled,
            onSoulseekSearchEnabledChange = viewModel::setSoulseekSearchEnabled,
            onStreamingEnabledChange = viewModel::setStreamingEnabled,
            onStrictYouTubeSearchChange = viewModel::setStrictYouTubeSearchEnabled,
            onDeezerArtistSearchEnabledChange = viewModel::setDeezerArtistSearchEnabled,
            onUpdateEngine = downloadsViewModel::updateYtDlp,
            onSoulseekLogin = viewModel::loginSoulseek,
            onConnectLastFm = onConnectLastFm,
            onSignOutLastFm = profileViewModel::signOut,
            onFloatingLyricsChange = viewModel::setFloatingLyricsEnabled,
            onLyricsSourceChange = viewModel::setLyricsSource,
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
            onPickDownloadFolder = { downloadTreePicker.launch(null) },
            onExportBackup = viewModel::openBackupSheet,
            onImportBackup = { backupImporter.launch(arrayOf("application/json")) },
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
                if (settings.metadataEnricherOptions.isEmpty()) {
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
            onDismiss = viewModel::dismissBackupSheet,
            onExport = { options ->
                backupOptions = options
                backupExporter.launch("inami-backup.json")
            },
        )
    }
}

data class BackupOptions(
    val settings: Boolean,
    val playlists: Boolean,
    val stats: Boolean,
    val metadata: Boolean,
)

@Composable
fun BackupSelectionSheet(
    onDismiss: () -> Unit,
    onExport: (BackupOptions) -> Unit,
) {
    var settings by remember { mutableStateOf(true) }
    var playlists by remember { mutableStateOf(true) }
    var stats by remember { mutableStateOf(true) }
    var metadata by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Export Backup",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Choose what you want to include in your local backup file.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BackupOptionRow(
                    title = "Settings",
                    subtitle = "App theme, personalization, and preferences.",
                    checked = settings,
                    onCheckedChange = { settings = it },
                )
                BackupOptionRow(
                    title = "Playlists",
                    subtitle = "All your manual and smart playlists.",
                    checked = playlists,
                    onCheckedChange = { playlists = it },
                )
                BackupOptionRow(
                    title = "Play Statistics",
                    subtitle = "Play counts and last played dates for all songs.",
                    checked = stats,
                    onCheckedChange = { stats = it },
                )
                BackupOptionRow(
                    title = "Metadata Cache",
                    subtitle = "Downloaded lyrics, artwork URLs, and enriched tags.",
                    checked = metadata,
                    onCheckedChange = { metadata = it },
                )
            }

            Button(
                onClick = {
                    onExport(
                        BackupOptions(
                            settings = settings,
                            playlists = playlists,
                            stats = stats,
                            metadata = metadata,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = settings || playlists || stats || metadata,
            ) {
                Text("Export JSON")
            }
        }
    }
}

@Composable
private fun BackupOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(16.dp),
        color = if (checked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (checked) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (checked) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        }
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
    lyricsExportState: LyricsExportUiState = LyricsExportUiState.Idle,
    contentPadding: PaddingValues = PaddingValues(),
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onThemePresetChange: (ThemePresetId) -> Unit = {},
    onUseDynamicColorChange: (Boolean) -> Unit = {},
    onAmoledDarkChange: (Boolean) -> Unit = {},
    onCustomSeedChange: (Long?) -> Unit = {},
    onAppFontChange: (AppFont) -> Unit = {},
    onAnimationSpeedChange: (AnimationSpeed) -> Unit = {},
    onVendorAnimationSpeedChange: (AnimationSpeed) -> Unit = {},
    onCornerRadiusChange: (Int?) -> Unit = {},
    onTabIndicatorStyleChange: (TabIndicatorStyle) -> Unit = {},
    onEnabledTabsChange: (List<LibraryTab>) -> Unit = {},
    onOpenUiPresets: () -> Unit = {},
    onOpenProgressStyles: () -> Unit = {},
    onOpenPlayerPresets: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenLibrarySources: () -> Unit = {},
    onOpenEnrichmentProgress: () -> Unit = {},
    onScrobblingChange: (Boolean) -> Unit = {},
    onSoulseekSearchEnabledChange: (Boolean) -> Unit = {},
    onStreamingEnabledChange: (Boolean) -> Unit = {},
    onStrictYouTubeSearchChange: (Boolean) -> Unit = {},
    onDeezerArtistSearchEnabledChange: (Boolean) -> Unit = {},
    onUpdateEngine: () -> Unit = {},
    onSoulseekLogin: (String, String) -> Unit = { _, _ -> },
    onConnectLastFm: () -> Unit = {},
    onSignOutLastFm: () -> Unit = {},
    onFloatingLyricsChange: (Boolean) -> Unit = {},
    onLyricsSourceChange: (LyricsSource) -> Unit = {},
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
    onPickDownloadFolder: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
) {
    var showAnimationMenu by remember { mutableStateOf(false) }
    var showLayoutMenu by remember { mutableStateOf(false) }
    var showStreamingDialog by remember { mutableStateOf(false) }
    var soulseekUsername by rememberSaveable(settings.soulseekUsername) {
        mutableStateOf(settings.soulseekUsername)
    }
    var soulseekPassword by remember { mutableStateOf("") }
    LaunchedEffect(soulseekState.connectedUsername) {
        if (soulseekState.connectedUsername != null) soulseekPassword = ""
    }
    CompositionLocalProvider(
        LocalSettingsSectionStyle provides settings.uiPreset,
    ) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "settings-intro") {
            SettingsIntroCard()
        }
        settingsSection("Personalisation") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Choose the app layout and visual style.", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onOpenUiPresets) { Text("Choose") }
            }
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
        }

        settingsSection("Appearance") {
            FontPicker(selected = settings.appFont, onSelect = onAppFontChange)
            OutlinedButton(onClick = { showAnimationMenu = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Animation speeds")
            }
            OutlinedButton(onClick = onOpenProgressStyles, modifier = Modifier.fillMaxWidth()) {
                Text("Progress bar style")
            }
            OutlinedButton(onClick = { showLayoutMenu = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Corner radius and manage tabs")
            }
        }

        settingsSection("Playback") {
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
        }

        settingsSection("Player") {
            val preset = settings.uiPreset

            Button(
                onClick = onOpenPlayerPresets,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Presets")
            }
            OutlinedButton(onClick = onOpenProgressStyles, modifier = Modifier.fillMaxWidth()) {
                Text("Progress bar style")
            }

            if (preset == UiPreset.SAMSUNG_MUSIC) {
                SwitchRow(
                    title = "Make cover smaller on pause",
                    subtitle = "Smoothly shrink and reposition the cover when playback is paused.",
                    checked = settings.samsungShrinkCoverOnPause,
                    onCheckedChange = onSamsungShrinkCoverOnPauseChange,
                )
            }
            
            if (preset == UiPreset.YOUTUBE_MUSIC || preset == UiPreset.DEFAULT) {
                SwitchRow(
                    title = "Comment button on player",
                    subtitle = "Show a comment button next to the favorite icon.",
                    checked = settings.playerCommentButtonEnabled,
                    onCheckedChange = onPlayerCommentButtonChange,
                )
            }
            if (preset == UiPreset.DEFAULT) {
                SwitchRow(
                    title = "Show back button",
                    subtitle = "Show the back button in the player top bar.",
                    checked = settings.playerTopShowBack,
                    onCheckedChange = onPlayerTopShowBackChange,
                )
            }
            if (preset == UiPreset.DEFAULT || preset == UiPreset.SPOTIFY) {
                SwitchRow(
                    title = "Show sleep timer",
                    subtitle = "Show the sleep timer action in the player.",
                    checked = settings.playerTopShowSleepTimer,
                    onCheckedChange = onPlayerTopShowSleepTimerChange,
                )
            }
            SwitchRow(
                title = "Show lyrics button",
                subtitle = "Show the lyrics action in the player.",
                checked = settings.playerTopShowLyrics && settings.playerShowLyrics,
                onCheckedChange = {
                    onPlayerTopShowLyricsChange(it)
                    onPlayerShowLyricsChange(it)
                },
            )
            if (preset != UiPreset.SPOTIFY) {
                SwitchRow(
                    title = "Show queue button",
                    subtitle = "Show the queue action in the player.",
                    checked = settings.playerTopShowQueue,
                    onCheckedChange = onPlayerTopShowQueueChange,
                )
            }

            // Core playback controls customizability
            SwitchRow(
                title = "Show shuffle button",
                subtitle = "Toggle the visibility of the shuffle action.",
                checked = settings.playerShowShuffle,
                onCheckedChange = onPlayerShowShuffleChange,
            )
            if (preset != UiPreset.SPOTIFY) {
                SwitchRow(
                    title = "Show repeat button",
                    subtitle = "Toggle the visibility of the repeat mode action.",
                    checked = settings.playerShowRepeat,
                    onCheckedChange = onPlayerShowRepeatChange,
                )
            }
            SwitchRow(
                title = "Show like button",
                subtitle = "Toggle the visibility of the favorite/like action.",
                checked = settings.playerShowLike,
                onCheckedChange = onPlayerShowLikeChange,
            )
            if (preset == UiPreset.SPOTIFY || preset == UiPreset.YOUTUBE_MUSIC) {
                SwitchRow(
                    title = "Show share button",
                    subtitle = "Toggle the visibility of the share action.",
                    checked = settings.playerShowShare,
                    onCheckedChange = onPlayerShowShareChange,
                )
            }
            if (preset == UiPreset.YOUTUBE_MUSIC) {
                SwitchRow(
                    title = "Show download button",
                    subtitle = "Toggle the visibility of the download action.",
                    checked = settings.playerShowDownload,
                    onCheckedChange = onPlayerShowDownloadChange,
                )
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
                        text = if (settings.metadataEnricherOptions.isEmpty()) {
                            "Nothing selected"
                        } else {
                            "${settings.metadataEnricherOptions.size} options selected"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onOpenEnricherSettings) { Text("Customize") }
            }
            OutlinedButton(
                onClick = onOpenEnrichmentProgress,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("View enrichment progress")
            }
            SwitchRow(
                title = "Floating lyrics",
                subtitle = "Show synced lyrics in an overlay window.",
                checked = settings.floatingLyricsEnabled,
                onCheckedChange = onFloatingLyricsChange,
            )
            Text("Lyrics source", style = MaterialTheme.typography.titleSmall)
            LyricsSourceSelector(
                selected = settings.lyricsSource,
                onSelect = onLyricsSourceChange,
            )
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

        settingsSection("Providers") {
            SwitchRow(
                title = "Deezer Artist Searching",
                subtitle = "Find up to three online artist matches with artist artwork.",
                checked = settings.deezerArtistSearchEnabled,
                onCheckedChange = onDeezerArtistSearchEnabledChange,
            )
            SwitchRow(
                title = "Enable Soulseek Engine",
                subtitle = "Shows Soulseek results in search and uses Soulseek for direct downloads from other users.",
                checked = settings.soulseekSearchEnabled,
                onCheckedChange = onSoulseekSearchEnabledChange,
            )
            if (settings.soulseekSearchEnabled) {
                Text(
                    text = soulseekState.connectedUsername?.let { "Signed in as $it" }
                        ?: "Log in before Soulseek results can be included.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    Text(if (soulseekState.isLoggingIn) "Logging in..." else "Log in")
                }
                soulseekState.status?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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

        settingsSection("Downloads") {
            Text("Download source", style = MaterialTheme.typography.titleSmall)
            StreamLikeDownloadSourceSelector(
                selected = settings.streamLikeDownloadSource,
                soulseekEnabled = settings.soulseekSearchEnabled,
                streamingEnabled = settings.streamingEnabled,
                onSelect = onStreamLikeDownloadSourceChange,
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

        settingsSection("Backup & sync") {
            Text(
                text = "Export or restore your playlists, smart playlists and play stats as a " +
                    "local JSON backup. Local-first — no cloud account required.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onExportBackup) { Text("Export backup") }
                OutlinedButton(onClick = onImportBackup) { Text("Import backup") }
            }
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
        if (showAnimationMenu) {
            AlertDialog(
                onDismissRequest = { showAnimationMenu = false },
                title = { Text("Animation speeds") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Default and Samsung Music", style = MaterialTheme.typography.titleSmall)
                        AnimationSpeedSelector(settings.animationSpeed, onAnimationSpeedChange)
                        Text("Spotify and YouTube Music", style = MaterialTheme.typography.titleSmall)
                        AnimationSpeedSelector(settings.vendorAnimationSpeed, onVendorAnimationSpeedChange)
                    }
                },
                confirmButton = { TextButton(onClick = { showAnimationMenu = false }) { Text("Done") } },
            )
        }
        if (showLayoutMenu) {
            AlertDialog(
                onDismissRequest = { showLayoutMenu = false },
                title = { Text("Layout") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Corner radius", style = MaterialTheme.typography.titleSmall)
                        CornerRadiusControl(settings.cornerRadiusDp, onCornerRadiusChange)
                        Text("Tab indicator", style = MaterialTheme.typography.titleSmall)
                        TabIndicatorStyleSelector(
                            selected = settings.tabIndicatorStyle,
                            onSelect = onTabIndicatorStyleChange,
                        )
                        Text("Manage tabs", style = MaterialTheme.typography.titleSmall)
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
private fun FontPicker(selected: AppFont, onSelect: (AppFont) -> Unit) {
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
private fun SwitchRow(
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
private fun SettingsIntroCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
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
                        Icons.Filled.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text("Things have changed here", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Getting cleaner and cleaner, Inami is entirely yours.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
            }
        }
    }
}

private fun settingsSectionIcon(title: String): ImageVector = when (title) {
    "Personalisation", "Appearance" -> Icons.Filled.Palette
    "Theme" -> Icons.Filled.Tune
    "Playback" -> Icons.Filled.Bedtime
    "Player" -> Icons.Filled.PlayArrow
    "Library" -> Icons.Filled.LibraryMusic
    "Last.fm" -> Icons.Filled.Person
    "Providers" -> Icons.Filled.Cloud
    "Downloads" -> Icons.Filled.Download
    "Backup & sync" -> Icons.Filled.Backup
    "Diagnostics" -> Icons.Filled.BugReport
    else -> Icons.Filled.Settings
}

private fun settingsSectionDescription(title: String): String = when (title) {
    "Personalisation" -> "Choose the app layout and visual style"
    "Theme" -> "Colours, light and dark mode, and accents"
    "Appearance" -> "Fonts, motion, progress bars and layout"
    "Playback" -> "Sleep timer and listening behaviour"
    "Player" -> "Customise the now-playing controls"
    "Library" -> "Music folders, metadata and lyrics"
    "Last.fm" -> "Account and scrobbling preferences"
    "Providers" -> "Online search and streaming services"
    "Downloads" -> "Download source and storage location"
    "Backup & sync" -> "Export or restore your local library data"
    "Diagnostics" -> "Logs and troubleshooting information"
    else -> "Manage $title settings"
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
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
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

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
private fun AccentPicker(selected: Long?, onSelect: (Long?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RgbSliderBox(selected = selected, onSelect = onSelect)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        selected?.let { Color(it.toInt()) }
                            ?: MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
            Text(
                text = selected?.let { String.format("#%06X", 0xFFFFFF and it.toInt()) }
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

private val RainbowColors: List<Color> = listOf(
    Color.hsv(0f, 1f, 1f),
    Color.hsv(60f, 1f, 1f),
    Color.hsv(120f, 1f, 1f),
    Color.hsv(180f, 1f, 1f),
    Color.hsv(240f, 1f, 1f),
    Color.hsv(300f, 1f, 1f),
    Color.hsv(359.9f, 1f, 1f),
)

private fun colorAtFraction(fraction: Float): Long {
    val hue = (fraction.coerceIn(0f, 1f) * 359.9f)
    val color = Color.hsv(hue, 1f, 1f)
    return color.toArgb().toLong() and 0xFFFFFFFFL
}

private fun hueFraction(argb: Long): Float {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb.toInt(), hsv)
    return (hsv[0] / 359.9f).coerceIn(0f, 1f)
}

@Composable
private fun RgbSliderBox(selected: Long?, onSelect: (Long?) -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    var fraction by remember { mutableFloatStateOf(selected?.let(::hueFraction) ?: 0f) }
    LaunchedEffect(selected) { selected?.let { fraction = hueFraction(it) } }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(RainbowColors))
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
                .background(Color(colorAtFraction(fraction).toInt()))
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
