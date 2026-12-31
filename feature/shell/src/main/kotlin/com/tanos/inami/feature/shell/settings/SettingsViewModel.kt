package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.countOf
import com.tanos.inami.data.LyricsExportSummary
import com.tanos.inami.feature.shell.settings.songinfo.songInfoKinds
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.CoverTint
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.PlaylistChangeKind
import com.tanos.inami.data.CrossSyncStatus
import com.tanos.inami.common.userMessage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.AutoDownloadScope
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.data.YouTubeMusicAutoDownloader
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupResult
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ClassicPlayerStyle
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.model.normalized
import kotlinx.coroutines.sync.withLock
import com.tanos.inami.model.withPlayerLook
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.TranslationProvider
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import androidx.lifecycle.SavedStateHandle
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import com.tanos.inami.common.removeIfEmpty
import com.tanos.inami.feature.shell.settings.backup.toKeys
import com.tanos.inami.feature.shell.settings.backup.toExportSelection

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val syncRepository: SyncRepository,
    private val libraryRepository: LibraryRepository,
    private val metadataRepository: MetadataRepository,
    private val accounts: OnlineAccounts,
    private val crossSyncRepository: CrossSyncRepository,
    private val playlistRepository: PlaylistRepository,
    private val lyricsIndexController: LyricsIndexController,
    private val telemetryRepository: TelemetryRepository,
    private val recommendationRepository: RecommendationRepository,
    private val autoPlaylistRepository: AutoPlaylistRepository,
    private val youtubeMusicAutoDownloader: YouTubeMusicAutoDownloader,
    private val downloadFolder: com.tanos.inami.data.DownloadFolderAccess,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private var customAccentJob: Job? = null
    private var backupJob: Job? = null
    private var lyricsExportJob: Job? = null

    val settings: StateFlow<AppSettings> =
        settingsRepository.observeSettings()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = AppSettings(),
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

    private val _showBackupSheet = MutableStateFlow(false)
    val showBackupSheet: StateFlow<Boolean> = _showBackupSheet.asStateFlow()
    private val _backupUiState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()
    val youtubeMusicConnection: StateFlow<YouTubeMusicConnection> = accounts.of(OnlineService.YOUTUBE_MUSIC).connection
    val spotifyConnection: StateFlow<YouTubeMusicConnection> = accounts.of(OnlineService.SPOTIFY).connection
    val downloadFolderProblem = downloadFolder.problem

    fun refreshDownloadFolder() {
        viewModelScope.launch { downloadFolder.check() }
    }

    val youtubeMusicAutoDownloadState: StateFlow<YouTubeMusicAutoDownloadState> = youtubeMusicAutoDownloader.state
    val crossSyncStatus: StateFlow<CrossSyncStatus> = crossSyncRepository.status

    /** Songs per playlist that sync could not settle by itself. */
    val songsNeedingAnswer: StateFlow<Map<Long, Int>> = playlistRepository.observePlaylistChanges()
        .map { changes ->
            changes.filter { change ->
                when (change.kind) {
                    PlaylistChangeKind.UPLOADING -> false
                    PlaylistChangeKind.REMOVING -> change.errorReason != null
                    else -> true
                }
            }.groupingBy { it.playlistId }.eachCount()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val localPlaylists: StateFlow<List<Playlist>> = combine(
        playlistRepository.observePlaylists(),
        autoPlaylistRepository.observeStatus(),
        playlistRepository.observeCrossSyncLinks(),
    ) { playlists, autoStatus, links ->
        val hiddenIds = autoStatus.values.mapNotNullTo(HashSet()) { it.playlistId }
        // Stand-ins of opened online playlists are not the user's own.
        links.filter { it.autoLinked }.mapTo(hiddenIds) { it.localPlaylistId }
        playlists.filterNot { it.isSmart || it.id in hiddenIds }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val crossSyncLinks: StateFlow<List<CrossSyncPlaylistLink>> =
        playlistRepository.observeCrossSyncLinks()
            .map { links -> links.filterNot { it.autoLinked } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { accounts.refreshLibraries() }
        viewModelScope.launch { youtubeMusicAutoDownloader.messages.collect { _userMessage.value = it } }
    }

    fun setThemeMode(mode: ThemeMode) = launchUpdate { settingsRepository.setThemeMode(mode) }

    fun setColorSource(source: ColorSource) = launchUpdate { settingsRepository.setColorSource(source) }

    fun setRestingColorSource(source: ColorSource) = launchUpdate { settingsRepository.setRestingColorSource(source) }

    fun setCoverTint(tint: CoverTint) = launchUpdate { settingsRepository.setCoverTint(tint) }

    fun setThemePreset(id: ThemePresetId) {
        customAccentJob?.cancel()
        launchUpdate { settingsRepository.setAccent(id, seed = null) }
    }

    fun setAmoledDark(enabled: Boolean) =
        launchUpdate { settingsRepository.setAmoledDark(enabled) }

    fun setCustomSeedColor(color: Long?) {
        customAccentJob?.cancel()
        customAccentJob = viewModelScope.launch {
            if (color != null) delay(24)
            settingsRepository.setAccent(preset = null, seed = color)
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

    fun setTabIndicatorStyle(style: TabIndicatorStyle) =
        launchUpdate { settingsRepository.setTabIndicatorStyle(style) }

    fun setNavRailSide(side: com.tanos.inami.model.NavRailSide) =
        launchUpdate { settingsRepository.setNavRailSide(side) }

    fun setSideNavStyle(style: com.tanos.inami.model.SideNavStyle) =
        launchUpdate { settingsRepository.setSideNavStyle(style) }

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

    /** Keeps the tabs in the order given; never lets the row go empty. */
    fun setEnabledTabs(tabs: List<LibraryTab>) {
        val ordered = tabs.distinct()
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

    fun setQueueEnd(choice: QueueEnd) = launchUpdate {
        settingsRepository.setQueueEnd(choice)
        if (choice != QueueEnd.SIMILAR) recommendationRepository.clearSongRadio()
    }

    fun setLastFmTrackingEnabled(enabled: Boolean) =
        updateNetworking { copy(lastFmTrackingEnabled = enabled) }

    fun setTranslationsEnabled(enabled: Boolean) =
        updateNetworking { copy(translationsEnabled = enabled) }

    fun setSingleTranslationEngine(enabled: Boolean) =
        updateNetworking { copy(singleTranslationEngine = enabled) }

    internal fun updateNetworking(transform: NetworkingSettings.() -> NetworkingSettings) =
        launchUpdate { settingsRepository.updateNetworking { it.transform() } }

    fun updateStreamingFallbacks(transform: (StreamingFallbackSettings) -> StreamingFallbackSettings) =
        launchUpdate { settingsRepository.updateStreamingFallbacks(transform) }

    fun setLastFmRecommendationImprovementEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setLastFmRecommendationImprovementEnabled(enabled) }

    fun setStrictYouTubeSearchEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setStrictYouTubeSearchEnabled(enabled) }

    fun setEnsureYouTubeMusicResults(enabled: Boolean) =
        launchUpdate { settingsRepository.setEnsureYouTubeMusicResults(enabled) }

    fun setYouTubeMusicAutoDownloadPlaylists(enabled: Boolean) =
        youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.PLAYLISTS, enabled)

    fun setYouTubeMusicAutoDownloadLiked(enabled: Boolean) =
        youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.LIKED, enabled)

    fun connectAccount(service: OnlineService, cookieText: String) {
        viewModelScope.launch {
            accounts.of(service).connect(cookieText)
                .onSuccess { _userMessage.value = "${service.label} linked. ${countOf(it.playlists.size, "playlist")} loaded." }
                .onFailure { _userMessage.value = it.readableMessage() }
        }
    }

    fun refreshAccount(service: OnlineService) {
        viewModelScope.launch {
            accounts.of(service).refreshLibrary()
                .onSuccess { _userMessage.value = "${service.label} playlists refreshed." }
                .onFailure { _userMessage.value = it.readableMessage() }
        }
    }

    fun disconnectAccount(service: OnlineService) {
        viewModelScope.launch {
            if (service == OnlineService.YOUTUBE_MUSIC) {
                youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.PLAYLISTS, false)
                youtubeMusicAutoDownloader.setEnabled(AutoDownloadScope.LIKED, false)
            }
            accounts.of(service).disconnect()
            _userMessage.value = "${service.label} disconnected."
        }
    }

    fun startAllYouTubeMusicDownloads() = youtubeMusicAutoDownloader.downloadAllNow()

    fun setNewPipeResolveAmount(amount: Int) =
        launchUpdate { settingsRepository.setNewPipeResolveAmount(amount) }

    fun setYtDlpCustomArguments(arguments: String) =
        launchUpdate { settingsRepository.setYtDlpCustomArguments(arguments) }

    fun setShowExtraSearchInformation(enabled: Boolean) =
        launchUpdate { settingsRepository.setShowExtraSearchInformation(enabled) }

    fun setAiMusic(settings: com.tanos.inami.model.AiMusicSettings) =
        launchUpdate { settingsRepository.setAiMusic(settings) }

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

    fun setFastLyricsSearch(enabled: Boolean) = lyricsIndexController.setEnabled(enabled)

    fun startIndexing() = lyricsIndexController.start(context, rebuild = true)

    fun pauseIndexing() = lyricsIndexController.pauseIndexing()

    fun resumeIndexing() = lyricsIndexController.resumeIndexing()

    fun setFloatingLyricsEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setFloatingLyricsEnabled(enabled) }

    fun updateFloatingLyrics(transform: (FloatingLyricsSettings) -> FloatingLyricsSettings) =
        launchUpdate { settingsRepository.updateFloatingLyrics(transform) }

    fun setAutomaticSleepTimer(schedule: AutomaticSleepTimerSchedule?) =
        launchUpdate { settingsRepository.setAutomaticSleepTimer(schedule) }

    fun setAutomaticSleepTimerBedtimeMinutes(minutes: Int) =
        launchUpdate { settingsRepository.setAutomaticSleepTimerBedtimeMinutes(minutes) }

    fun toggleSleepSign(sign: AutomaticSleepTimerInactivityCheck) = launchUpdate { settingsRepository.toggleSleepSign(sign) }

    fun setSongTransition(transition: SongTransition) =
        launchUpdate { settingsRepository.setSongTransition(transition) }

    fun setSmartShuffleEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setSmartShuffleEnabled(enabled) }

    fun setCrossfadeDurationMs(ms: Int) =
        launchUpdate { settingsRepository.setCrossfadeDurationMs(ms) }

    fun setVolumeNormalizationEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setVolumeNormalizationEnabled(enabled) }

    fun setFadeOnPause(enabled: Boolean) =
        launchUpdate { settingsRepository.setFadeOnPause(enabled) }

    fun setPlayOnHeadphones(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayOnHeadphones(enabled) }

    fun setPlayAlongsideApps(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlayAlongsideApps(enabled) }

    fun setSongGapSeconds(seconds: Int) =
        launchUpdate { settingsRepository.setSongGapSeconds(seconds) }

    fun setHideExplicitSongs(enabled: Boolean) =
        launchUpdate { settingsRepository.setHideExplicitSongs(enabled) }

    fun setSongRecognitionConsent(given: Boolean) =
        launchUpdate { settingsRepository.setSongRecognitionConsent(given) }

    fun setSkipSilence(enabled: Boolean) =
        launchUpdate { settingsRepository.setSkipSilence(enabled) }

    fun setRecycleBinRetentionDays(days: Int) =
        launchUpdate { settingsRepository.setRecycleBinRetentionDays(days) }

    fun setPlaylistShowCovers(enabled: Boolean) =
        launchUpdate { settingsRepository.setPlaylistShowCovers(enabled) }

    fun setCrossSyncEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setCrossSyncEnabled(enabled) }

    fun setCrossSyncTrigger(trigger: CrossSyncTrigger) =
        launchUpdate { settingsRepository.setCrossSyncTrigger(trigger) }

    fun syncNow() = crossSyncRepository.syncInBackground()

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

    fun setAutoEnrichOnlineOnly(enabled: Boolean) =
        launchUpdate { settingsRepository.setAutoEnrichOnlineOnly(enabled) }

    fun setMinimalQuickFilterEnabled(enabled: Boolean) =
        launchUpdate { settingsRepository.setMinimalQuickFilterEnabled(enabled) }

    fun setTranslationEngines(used: List<TranslationProvider>) =
        launchUpdate { settingsRepository.setTranslationEngines(used) }

    /** Musixmatch only translates lyrics it delivered itself, so it joins the lyrics sources as well. */
    fun useMusixmatch(used: List<TranslationProvider>) = launchUpdate {
        settingsRepository.setMetadataSources(setOf(MetadataEnricherOption.LYRICS_MUSIXMATCH), true)
        settingsRepository.setTranslationEngines(used)
    }

    fun setTranslationTargetLanguage(code: String) =
        launchUpdate { settingsRepository.setTranslationTargetLanguage(code) }

    fun setAutoTranslateLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setAutoTranslateLyrics(enabled) }

    fun setAutoTranslateComments(enabled: Boolean) =
        launchUpdate { settingsRepository.setAutoTranslateComments(enabled) }

    fun setPlayerSwipeMode(mode: PlayerSwipeMode) =
        launchUpdate { settingsRepository.setPlayerSwipeMode(mode) }

    fun setLikeAction(action: LikeAction, enabled: Boolean) = launchUpdate { settingsRepository.setLikeAction(action, enabled) }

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

    fun setSponsorBlock(settings: com.tanos.inami.model.SponsorBlockSettings) =
        launchUpdate { settingsRepository.setSponsorBlock(settings) }

    fun setShowTranslateIconOnLyrics(enabled: Boolean) =
        launchUpdate { settingsRepository.setShowTranslateIconOnLyrics(enabled) }

    fun setTranslatedLyricsPlace(place: com.tanos.inami.model.TranslatedLyricsPlace) =
        launchUpdate { settingsRepository.setTranslatedLyricsPlace(place) }

    fun setLyricsRomanization(mode: com.tanos.inami.model.LyricsRomanization) =
        launchUpdate { settingsRepository.setLyricsRomanization(mode) }

    /** Everything Google Translate needs to read lyrics out. */
    fun allowGoogleReadings(used: List<TranslationProvider>) = launchUpdate {
        settingsRepository.updateNetworking { it.copy(translationsEnabled = true) }
        settingsRepository.setTranslationEngines((used + TranslationProvider.GOOGLE_GTX).distinct())
    }

    fun exportSyncedLyrics(destinationTreeUri: String) {
        if (_lyricsExportState.value is LyricsExportUiState.Exporting) return
        _lyricsExportState.value = LyricsExportUiState.Exporting
        lyricsExportJob = viewModelScope.launch {
            _lyricsExportState.value = try {
                metadataRepository.exportCachedSyncedLyrics(destinationTreeUri).toUiState()
            } catch (cancelled: CancellationException) {
                _lyricsExportState.value = LyricsExportUiState.Idle
                throw cancelled
            } catch (error: Exception) {
                LyricsExportUiState.Failed("Couldn't save the lyrics. ${error.readableMessage()}")
            }
        }
    }

    fun cancelLyricsExport() {
        lyricsExportJob?.cancel()
    }

    fun setDownloadTreeUri(uri: String) =
        launchUpdate { downloadFolder.choose(uri) }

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

    /** Kept in saved state: the file picker can outlive the screen that opened it, and even the app's process. */
    fun chooseBackupParts(selection: BackupExportSelection) {
        savedState[KEY_BACKUP_PARTS] = ArrayList(selection.toKeys())
    }

    /** Runs what a search result offers. Its page opens as well and shows how it goes. */
    internal fun runSearchAction(action: SettingsSearchAction) {
        when (action) {
            SettingsSearchAction.BACK_UP -> openBackupSheet()
            SettingsSearchAction.ENRICH -> viewModelScope.launch {
                // A new run would replace the one at work, and without sources there is nothing to run.
                val busy = metadataRepository.observeEnrichmentRun().first()?.isActive == true
                if (!busy && settingsRepository.observeSettings().first().songInfoKinds().isNotEmpty()) metadataRepository.enrichMissing()
            }
        }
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

    fun exportBackup(destDocumentUri: String) {
        if (backupJob?.isActive == true) return
        val selection = savedState.get<ArrayList<String>>(KEY_BACKUP_PARTS)?.toSet()?.toExportSelection()
        backupJob = viewModelScope.launch {
            _showBackupSheet.value = false
            if (selection == null) {
                // Never a guess: a backup without the playlists would look like a good one.
                withContext(Dispatchers.IO) { context.contentResolver.removeIfEmpty(Uri.parse(destDocumentUri)) }
                _userMessage.value = "Backup failed: choose again what to back up"
                return@launch
            }
            // Leaving Settings mid-way must not cut a backup file short.
            val result = withContext(NonCancellable) {
                syncRepository.exportBackup(destDocumentUri = destDocumentUri, selection = selection)
            }
            _userMessage.value = when (result) {
                is InamiResult.Success -> "Backup saved"
                is InamiResult.Error -> "Backup failed: ${result.throwable.userMessage ?: "unknown error"}"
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
                    _userMessage.value = "Can't read that backup: ${result.throwable.userMessage ?: "unknown error"}"
                }
                InamiResult.Loading -> Unit
            }
        }
    }

    fun importBackup(srcDocumentUri: String, selection: BackupImportSelection) {
        if (backupJob?.isActive == true) return
        backupJob = viewModelScope.launch {
            _backupUiState.value = BackupUiState.Restoring
            val result = withContext(NonCancellable) { syncRepository.importBackup(srcDocumentUri, selection) }
            when (result) {
                is InamiResult.Success ->
                    // Closing the sheet early means the person is elsewhere by now.
                    if (_backupUiState.value == BackupUiState.Restoring) {
                        _backupUiState.value = BackupUiState.Restored(result.data)
                    } else {
                        _userMessage.value = "Backup restored"
                    }
                is InamiResult.Error -> {
                    dismissBackupSheet()
                    _userMessage.value = "Restore failed: ${result.throwable.userMessage ?: "unknown error"}"
                }
                InamiResult.Loading -> Unit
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

internal fun LyricsExportSummary.toUiState(): LyricsExportUiState = when {
    syncedFound == 0 -> LyricsExportUiState.Failed("No synced lyrics saved yet. Play a few songs with lyrics first.")
    exported == 0 -> LyricsExportUiState.Failed("Inami couldn't write to that folder. Pick another one.")
    else -> LyricsExportUiState.Success(
        listOfNotNull(
            if (exported == 1) "Saved the lyrics of 1 song" else "Saved the lyrics of $exported songs",
            "$skipped left out, another song has the same file name".takeIf { skipped > 0 },
            "$failed couldn't be written".takeIf { failed > 0 },
        ).joinToString(". "),
    )
}

private const val KEY_BACKUP_PARTS = "backupParts"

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
    data object Restoring : BackupUiState
    data class Restored(val result: BackupResult) : BackupUiState
}
