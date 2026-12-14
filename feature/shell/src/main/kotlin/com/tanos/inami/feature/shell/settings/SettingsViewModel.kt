package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.MetadataFileApplyController
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.TranslationBatchController
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.AutoDownloadScope
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.data.YouTubeMusicAutoDownloader
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.CrossSyncReport
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.SyncProvider
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.FloatingLyricAnimation
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ClassicPlayerStyle
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.model.normalized
import kotlinx.coroutines.sync.withLock
import com.tanos.inami.model.withPlayerLook
import com.tanos.inami.model.withPlayerLookOf
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ActivityIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.LyricsIndexSnapshot
import com.tanos.inami.model.LyricsIndexStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject


@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val syncRepository: SyncRepository,
    private val libraryRepository: LibraryRepository,
    private val metadataRepository: MetadataRepository,
    private val metadataFileApplyController: MetadataFileApplyController,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val crossSyncRepository: CrossSyncRepository,
    private val playlistRepository: PlaylistRepository,
    private val translationBatchController: TranslationBatchController,
    private val lyricsIndexController: LyricsIndexController,
    private val telemetryRepository: TelemetryRepository,
    private val recommendationRepository: RecommendationRepository,
    private val autoPlaylistRepository: AutoPlaylistRepository,
    private val youtubeMusicAutoDownloader: YouTubeMusicAutoDownloader,
) : ViewModel() {
    private var customAccentJob: Job? = null
    private var backupJob: Job? = null

    val settings: StateFlow<AppSettings> =
        settingsRepository.observeSettings()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = AppSettings(),
            )

    val metadataFileApplyState = metadataFileApplyController.state

    val scanState: StateFlow<ScanState> =
        libraryRepository.observeScanState()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = ScanState.Idle,
            )

    val lyricsIndexState: StateFlow<IndexState> =
        settingsRepository.observeSettings()
            .map { it.lyricsIndexSnapshot.toIndexState() }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = AppSettings().lyricsIndexSnapshot.toIndexState(),
            )

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private val _lyricsExportState = MutableStateFlow<LyricsExportUiState>(LyricsExportUiState.Idle)
    val lyricsExportState: StateFlow<LyricsExportUiState> = _lyricsExportState.asStateFlow()


    private val _showEnrichModal = MutableStateFlow(false)
    val showEnrichModal: StateFlow<Boolean> = _showEnrichModal.asStateFlow()

    private val _showBackupSheet = MutableStateFlow(false)
    val showBackupSheet: StateFlow<Boolean> = _showBackupSheet.asStateFlow()
    private val _backupUiState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()
    val youtubeMusicConnection: StateFlow<YouTubeMusicConnection> = youtubeMusicRepository.connection
    val youtubeMusicAutoDownloadState: StateFlow<YouTubeMusicAutoDownloadState> = youtubeMusicAutoDownloader.state
    private val _crossSyncState = MutableStateFlow<CrossSyncUiState>(CrossSyncUiState.Idle)
    val crossSyncState: StateFlow<CrossSyncUiState> = _crossSyncState.asStateFlow()
    val localPlaylists: StateFlow<List<Playlist>> = combine(
        playlistRepository.observePlaylists(),
        autoPlaylistRepository.observeStatus(),
    ) { playlists, autoStatus ->
        val autoIds = autoStatus.values.mapNotNullTo(HashSet()) { it.playlistId }
        playlists.filterNot { it.isSmart || it.id in autoIds }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val crossSyncLinks: StateFlow<List<CrossSyncPlaylistLink>> =
        playlistRepository.observeCrossSyncLinks()
            .map { links -> links.filterNot { it.autoLinked } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { youtubeMusicRepository.refreshLibrary() }
        viewModelScope.launch { youtubeMusicAutoDownloader.messages.collect { _userMessage.value = it } }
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

    internal fun setVendorPlayerToggle(toggle: VendorPlayerToggle, shown: Boolean) = launchUpdate {
        when (toggle) {
            VendorPlayerToggle.LIKE -> settingsRepository.setPlayerShowLike(shown)
            VendorPlayerToggle.SHUFFLE -> settingsRepository.setPlayerShowShuffle(shown)
            VendorPlayerToggle.REPEAT -> settingsRepository.setPlayerShowRepeat(shown)
            VendorPlayerToggle.LYRICS -> settingsRepository.setPlayerShowLyrics(shown)
            VendorPlayerToggle.QUEUE -> settingsRepository.setPlayerTopShowQueue(shown)
            VendorPlayerToggle.SHARE -> settingsRepository.setPlayerShowShare(shown)
            VendorPlayerToggle.DOWNLOAD -> settingsRepository.setPlayerShowDownload(shown)
            VendorPlayerToggle.COMMENTS -> settingsRepository.setPlayerCommentButtonEnabled(shown)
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
    fun setPlayerTopBarStyle(style: com.tanos.inami.model.PlayerTopBarStyle) =
        launchUpdate { settingsRepository.setPlayerTopBarStyle(style) }
    fun setPlayerLikePosition(position: com.tanos.inami.model.PlayerActionPosition) =
        launchUpdate { settingsRepository.setPlayerLikePosition(position) }
    fun setPlayerSleepTimerPosition(position: com.tanos.inami.model.PlayerActionPosition) =
        launchUpdate { settingsRepository.setPlayerSleepTimerPosition(position) }
    fun setPlayerActionPosition(
        action: com.tanos.inami.model.PlayerCustomAction,
        position: com.tanos.inami.model.PlayerActionPosition,
    ) = launchUpdate {
        val visible = position != com.tanos.inami.model.PlayerActionPosition.HIDDEN
        when (action) {
            com.tanos.inami.model.PlayerCustomAction.LIKE -> settingsRepository.setPlayerShowLike(visible)
            com.tanos.inami.model.PlayerCustomAction.SLEEP_TIMER -> settingsRepository.setPlayerTopShowSleepTimer(visible)
            com.tanos.inami.model.PlayerCustomAction.LYRICS -> {
                settingsRepository.setPlayerTopShowLyrics(visible)
                settingsRepository.setPlayerShowLyrics(visible)
            }
            com.tanos.inami.model.PlayerCustomAction.QUEUE -> settingsRepository.setPlayerTopShowQueue(visible)
            com.tanos.inami.model.PlayerCustomAction.SHUFFLE -> settingsRepository.setPlayerShowShuffle(visible)
            com.tanos.inami.model.PlayerCustomAction.REPEAT -> settingsRepository.setPlayerShowRepeat(visible)
            com.tanos.inami.model.PlayerCustomAction.COMMENTS -> settingsRepository.setPlayerCommentButtonEnabled(visible)
            com.tanos.inami.model.PlayerCustomAction.AMBIENCE -> settingsRepository.updateAmbience { it.copy(showInPlayer = visible) }
        }
        // One action per side of play: whatever sat there moves to the bottom row instead of vanishing.
        if (position.isTransportSide()) {
            val current = settings.value
            val bottom = com.tanos.inami.model.PlayerActionPosition.BOTTOM
            if (current.playerLikePosition == position && action != com.tanos.inami.model.PlayerCustomAction.LIKE) settingsRepository.setPlayerLikePosition(bottom)
            if (current.playerSleepTimerPosition == position && action != com.tanos.inami.model.PlayerCustomAction.SLEEP_TIMER) settingsRepository.setPlayerSleepTimerPosition(bottom)
            if (current.playerLyricsPosition == position && action != com.tanos.inami.model.PlayerCustomAction.LYRICS) settingsRepository.setPlayerLyricsPosition(bottom)
            if (current.playerQueuePosition == position && action != com.tanos.inami.model.PlayerCustomAction.QUEUE) settingsRepository.setPlayerQueuePosition(bottom)
            if (current.playerShufflePosition == position && action != com.tanos.inami.model.PlayerCustomAction.SHUFFLE) settingsRepository.setPlayerShufflePosition(bottom)
            if (current.playerRepeatPosition == position && action != com.tanos.inami.model.PlayerCustomAction.REPEAT) settingsRepository.setPlayerRepeatPosition(bottom)
            if (current.playerCommentsPosition == position && action != com.tanos.inami.model.PlayerCustomAction.COMMENTS) settingsRepository.setPlayerCommentsPosition(bottom)
            if (current.ambience.playerPosition == position && action != com.tanos.inami.model.PlayerCustomAction.AMBIENCE) settingsRepository.updateAmbience { it.copy(playerPosition = bottom) }
        }
        when (action) {
            com.tanos.inami.model.PlayerCustomAction.LIKE -> settingsRepository.setPlayerLikePosition(position)
            com.tanos.inami.model.PlayerCustomAction.SLEEP_TIMER -> settingsRepository.setPlayerSleepTimerPosition(position)
            com.tanos.inami.model.PlayerCustomAction.LYRICS -> settingsRepository.setPlayerLyricsPosition(position)
            com.tanos.inami.model.PlayerCustomAction.QUEUE -> settingsRepository.setPlayerQueuePosition(position)
            com.tanos.inami.model.PlayerCustomAction.SHUFFLE -> settingsRepository.setPlayerShufflePosition(position)
            com.tanos.inami.model.PlayerCustomAction.REPEAT -> settingsRepository.setPlayerRepeatPosition(position)
            com.tanos.inami.model.PlayerCustomAction.COMMENTS -> settingsRepository.setPlayerCommentsPosition(position)
            com.tanos.inami.model.PlayerCustomAction.AMBIENCE -> settingsRepository.updateAmbience { it.copy(playerPosition = position) }
        }
    }
    fun setPlayerArtworkTapShowsLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerArtworkTapShowsLyrics(enabled) }
    fun setPlayerAlwaysShowLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerAlwaysShowLyrics(enabled) }
    fun setPlayerCenterTrackInfo(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerCenterTrackInfo(enabled) }
    fun setPlayerPlayButtonCornerRadiusDp(radius: Int) =
        launchUpdate { settingsRepository.setPlayerPlayButtonCornerRadiusDp(radius) }

    fun setPlayerPlayButtonWide(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerPlayButtonWide(enabled) }

    fun setPlayerPlayButtonAnimateRadius(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerPlayButtonAnimateRadius(enabled) }

    fun setPlayerPlayButtonPlayingRadiusDp(radius: Int) =
        launchUpdate { settingsRepository.setPlayerPlayButtonPlayingRadiusDp(radius) }

    fun setPlayerShowOneLineLyric(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowOneLineLyric(enabled) }

    fun setPlayerFloatingCard(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerFloatingCard(enabled) }
    fun setPlayerShowSectionSeparator(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowSectionSeparator(enabled) }

    fun setPlayerShowDragHandle(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerShowDragHandle(enabled) }
    fun setNotificationPlayerActions(actions: List<com.tanos.inami.model.NotificationPlayerAction>) =
        launchUpdate { settingsRepository.setNotificationPlayerActions(actions) }
    fun setNotificationSmallIcon(icon: com.tanos.inami.model.NotificationSmallIcon) =
        launchUpdate { settingsRepository.setNotificationSmallIcon(icon) }
    fun movePlayerAction(action: com.tanos.inami.model.PlayerCustomAction, direction: Int) = launchUpdate {
        val current = settings.value
        val order = current.playerActionOrder.toMutableList()
        val from = order.indexOf(action)
        if (from < 0) return@launchUpdate
        val targetPosition = current.effectivePositionOf(action)
        val candidates = order.indices.filter { it != from && current.effectivePositionOf(order[it]) == targetPosition }
        val to = if (direction < 0) candidates.lastOrNull { it < from } else candidates.firstOrNull { it > from }
        if (to != null) {
            val other = order[to]
            order[to] = action
            order[from] = other
            settingsRepository.setPlayerActionOrder(order)
        }
    }
    private val customLook = MutableStateFlow<AppSettings?>(null)

    val customPlayerLook: StateFlow<AppSettings?> = customLook

    private val lookSessionFlow = MutableStateFlow(
        com.tanos.inami.model.PlayerLookSession.startingAt(settings.value.toPlayerLook()),
    )

    val lookSession: StateFlow<com.tanos.inami.model.PlayerLookSession> = lookSessionFlow.asStateFlow()

    private val lookWriteFailedFlow = MutableStateFlow(false)

    /** True after a look write failed and the editor rolled back; the screen shows it once, then clears it. */
    val lookWriteFailed: StateFlow<Boolean> = lookWriteFailedFlow.asStateFlow()

    fun clearLookWriteFailed() {
        lookWriteFailedFlow.value = false
    }

    // Look writes run one at a time, each storing the newest session; main-thread only, like the session.
    private val lookWriteMutex = kotlinx.coroutines.sync.Mutex()
    private var pendingLookWrites = 0

    init {
        viewModelScope.launch {
            settings.collect { current ->
                val look = current.toPlayerLook()
                val session = lookSessionFlow.value
                if (pendingLookWrites > 0 || session.look == look) return@collect
                lookSessionFlow.value = if (!session.canUndo && !session.canRedo) {
                    com.tanos.inami.model.PlayerLookSession.startingAt(look)
                } else {
                    // Changed elsewhere (the seek style page, sync): undo must not rewind it.
                    session.copy(look = look, history = emptyList(), future = emptyList(), coalesceKey = null)
                }
            }
        }
    }

    fun editPlayerLook(transform: (com.tanos.inami.model.PlayerLookSnapshot) -> com.tanos.inami.model.PlayerLookSnapshot) =
        writeLook { session -> session.edit { transform(it).normalized() } }

    fun undoPlayerLook() = writeLook { it.undo() }

    fun redoPlayerLook() = writeLook { it.redo() }

    fun revertPlayerLook() = writeLook { it.revert() }

    /** Steps back [steps] changes at once, for a pick from the undo history. */
    fun undoSeveralPlayerLook(steps: Int) =
        writeLook { session -> (1..steps.coerceAtLeast(1)).fold(session) { acc, _ -> acc.undo() } }

    private fun writeLook(
        transform: (com.tanos.inami.model.PlayerLookSession) -> com.tanos.inami.model.PlayerLookSession,
    ) {
        val current = lookSessionFlow.value
        val next = transform(current)
        if (next === current) return
        lookSessionFlow.value = next
        persistLook { if (lookSessionFlow.value === next) lookSessionFlow.value = current }
    }

    private fun startLookSession(look: com.tanos.inami.model.PlayerLookSnapshot) {
        keepCustomLook()
        val previous = lookSessionFlow.value
        val next = com.tanos.inami.model.PlayerLookSession.startingAt(look.normalized())
        lookSessionFlow.value = next
        persistLook { if (lookSessionFlow.value === next) lookSessionFlow.value = previous }
    }

    private fun persistLook(rollback: () -> Unit) {
        pendingLookWrites++
        viewModelScope.launch {
            val stored = lookWriteMutex.withLock {
                withContext(NonCancellable) {
                    val look = lookSessionFlow.value.look
                    runCatching { settingsRepository.updatePlayerLook { it.withPlayerLook(look) } }.isSuccess
                }
            }
            pendingLookWrites--
            if (!stored) {
                rollback()
                lookWriteFailedFlow.value = true
            }
        }
    }

    private val liveLookSettings: AppSettings
        get() = settings.value.withPlayerLook(lookSessionFlow.value.look)

    fun applyPlayerLookSnapshot(look: com.tanos.inami.model.PlayerLookSnapshot) = startLookSession(look)

    fun restorePlayerLook(snapshot: AppSettings) = launchUpdate {
        settingsRepository.updatePlayerLook { it.withPlayerLookOf(snapshot) }
    }

    fun applyPlayerLookPreset(preset: PlayerLookPreset) =
        startLookSession(preset.applyTo(liveLookSettings).toPlayerLook())

    fun applySavedPlayerLook(saved: com.tanos.inami.model.SavedPlayerLook) = startLookSession(saved.look)

    fun resetPlayerLook() = startLookSession(AppSettings().toPlayerLook())

    fun saveCurrentPlayerLook(name: String) = launchUpdate {
        // Waits out queued writes so the saved copy is the look on screen, never a stale stored one.
        val look = lookWriteMutex.withLock { lookSessionFlow.value.look }
        storeSavedLook(name, look)
    }

    fun importPlayerLook(name: String, look: com.tanos.inami.model.PlayerLookSnapshot) =
        launchUpdate { storeSavedLook(name, look.normalized()) }

    fun renameSavedPlayerLook(id: String, name: String) = launchUpdate {
        val trimmed = name.trim().take(com.tanos.inami.model.SAVED_PLAYER_LOOK_NAME_MAX)
        if (trimmed.isEmpty()) return@launchUpdate
        settingsRepository.updateSavedPlayerLooks { looks ->
            if (looks.any { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) looks
            else looks.map { if (it.id == id) it.copy(name = trimmed) else it }
        }
    }

    fun deleteSavedPlayerLook(id: String) = launchUpdate {
        settingsRepository.updateSavedPlayerLooks { looks -> looks.filterNot { it.id == id } }
    }

    private suspend fun storeSavedLook(name: String, look: com.tanos.inami.model.PlayerLookSnapshot) {
        val trimmed = name.trim().take(com.tanos.inami.model.SAVED_PLAYER_LOOK_NAME_MAX)
        if (trimmed.isEmpty()) return
        val stored = runCatching {
            settingsRepository.updateSavedPlayerLooks { looks ->
                val replaced = looks.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
                val saved = com.tanos.inami.model.SavedPlayerLook(
                    id = replaced?.id ?: java.util.UUID.randomUUID().toString(),
                    name = trimmed,
                    look = look,
                    savedAtMs = System.currentTimeMillis(),
                )
                listOf(saved) + looks.filterNot { it.id == saved.id }
            }
        }.isSuccess
        if (!stored) lookWriteFailedFlow.value = true
    }

    fun clearSavedPlayerLooks() = launchUpdate {
        settingsRepository.updateSavedPlayerLooks { emptyList() }
    }

    private fun keepCustomLook() {
        val current = liveLookSettings
        val known = PlayerLookPreset.detect(current) != null || current.savedPlayerLooks.any { it.matches(current) }
        if (!known) customLook.value = current
    }

    fun updatePlayerStyle(transform: (PlayerStyle) -> PlayerStyle) = launchUpdate {
        settingsRepository.updatePlayerLook { it.copy(playerStyle = transform(it.playerStyle)) }
    }
    fun setClassicPlayerStyle(style: ClassicPlayerStyle) =
        launchUpdate { settingsRepository.updatePlayerLook { it.copy(classicPlayerStyle = style) } }

    fun setDiscodShrinkCoverOnPause(enabled: Boolean) =
        launchUpdate { settingsRepository.setDiscodShrinkCoverOnPause(enabled) }

    fun setAppFont(font: AppFont) = launchUpdate { settingsRepository.setAppFont(font) }
    fun setProgressBarStyle(style: ProgressBarStyle) =
        launchUpdate { settingsRepository.setProgressBarStyle(style) }
    fun setProgressBarStateStyles(styles: ProgressBarStateStyles) =
        launchUpdate { settingsRepository.setProgressBarStateStyles(styles) }
    fun setDefaultPlayerLayout(layout: DefaultPlayerLayout) =
        launchUpdate { settingsRepository.setDefaultPlayerLayout(layout) }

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

    fun setNavRailSide(side: com.tanos.inami.model.NavRailSide) =
        launchUpdate { settingsRepository.setNavRailSide(side) }

    fun setNavMode(mode: com.tanos.inami.model.NavMode) =
        launchUpdate { settingsRepository.setNavMode(mode) }

    fun setBottomBarStyle(style: com.tanos.inami.model.BottomBarStyle) =
        launchUpdate { settingsRepository.setBottomBarStyle(style) }

    fun setBottomBarLabels(enabled: Boolean) =
        launchUpdate { settingsRepository.setBottomBarLabels(enabled) }

    fun setBottomBarAlbumBackdrop(enabled: Boolean) =
        launchUpdate { settingsRepository.setBottomBarAlbumBackdrop(enabled) }

    fun setMiniPlayerSkipButton(enabled: Boolean) =
        launchUpdate { settingsRepository.setMiniPlayerSkipButton(enabled) }

    fun setMiniPlayerPlayButtonFilled(enabled: Boolean) =
        launchUpdate { settingsRepository.setMiniPlayerPlayButtonFilled(enabled) }

    fun setActivityIndicatorStyle(style: ActivityIndicatorStyle) =
        launchUpdate { settingsRepository.setActivityIndicatorStyle(style) }

    fun setExpressiveVibrationsEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setExpressiveVibrationsEnabled(enabled) }

    fun setReduceMotion(mode: com.tanos.inami.model.ReduceMotion) =
        launchUpdate { settingsRepository.setReduceMotion(mode) }

    /** Persist the enabled tab set in canonical [LibraryTab] order; never lets it go empty. */
    fun setEnabledTabs(tabs: List<LibraryTab>) {
        val ordered = LibraryTab.entries.filter { it in tabs }
        if (ordered.isEmpty()) return
        launchUpdate { settingsRepository.setEnabledTabs(ordered) }
    }

    fun setScrobblingEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setScrobblingEnabled(enabled) }

    fun setReplaceSettingsWithProfile(enabled: Boolean) =
        launchUpdate { settingsRepository.setReplaceSettingsWithProfile(enabled) }



    fun setStreamingEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setStreamingEnabled(enabled) }

    fun setFreshMixSuggestions(enabled: Boolean) = launchUpdate {
        settingsRepository.setFreshMixSuggestions(enabled)
    }

    fun setAutoplaySimilarSongs(enabled: Boolean) = launchUpdate {
        settingsRepository.setAutoplaySimilarSongs(enabled)
        if (!enabled) recommendationRepository.clearSongRadio()
    }

    fun setOfflineMode(enabled: Boolean) = updateNetworking { copy(offlineMode = enabled) }

    fun setLastFmTrackingEnabled(enabled: Boolean) =
        updateNetworking { copy(lastFmTrackingEnabled = enabled) }

    fun setAutomaticCommentFetchEnabled(enabled: Boolean) =
        updateNetworking { copy(automaticCommentFetchEnabled = enabled) }

    fun setCommentProfilePicturesEnabled(enabled: Boolean) =
        updateNetworking { copy(commentProfilePicturesEnabled = enabled) }

    fun setTranslationsEnabled(enabled: Boolean) =
        updateNetworking { copy(translationsEnabled = enabled) }

    fun setSingleTranslationEngine(enabled: Boolean) =
        updateNetworking { copy(singleTranslationEngine = enabled) }

    fun setOnlineSongPreloadingEnabled(enabled: Boolean) =
        updateNetworking { copy(onlineSongPreloadingEnabled = enabled) }

    private fun updateNetworking(transform: NetworkingSettings.() -> NetworkingSettings) =
        launchUpdate { settingsRepository.setNetworking(settings.value.networking.transform()) }

    fun updateStreamingFallbacks(transform: (StreamingFallbackSettings) -> StreamingFallbackSettings) =
        launchUpdate { settingsRepository.updateStreamingFallbacks(transform) }

    fun setLastFmRecommendationImprovementEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setLastFmRecommendationImprovementEnabled(enabled) }

    fun setStrictYouTubeSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setStrictYouTubeSearchEnabled(enabled) }

    fun setEnsureYouTubeMusicResults(enabled: Boolean) =
        launchUpdate { settingsRepository.setEnsureYouTubeMusicResults(enabled) }

    fun setYouTubeMusicLightMetadata(enabled: Boolean) =
        launchUpdate { settingsRepository.setYouTubeMusicLightMetadata(enabled) }

    fun setYouTubeMusicAutoDownloadPlaylists(enabled: Boolean) =
        youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.PLAYLISTS, enabled)

    fun setYouTubeMusicAutoDownloadLiked(enabled: Boolean) =
        youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.LIKED, enabled)

    fun connectYouTubeMusic(cookieText: String) {
        viewModelScope.launch {
            youtubeMusicRepository.connect(cookieText)
                .onSuccess { _userMessage.value = "YouTube Music linked. ${it.playlists.size} playlists loaded." }
                .onFailure { _userMessage.value = it.readableMessage() }
        }
    }

    fun refreshYouTubeMusic() {
        viewModelScope.launch {
            youtubeMusicRepository.refreshLibrary()
                .onSuccess { _userMessage.value = "YouTube Music playlists refreshed." }
                .onFailure { _userMessage.value = it.readableMessage() }
        }
    }

    fun disconnectYouTubeMusic() {
        viewModelScope.launch {
            youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.PLAYLISTS, false)
            youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.LIKED, false)
            youtubeMusicRepository.disconnect()
            _userMessage.value = "YouTube Music disconnected."
        }
    }

    fun startAllYouTubeMusicDownloads() = youtubeMusicAutoDownloader.downloadAllNow()

    fun setNewPipeResolveAmount(amount: Int) =
        launchUpdate { settingsRepository.setNewPipeResolveAmount(amount) }

    fun setYtDlpCustomArguments(arguments: String) =
        launchUpdate { settingsRepository.setYtDlpCustomArguments(arguments) }

    fun setShowExtraSearchInformation(enabled: Boolean) =
        launchUpdate { settingsRepository.setShowExtraSearchInformation(enabled) }

    fun setDeezerArtistSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setDeezerArtistSearchEnabled(enabled) }

    fun setFindMissingAlbumSongs(enabled: Boolean) =
        launchUpdate { settingsRepository.setFindMissingAlbumSongs(enabled) }

    fun setProcessLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setProcessLyrics(enabled) }

    fun setWordSyncedLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setWordSyncedLyrics(enabled) }

    fun setPredictiveWordLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setPredictiveWordLyrics(enabled) }

    fun setSearchByLyricsEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setSearchByLyricsEnabled(enabled) }

    fun setLyricsPreIndexEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLyricsPreIndexEnabled(enabled)
            if (enabled) {
                lyricsIndexController.start(context, rebuild = true)
            } else {
                lyricsIndexController.stop(context)
            }
        }
    }

    fun startIndexing() = lyricsIndexController.start(context, rebuild = true)

    fun pauseIndexing() = lyricsIndexController.pauseIndexing()

    fun resumeIndexing() = lyricsIndexController.resumeIndexing()

    fun cancelIndexing() {
        viewModelScope.launch {
            lyricsIndexController.cancelIndexing(context)
        }
    }

    fun clearLyricsIndex() {
        viewModelScope.launch {
            lyricsIndexController.clearLyricsIndex()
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

    fun setCoverTintedBackgrounds(enabled: Boolean) =
        launchUpdate { settingsRepository.setCoverTintedBackgrounds(enabled) }

    fun setCoverTintedPlayer(enabled: Boolean) =
        launchUpdate { settingsRepository.setCoverTintedPlayer(enabled) }

    fun setAutomaticSleepTimerEnabled(enabled: Boolean) =
        launchUpdate {
            settingsRepository.setAutomaticSleepTimerEnabled(enabled)
            if (enabled) {
                _userMessage.value = "The sleep timer will be toggled back on every day."
            }
        }

    fun setAutomaticSleepTimerSchedule(schedule: AutomaticSleepTimerSchedule) =
        launchUpdate { settingsRepository.setAutomaticSleepTimerSchedule(schedule) }

    fun setAutomaticSleepTimerBedtimeMinutes(minutes: Int) =
        launchUpdate { settingsRepository.setAutomaticSleepTimerBedtimeMinutes(minutes) }

    fun setAutomaticSleepTimerInactivityChecks(checks: Set<AutomaticSleepTimerInactivityCheck>) =
        launchUpdate { settingsRepository.setAutomaticSleepTimerInactivityChecks(checks) }

    fun setGaplessPlaybackEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setGaplessPlaybackEnabled(enabled) }

    fun setSmartShuffleEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setSmartShuffleEnabled(enabled) }

    fun setCrossfadeEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setCrossfadeEnabled(enabled) }

    fun setCrossfadeDurationMs(ms: Int) =
        launchUpdate { settingsRepository.setCrossfadeDurationMs(ms) }

    fun setVolumeNormalizationEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setVolumeNormalizationEnabled(enabled) }

    fun setRecycleBinRetentionDays(days: Int) =
        launchUpdate { settingsRepository.setRecycleBinRetentionDays(days) }

    fun setPlaylistShowCovers(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlaylistShowCovers(enabled) }

    fun setCrossSyncEnabled(enabled: Boolean) = launchUpdate {
        settingsRepository.setCrossSyncEnabled(enabled)
        if (enabled && settings.value.crossSyncProviders.isEmpty()) {
            settingsRepository.setCrossSyncProviders(setOf(SyncProvider.YOUTUBE_MUSIC))
        }
    }

    fun setCrossSyncProviders(providers: Set<SyncProvider>) =
        launchUpdate { settingsRepository.setCrossSyncProviders(providers) }

    fun setCrossSyncStrategy(strategy: CrossSyncStrategy) =
        launchUpdate { settingsRepository.setCrossSyncStrategy(strategy) }

    fun setCrossSyncTrigger(trigger: CrossSyncTrigger) =
        launchUpdate { settingsRepository.setCrossSyncTrigger(trigger) }

    fun setCrossSyncMethod(method: CrossSyncMethod) =
        launchUpdate { settingsRepository.setCrossSyncMethod(method) }

    fun syncNow() {
        if (_crossSyncState.value is CrossSyncUiState.Running) return
        viewModelScope.launch {
            _crossSyncState.value = CrossSyncUiState.Running
            crossSyncRepository.syncYouTubeMusic(settings.value.crossSyncStrategy, settings.value.crossSyncMethod)
                .onSuccess { _crossSyncState.value = CrossSyncUiState.Complete(it) }
                .onFailure { error ->
                    _crossSyncState.value = CrossSyncUiState.Error(
                        error.userMessage ?: "Cross-sync failed.",
                    )
                }
        }
    }

    fun linkPlaylists(
        localPlaylistId: Long,
        remotePlaylistId: String,
        primary: CrossSyncPrimary,
        missingTrackPolicy: CrossSyncMissingTrackPolicy,
    ) {
        viewModelScope.launch {
            runCatching {
                playlistRepository.linkYouTubeMusicPlaylist(
                    localPlaylistId,
                    remotePlaylistId,
                    primary,
                    missingTrackPolicy,
                )
            }.onSuccess {
                syncNow()
            }.onFailure { error ->
                _crossSyncState.value = CrossSyncUiState.Error(
                    error.userMessage ?: "Could not link those playlists.",
                )
            }
        }
    }

    fun unlinkPlaylist(localPlaylistId: Long) {
        viewModelScope.launch {
            playlistRepository.unlinkYouTubeMusicPlaylist(localPlaylistId)
        }
    }

    fun setLyricsSource(source: LyricsSource) =
        launchUpdate { settingsRepository.setLyricsSource(source) }

    fun setLyricsLook(look: LyricsLook) =
        launchUpdate { settingsRepository.setLyricsLook(look) }

    fun updateLyricsStyle(transform: (LyricsStyle) -> LyricsStyle) =
        launchUpdate { settingsRepository.updateLyricsStyle(transform) }

    fun setLyricsLooseFileMatching(enabled: Boolean) =
        launchUpdate { settingsRepository.setLyricsLooseFileMatching(enabled) }

    fun setLyricsTimingOffsetMs(offsetMs: Int) =
        launchUpdate { settingsRepository.setLyricsTimingOffsetMs(offsetMs) }

    fun setPlayerLyricsFontScalePercent(percent: Int) =
        launchUpdate { settingsRepository.setPlayerLyricsFontScalePercent(percent) }

    fun setPlayerOneLineLyricsFontScalePercent(percent: Int) =
        launchUpdate { settingsRepository.setPlayerOneLineLyricsFontScalePercent(percent) }

    fun setPlayerCommentButtonEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerCommentButtonEnabled(enabled) }

    fun setPlayerTopShowBack(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowBack(enabled) }

    fun setPlayerTopShowSongProperties(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowSongProperties(enabled) }

    fun setPlayerTopShowSleepTimer(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowSleepTimer(enabled) }

    fun setPlayerTopShowLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowLyrics(enabled) }

    fun setPlayerTopShowQueue(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayerTopShowQueue(enabled) }

    fun setImproveStreamedAlbumCovers(enabled: Boolean) =
        launchUpdate { settingsRepository.setImproveStreamedAlbumCovers(enabled) }

    fun setAutoEnrichEnabled(enabled: Boolean) =
        launchUpdate {
            settingsRepository.setAutoEnrichEnabled(enabled)
            if (enabled) _showEnrichModal.value = true
        }

    fun setAutoEnrichOnlineOnly(enabled: Boolean) =
        launchUpdate { settingsRepository.setAutoEnrichOnlineOnly(enabled) }

    fun setMetadataEnricherOptions(options: Set<MetadataEnricherOption>) =
        launchUpdate { settingsRepository.setMetadataEnricherOptions(options) }

    fun setMinimalQuickFilterEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setMinimalQuickFilterEnabled(enabled) }

    fun setTranslationProviderEnabled(provider: TranslationProvider, enabled: Boolean) =
        launchUpdate {
            val current = settings.value.translationProvidersEnabled
            settingsRepository.setTranslationProvidersEnabled(
                if (enabled) current + provider else current - provider,
            )
        }

    fun enableMusixmatchTranslationWithLyrics() =
        launchUpdate {
            val current = settings.value
            settingsRepository.setTranslationProvidersEnabled(
                current.translationProvidersEnabled + TranslationProvider.MUSIXMATCH,
            )
            settingsRepository.setMetadataEnricherOptions(
                current.metadataEnricherOptions + MetadataEnricherOption.LYRICS_MUSIXMATCH,
            )
        }

    fun setTranslationProviderOrder(order: List<TranslationProvider>) =
        launchUpdate { settingsRepository.setTranslationProviderOrder(order) }

    fun setTranslationTargetLanguage(code: String) =
        launchUpdate { settingsRepository.setTranslationTargetLanguage(code) }

    fun setAutoTranslateLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setAutoTranslateLyrics(enabled) }

    fun setAutoTranslateComments(enabled: Boolean) =
        launchUpdate { settingsRepository.setAutoTranslateComments(enabled) }

    fun setAutoSaveTranslations(enabled: Boolean) =
        launchUpdate { settingsRepository.setAutoSaveTranslations(enabled) }

    fun setPlayerSwipeMode(mode: PlayerSwipeMode) =
        launchUpdate { settingsRepository.setPlayerSwipeMode(mode) }

    fun setLikeAction(action: com.tanos.inami.model.LikeAction, enabled: Boolean) = launchUpdate {
        val current = settingsRepository.observeSettings().first().likeActions
        settingsRepository.setLikeActions(if (enabled) current + action else current - action)
    }

    fun setActivityIndicatorMutedUntil(untilMs: Long) =
        launchUpdate { settingsRepository.setActivityIndicatorMutedUntil(untilMs) }

    fun setTelemetryEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setTelemetryEnabled(enabled) }

    fun runSetupAgain() = launchUpdate { settingsRepository.setSetupCompleted(false) }

    fun recordSectionOpened(title: String) = telemetryRepository.record("settingsSection", title)

    fun setHideDuplicatesEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setHideDuplicatesEnabled(enabled) }

    fun setDuplicateRules(rules: com.tanos.inami.model.DuplicateRules) =
        launchUpdate { settingsRepository.setDuplicateRules(rules) }

    fun setEnricherBehavior(behavior: com.tanos.inami.model.EnricherBehavior) =
        launchUpdate { settingsRepository.setEnricherBehavior(behavior) }

    fun setSponsorBlock(settings: com.tanos.inami.model.SponsorBlockSettings) =
        launchUpdate { settingsRepository.setSponsorBlock(settings) }

    fun recheckDuplicates() = launchUpdate { libraryRepository.removeDuplicatesNow() }

    val hiddenDuplicateCount: kotlinx.coroutines.flow.StateFlow<Int> = libraryRepository.observeHiddenDuplicateCount()
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), 0)

    fun startBatchTranslation() = translationBatchController.start(context)

    fun setShowTranslateIconOnLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setShowTranslateIconOnLyrics(enabled) }

    fun setCustomMetadataProviders(providers: List<CustomMetadataProvider>) =
        launchUpdate { settingsRepository.setCustomMetadataProviders(providers) }

    fun confirmEnrichment() {
        _showEnrichModal.value = false
        metadataRepository.triggerEnrichment()
    }

    fun applyEnrichedMetadataToFiles() = metadataFileApplyController.start()

    fun startCategoryEnrichment(categories: Set<CustomProviderCategory>) =
        launchUpdate { metadataRepository.startCategoryEnrichment(categories) }

    fun dismissEnrichModal() {
        _showEnrichModal.value = false
    }

    fun exportSyncedLyrics(destinationTreeUri: String) {
        if (_lyricsExportState.value is LyricsExportUiState.Exporting) return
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

    fun setMaxConcurrentDownloads(value: Int) =
        launchUpdate { settingsRepository.setMaxConcurrentDownloads(value) }

    fun setDownloadOnWifiOnly(enabled: Boolean) =
        launchUpdate { settingsRepository.setDownloadOnWifiOnly(enabled) }

    fun setStreamLikeDownloadSource(source: StreamLikeDownloadSource) =
        launchUpdate { settingsRepository.setStreamLikeDownloadSource(source) }

    fun setResolveImportDownloadsEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setResolveImportDownloadsEnabled(enabled) }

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
        if (backupJob?.isActive == true) return
        backupJob = viewModelScope.launch {
            _showBackupSheet.value = false
            // Leaving Settings mid-way must not cut a backup file short.
            val result = withContext(NonCancellable) {
                syncRepository.exportBackup(destDocumentUri = destDocumentUri, selection = selection)
            }
            _userMessage.value = when (result) {
                is InamiResult.Success -> "Library backup exported"
                is InamiResult.Error -> "Export failed: ${result.throwable.userMessage ?: "unknown error"}"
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
                    _userMessage.value = "Cannot inspect backup: ${result.throwable.userMessage ?: "unknown error"}"
                }
                InamiResult.Loading -> Unit
            }
        }
    }

    fun importBackup(srcDocumentUri: String, selection: BackupImportSelection) {
        if (backupJob?.isActive == true) return
        backupJob = viewModelScope.launch {
            _showBackupSheet.value = false
            _backupUiState.value = BackupUiState.Idle
            val result = withContext(NonCancellable) { syncRepository.importBackup(srcDocumentUri, selection) }
            _userMessage.value = when (result) {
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
                is InamiResult.Error -> "Import failed: ${result.throwable.userMessage ?: "unknown error"}"
                InamiResult.Loading -> null
            }
        }
    }

    private inline fun launchUpdate(crossinline block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun Throwable.readableMessage(): String = ProviderDiagnostics.redact(
        message?.takeIf(String::isNotBlank) ?: javaClass.simpleName,
    )
}

private fun LyricsIndexSnapshot.toIndexState(): IndexState = when (status) {
    LyricsIndexStatus.IDLE -> IndexState.Idle
    LyricsIndexStatus.INDEXING -> IndexState.Indexing(
        currentSong = currentSong,
        progress = progress,
        indexedCount = indexedCount,
        totalCount = totalCount,
        estimatedTimeRemainingMs = estimatedTimeRemainingMs,
    )
    LyricsIndexStatus.PAUSED -> IndexState.Paused(
        progress = progress,
        indexedCount = indexedCount,
        totalCount = totalCount,
    )
    LyricsIndexStatus.COMPLETED -> IndexState.Completed(
        indexedCount = indexedCount,
        durationMs = durationMs,
    )
    LyricsIndexStatus.ERROR -> IndexState.Error(error ?: "Lyrics indexing failed")
}

sealed interface BackupUiState {
    data object Idle : BackupUiState
    data object LoadingExport : BackupUiState
    data object LoadingImport : BackupUiState
    data class Export(val catalog: BackupCatalog) : BackupUiState
    data class Import(val uri: String, val preview: BackupPreview) : BackupUiState
}

sealed interface CrossSyncUiState {
    data object Idle : CrossSyncUiState
    data object Running : CrossSyncUiState
    data class Complete(val report: CrossSyncReport) : CrossSyncUiState
    data class Error(val message: String) : CrossSyncUiState
}
