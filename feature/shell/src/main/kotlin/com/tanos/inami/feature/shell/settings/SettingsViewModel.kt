package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.MetadataFileApplyController
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.TranslationBatchController
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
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
import com.tanos.inami.model.CrossfadeCurve
import com.tanos.inami.model.SyncProvider
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.VolumeNormalizationStrength
import com.tanos.inami.model.FloatingLyricAnimation
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.LyricsLook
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
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.LyricsIndexSnapshot
import com.tanos.inami.model.LyricsIndexStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val syncRepository: SyncRepository,
    private val libraryRepository: LibraryRepository,
    private val soulseekRepository: Lazy<SoulseekRepository>,
    private val metadataRepository: MetadataRepository,
    private val metadataFileApplyController: MetadataFileApplyController,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val crossSyncRepository: CrossSyncRepository,
    private val playlistRepository: PlaylistRepository,
    private val soulseekDownloadController: SoulseekDownloadController,
    private val translationBatchController: TranslationBatchController,
    private val lyricsIndexController: LyricsIndexController,
    private val telemetryRepository: TelemetryRepository,
    private val recommendationRepository: RecommendationRepository,
) : ViewModel() {
    private var customAccentJob: Job? = null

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

    private val _soulseekState = MutableStateFlow(SoulseekSettingsUiState())
    val soulseekState: StateFlow<SoulseekSettingsUiState> = _soulseekState.asStateFlow()

    private val _showEnrichModal = MutableStateFlow(false)
    val showEnrichModal: StateFlow<Boolean> = _showEnrichModal.asStateFlow()

    private val _showBackupSheet = MutableStateFlow(false)
    val showBackupSheet: StateFlow<Boolean> = _showBackupSheet.asStateFlow()
    private val _backupUiState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()
    val youtubeMusicConnection: StateFlow<YouTubeMusicConnection> = youtubeMusicRepository.connection
    private val _crossSyncState = MutableStateFlow<CrossSyncUiState>(CrossSyncUiState.Idle)
    val crossSyncState: StateFlow<CrossSyncUiState> = _crossSyncState.asStateFlow()
    val localPlaylists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val crossSyncLinks: StateFlow<List<CrossSyncPlaylistLink>> =
        playlistRepository.observeCrossSyncLinks()
            .map { links -> links.filterNot { it.autoLinked } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _soulseekState.value = _soulseekState.value.copy(
                connectedUsername = soulseekRepository.get().savedUsername()
                    ?.takeIf(String::isNotBlank),
            )
        }
        viewModelScope.launch { youtubeMusicRepository.refreshLibrary() }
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
        }
        if (position == com.tanos.inami.model.PlayerActionPosition.TRANSPORT_START ||
            position == com.tanos.inami.model.PlayerActionPosition.TRANSPORT_END
        ) {
            val current = settings.value
            if (current.playerLikePosition == position && action != com.tanos.inami.model.PlayerCustomAction.LIKE) settingsRepository.setPlayerLikePosition(com.tanos.inami.model.PlayerActionPosition.HIDDEN)
            if (current.playerSleepTimerPosition == position && action != com.tanos.inami.model.PlayerCustomAction.SLEEP_TIMER) settingsRepository.setPlayerSleepTimerPosition(com.tanos.inami.model.PlayerActionPosition.HIDDEN)
            if (current.playerLyricsPosition == position && action != com.tanos.inami.model.PlayerCustomAction.LYRICS) settingsRepository.setPlayerLyricsPosition(com.tanos.inami.model.PlayerActionPosition.HIDDEN)
            if (current.playerQueuePosition == position && action != com.tanos.inami.model.PlayerCustomAction.QUEUE) settingsRepository.setPlayerQueuePosition(com.tanos.inami.model.PlayerActionPosition.HIDDEN)
            if (current.playerShufflePosition == position && action != com.tanos.inami.model.PlayerCustomAction.SHUFFLE) settingsRepository.setPlayerShufflePosition(com.tanos.inami.model.PlayerActionPosition.HIDDEN)
            if (current.playerRepeatPosition == position && action != com.tanos.inami.model.PlayerCustomAction.REPEAT) settingsRepository.setPlayerRepeatPosition(com.tanos.inami.model.PlayerActionPosition.HIDDEN)
            if (current.playerCommentsPosition == position && action != com.tanos.inami.model.PlayerCustomAction.COMMENTS) settingsRepository.setPlayerCommentsPosition(com.tanos.inami.model.PlayerActionPosition.HIDDEN)
        }
        when (action) {
            com.tanos.inami.model.PlayerCustomAction.LIKE -> settingsRepository.setPlayerLikePosition(position)
            com.tanos.inami.model.PlayerCustomAction.SLEEP_TIMER -> settingsRepository.setPlayerSleepTimerPosition(position)
            com.tanos.inami.model.PlayerCustomAction.LYRICS -> settingsRepository.setPlayerLyricsPosition(position)
            com.tanos.inami.model.PlayerCustomAction.QUEUE -> settingsRepository.setPlayerQueuePosition(position)
            com.tanos.inami.model.PlayerCustomAction.SHUFFLE -> settingsRepository.setPlayerShufflePosition(position)
            com.tanos.inami.model.PlayerCustomAction.REPEAT -> settingsRepository.setPlayerRepeatPosition(position)
            com.tanos.inami.model.PlayerCustomAction.COMMENTS -> settingsRepository.setPlayerCommentsPosition(position)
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
    fun setNotificationPlayerActions(actions: List<com.tanos.inami.model.NotificationPlayerAction>) =
        launchUpdate { settingsRepository.setNotificationPlayerActions(actions) }
    fun movePlayerAction(action: com.tanos.inami.model.PlayerCustomAction, direction: Int) = launchUpdate {
        val current = settings.value
        val order = current.playerActionOrder.toMutableList()
        val from = order.indexOf(action)
        if (from < 0) return@launchUpdate
        fun positionOf(candidate: com.tanos.inami.model.PlayerCustomAction) = when (candidate) {
            com.tanos.inami.model.PlayerCustomAction.LIKE -> current.playerLikePosition
            com.tanos.inami.model.PlayerCustomAction.SLEEP_TIMER -> current.playerSleepTimerPosition
            com.tanos.inami.model.PlayerCustomAction.LYRICS -> current.playerLyricsPosition
            com.tanos.inami.model.PlayerCustomAction.QUEUE -> current.playerQueuePosition
            com.tanos.inami.model.PlayerCustomAction.SHUFFLE -> current.playerShufflePosition
            com.tanos.inami.model.PlayerCustomAction.REPEAT -> current.playerRepeatPosition
            com.tanos.inami.model.PlayerCustomAction.COMMENTS -> current.playerCommentsPosition
        }
        val targetPosition = positionOf(action)
        val candidates = order.indices.filter { it != from && positionOf(order[it]) == targetPosition }
        val to = if (direction < 0) candidates.lastOrNull { it < from } else candidates.firstOrNull { it > from }
        if (to != null) {
            val other = order[to]
            order[to] = action
            order[from] = other
            settingsRepository.setPlayerActionOrder(order)
        }
    }
    fun restorePlayerLook(snapshot: AppSettings) = launchUpdate {
        settingsRepository.setDefaultPlayerLayout(snapshot.defaultPlayerLayout)
        settingsRepository.setPlayerTopBarStyle(snapshot.playerTopBarStyle)
        settingsRepository.setPlayerTopShowBack(snapshot.playerTopShowBack)
        settingsRepository.setPlayerTopShowSongProperties(snapshot.playerTopShowSongProperties)
        settingsRepository.setPlayerTopShowSleepTimer(snapshot.playerTopShowSleepTimer)
        settingsRepository.setPlayerTopShowLyrics(snapshot.playerTopShowLyrics)
        settingsRepository.setPlayerTopShowQueue(snapshot.playerTopShowQueue)
        settingsRepository.setPlayerShowShuffle(snapshot.playerShowShuffle)
        settingsRepository.setPlayerShowRepeat(snapshot.playerShowRepeat)
        settingsRepository.setPlayerShowLike(snapshot.playerShowLike)
        settingsRepository.setPlayerShowLyrics(snapshot.playerShowLyrics)
        settingsRepository.setPlayerCommentButtonEnabled(snapshot.playerCommentButtonEnabled)
        settingsRepository.setPlayerBottomPrefAutoArtworkFallback(snapshot.playerBottomPrefAutoArtworkFallback)
        settingsRepository.setPlayerLikePosition(snapshot.playerLikePosition)
        settingsRepository.setPlayerSleepTimerPosition(snapshot.playerSleepTimerPosition)
        settingsRepository.setPlayerLyricsPosition(snapshot.playerLyricsPosition)
        settingsRepository.setPlayerQueuePosition(snapshot.playerQueuePosition)
        settingsRepository.setPlayerShufflePosition(snapshot.playerShufflePosition)
        settingsRepository.setPlayerRepeatPosition(snapshot.playerRepeatPosition)
        settingsRepository.setPlayerCommentsPosition(snapshot.playerCommentsPosition)
        settingsRepository.setPlayerArtworkTapShowsLyrics(snapshot.playerArtworkTapShowsLyrics)
        settingsRepository.setPlayerAlwaysShowLyrics(snapshot.playerAlwaysShowLyrics)
        settingsRepository.setPlayerCenterTrackInfo(snapshot.playerCenterTrackInfo)
        settingsRepository.setPlayerPlayButtonCornerRadiusDp(snapshot.playerPlayButtonCornerRadiusDp)
        settingsRepository.setPlayerShowSectionSeparator(snapshot.playerShowSectionSeparator)
        settingsRepository.setPlayerActionOrder(snapshot.playerActionOrder)
    }
    fun setSamsungShrinkCoverOnPause(enabled: Boolean) =
        launchUpdate { settingsRepository.setSamsungShrinkCoverOnPause(enabled) }

    fun setAppFont(font: AppFont) = launchUpdate { settingsRepository.setAppFont(font) }
    fun setProgressBarStyle(style: ProgressBarStyle) =
        launchUpdate { settingsRepository.setProgressBarStyle(style) }
    fun setProgressBarStateStyles(styles: ProgressBarStateStyles) =
        launchUpdate { settingsRepository.setProgressBarStateStyles(styles) }
    fun setDefaultPlayerLayout(layout: DefaultPlayerLayout) =
        launchUpdate { settingsRepository.setDefaultPlayerLayout(layout) }

    fun applyPlayerCustomization(
        layout: DefaultPlayerLayout,
        options: PlayerPreviewOptions,
    ) = launchUpdate {
        settingsRepository.setUiPreset(UiPreset.DEFAULT)
        settingsRepository.setPlayerActionOrder(com.tanos.inami.model.PlayerCustomAction.entries)
        when (layout) {
            DefaultPlayerLayout.CLASSIC -> {
                settingsRepository.setDefaultPlayerLayout(DefaultPlayerLayout.CLASSIC)
                settingsRepository.setProgressBarStyle(ProgressBarStyle.CAPSULE)
                settingsRepository.setFluidProgressEnabled(true)
                settingsRepository.setPlayerTopBarStyle(com.tanos.inami.model.PlayerTopBarStyle.ACTIONS)
                settingsRepository.setPlayerLikePosition(com.tanos.inami.model.PlayerActionPosition.TRACK_INFO)
                settingsRepository.setPlayerSleepTimerPosition(com.tanos.inami.model.PlayerActionPosition.TOP_BAR)
                settingsRepository.setPlayerLyricsPosition(com.tanos.inami.model.PlayerActionPosition.TOP_BAR)
                settingsRepository.setPlayerQueuePosition(com.tanos.inami.model.PlayerActionPosition.TOP_BAR)
                settingsRepository.setPlayerShufflePosition(com.tanos.inami.model.PlayerActionPosition.TRANSPORT_START)
                settingsRepository.setPlayerRepeatPosition(com.tanos.inami.model.PlayerActionPosition.TRANSPORT_END)
                settingsRepository.setPlayerCommentsPosition(if (options.showComments) com.tanos.inami.model.PlayerActionPosition.TRACK_INFO else com.tanos.inami.model.PlayerActionPosition.HIDDEN)
                settingsRepository.setPlayerCenterTrackInfo(false)
                settingsRepository.setPlayerPlayButtonCornerRadiusDp(36)
            }
            DefaultPlayerLayout.BOTTOM_PREF -> {
                settingsRepository.setDefaultPlayerLayout(DefaultPlayerLayout.BOTTOM_PREF)
                settingsRepository.setProgressBarStyle(ProgressBarStyle.SPLIT_MARKER)
                settingsRepository.setFluidProgressEnabled(false)
                settingsRepository.setPlayerTopBarStyle(com.tanos.inami.model.PlayerTopBarStyle.ACTIONS)
                settingsRepository.setPlayerLikePosition(com.tanos.inami.model.PlayerActionPosition.TRANSPORT_START)
                settingsRepository.setPlayerSleepTimerPosition(com.tanos.inami.model.PlayerActionPosition.BOTTOM)
                settingsRepository.setPlayerLyricsPosition(com.tanos.inami.model.PlayerActionPosition.BOTTOM)
                settingsRepository.setPlayerQueuePosition(com.tanos.inami.model.PlayerActionPosition.BOTTOM)
                settingsRepository.setPlayerShufflePosition(com.tanos.inami.model.PlayerActionPosition.BOTTOM)
                settingsRepository.setPlayerRepeatPosition(com.tanos.inami.model.PlayerActionPosition.TRANSPORT_END)
                settingsRepository.setPlayerCommentsPosition(if (options.showComments) com.tanos.inami.model.PlayerActionPosition.BOTTOM else com.tanos.inami.model.PlayerActionPosition.HIDDEN)
                settingsRepository.setPlayerCenterTrackInfo(true)
                settingsRepository.setPlayerPlayButtonCornerRadiusDp(20)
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

    fun setExpressiveVibrationsEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setExpressiveVibrationsEnabled(enabled) }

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

    fun setSoulseekSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setSoulseekSearchEnabled(enabled) }

    fun setSoundCloudSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setSoundCloudSearchEnabled(enabled) }

    fun setStreamingEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setStreamingEnabled(enabled) }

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

    fun setLastFmRecommendationImprovementEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setLastFmRecommendationImprovementEnabled(enabled) }

    fun setStrictYouTubeSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setStrictYouTubeSearchEnabled(enabled) }

    fun setEnsureYouTubeMusicResults(enabled: Boolean) =
        launchUpdate { settingsRepository.setEnsureYouTubeMusicResults(enabled) }

    fun setYouTubeMusicLightMetadata(enabled: Boolean) =
        launchUpdate { settingsRepository.setYouTubeMusicLightMetadata(enabled) }

    fun setYouTubeMusicAutoDownloadPlaylists(enabled: Boolean) = launchUpdate {
        settingsRepository.setYouTubeMusicAutoDownloadPlaylists(enabled)
        if (enabled) startYouTubeMusicDownloads(playlists = true, liked = false)
    }

    fun setYouTubeMusicAutoDownloadLiked(enabled: Boolean) = launchUpdate {
        settingsRepository.setYouTubeMusicAutoDownloadLiked(enabled)
        if (enabled) startYouTubeMusicDownloads(playlists = false, liked = true)
    }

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
            youtubeMusicRepository.disconnect()
            settingsRepository.setYouTubeMusicAutoDownloadPlaylists(false)
            settingsRepository.setYouTubeMusicAutoDownloadLiked(false)
            _userMessage.value = "YouTube Music disconnected."
        }
    }

    fun exportYouTubeMusicDiagnostics(documentUri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val report = youtubeMusicRepository.diagnosticReport()
                context.contentResolver.openOutputStream(Uri.parse(documentUri), "wt")
                    ?.bufferedWriter()?.use { it.write(report) }
                    ?: error("The selected file could not be opened.")
            }.onSuccess {
                _userMessage.value = "Safe YouTube Music diagnostics exported. Cookie values were not included."
            }.onFailure {
                _userMessage.value = "Could not export diagnostics: ${it.readableMessage()}"
            }
        }
    }

    fun startAllYouTubeMusicDownloads() {
        viewModelScope.launch {
            val current = settings.value
            val selectedAny = current.youtubeMusicAutoDownloadPlaylists || current.youtubeMusicAutoDownloadLiked
            startYouTubeMusicDownloads(
                playlists = current.youtubeMusicAutoDownloadPlaylists || !selectedAny,
                liked = current.youtubeMusicAutoDownloadLiked || !selectedAny,
            )
        }
    }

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

    fun loginSoulseek(username: String, password: String) {
        if (username.isBlank() || password.isEmpty()) {
            _soulseekState.value = _soulseekState.value.copy(status = "Enter a username and password.")
            return
        }
        viewModelScope.launch {
            _soulseekState.value = _soulseekState.value.copy(isLoggingIn = true, status = null)
            runCatching { soulseekRepository.get().login(username, password) }
                .onSuccess { result ->
                    val connectedUsername = result.username.ifBlank { username.trim() }
                    settingsRepository.setSoulseekUsername(connectedUsername)
                    _soulseekState.value = _soulseekState.value.copy(
                        isLoggingIn = false,
                        connectedUsername = connectedUsername,
                        status = null,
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

    fun logoutSoulseek() {
        viewModelScope.launch {
            runCatching {
                soulseekRepository.get().logout()
                settingsRepository.setSoulseekUsername("")
            }.onSuccess {
                _soulseekState.value = SoulseekSettingsUiState()
            }.onFailure { error ->
                _soulseekState.value = _soulseekState.value.copy(
                    status = "Sign out failed: ${error.readableMessage()}",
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

    fun setCrossfadeCurve(curve: CrossfadeCurve) =
        launchUpdate { settingsRepository.setCrossfadeCurve(curve) }

    fun setCustomCrossfadeCurveStrength(strength: Float) =
        launchUpdate { settingsRepository.setCustomCrossfadeCurveStrength(strength) }

    fun setVolumeNormalizationEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setVolumeNormalizationEnabled(enabled) }

    fun setVolumeNormalizationStrength(strength: VolumeNormalizationStrength) =
        launchUpdate { settingsRepository.setVolumeNormalizationStrength(strength) }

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

    fun setCrossSyncMainSource(provider: SyncProvider) =
        launchUpdate { settingsRepository.setCrossSyncMainSource(provider) }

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

    fun setPlayerLyricsFontScalePercent(percent: Int) =
        launchUpdate { settingsRepository.setPlayerLyricsFontScalePercent(percent) }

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

    /** Musixmatch translations need the enricher's Musixmatch lyric fetching too. */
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

    fun setTelemetryEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setTelemetryEnabled(enabled) }

    /** "Most opened settings section" counter. */
    fun recordSectionOpened(title: String) = telemetryRepository.record("settingsSection", title)

    /** Toggle ON hides duplicates right away; OFF restores everything the pass hid. */
    fun setHideDuplicatesEnabled(enabled: Boolean) =
        launchUpdate {
            settingsRepository.setHideDuplicatesEnabled(enabled)
            if (enabled) libraryRepository.removeDuplicatesNow() else libraryRepository.unhideDuplicates()
        }

    /** Kicks off the "save all song translations now" batch worker. */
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
        viewModelScope.launch {
            _showBackupSheet.value = false
            _userMessage.value = when (
                val result = syncRepository.exportBackup(
                    destDocumentUri = destDocumentUri,
                    selection = selection,
                )
            ) {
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
                is InamiResult.Error -> "Import failed: ${result.throwable.userMessage ?: "unknown error"}"
                InamiResult.Loading -> null
            }
        }
    }


    private inline fun launchUpdate(crossinline block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private suspend fun startYouTubeMusicDownloads(playlists: Boolean, liked: Boolean) {
        val current = settingsRepository.observeSettings().first()
        if (current.downloadTreeUri.isNullOrBlank()) {
            _userMessage.value = "Choose a download folder before starting YouTube Music downloads."
            return
        }
        val library = youtubeMusicRepository.refreshLibrary().getOrElse {
            _userMessage.value = it.readableMessage()
            return
        }
        val selected = library.playlists.filter {
            (it.isLikedSongs && liked) || (!it.isLikedSongs && playlists)
        }
        _userMessage.value = "Preparing ${selected.size} playlists for download and local rewiring."
        val linksByRemoteId = playlistRepository.crossSyncLinks().associateBy { it.remotePlaylistId }
        var queued = 0
        var matched = 0
        var failed = 0
        selected.forEach { playlist ->
            val existing = linksByRemoteId[playlist.id]
            val localPlaylistId = existing?.localPlaylistId ?: playlistRepository.createPlaylist(playlist.title)
            playlistRepository.linkYouTubeMusicPlaylist(
                localPlaylistId = localPlaylistId,
                remotePlaylistId = playlist.id,
                primary = CrossSyncPrimary.YOUTUBE_MUSIC,
                missingTrackPolicy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD,
                autoLinked = false,
            )
            playlistRepository.setPlaylistCover(localPlaylistId, playlist.thumbnailUrl)
            crossSyncRepository.syncYouTubeMusicPlaylist(
                localPlaylistId = localPlaylistId,
                strategy = current.crossSyncStrategy,
                method = current.crossSyncMethod,
            ).onSuccess { report ->
                queued += report.downloadsQueued
                matched += report.tracksMatched
            }.onFailure {
                failed++
            }
        }
        _userMessage.value = buildString {
            append("Queued $queued downloads; $matched existing local tracks rewired.")
            if (failed > 0) append(" $failed playlists failed.")
        }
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

sealed interface CrossSyncUiState {
    data object Idle : CrossSyncUiState
    data object Running : CrossSyncUiState
    data class Complete(val report: CrossSyncReport) : CrossSyncUiState
    data class Error(val message: String) : CrossSyncUiState
}

data class SoulseekSettingsUiState(
    val connectedUsername: String? = null,
    val isLoggingIn: Boolean = false,
    val status: String? = null,
)
