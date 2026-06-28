package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.CrossfadeCurve
import com.tanos.inami.model.FloatingLyricAnimation
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val syncRepository: SyncRepository,
    private val libraryRepository: LibraryRepository,
    private val soulseekRepository: Lazy<SoulseekRepository>,
    private val metadataRepository: MetadataRepository,
) : ViewModel() {
    private var customAccentJob: Job? = null

    val settings: StateFlow<AppSettings> =
        settingsRepository.observeSettings()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = AppSettings(),
            )

    val scanState: StateFlow<ScanState> =
        libraryRepository.observeScanState()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = ScanState.Idle,
            )

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private val _lyricsExportState = MutableStateFlow<LyricsExportUiState>(LyricsExportUiState.Idle)
    val lyricsExportState: StateFlow<LyricsExportUiState> = _lyricsExportState.asStateFlow()

    private val _soulseekState = MutableStateFlow(SoulseekSettingsUiState())
    val soulseekState: StateFlow<SoulseekSettingsUiState> = _soulseekState.asStateFlow()

    private val _showEnrichModal = MutableStateFlow(false)
    val showEnrichModal: StateFlow<Boolean> = _showEnrichModal.asStateFlow()

    private val _showBackupSheet = MutableStateFlow(false)
    val showBackupSheet: StateFlow<Boolean> = _showBackupSheet.asStateFlow()
    private val _backupUiState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _soulseekState.value = _soulseekState.value.copy(
                connectedUsername = soulseekRepository.get().savedUsername(),
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) = launchUpdate { settingsRepository.setThemeMode(mode) }

    fun setThemePreset(id: ThemePresetId) =
        launchUpdate {
            settingsRepository.setThemePreset(id)
            settingsRepository.setCustomSeedColor(null)
        }

    fun setUseDynamicColor(enabled: Boolean) =
        launchUpdate { settingsRepository.setUseDynamicColor(enabled) }

    fun setAmoledDark(enabled: Boolean) =
        launchUpdate { settingsRepository.setAmoledDark(enabled) }

    fun setCustomSeedColor(color: Long?) {
        customAccentJob?.cancel()
        customAccentJob = viewModelScope.launch {
            if (color != null) delay(24)
            settingsRepository.setCustomSeedColor(color)
            if (color != null) settingsRepository.setUseDynamicColor(false)
        }
    }

    fun setUiPreset(preset: UiPreset) =
        launchUpdate {
            settingsRepository.setUiPreset(preset)
            settingsRepository.setProgressBarStyle(
                when (preset) {
                    UiPreset.SPOTIFY, UiPreset.YOUTUBE_MUSIC -> ProgressBarStyle.ROUNDED
                    UiPreset.SAMSUNG_MUSIC -> ProgressBarStyle.CAPSULE
                    UiPreset.DEFAULT -> ProgressBarStyle.CAPSULE
                },
            )

            // Update player settings dynamically based on preset capabilities
            when (preset) {
                UiPreset.DEFAULT -> {
                    settingsRepository.setPlayerTopShowBack(true)
                    settingsRepository.setPlayerTopShowSleepTimer(true)
                    settingsRepository.setPlayerTopShowLyrics(true)
                    settingsRepository.setPlayerTopShowQueue(true)
                    settingsRepository.setPlayerShowShuffle(true)
                    settingsRepository.setPlayerShowRepeat(true)
                    settingsRepository.setPlayerShowLike(true)
                    settingsRepository.setPlayerShowShare(true)
                    settingsRepository.setPlayerShowDownload(true)
                    settingsRepository.setPlayerShowLyrics(true)
                    settingsRepository.setPlayerCommentButtonEnabled(false)
                }
                UiPreset.SPOTIFY -> {
                    settingsRepository.setAmoledDark(false)
                    settingsRepository.setPlayerTopShowBack(false)
                    settingsRepository.setPlayerTopShowSleepTimer(true)
                    settingsRepository.setPlayerTopShowLyrics(true)
                    settingsRepository.setPlayerTopShowQueue(false)
                    settingsRepository.setPlayerShowShuffle(true)
                    settingsRepository.setPlayerShowRepeat(false)
                    settingsRepository.setPlayerShowLike(true)
                    settingsRepository.setPlayerShowShare(true)
                    settingsRepository.setPlayerShowDownload(false)
                    settingsRepository.setPlayerShowLyrics(true)
                    settingsRepository.setPlayerCommentButtonEnabled(false)
                }
                UiPreset.YOUTUBE_MUSIC -> {
                    settingsRepository.setAmoledDark(false)
                    settingsRepository.setPlayerTopShowBack(false)
                    settingsRepository.setPlayerTopShowSleepTimer(false)
                    settingsRepository.setPlayerTopShowLyrics(true)
                    settingsRepository.setPlayerTopShowQueue(true)
                    settingsRepository.setPlayerShowShuffle(true)
                    settingsRepository.setPlayerShowRepeat(true)
                    settingsRepository.setPlayerShowLike(true)
                    settingsRepository.setPlayerShowShare(true)
                    settingsRepository.setPlayerShowDownload(true)
                    settingsRepository.setPlayerShowLyrics(true)
                    settingsRepository.setPlayerCommentButtonEnabled(true)
                }
                UiPreset.SAMSUNG_MUSIC -> {
                    settingsRepository.setAmoledDark(false)
                    settingsRepository.setPlayerTopShowBack(false)
                    settingsRepository.setPlayerTopShowSleepTimer(false)
                    settingsRepository.setPlayerTopShowLyrics(true)
                    settingsRepository.setPlayerTopShowQueue(true)
                    settingsRepository.setPlayerShowShuffle(true)
                    settingsRepository.setPlayerShowRepeat(true)
                    settingsRepository.setPlayerShowLike(true)
                    settingsRepository.setPlayerShowShare(false)
                    settingsRepository.setPlayerShowDownload(false)
                    settingsRepository.setPlayerShowLyrics(true)
                    settingsRepository.setPlayerCommentButtonEnabled(false)
                }
            }
        }

    fun setPlayerShowShuffle(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowShuffle(enabled) }
    fun setPlayerShowRepeat(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowRepeat(enabled) }
    fun setPlayerShowLike(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowLike(enabled) }
    fun setPlayerShowShare(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowShare(enabled) }
    fun setPlayerShowDownload(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowDownload(enabled) }
    fun setPlayerShowLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowLyrics(enabled) }
    fun setPlayerBottomPrefAutoArtworkFallback(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerBottomPrefAutoArtworkFallback(enabled) }
    fun setSamsungShrinkCoverOnPause(enabled: Boolean) =
        launchUpdate { settingsRepository.setSamsungShrinkCoverOnPause(enabled) }

    fun setAppFont(font: AppFont) = launchUpdate { settingsRepository.setAppFont(font) }
    fun setProgressBarStyle(style: ProgressBarStyle) =
        launchUpdate { settingsRepository.setProgressBarStyle(style) }
    fun setDefaultPlayerLayout(layout: DefaultPlayerLayout) =
        launchUpdate { settingsRepository.setDefaultPlayerLayout(layout) }

    fun applyPlayerCustomization(
        layout: DefaultPlayerLayout,
        options: PlayerPreviewOptions,
    ) = launchUpdate {
        settingsRepository.setUiPreset(UiPreset.DEFAULT)
        when (layout) {
            DefaultPlayerLayout.CLASSIC -> {
                settingsRepository.setDefaultPlayerLayout(DefaultPlayerLayout.CLASSIC)
                settingsRepository.setProgressBarStyle(ProgressBarStyle.CAPSULE)
                settingsRepository.setFluidProgressEnabled(true)
            }
            DefaultPlayerLayout.BOTTOM_PREF -> {
                settingsRepository.setDefaultPlayerLayout(DefaultPlayerLayout.BOTTOM_PREF)
                settingsRepository.setProgressBarStyle(ProgressBarStyle.SPLIT_MARKER)
                settingsRepository.setFluidProgressEnabled(false)
            }
        }
        settingsRepository.setPlayerTopShowBack(options.showBack)
        settingsRepository.setPlayerTopShowSleepTimer(options.showSleepTimer)
        settingsRepository.setPlayerTopShowLyrics(options.showLyrics)
        settingsRepository.setPlayerShowLyrics(options.showLyrics)
        settingsRepository.setPlayerTopShowQueue(options.showQueue)
        settingsRepository.setPlayerShowShuffle(options.showShuffle)
        settingsRepository.setPlayerShowRepeat(options.showRepeat)
        settingsRepository.setPlayerShowLike(options.showLike)
        settingsRepository.setPlayerCommentButtonEnabled(options.showComments)
        settingsRepository.setPlayerBottomPrefAutoArtworkFallback(options.showBottomPrefAutoArtworkFallback)
    }
    fun setFluidProgressEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setFluidProgressEnabled(enabled) }

    fun setAnimationSpeed(speed: AnimationSpeed) =
        launchUpdate { settingsRepository.setAnimationSpeed(speed) }

    fun setVendorAnimationSpeed(speed: AnimationSpeed) =
        launchUpdate { settingsRepository.setVendorAnimationSpeed(speed) }

    fun setCornerRadiusDp(dp: Int?) =
        launchUpdate { settingsRepository.setCornerRadiusDp(dp) }

    fun setTabIndicatorStyle(style: TabIndicatorStyle) =
        launchUpdate { settingsRepository.setTabIndicatorStyle(style) }

    /** Persist the enabled tab set in canonical [LibraryTab] order; never lets it go empty. */
    fun setEnabledTabs(tabs: List<LibraryTab>) {
        val ordered = LibraryTab.entries.filter { it in tabs }
        if (ordered.isEmpty()) return
        launchUpdate { settingsRepository.setEnabledTabs(ordered) }
    }

    fun setScrobblingEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setScrobblingEnabled(enabled) }

    fun setSoulseekSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setSoulseekSearchEnabled(enabled) }

    fun setStreamingEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setStreamingEnabled(enabled) }

    fun setStrictYouTubeSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setStrictYouTubeSearchEnabled(enabled) }

    fun setNewPipeResolveAmount(amount: Int) =
        launchUpdate { settingsRepository.setNewPipeResolveAmount(amount) }

    fun setShowExtraSearchInformation(enabled: Boolean) =
        launchUpdate { settingsRepository.setShowExtraSearchInformation(enabled) }

    fun setDeezerArtistSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setDeezerArtistSearchEnabled(enabled) }

    fun loginSoulseek(username: String, password: String) {
        if (username.isBlank() || password.isEmpty()) {
            _soulseekState.value = _soulseekState.value.copy(status = "Enter a username and password.")
            return
        }
        viewModelScope.launch {
            _soulseekState.value = _soulseekState.value.copy(isLoggingIn = true, status = null)
            runCatching { soulseekRepository.get().login(username, password) }
                .onSuccess { result ->
                    settingsRepository.setSoulseekUsername(result.username)
                    _soulseekState.value = _soulseekState.value.copy(
                        isLoggingIn = false,
                        connectedUsername = result.username,
                        status = "Login succeeded. Credentials are stored encrypted on this device.",
                    )
                }
                .onFailure { error ->
                    _soulseekState.value = _soulseekState.value.copy(
                        isLoggingIn = false,
                        status = "Login failed: ${error.readableMessage()}",
                    )
                }
        }
    }

    fun setFloatingLyricsEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setFloatingLyricsEnabled(enabled) }

    fun setFloatingLyricsBgColor(color: Long?) =
        launchUpdate { settingsRepository.setFloatingLyricsBgColor(color) }

    fun setFloatingLyricsTextColor(color: Long?) =
        launchUpdate { settingsRepository.setFloatingLyricsTextColor(color) }

    fun setFloatingLyricsFont(font: AppFont) =
        launchUpdate { settingsRepository.setFloatingLyricsFont(font) }

    fun setFloatingLyricsFontSizeSp(sp: Int) =
        launchUpdate { settingsRepository.setFloatingLyricsFontSizeSp(sp) }

    fun setFloatingLyricsCornerRadiusDp(dp: Int) =
        launchUpdate { settingsRepository.setFloatingLyricsCornerRadiusDp(dp) }

    fun setFloatingLyricsPaddingDp(dp: Int) =
        launchUpdate { settingsRepository.setFloatingLyricsPaddingDp(dp) }

    fun setFloatingLyricsLocked(locked: Boolean) =
        launchUpdate { settingsRepository.setFloatingLyricsLocked(locked) }

    fun setFloatingLyricsLineCount(count: Int) =
        launchUpdate { settingsRepository.setFloatingLyricsLineCount(count) }

    fun setFloatingLyricsAnimation(value: FloatingLyricAnimation) =
        launchUpdate { settingsRepository.setFloatingLyricsAnimation(value) }

    fun setFloatingLyricsOpacity(value: Int) =
        launchUpdate { settingsRepository.setFloatingLyricsOpacity(value) }

    fun setFloatingLyricsNoBackground(value: Boolean) =
        launchUpdate { settingsRepository.setFloatingLyricsNoBackground(value) }

    fun setFloatingLyricsAutoContrast(value: Boolean) =
        launchUpdate { settingsRepository.setFloatingLyricsAutoContrast(value) }

    fun setSyncThemeToAlbum(enabled: Boolean) =
        launchUpdate { settingsRepository.setSyncThemeToAlbum(enabled) }

    fun setCrossfadeEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setCrossfadeEnabled(enabled) }

    fun setCrossfadeDurationMs(ms: Int) =
        launchUpdate { settingsRepository.setCrossfadeDurationMs(ms) }

    fun setCrossfadeCurve(curve: CrossfadeCurve) =
        launchUpdate { settingsRepository.setCrossfadeCurve(curve) }

    fun setCustomCrossfadeCurveStrength(strength: Float) =
        launchUpdate { settingsRepository.setCustomCrossfadeCurveStrength(strength) }

    fun setLyricsSource(source: LyricsSource) =
        launchUpdate { settingsRepository.setLyricsSource(source) }

    fun setPlayerCommentButtonEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerCommentButtonEnabled(enabled) }

    fun setPlayerTopShowBack(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowBack(enabled) }

    fun setPlayerTopShowSleepTimer(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowSleepTimer(enabled) }

    fun setPlayerTopShowLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowLyrics(enabled) }

    fun setPlayerTopShowQueue(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowQueue(enabled) }

    fun setAutoEnrichEnabled(enabled: Boolean) =
        launchUpdate {
            settingsRepository.setAutoEnrichEnabled(enabled)
            if (enabled) _showEnrichModal.value = true
        }

    fun setMetadataEnricherOptions(options: Set<MetadataEnricherOption>) =
        launchUpdate { settingsRepository.setMetadataEnricherOptions(options) }

    fun setCustomMetadataProviders(providers: List<CustomMetadataProvider>) =
        launchUpdate { settingsRepository.setCustomMetadataProviders(providers) }

    fun confirmEnrichment() {
        _showEnrichModal.value = false
        metadataRepository.triggerEnrichment()
    }

    fun dismissEnrichModal() {
        _showEnrichModal.value = false
    }

    fun exportSyncedLyrics(destinationTreeUri: String) {
        _lyricsExportState.value = LyricsExportUiState.Exporting
        viewModelScope.launch {
            runCatching {
                metadataRepository.exportCachedSyncedLyrics(destinationTreeUri)
            }.fold(
                    onSuccess = { result ->
                        val message = if (result.syncedFound == 0) {
                            "No cached synchronized lyrics were found."
                        } else {
                            buildString {
                                append("Exported ${result.exported} of ${result.syncedFound} synchronized lyrics.")
                                if (result.skipped > 0) append(" ${result.skipped} skipped by storage access.")
                                if (result.failed > 0) append(" ${result.failed} failed.")
                            }
                        }
                        _lyricsExportState.value = if (result.failed == 0 && result.skipped == 0) {
                            LyricsExportUiState.Success(message)
                        } else {
                            LyricsExportUiState.Failed(message)
                        }
                        _userMessage.value = message
                    },
                    onFailure = {
                        val message = "Lyrics export failed: ${it.readableMessage()}"
                        _lyricsExportState.value = LyricsExportUiState.Failed(message)
                        _userMessage.value = message
                    },
                )
        }
    }

    fun setDownloadTreeUri(uri: String?) =
        launchUpdate { settingsRepository.setDownloadTreeUri(uri) }

    fun setStreamLikeDownloadSource(source: StreamLikeDownloadSource) =
        launchUpdate { settingsRepository.setStreamLikeDownloadSource(source) }

    fun rescan() {
        viewModelScope.launch {
            libraryRepository.rescan()
        }
    }

    fun notify(message: String) {
        _userMessage.value = message
    }

    fun consumeUserMessage() {
        _userMessage.value = null
    }


    fun openBackupSheet() {
        _showBackupSheet.value = true
        _backupUiState.value = BackupUiState.LoadingExport
        viewModelScope.launch {
            _backupUiState.value = BackupUiState.Export(syncRepository.backupCatalog())
        }
    }

    fun dismissBackupSheet() {
        _showBackupSheet.value = false
        _backupUiState.value = BackupUiState.Idle
    }

    fun exportBackup(
        destDocumentUri: String,
        selection: BackupExportSelection,
    ) {
        viewModelScope.launch {
            _showBackupSheet.value = false
            _userMessage.value = when (
                val result = syncRepository.exportBackup(
                    destDocumentUri = destDocumentUri,
                    selection = selection,
                )
            ) {
                is InamiResult.Success -> "Library backup exported"
                is InamiResult.Error -> "Export failed: ${result.throwable.message ?: "unknown error"}"
                InamiResult.Loading -> null
            }
        }
    }

    fun inspectBackup(srcDocumentUri: String) {
        _showBackupSheet.value = true
        _backupUiState.value = BackupUiState.LoadingImport
        viewModelScope.launch {
            when (val result = syncRepository.inspectBackup(srcDocumentUri)) {
                is InamiResult.Success -> _backupUiState.value = BackupUiState.Import(srcDocumentUri, result.data)
                is InamiResult.Error -> {
                    _showBackupSheet.value = false
                    _backupUiState.value = BackupUiState.Idle
                    _userMessage.value = "Cannot inspect backup: ${result.throwable.message ?: "unknown error"}"
                }
                InamiResult.Loading -> Unit
            }
        }
    }

    fun importBackup(srcDocumentUri: String, selection: BackupImportSelection) {
        viewModelScope.launch {
            _showBackupSheet.value = false
            _backupUiState.value = BackupUiState.Idle
            _userMessage.value = when (val result = syncRepository.importBackup(srcDocumentUri, selection)) {
                is InamiResult.Success -> {
                    val r = result.data
                    buildString {
                        append("Import successful. ")
                        if (r.settingsGroupsRestored > 0) append("${r.settingsGroupsRestored} setting group(s) restored. ")
                        if (r.playlistsRestored > 0) append("${r.playlistsRestored} playlist(s) restored. ")
                        if (r.statsRestored > 0) append("${r.statsRestored} stats restored. ")
                        if (r.metadataRestored > 0) append("${r.metadataRestored} metadata items restored. ")
                    }.trim()
                }
                is InamiResult.Error -> "Import failed: ${result.throwable.message ?: "unknown error"}"
                InamiResult.Loading -> null
            }
        }
    }


    private inline fun launchUpdate(crossinline block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun Throwable.readableMessage(): String =
        message?.takeIf(String::isNotBlank) ?: javaClass.simpleName
}

sealed interface LyricsExportUiState {
    data object Idle : LyricsExportUiState
    data object Exporting : LyricsExportUiState
    data class Success(val message: String) : LyricsExportUiState
    data class Failed(val message: String) : LyricsExportUiState
}

sealed interface BackupUiState {
    data object Idle : BackupUiState
    data object LoadingExport : BackupUiState
    data object LoadingImport : BackupUiState
    data class Export(val catalog: BackupCatalog) : BackupUiState
    data class Import(val uri: String, val preview: BackupPreview) : BackupUiState
}

data class SoulseekSettingsUiState(
    val connectedUsername: String? = null,
    val isLoggingIn: Boolean = false,
    val status: String? = null,
)
