package com.tanos.inami.feature.library.playlist

import com.tanos.inami.feature.library.browse.namedLike
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.service
import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.SpotifyTrackMatcher
import com.tanos.inami.model.CrossSyncTrigger
import kotlinx.coroutines.CoroutineDispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MissingSongRecovery
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.DownloadState
import com.tanos.inami.data.PlaylistResolveController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.ResolveLogEntry
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SpotifyPlaylistSource
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.OnlineRowPurpose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.data.PlaylistSortStore
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.SpotifyPlaylistLink
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.CrossSyncRetry
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import kotlinx.coroutines.flow.first
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.PlaylistChange
import com.tanos.inami.data.PlaylistOfflineController
import com.tanos.inami.data.PlaylistOnlineRow
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.tanos.inami.data.SongSearchUnavailableException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import com.tanos.inami.common.ApplicationScope
import kotlinx.coroutines.coroutineScope


@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val playerController: PlayerController,
    settingsRepository: SettingsRepository,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val accounts: OnlineAccounts,
    private val spotifyPlaylistSource: SpotifyPlaylistSource,
    private val streamingRepository: StreamingRepository,
    private val musicRepository: MusicRepository,
    private val downloadRepository: DownloadRepository,
    private val crossSyncTrackDownloader: CrossSyncTrackDownloader,
    private val crossSyncRepository: CrossSyncRepository,
    private val offlineController: PlaylistOfflineController,
    @param:Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    private val resolveController: PlaylistResolveController,
    private val libraryRepository: LibraryRepository,
    private val missingSongRecovery: MissingSongRecovery,
    private val autoPlaylistRepository: com.tanos.inami.data.AutoPlaylistRepository,
    soundPlaylistRepository: com.tanos.inami.data.SoundPlaylistRepository,
    private val recommendationRepository: RecommendationRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val playlistSorts: PlaylistSortStore,
    private val playlistEdits: PlaylistEditSignals = PlaylistEditSignals(),
) : ViewModel() {

    private val autoPlaylistStatus: StateFlow<Map<com.tanos.inami.model.AutoPlaylistKind, com.tanos.inami.data.AutoPlaylistStatus>> =
        autoPlaylistRepository.observeStatus()
            .catch { emit(emptyMap()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Playlists the app keeps up to date by itself, marked with a sparkle in the list. */
    val autoPlaylistIds: StateFlow<Set<Long>> = combine(
        autoPlaylistStatus,
        soundPlaylistRepository.observePlaylists().catch { emit(com.tanos.inami.data.SoundPlaylistsStatus()) },
    ) { status, sound ->
        buildSet {
            status.values.forEach { auto -> auto.playlistId?.let(::add) }
            sound.playlists.forEach { add(it.playlistId) }
        }
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** All-time plays per row of the open playlist when it is On repeat lately; empty otherwise. */
    fun autoPlaylistPlayCounts(playlistId: Long): kotlinx.coroutines.flow.Flow<Map<String, Int>> = autoPlaylistStatus
        .map { status ->
            status[com.tanos.inami.model.AutoPlaylistKind.ON_REPEAT]
                ?.takeIf { it.playlistId == playlistId }
                ?.playCounts
                .orEmpty()
        }
        .distinctUntilChanged()

    val playbackState = playerController.state
    val settings: StateFlow<AppSettings> = settingsRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val youtubeMusicConnection: StateFlow<YouTubeMusicConnection> =
        combine(accounts.connections, settings) { connections, current ->
            if (current.streamingEnabled) connections.merged() else YouTubeMusicConnection.Disconnected
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouTubeMusicConnection.Disconnected)

    /** Playlist links to import are YouTube's, so only that account counts for them. */
    val youtubeMusicLoggedIn: StateFlow<Boolean> = youtubeMusicRepository.connection
        .map { it is YouTubeMusicConnection.Connected }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val playlists: StateFlow<UiState<List<Playlist>>> =
        playlistRepository.observePlaylists()
            .map { it.toUiState() }
            .catch { emit(UiState.Error(it.userMessage ?: "Failed to load playlists")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    val crossSyncLinks: StateFlow<List<CrossSyncPlaylistLink>> =
        playlistRepository.observeCrossSyncLinks()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val onlineCopies: StateFlow<Map<Long, String>> =
        playlistRepository.observeOnlineCopies()
            .catch { emit(emptyMap()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _onlineChoice = MutableStateFlow(OnlinePlaylistChoiceUi())
    val onlineChoice: StateFlow<OnlinePlaylistChoiceUi> = _onlineChoice.asStateFlow()

    private val _detail = MutableStateFlow(PlaylistDetailState())
    val detail: StateFlow<PlaylistDetailState> = _detail.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One-line problems for the screen on top; download results show app-wide. */
    val notices: Flow<String> = _notices

    private val _recommendations = MutableStateFlow(PlaylistRecommendationsUi())
    val recommendations: StateFlow<PlaylistRecommendationsUi> = _recommendations.asStateFlow()

    private val _importState = MutableStateFlow<PlaylistImportState>(PlaylistImportState.Idle)
    val importState: StateFlow<PlaylistImportState> = _importState.asStateFlow()

    private val _bulkImportItems = MutableStateFlow<List<BulkPlaylistImportItem>>(emptyList())
    val bulkImportItems: StateFlow<List<BulkPlaylistImportItem>> = _bulkImportItems.asStateFlow()

    private val _spotifyOpen = MutableStateFlow(SpotifyPlaylistOpenState())
    val spotifyOpen: StateFlow<SpotifyPlaylistOpenState> = _spotifyOpen.asStateFlow()
    private var spotifyOpenJob: Job? = null
    private val spotifyRefreshes = mutableSetOf<String>()

    private val _youtubeMusicDetail = MutableStateFlow(YouTubeMusicPlaylistDetailState())
    val youtubeMusicDetail: StateFlow<YouTubeMusicPlaylistDetailState> =
        combine(_youtubeMusicDetail, settings.map { it.minimalQuickFilterEnabled }.distinctUntilChanged()) { detail, minimal ->
            if (minimal) detail.copy(tracks = detail.tracks.mapNotNull { it.applyMinimalQuickFilter(true) }) else detail
        }.stateIn(viewModelScope, SharingStarted.Eagerly, YouTubeMusicPlaylistDetailState())

    private val linkedPlaylistRefreshes = mutableSetOf<Long>()
    private val linkedOnlineRefreshStarted = AtomicBoolean(false)
    private val openOnlineLock = Mutex()
    private var bulkImportJob: Job? = null
    private var detailPlaylistJob: Job? = null
    private var detailTracksJob: Job? = null
    private var detailOnlineJob: Job? = null
    private var detailAvailabilityJob: Job? = null
    private var detailSpotifyJob: Job? = null
    private var recommendationJob: Job? = null
    private var recommendationPlaylistId: Long? = null
    private var recommendationRound = 0
    private val shownRecommendationIds = mutableSetOf<String>()
    private val streamPrefetches = mutableSetOf<String>()
    private val newPipeOnlyResolves = mutableSetOf<String>()
    private val prefetchJobs = mutableListOf<Job>()
    private val activeResolves = mutableMapOf<String, Deferred<InamiResult<MediaItemSpec>>>()

    /** Null until the stored settings are read, so the rail never mistakes the default "streaming off" for the real one. */
    private var railStreamingEnabled: Boolean? = null

    init {
        viewModelScope.launch {
            settingsRepository.observeSettings().map { it.streamingEnabled }.distinctUntilChanged().collect { enabled ->
                railStreamingEnabled = enabled
                loadRecommendations()
            }
        }
        viewModelScope.launch { accounts.refreshLibraries() }
        viewModelScope.launch {
            playlistEdits.onlineChanged.collect { remoteId ->
                val open = _youtubeMusicDetail.value.playlist?.id ?: return@collect
                if (open.removePrefix("VL") == remoteId.removePrefix("VL")) refreshYouTubeMusicPlaylist()
            }
        }
    }

    fun resetOnlineChoice() = _onlineChoice.update { if (it.running == null) OnlinePlaylistChoiceUi() else it }

    fun decideOnlinePlaylist(
        playlist: YouTubeMusicPlaylist,
        decision: OnlinePlaylistDecision,
        onDecided: (localPlaylistId: Long) -> Unit,
    ) {
        if (_onlineChoice.value.running != null) return
        _onlineChoice.value = OnlinePlaylistChoiceUi(running = decision)
        viewModelScope.launch {
            val result = when (decision) {
                OnlinePlaylistDecision.SYNC -> offlineController.keepSynced(playlist)
                OnlinePlaylistDecision.COPY -> offlineController.makeLocalCopy(playlist)
            }
            _onlineChoice.value = OnlinePlaylistChoiceUi(
                error = result.exceptionOrNull()?.let { it.userMessage ?: "Couldn't load this playlist from ${playlist.service.label}. Try again." },
            )
            result.onSuccess(onDecided)
        }
    }

    fun refreshYouTubeMusic(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            accounts.refreshLibraries()
            onComplete()
        }
    }

    fun refreshPlaylists(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                coroutineScope {
                    launch { accounts.refreshLibraries() }
                    launch { libraryRepository.rescan() }
                    launch { if (settings.value.streamingEnabled) refreshLinkedOnlinePlaylists(asked = true) }
                }
            } finally {
                onComplete()
            }
        }
    }

    fun refreshLinkedOnlinePlaylistsOnce() {
        if (linkedOnlineRefreshStarted.get()) return
        viewModelScope.launch {
            // Data saver may hold this back; it then runs once that ends, while this screen lives.
            settings.first { it.networking.syncsByItself }.takeIf { it.streamingEnabled } ?: return@launch
            if (!linkedOnlineRefreshStarted.compareAndSet(false, true)) return@launch
            refreshLinkedOnlinePlaylists(asked = false)
        }
    }

    private suspend fun refreshLinkedOnlinePlaylists(asked: Boolean) {
        val links = playlistRepository.crossSyncLinks()
        val current = settings.value
        val syncs = current.crossSyncEnabled && (asked || current.crossSyncTrigger != CrossSyncTrigger.MANUAL)
        if (syncs && links.any { !it.autoLinked }) {
            if (asked) crossSyncRepository.syncYouTubeMusic() else crossSyncRepository.syncInBackground()
        }
        links.filter { it.autoLinked || !syncs }.forEach { link ->
            syncYouTubeMusicPlaylistItems(
                playlistId = link.localPlaylistId,
                remotePlaylistId = link.remotePlaylistId,
                firstLoad = link.lastSyncedAtSec == null,
                preferCache = link.autoLinked,
                prefetch = false,
            )
        }
    }

    fun refreshDetail(playlistId: Long) {
        if (_detail.value.playlistId != playlistId || _detail.value.refreshing) return
        updateDetailIfCurrent(playlistId) { it.copy(refreshing = true) }
        viewModelScope.launch {
            try {
                coroutineScope {
                    launch { libraryRepository.rescan() }
                    autoPlaylistRepository.kindFor(playlistId)?.let { kind ->
                        launch { autoPlaylistRepository.refresh(setOf(kind), redraw = true) }
                    }
                    _detail.value.spotifyLink?.let { spotify ->
                        launch { refreshSpotifyPlaylist(spotify.spotifyPlaylistId) }
                    }
                    val link = playlistRepository.crossSyncLinks().firstOrNull { it.localPlaylistId == playlistId }
                    if (link != null && !link.autoLinked) {
                        launch {
                            crossSyncRepository.syncYouTubeMusicPlaylist(playlistId).onFailure { error ->
                                _notices.tryEmit(error.userMessage ?: "Couldn't sync this playlist.")
                            }
                        }
                    } else if (link != null) {
                        launch {
                            syncYouTubeMusicPlaylistItems(
                                playlistId = playlistId,
                                remotePlaylistId = link.remotePlaylistId,
                                firstLoad = link.lastSyncedAtSec == null,
                                preferCache = false,
                            )
                        }
                    }
                }
            } finally {
                updateDetailIfCurrent(playlistId) { it.copy(refreshing = false) }
                refreshPlaylistRecommendations()
            }
        }
    }

    fun refreshYouTubeMusicPlaylist() {
        val state = _youtubeMusicDetail.value
        val playlist = state.playlist ?: return
        if (state.refreshing || state.loading) return
        _youtubeMusicDetail.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            try {
                accounts.ofPlaylist(playlist.id).playlistMetadata(playlist.id).onSuccess { resolved ->
                    _youtubeMusicDetail.update { current ->
                        if (current.playlist?.id != playlist.id) current
                        else current.copy(playlist = playlist.withDetailsOf(resolved))
                    }
                }
                accounts.ofPlaylist(playlist.id).currentPlaylistTracks(playlist.id)
                    .map { displayRows(it) }
                    .onSuccess { tracks ->
                        _youtubeMusicDetail.update { current ->
                            if (current.playlist?.id != playlist.id) current
                            else current.copy(tracks = tracks, error = null)
                        }
                        prefetchStreamingTracks(tracks)
                    }
                    .onFailure { error ->
                        _youtubeMusicDetail.update { current ->
                            if (current.playlist?.id != playlist.id) current
                            else current.copy(error = error.userMessage ?: "Could not refresh this playlist.")
                        }
                    }
            } finally {
                _youtubeMusicDetail.update { current ->
                    if (current.playlist?.id != playlist.id) current else current.copy(refreshing = false)
                }
            }
        }
    }

    fun recoverMissingSong(song: Song) = missingSongRecovery.recover(song)

    fun addMissingSongAsOnlineEntry(song: Song) {
        val playlistId = _detail.value.playlistId ?: return
        missingSongRecovery.addAsOnlineEntry(playlistId, song)
    }

    fun dismissMissingSongRecovery(songId: Long) = missingSongRecovery.dismiss(songId)

    val resolveLogs: StateFlow<List<ResolveLogEntry>> get() = resolveController.logs

    fun startResolveNotFound(playlistId: Long, log: PlaylistImportLog) {
        resolveController.start(playlistId, log.notFound)
    }

    fun openYouTubeMusicPlaylistById(id: String, title: String, thumbnailUrl: String?, trackCount: Int?) {
        if (_youtubeMusicDetail.value.playlist?.id == id && _youtubeMusicDetail.value.tracks.isNotEmpty()) return
        openYouTubeMusicPlaylist(
            YouTubeMusicPlaylist(id = id, title = title, trackCount = trackCount, thumbnailUrl = thumbnailUrl),
        )
    }

    fun openYouTubeMusicPlaylist(playlist: YouTubeMusicPlaylist) {
        cancelPrefetches()
        _youtubeMusicDetail.value = YouTubeMusicPlaylistDetailState(playlist = playlist, loading = true)
        // Another playlist can open before this one has loaded; its page must not get these songs.
        fun updateIfOpen(change: (YouTubeMusicPlaylistDetailState) -> YouTubeMusicPlaylistDetailState) =
            _youtubeMusicDetail.update { if (it.playlist?.id == playlist.id) change(it) else it }
        viewModelScope.launch {
            val isAccountLibraryPlaylist =
                accounts.current.playlists.any { it.id.removePrefix("VL") == playlist.id.removePrefix("VL") }
            val existingLink = playlistRepository.crossSyncLinks()
                .firstOrNull { it.remotePlaylistId.removePrefix("VL") == playlist.id.removePrefix("VL") }
            val localPlaylistId = existingLink?.takeUnless { it.autoLinked }?.localPlaylistId
            updateIfOpen { it.copy(isAccountLibraryPlaylist = isAccountLibraryPlaylist, libraryPlaylistId = localPlaylistId) }
            accounts.ofPlaylist(playlist.id).playlistMetadata(playlist.id)
                .onSuccess { resolvedPlaylist ->
                    updateIfOpen { it.copy(playlist = playlist.withDetailsOf(resolvedPlaylist)) }
                }
            accounts.ofPlaylist(playlist.id).playlistTracks(playlist.id)
                .onSuccess { tracks ->
                    // Sync bookkeeping keeps the provider's own rows; only what the screen shows is cleaned.
                    val shown = displayRows(tracks)
                    updateIfOpen { it.copy(tracks = shown, loading = false, error = null) }
                    if (_youtubeMusicDetail.value.playlist?.id == playlist.id) prefetchStreamingTracks(shown)
                    if (existingLink != null) {
                        runCatching {
                            val syncedAtSec = Instant.now().epochSecond
                            playlistRepository.recordYouTubeMusicRemoteItems(
                                remotePlaylistId = existingLink.remotePlaylistId,
                                tracks = tracks,
                                firstLoad = existingLink.lastSyncedAtSec == null,
                                loadedAtSec = syncedAtSec,
                            )
                            playlistRepository.markYouTubeMusicPlaylistSynced(
                                existingLink.localPlaylistId,
                                syncedAtSec,
                            )
                        }
                    }
                }
                .onFailure { error ->
                    updateIfOpen { it.copy(loading = false, error = error.userMessage ?: "Could not load this playlist.") }
                }
        }
    }

    fun toggleYouTubeMusicPlaylistLibrary() {
        val state = _youtubeMusicDetail.value
        val playlist = state.playlist ?: return
        if (state.isAccountLibraryPlaylist || state.libraryUpdating) return
        _youtubeMusicDetail.value = state.copy(libraryUpdating = true, error = null)
        viewModelScope.launch {
            runCatching {
                state.libraryPlaylistId?.let { localPlaylistId ->
                    discardLocalPlaylist(localPlaylistId)
                    return@runCatching null
                }

                // Downloading a song of this playlist may have left a hidden copy; saving it turns that copy visible.
                val hidden = playlistRepository.crossSyncLinks()
                    .firstOrNull { it.remotePlaylistId.removePrefix("VL") == playlist.id.removePrefix("VL") }
                val localPlaylistId = hidden?.localPlaylistId ?: playlistRepository.createPlaylist(playlist.title)
                runCatching {
                    playlistRepository.linkYouTubeMusicPlaylist(
                        localPlaylistId = localPlaylistId,
                        remotePlaylistId = playlist.id,
                        missingTrackPolicy = hidden?.missingTrackPolicy ?: CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                        autoLinked = false,
                        followOnly = true,
                        fromYouTubeMusic = true,
                    )
                    // No playlist art: leave the cover empty so it follows the linked songs as they change.
                    playlistRepository.setPlaylistCover(localPlaylistId, playlist.thumbnailUrl)
                }.onFailure {
                    if (hidden == null) playlistRepository.deletePlaylist(localPlaylistId)
                }.getOrThrow()
                if (hidden != null) return@runCatching localPlaylistId
                val syncedAtSec = Instant.now().epochSecond
                runCatching {
                    playlistRepository.recordYouTubeMusicRemoteItems(
                        remotePlaylistId = playlist.id,
                        tracks = state.tracks,
                        firstLoad = true,
                        loadedAtSec = syncedAtSec,
                    )
                    playlistRepository.markYouTubeMusicPlaylistSynced(localPlaylistId, syncedAtSec)
                }
                localPlaylistId
            }.onSuccess { localPlaylistId ->
                if (_youtubeMusicDetail.value.playlist?.id == playlist.id) {
                    _youtubeMusicDetail.value = _youtubeMusicDetail.value.copy(
                        libraryPlaylistId = localPlaylistId,
                        libraryUpdating = false,
                    )
                }
            }.onFailure { error ->
                if (_youtubeMusicDetail.value.playlist?.id == playlist.id) {
                    _youtubeMusicDetail.value = _youtubeMusicDetail.value.copy(
                        libraryUpdating = false,
                        error = error.userMessage ?: "Could not update this playlist in your library.",
                    )
                }
            }
        }
    }


    fun openYouTubeMusicPlaylistAsLocalDetail(
        playlist: YouTubeMusicPlaylist,
        onOpenPlaylist: (Long) -> Unit,
    ) {
        if (!openOnlineLock.tryLock()) return
        viewModelScope.launch {
            val opened = try {
                runCatching {
                    val links = playlistRepository.crossSyncLinks()
                    val remoteId = playlist.id.removePrefix("VL")
                    val existing = links.firstOrNull { it.remotePlaylistId.removePrefix("VL") == remoteId }
                    val playlistId = existing?.localPlaylistId ?: playlistRepository.createPlaylist(playlist.title)
                    val firstLoad = existing?.lastSyncedAtSec == null
                    if (existing == null) {
                        playlistRepository.linkYouTubeMusicPlaylist(
                            localPlaylistId = playlistId,
                            remotePlaylistId = playlist.id,
                            missingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                            autoLinked = true,
                        )
                    }
                    playlistId to firstLoad
                }
            } finally {
                openOnlineLock.unlock()
            }
            opened.onSuccess { (playlistId, firstLoad) ->
                onOpenPlaylist(playlistId)
                refreshYouTubeMusicPlaylistItemsIfNeeded(
                    playlistId = playlistId,
                    remotePlaylistId = playlist.id,
                    firstLoad = firstLoad,
                )
            }.onFailure { error ->
                _importState.value = PlaylistImportState.Error(
                    error.userMessage ?: "Could not open this playlist.",
                )
            }
        }
    }

    /** A YouTube Music playlist as the detail screen shows it: search's title and credit clean-up, every row kept. */
    private suspend fun displayRows(tracks: List<RemoteTrack>): List<RemoteTrack> =
        withContext(Dispatchers.Default) { streamingRepository.cleanOnlineRows(tracks, OnlineRowPurpose.COLLECTION) }

    fun playYouTubeMusicPlaylist(playlist: YouTubeMusicPlaylist) {
        viewModelScope.launch {
            accounts.ofPlaylist(playlist.id).playlistTracks(playlist.id)
                .map { displayRows(it) }
                .onSuccess { tracks ->
                    val first = tracks.firstOrNull() ?: return@onSuccess
                    _youtubeMusicDetail.value = YouTubeMusicPlaylistDetailState(
                        playlist = playlist,
                        tracks = tracks,
                        isAccountLibraryPlaylist = true,
                    )
                    playerController.setShuffleEnabled(false)
                    playYouTubeMusicTrack(first)
                }
                .onFailure { error ->
                    _importState.value = PlaylistImportState.Error(
                        error.userMessage ?: "Could not play this playlist.",
                    )
                }
        }
    }

    fun keepOnlinePlaylistOffline(playlist: YouTubeMusicPlaylist) = offlineController.keepOffline(playlist)

    fun setKeepOffline(playlistId: Long, enabled: Boolean) = offlineController.setKeepOffline(playlistId, enabled)

    val hiddenDownloadBars = offlineController.hiddenBars

    fun hideDownloadBar(key: String) = offlineController.hideBar(key)

    fun retryFailedDownloads(playlistId: Long) = offlineController.retryFailed(playlistId)

    fun downloadTracks(playlistId: Long, tracks: List<RemoteTrack>) =
        offlineController.download(playlistId, tracks.mapTo(HashSet()) { it.sourceId })

    /** Downloads songs of the online playlist on screen; its rows stay online and play from the file from then on. */
    fun downloadOnlinePlaylistTracks(tracks: List<RemoteTrack>) {
        val playlist = _youtubeMusicDetail.value.playlist ?: return
        offlineController.download(playlist, tracks)
    }

    /** Stops what still downloads for the playlist before it goes away. */
    private suspend fun discardLocalPlaylist(playlistId: Long) {
        playlistRepository.observePendingCrossSyncDownloads(playlistId).first().forEach { crossSyncTrackDownloader.remove(it) }
        playlistRepository.deletePlaylist(playlistId)
    }

    fun deleteYouTubeMusicPlaylist(
        playlist: YouTubeMusicPlaylist,
        onDeleted: () -> Unit = {},
    ) {
        viewModelScope.launch {
            runCatching {
                val normalizedRemoteId = playlist.id.removePrefix("VL")
                val link = playlistRepository.crossSyncLinks()
                    .firstOrNull { it.remotePlaylistId.removePrefix("VL") == normalizedRemoteId }
                accounts.ofPlaylist(playlist.id).deletePlaylist(playlist.id).getOrThrow()
                when {
                    link == null -> Unit
                    // The user's own playlist stays, with its songs; only the online one is gone.
                    !link.fromYouTubeMusic ->
                        playlistRepository.unlinkYouTubeMusicPlaylist(link.localPlaylistId)
                    else -> discardLocalPlaylist(link.localPlaylistId)
                }
            }.onSuccess {
                onDeleted()
            }.onFailure { error ->
                _importState.value = PlaylistImportState.Error(
                    error.userMessage ?: "Could not delete this playlist.",
                    title = "Couldn't delete",
                )
            }
        }
    }

    fun closeYouTubeMusicPlaylist() {
        cancelPrefetches()
        _youtubeMusicDetail.value = YouTubeMusicPlaylistDetailState()
    }

    /** The open playlist's rows in the order it is sorted by. */
    val rowOrder: StateFlow<PlaylistOrder<PlaylistDisplayRow>> =
        orderOf(_detail.map { it.playlistId?.toString() to it.rows }) { it.facts() }

    val onlineTrackOrder: StateFlow<PlaylistOrder<RemoteTrack>> =
        orderOf(_youtubeMusicDetail.map { it.playlist?.id to it.tracks }) { it.facts() }

    /** Sorted away from the main thread, and again only when the songs or the sort change. */
    private fun <T> orderOf(playlist: Flow<Pair<String?, List<T>>>, facts: (T) -> TrackFacts): StateFlow<PlaylistOrder<T>> =
        combine(
            playlist.distinctUntilChanged { old, new -> old.first == new.first && old.second === new.second },
            playlistSorts.sorts.catch { emit(emptyMap()) },
        ) { (key, songs), sorts -> Triple(key, songs, sorts[key] ?: PlaylistSort()) }
            .mapLatest { (key, songs, sort) -> PlaylistOrder(key, sort, songs.sortedForPlaylist(sort, facts)) }
            .flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistOrder())

    fun sortPlaylist(playlistKey: String, sort: PlaylistSort) {
        viewModelScope.launch {
            runCatching { playlistSorts.set(playlistKey, sort) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _notices.tryEmit("Couldn't sort this playlist.")
                }
        }
    }

    private fun shownRows(): List<PlaylistDisplayRow> {
        val detail = _detail.value
        return rowOrder.value.takeIf { it.playlistKey == detail.playlistId?.toString() }?.items ?: detail.rows
    }

    private fun shownOnlineTracks(): List<RemoteTrack> {
        val detail = _youtubeMusicDetail.value
        return onlineTrackOrder.value.takeIf { it.playlistKey == detail.playlist?.id }?.items ?: detail.tracks
    }

    fun playYouTubeMusicAll() {
        val first = shownOnlineTracks().firstOrNull() ?: return
        playerController.setShuffleEnabled(false)
        playYouTubeMusicTrack(first)
    }

    fun playYouTubeMusicShuffled() {
        val first = _youtubeMusicDetail.value.tracks.randomOrNull() ?: return
        playerController.setShuffleEnabled(true)
        playYouTubeMusicTrack(first)
    }

    fun playYouTubeMusicTrack(track: RemoteTrack) {
        if (track.sourceId in _youtubeMusicDetail.value.resolvingIds) return
        viewModelScope.launch {
            val queue = currentQueueFor(track)
            val start = queue.indexOfFirst { it.first == track.sourceId }.coerceAtLeast(0)
            val specs = queue.map { it.second }
            if (specs[start].source != SongSource.STREAM) {
                playerController.setQueue(specs, start)
                return@launch
            }
            playerController.setPendingStreamQueue(items = specs, startIndex = start)

            val cached = _youtubeMusicDetail.value.resolved[track.sourceId]
            if (cached != null) {
                playerController.replaceCurrentIfStream(track.sourceId, cached)
                return@launch
            }

            _youtubeMusicDetail.value = _youtubeMusicDetail.value.copy(
                resolvingIds = _youtubeMusicDetail.value.resolvingIds + track.sourceId,
            )

            // Resolve the stream URL immediately — don't block on metadata cleaning.
            val resolveDeferred = launchResolve(track)

            val enricherWantsStreamData = settings.value.looksUp(EnrichmentContext.PLAYLISTS) &&
                settings.value.metadataEnricherOptions.any { option ->
                    option.name.startsWith("COVERS_") || option.name.startsWith("TAGS_")
                }
            val creditedTrack = if (track.artist.isNullOrBlank()) {
                youtubeMusicRepository.trackArtist(track.sourceId)
                    ?.let { artist -> track.copy(artist = artist) }
                    ?: track
            } else {
                track
            }
            val cleanedTrack = if (enricherWantsStreamData) {
                runCatching { streamingRepository.cleanTrackMetadata(creditedTrack) }
                    .getOrDefault(creditedTrack)
                    .let { cleaned ->
                        cleaned.copy(
                            sourceId = track.sourceId,
                            sourceUrl = track.sourceUrl,
                            thumbnailUrl = cleaned.thumbnailUrl ?: track.thumbnailUrl,
                        )
                    }
            } else {
                creditedTrack
            }

            var awaited = resolveDeferred.await()
            if (awaited is InamiResult.Error && newPipeOnlyResolves.remove(track.sourceId)) {
                awaited = launchResolve(track).await()
            }
            when (val result = awaited) {
                is InamiResult.Success -> {
                    val spec = result.data.copy(
                        title = cleanedTrack.title,
                        artist = cleanedTrack.artist ?: result.data.artist,
                        artworkUri = cleanedTrack.thumbnailUrl ?: result.data.artworkUri,
                    )
                    val current = _youtubeMusicDetail.value
                    _youtubeMusicDetail.value = current.copy(
                        resolved = current.resolved + (track.sourceId to spec),
                        resolvingIds = current.resolvingIds - track.sourceId,
                        error = null,
                    )
                    playerController.replaceCurrentIfStream(track.sourceId, spec)
                    backfillOnlineArtistIfMissing(track, spec.artist)
                }
                is InamiResult.Error -> {
                    _youtubeMusicDetail.value = _youtubeMusicDetail.value.copy(
                        resolvingIds = _youtubeMusicDetail.value.resolvingIds - track.sourceId,
                    )
                    _notices.tryEmit(result.throwable.userMessage ?: "Couldn't play ${cleanedTrack.title}.")
                }
                InamiResult.Loading -> Unit
            }
        }
    }

    fun playSongNext(song: Song) {
        playerController.playNext(song.toSpec())
    }

    fun playOnlineTrackNext(track: RemoteTrack) {
        viewModelScope.launch {
            val cached = _youtubeMusicDetail.value.resolved[track.sourceId]
            val spec = cached ?: (streamingRepository.resolveToSpecForLater(track) as? InamiResult.Success)?.data
            if (spec != null) playerController.playNext(spec)
        }
    }

    fun setPlaylistCover(playlistId: Long, uri: String?) {
        viewModelScope.launch { playlistRepository.setPlaylistCover(playlistId, uri) }
    }

    /** Through the library being shown: another device's songs go to its recycle bin, never this phone's. */
    fun recycleSong(songId: Long) {
        viewModelScope.launch { runCatching { musicRepository.recycleSongs(listOf(songId)) } }
    }

    fun openArtist(name: String, onFound: (Long) -> Unit, onMissing: () -> Unit) {
        viewModelScope.launch {
            val artist = musicRepository.observeArtists().first().namedLike(name)
            if (artist != null) onFound(artist.id) else onMissing()
        }
    }

    fun openAlbumFor(song: Song, onFound: (Long) -> Unit) {
        viewModelScope.launch {
            musicRepository.observeAlbums().first()
                .firstOrNull { album ->
                    album.name.equals(song.album, ignoreCase = true) &&
                        (album.artistName.equals(song.artist, ignoreCase = true) || song.artist.isBlank())
                }
                ?.let { onFound(it.id) }
        }
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )

    /** The list on screen as a queue, files and online songs mixed; the first of each pair is the online song's id. */
    private fun currentQueueFor(track: RemoteTrack): List<Pair<String?, MediaItemSpec>> {
        val online = shownOnlineTracks()
        // The address also finds songs whose id differs between extractors.
        if (online.any { it.sourceId == track.sourceId } || online.any { it.sourceUrl == track.sourceUrl }) {
            val saved = onlineCopy.value.songs
            return online.map { item -> item.sourceId to (saved[item.sourceId]?.toSpec() ?: item.toPendingStreamSpec()) }
        }
        val rows = shownRows()
        if (rows.any { it.trackId == track.sourceId }) return rows.toQueue(_detail.value.unavailableSongIds)
        return listOf(track.sourceId to track.toPendingStreamSpec())
    }

    private fun List<PlaylistDisplayRow>.toQueue(unavailable: Set<Long>): List<Pair<String?, MediaItemSpec>> =
        mapNotNull { row ->
            when (row) {
                is PlaylistDisplayRow.Local -> if (row.song.id in unavailable) null else null to row.song.toSpec()
                is PlaylistDisplayRow.Online -> row.track.sourceId to (row.localSong?.toSpec() ?: row.track.toPendingStreamSpec())
                is PlaylistDisplayRow.Pending ->
                    if (settings.value.streamingEnabled) row.trackId to row.item.pending.remoteTrack.toPendingStreamSpec() else null
            }
        }

    /** Plays a playlist that mixes files and online songs, from [songId] or its first song. */
    fun playMixed(songId: Long? = null, shuffled: Boolean = false) {
        playRows(shownRows(), _detail.value.unavailableSongIds, songId, shuffled)
    }

    private fun playRows(rows: List<PlaylistDisplayRow>, unavailable: Set<Long>, songId: Long?, shuffled: Boolean) {
        val queue = rows.toQueue(unavailable)
        if (queue.isEmpty()) return
        val start = when {
            shuffled -> queue.indices.random()
            songId != null -> queue.indexOfFirst { (trackId, spec) -> trackId == null && spec.id == songId.toString() }.coerceAtLeast(0)
            else -> 0
        }
        if (songId == null) playerController.setShuffleEnabled(shuffled)
        playQueue(queue.map { it.second }, start)
    }

    private fun playQueue(specs: List<MediaItemSpec>, start: Int) {
        val first = specs[start]
        if (first.source != SongSource.STREAM) {
            playerController.setQueue(specs, start)
            return
        }
        playerController.setPendingStreamQueue(items = specs, startIndex = start)
        viewModelScope.launch {
            val cached = _youtubeMusicDetail.value.resolved[first.id]
            if (cached != null) {
                playerController.replaceCurrentIfStream(first.id, cached)
                return@launch
            }
            val track = RemoteTrack(
                sourceId = first.id,
                sourceUrl = first.sourceUrl ?: first.uri,
                title = first.title,
                artist = first.artist,
                durationMs = 0L,
                thumbnailUrl = first.artworkUri,
                backend = StreamSource.entries.firstOrNull { it.name == first.sourceBackend } ?: StreamSource.NEWPIPE,
            )
            when (val result = launchResolve(track).await()) {
                is InamiResult.Success -> playerController.replaceCurrentIfStream(first.id, result.data)
                is InamiResult.Error -> _notices.tryEmit(result.throwable.userMessage ?: "Couldn't play ${first.title}.")
                InamiResult.Loading -> Unit
            }
        }
    }

    private fun RemoteTrack.toPendingStreamSpec(): MediaItemSpec =
        MediaItemSpec(
            id = sourceId,
            uri = sourceUrl,
            title = title,
            artist = artist ?: service.label,
            artworkUri = thumbnailUrl,
            source = SongSource.STREAM,
            sourceUrl = sourceUrl,
            sourceBackend = backend.name,
            metadataPolished = namedByCatalog,
        )

    fun createPlaylist(name: String, onCreated: (Long) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name.trim())
            onCreated(id)
        }
    }

    fun importPlaylist(name: String, sourceName: String, content: String) {
        if (name.isBlank() || _importState.value is PlaylistImportState.Importing) return
        _importState.value = PlaylistImportState.Importing
        viewModelScope.launch {
            runCatching { playlistRepository.importPlaylist(name.trim(), sourceName, content) }
                .onSuccess { (playlistId, log) ->
                    _importState.value = PlaylistImportState.Complete(playlistId, name.trim(), log)
                }
                .onFailure { error ->
                    _importState.value = PlaylistImportState.Error(error.userMessage ?: "Could not import playlist")
                }
        }
    }

    fun reportImportError(message: String) {
        _importState.value = PlaylistImportState.Error(message)
    }

    fun clearImportState() {
        _importState.value = PlaylistImportState.Idle
    }

    fun startBulkPlaylistImport(rawUrls: String) {
        if (bulkImportJob?.isActive == true) return
        val requests = parseBulkPlaylistRequests(rawUrls)
        _bulkImportItems.value = requests.map { request ->
            if (request.validationError == null) {
                BulkPlaylistImportItem(request)
            } else {
                BulkPlaylistImportItem(
                    request = request,
                    status = BulkPlaylistImportStatus.FAILED,
                    error = request.validationError,
                )
            }
        }
        if (requests.none { it.playlistId != null }) return
        if (!settings.value.streamingEnabled) {
            _bulkImportItems.update { items ->
                items.map { item ->
                    if (item.request.playlistId == null) item else item.copy(
                        status = BulkPlaylistImportStatus.FAILED,
                        error = "Online music is off. Turn on YouTube in Settings › Accounts & sources to import playlists.",
                    )
                }
            }
            return
        }
        bulkImportJob = viewModelScope.launch {
            val permits = Semaphore(BULK_IMPORT_CONCURRENCY)
            requests.filter { it.playlistId != null }.map { request ->
                async {
                    permits.withPermit {
                        when (request.source) {
                            BulkPlaylistSource.YOUTUBE -> importPublicPlaylist(request)
                            BulkPlaylistSource.SPOTIFY -> importSpotifyPlaylist(request)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    fun retryBulkPlaylistImport(key: String) {
        val item = _bulkImportItems.value.firstOrNull { it.request.key == key } ?: return
        if (item.status == BulkPlaylistImportStatus.IMPORTING) return
        val request = item.request
        if (request.playlistId == null || !settings.value.streamingEnabled) return
        viewModelScope.launch {
            when (request.source) {
                BulkPlaylistSource.YOUTUBE -> importPublicPlaylist(request)
                BulkPlaylistSource.SPOTIFY -> importSpotifyPlaylist(request)
            }
        }
    }

    fun clearBulkPlaylistImport() {
        _bulkImportItems.value = emptyList()
    }

    private suspend fun importPublicPlaylist(request: BulkPlaylistRequest) {
        val playlistId = request.playlistId ?: return
        updateBulkImportItem(request.key) {
            it.copy(status = BulkPlaylistImportStatus.IMPORTING, error = null)
        }
        var createdPlaylistId: Long? = null
        try {
            val metadata = youtubeMusicRepository.playlistMetadata(playlistId).getOrThrow()
            val tracks = youtubeMusicRepository.playlistTracks(playlistId, preferCache = false).getOrThrow()
            val existing = playlistRepository.crossSyncLinks()
                .firstOrNull { it.remotePlaylistId.removePrefix("VL") == playlistId }
            val localPlaylistId = existing?.localPlaylistId
                ?: playlistRepository.createPlaylist(metadata.title.ifBlank { "YouTube Music playlist" }).also {
                    createdPlaylistId = it
                }
            if (existing == null || existing.autoLinked) {
                playlistRepository.linkYouTubeMusicPlaylist(
                    localPlaylistId = localPlaylistId,
                    remotePlaylistId = existing?.remotePlaylistId ?: playlistId,
                    missingTrackPolicy = existing?.missingTrackPolicy ?: CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                    autoLinked = false,
                    followOnly = true,
                    fromYouTubeMusic = true,
                )
            }
            if (existing?.autoLinked == true) playlistRepository.renamePlaylist(localPlaylistId, metadata.title)
            playlistRepository.setPlaylistCover(localPlaylistId, metadata.thumbnailUrl)
            val now = Instant.now().epochSecond
            playlistRepository.recordYouTubeMusicRemoteItems(
                remotePlaylistId = existing?.remotePlaylistId ?: playlistId,
                tracks = tracks,
                firstLoad = existing?.lastSyncedAtSec == null,
                loadedAtSec = now,
            )
            playlistRepository.markYouTubeMusicPlaylistSynced(localPlaylistId, now)
            updateBulkImportItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.SUCCEEDED,
                    playlist = metadata.copy(trackCount = metadata.trackCount ?: tracks.size),
                    error = null,
                )
            }
        } catch (error: CancellationException) {
            createdPlaylistId?.let { cleanupFailedBulkImport(it) }
            throw error
        } catch (error: Throwable) {
            createdPlaylistId?.let { cleanupFailedBulkImport(it) }
            updateBulkImportItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.FAILED,
                    error = error.userMessage ?: "Could not import this playlist",
                )
            }
        }
    }

    private suspend fun importSpotifyPlaylist(request: BulkPlaylistRequest) {
        val playlistId = request.playlistId ?: return
        updateBulkImportItem(request.key) {
            it.copy(status = BulkPlaylistImportStatus.IMPORTING, note = null, error = null)
        }
        try {
            val imported = readSpotifyPlaylist(playlistId)
            updateBulkImportItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.SUCCEEDED,
                    playlist = imported.playlist,
                    localPlaylistId = imported.localPlaylistId,
                    note = imported.note,
                    error = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            updateBulkImportItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.FAILED,
                    note = null,
                    error = error.message?.takeIf(String::isNotBlank)
                        ?: "Could not import this Spotify playlist",
                )
            }
        }
    }

    fun openSpotifyPlaylist(playlistId: String) {
        if (spotifyOpenJob?.isActive == true) return
        if (!settings.value.streamingEnabled) {
            _spotifyOpen.value = SpotifyPlaylistOpenState(
                error = "Online music is off. Turn on YouTube in Settings › Accounts & sources to open playlists.",
            )
            return
        }
        _spotifyOpen.value = SpotifyPlaylistOpenState(loading = true)
        spotifyOpenJob = viewModelScope.launch {
            try {
                val localPlaylistId = playlistRepository.spotifyPlaylistLink(playlistId)?.localPlaylistId
                    ?: startSpotifySync(playlistId).await()
                _spotifyOpen.value = SpotifyPlaylistOpenState(localPlaylistId = localPlaylistId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                _spotifyOpen.value = SpotifyPlaylistOpenState(
                    error = error.userMessage ?: "Could not open this Spotify playlist.",
                )
            }
        }
    }

    fun retryOpenSpotifyPlaylist(playlistId: String) {
        if (spotifyOpenJob?.isActive == true) return
        openSpotifyPlaylist(playlistId)
    }

    /**
     * Matching runs app-wide so it keeps filling the playlist page after the open screen is gone; the result
     * completes as soon as the library playlist exists, long before every song is found.
     */
    private val spotifyMatcher = SpotifyTrackMatcher(
        searchSongs = { query, limit -> streamingRepository.searchSongsResult(query, limit) },
        searchVideos = { query, limit -> streamingRepository.searchVideosResult(query, limit) },
    )

    private fun startSpotifySync(playlistId: String): Deferred<Long> {
        val ready = CompletableDeferred<Long>()
        applicationScope.launch {
            try {
                readSpotifyPlaylist(playlistId) { ready.complete(it) }
            } catch (cancelled: CancellationException) {
                ready.cancel(cancelled)
                throw cancelled
            } catch (error: Throwable) {
                if (!ready.completeExceptionally(error)) {
                    android.util.Log.w("PlaylistViewModel", "Spotify matching stopped for $playlistId", error)
                }
            }
        }
        return ready
    }

    /**
     * Spotify cannot stream here, so every song is matched onto a YouTube Music result and stored as an
     * online row. Matches land in Spotify order as they are found, so the playlist is usable at once.
     * A playlist opened before is refreshed in place: only songs not matched last time are searched again.
     */
    private suspend fun readSpotifyPlaylist(
        playlistId: String,
        onPlaylistReady: (Long) -> Unit = {},
    ): SpotifyPlaylistImport = spotifySyncLock(playlistId).withLock {
        val snapshot = spotifyPlaylistSource.readPlaylist(playlistId).getOrThrow()
        val existing = playlistRepository.spotifyPlaylistLink(playlistId)
        val listedUris = snapshot.tracks.mapTo(HashSet()) { it.uri }
        val matchedUris = LinkedHashSet(existing?.matchedTrackUris.orEmpty().intersect(listedUris))
        val pending = snapshot.tracks.filterNot { it.uri in matchedUris }
        val name = snapshot.title.ifBlank { "Spotify playlist" }
        val songs = snapshot.tracks.size + snapshot.skippedTracks
        var createdPlaylistId: Long? = null
        var handedOver = false
        spotifySyncing.update { it + (playlistId to 0f) }
        try {
            val localPlaylistId = existing?.localPlaylistId
                ?: playlistRepository.createPlaylist(name).also { createdPlaylistId = it }
            fun link(finished: Boolean) = SpotifyPlaylistLink(
                spotifyPlaylistId = playlistId,
                localPlaylistId = localPlaylistId,
                owner = snapshot.owner,
                totalSongs = songs,
                matchedSongs = matchedUris.size,
                matchedTrackUris = matchedUris.toSet(),
                // An unfinished sync stays stale, so matching cut short by the process dying is retried.
                syncedAtSec = if (finished) System.currentTimeMillis() / 1_000L else existing?.syncedAtSec ?: 0L,
            )
            val currentCover = if (existing != null) {
                playlistRepository.observePlaylist(localPlaylistId).first()?.customArtworkUri
            } else {
                null
            }
            // A cover the user picked stays. Spotify's own art is refreshed each sync, which also heals
            // older imports stuck on the 60 px image.
            val spotifyCover = snapshot.coverUrl?.takeUnless(::isSpotifyMosaic)
            val ownCover = currentCover != null && !isSpotifyImage(currentCover)
            if (!ownCover && spotifyCover != currentCover) {
                playlistRepository.setPlaylistCover(localPlaylistId, spotifyCover)
            }
            playlistRepository.saveSpotifyPlaylistLink(link(finished = false))
            handedOver = true
            onPlaylistReady(localPlaylistId)

            val listed = if (existing != null) {
                playlistRepository.observeResolvedOnlineTracks(localPlaylistId).first().mapTo(HashSet()) { it.sourceId }
            } else {
                HashSet()
            }
            var combined = 0
            var savedCount = matchedUris.size
            var searchQueue = pending
            var attempt = 0
            fun progressOf(searchedThisRound: Int) =
                (pending.size - searchQueue.size + searchedThisRound).toFloat() / pending.size.coerceAtLeast(1)
            while (true) {
                val backlog = matchSpotifyTracksInOrder(
                    tracks = searchQueue,
                    onSearched = { searched -> spotifySyncing.update { it + (playlistId to progressOf(searched)) } },
                ) { batch ->
                    val fresh = batch.map { it.second }.filter { listed.add(it.sourceId) }
                    combined += batch.size - fresh.size
                    if (fresh.isNotEmpty()) playlistRepository.addResolvedOnlineTracks(localPlaylistId, fresh)
                    batch.mapTo(matchedUris) { it.first }
                    if (matchedUris.size - savedCount >= SPOTIFY_LINK_SAVE_STEP) {
                        playlistRepository.saveSpotifyPlaylistLink(link(finished = false))
                        savedCount = matchedUris.size
                    }
                }
                searchQueue = backlog.tracks
                if (searchQueue.isEmpty() || attempt++ >= SPOTIFY_SEARCH_RETRIES) break
                // Searches paused by YouTube Music resume once its cooldown ends instead of counting as misses.
                playlistRepository.saveSpotifyPlaylistLink(link(finished = false))
                savedCount = matchedUris.size
                spotifySyncing.update { it - playlistId }
                delay(spotifyRetryDelayMillis(backlog.retryAtMillis, System.currentTimeMillis()))
                spotifySyncing.update { it + (playlistId to progressOf(0)) }
            }
            playlistRepository.saveSpotifyPlaylistLink(link(finished = searchQueue.isEmpty()))
            SpotifyPlaylistImport(
                playlist = YouTubeMusicPlaylist(
                    id = playlistId,
                    title = name,
                    trackCount = matchedUris.size,
                    thumbnailUrl = snapshot.coverUrl,
                ),
                localPlaylistId = localPlaylistId,
                note = buildList {
                    if (existing != null) add("already in your library, updated")
                    if (matchedUris.size < songs) add("${matchedUris.size} of $songs songs matched")
                    if (searchQueue.isNotEmpty()) add("${searchQueue.size} not searched yet, refresh later")
                    if (snapshot.skippedTracks > 0) add("${snapshot.skippedTracks} could not be read from Spotify")
                    if (combined > 0) add("duplicate songs combined")
                }.joinToString(" · ").ifEmpty { null },
            )
        } catch (error: Throwable) {
            // Once the playlist page is open its partial matches stay; a refresh finishes the rest.
            if (!handedOver) createdPlaylistId?.let { cleanupFailedBulkImport(it) }
            throw error
        } finally {
            spotifySyncing.update { it - playlistId }
        }
    }

    private fun refreshSpotifyPlaylistIfStale(link: SpotifyPlaylistLink) {
        if (link.spotifyPlaylistId in spotifySyncing.value.keys) return
        val ageSec = System.currentTimeMillis() / 1_000L - link.syncedAtSec
        if (ageSec < SPOTIFY_REFRESH_AFTER_SEC || !spotifyRefreshes.add(link.spotifyPlaylistId)) return
        startSpotifySync(link.spotifyPlaylistId)
    }

    private suspend fun refreshSpotifyPlaylist(spotifyPlaylistId: String) {
        if (spotifySyncLock(spotifyPlaylistId).isLocked) return
        try {
            readSpotifyPlaylist(spotifyPlaylistId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            android.util.Log.w("PlaylistViewModel", "Spotify refresh failed for $spotifyPlaylistId", error)
        }
    }

    /**
     * Searches in parallel but hands results over in playlist order, batching every run already finished.
     * Returns the songs whose search could not run; once YouTube Music pauses searches the rest are not tried.
     */
    private suspend fun matchSpotifyTracksInOrder(
        tracks: List<SpotifyImportTrack>,
        onSearched: (Int) -> Unit,
        onMatched: suspend (List<Pair<String, RemoteTrack>>) -> Unit,
    ): SpotifySearchBacklog = coroutineScope {
        val gate = Semaphore(SpotifyTrackMatcher.PARALLEL_SEARCHES)
        val paused = AtomicReference<SongSearchUnavailableException?>(null)
        val results = tracks.map { track ->
            async {
                gate.withPermit {
                    paused.get()?.let { Result.failure(it) } ?: matchSpotifyTrack(track).onFailure { error ->
                        (error as? SongSearchUnavailableException)
                            ?.takeIf { it.retryAtMillis != null }
                            ?.let { paused.compareAndSet(null, it) }
                    }
                }
            }
        }
        val ready = ArrayList<Pair<String, RemoteTrack>>()
        val unsearched = ArrayList<SpotifyImportTrack>()
        var retryAt: Long? = null
        results.forEachIndexed { index, result ->
            result.await().fold(
                onSuccess = { match -> match?.let { ready += tracks[index].uri to it } },
                onFailure = { error ->
                    unsearched += tracks[index]
                    (error as? SongSearchUnavailableException)?.retryAtMillis?.let { at ->
                        retryAt = retryAt?.let { maxOf(it, at) } ?: at
                    }
                },
            )
            val nextFinished = results.getOrNull(index + 1)?.isCompleted == true
            if (!nextFinished) onSearched(index + 1)
            if (ready.isNotEmpty() && !nextFinished) {
                onMatched(ready.toList())
                ready.clear()
            }
        }
        SpotifySearchBacklog(unsearched, retryAt)
    }

    private suspend fun matchSpotifyTrack(track: SpotifyImportTrack): Result<RemoteTrack?> = spotifyMatcher.match(track)

    private suspend fun cleanupFailedBulkImport(playlistId: Long) {
        runCatching { playlistRepository.clearResolvedOnlineTracks(playlistId) }
        runCatching { playlistRepository.unlinkYouTubeMusicPlaylist(playlistId) }
        runCatching { playlistRepository.deletePlaylist(playlistId) }
    }

    private fun updateBulkImportItem(
        key: String,
        transform: (BulkPlaylistImportItem) -> BulkPlaylistImportItem,
    ) {
        _bulkImportItems.update { items ->
            items.map { item -> if (item.request.key == key) transform(item) else item }
        }
    }

    fun playPlaylist(playlistId: Long) {
        viewModelScope.launch {
            val unavailable = playlistRepository.observeUnavailableSongIds(playlistId).first()
            val plan = planPlaylistRows(
                members = playlistRepository.observePlaylistTracks(playlistId).first(),
                unavailable = unavailable,
                onlineRows = playlistRepository.observeOnlineRows(playlistId).first(),
                pending = emptyMap(),
                showOnline = settings.first().streamingEnabled,
            )
            if (plan.rows.isEmpty()) _notices.tryEmit("This playlist is empty.")
            playRows(plan.rows, unavailable, songId = null, shuffled = false)
        }
    }

    fun playSelection(selectedSongs: List<Song>, onlineTracks: List<RemoteTrack>) {
        val detail = _detail.value
        val songIds = selectedSongs.mapTo(HashSet()) { it.id }
        val trackIds = onlineTracks.mapTo(HashSet()) { it.sourceId }
        val rows = shownRows().filter { row ->
            if (row is PlaylistDisplayRow.Local) row.song.id in songIds else row.trackId in trackIds
        }
        val saved = onlineCopy.value.songs
        val queue = if (rows.isNotEmpty()) {
            rows.toQueue(detail.unavailableSongIds).map { it.second }
        } else {
            val places = shownOnlineTracks().withIndex().associate { (index, track) -> track.sourceId to index }
            onlineTracks.sortedBy { places[it.sourceId] ?: Int.MAX_VALUE }
                .map { track -> saved[track.sourceId]?.toSpec() ?: track.toPendingStreamSpec() }
        }
        if (queue.isEmpty()) return
        playerController.setShuffleEnabled(false)
        playQueue(queue, 0)
    }

    fun removeSelection(
        playlistId: Long,
        localSongIds: Set<Long>,
        onlineTrackIds: Set<String>,
    ) {
        if (localSongIds.isEmpty() && onlineTrackIds.isEmpty()) return
        viewModelScope.launch {
            localSongIds.forEach { songId -> playlistRepository.removeFromPlaylist(playlistId, songId) }
            playlistRepository.removeOnlineTracks(playlistId, onlineTrackIds)
        }
    }

    fun removeOnlinePlaylistSelection(remotePlaylistId: String, onlineTrackIds: Set<String>) {
        if (onlineTrackIds.isEmpty()) return
        viewModelScope.launch {
            accounts.ofPlaylist(remotePlaylistId).removeFromPlaylist(
                remotePlaylistId = remotePlaylistId,
                trackIds = onlineTrackIds,
            ).onSuccess {
                _youtubeMusicDetail.update { state ->
                    state.copy(tracks = state.tracks.filterNot { it.sourceId in onlineTrackIds })
                }
                onlineCopy.value.playlistId?.let { playlistRepository.removeOnlineTracks(it, onlineTrackIds) }
            }.onFailure { error ->
                _notices.tryEmit(error.userMessage ?: "Couldn't remove the selected songs.")
            }
        }
    }

    /** What the detail screen would list for this playlist, plus where it lives online. */
    internal suspend fun localShareContent(playlistId: Long): PlaylistShareContent? = try {
        val songs = playlistRepository.observePlaylistTracks(playlistId).first()
        val link = playlistRepository.crossSyncLinks().firstOrNull { it.localPlaylistId == playlistId }
        val plan = planPlaylistRows(
            members = songs,
            unavailable = playlistRepository.observeUnavailableSongIds(playlistId).first(),
            onlineRows = playlistRepository.observeOnlineRows(playlistId).first(),
            pending = emptyMap(),
            showOnline = settings.value.streamingEnabled,
        )
        val onlineTracks = plan.rows.mapNotNull { (it as? PlaylistDisplayRow.Online)?.track }
        val spotify = if (link == null) playlistRepository.observeSpotifyPlaylistLink(playlistId).first() else null
        PlaylistShareContent(
            songs = PlaylistShareSongs.Ready(plan.songs, onlineTracks),
            link = link?.let { onlinePlaylistLink(it.remotePlaylistId) }
                ?: spotify?.let { spotifyPlaylistLink(it.spotifyPlaylistId) },
        )
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    internal suspend fun onlineShareSongs(remotePlaylistId: String): PlaylistShareSongs =
        accounts.ofPlaylist(remotePlaylistId).playlistTracks(remotePlaylistId)
            .map { displayRows(it) }
            .fold(
                onSuccess = { PlaylistShareSongs.Ready(emptyList(), it) },
                onFailure = { PlaylistShareSongs.Failed },
            )

    fun renamePlaylist(playlistId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { playlistRepository.renamePlaylist(playlistId, name.trim()) }
    }

    /** A synced playlist that came from YouTube Music is one playlist, so it goes there too. */
    fun deletePlaylist(playlistId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val link = playlistRepository.crossSyncLinks().firstOrNull { it.localPlaylistId == playlistId }
            if (link != null && link.fromYouTubeMusic && link.editsOnline) {
                accounts.ofPlaylist(link.remotePlaylistId).deletePlaylist(link.remotePlaylistId).onFailure { error ->
                    val message = (error.userMessage ?: "Couldn't delete this playlist on ${link.service.label}.") +
                        " Nothing was removed. To delete it only here, stop its sync first."
                    _notices.tryEmit(message)
                    _importState.value = PlaylistImportState.Error(message, title = "Couldn't delete")
                    return@launch
                }
            }
            discardLocalPlaylist(playlistId)
            sortPlaylist(playlistId.toString(), PlaylistSort())
            onDeleted()
        }
    }

    fun addToPlaylist(playlistId: Long, songIds: List<Long>) {
        if (songIds.isEmpty()) return
        viewModelScope.launch { playlistRepository.addToPlaylist(playlistId, songIds) }
    }

    fun addOnlineTrackToPlaylist(playlistId: Long, track: RemoteTrack) {
        viewModelScope.launch { playlistRepository.addResolvedOnlineTracks(playlistId, listOf(track)) }
    }

    /**
     * Fills the rail under the songs with online tracks related to the playlist's own artists.
     * Runs once per open: a failure keeps the retry row, and a hidden rail means nothing to show.
     */
    fun loadRecommendations() {
        val playlistId = _detail.value.playlistId ?: return
        val detail = _detail.value
        if (detail.tracks.isEmpty() && detail.onlineTracks.isEmpty()) {
            if (detail.loaded) resetRecommendations()
            return
        }
        val streaming = railStreamingEnabled ?: return
        if (!streaming) {
            resetRecommendations()
            return
        }
        if (recommendationPlaylistId != playlistId) {
            shownRecommendationIds.clear()
            recommendationRound = 0
            recommendationPlaylistId = playlistId
        } else if (recommendationJob?.isActive == true || _recommendations.value.status == PlaylistRecommendationStatus.Ready) {
            return
        }
        startRecommendationLoad()
    }

    private fun startRecommendationLoad() {
        recommendationJob?.cancel()
        _recommendations.value = PlaylistRecommendationsUi(status = PlaylistRecommendationStatus.Loading)
        val detail = _detail.value
        val fresh = recommendationRound > 0
        recommendationJob = viewModelScope.launch {
            if (autoPlaylistRepository.kindFor(detail.playlistId ?: return@launch)?.isNegative == true) {
                _recommendations.value = PlaylistRecommendationsUi()
                return@launch
            }
            val loadStartedAt = android.os.SystemClock.elapsedRealtime()
            val seeds = playlistRecommendationSeeds(
                tracks = detail.tracks,
                onlineTracks = detail.onlineTracks,
                limit = PLAYLIST_RECOMMENDATION_SEEDS,
                offset = recommendationRound * PLAYLIST_RECOMMENDATION_SEEDS,
            )
            if (seeds.isEmpty()) {
                _recommendations.value = PlaylistRecommendationsUi()
                return@launch
            }
            val excludedKeys = buildSet {
                detail.tracks.forEach { add(recommendationIdentityKey(it.artist, it.title)) }
                detail.onlineTracks.forEach { add(recommendationIdentityKey(it.artist, it.title)) }
                seeds.forEach { add(recommendationIdentityKey(it.artist, it.title)) }
            }
            val excludedIds = buildSet {
                detail.onlineTracks.forEach { add(it.sourceId) }
                addAll(shownRecommendationIds)
            }
            coroutineScope {
                val answers = Channel<Pair<Boolean, List<RecommendationCandidate>>>(Channel.UNLIMITED)
                seeds.forEach { seed ->
                    launch {
                        val result = recommendationRepository.relatedTracks(
                            seed = seed,
                            limit = RECOMMENDATION_SEED_LIMIT,
                            excludeIds = excludedIds,
                            fresh = fresh,
                        )
                        val success = result is RecommendationProviderResult.Success
                        val candidates = (result as? RecommendationProviderResult.Success)?.page?.candidates
                        answers.send(success to candidates.orEmpty())
                    }
                }
                val batches = ArrayList<List<RecommendationCandidate>>(seeds.size)
                var answered = 0
                repeat(seeds.size) {
                    val (success, candidates) = answers.receive()
                    answered++
                    val firstAnswer = _recommendations.value.items.isEmpty()
                    if (success && candidates.isNotEmpty()) batches += candidates
                    publishRecommendations(
                        batches = batches,
                        excludedKeys = excludedKeys,
                        excludedIds = excludedIds,
                        finished = answered == seeds.size,
                    )
                    if (firstAnswer && _recommendations.value.items.isNotEmpty()) {
                        android.util.Log.d(
                            "InamiRail",
                            "first cards in ${android.os.SystemClock.elapsedRealtime() - loadStartedAt}ms",
                        )
                    }
                }
            }
        }
    }

    /** Merges whatever has answered so far; a song added mid-load never becomes a card. */
    private fun publishRecommendations(
        batches: List<List<RecommendationCandidate>>,
        excludedKeys: Set<String>,
        excludedIds: Set<String>,
        finished: Boolean,
    ) {
        val presentIds = _detail.value.onlineTracks.mapTo(hashSetOf()) { it.sourceId }
        val items = mergeRecommendationCandidates(batches, excludedKeys, excludedIds + presentIds)
            .map { it.toRemoteTrack() }
        shownRecommendationIds += items.mapTo(hashSetOf()) { it.sourceId }
        val status = when {
            items.isNotEmpty() -> PlaylistRecommendationStatus.Ready
            !finished -> PlaylistRecommendationStatus.Loading
            batches.isEmpty() -> PlaylistRecommendationStatus.Failed
            else -> PlaylistRecommendationStatus.Hidden
        }
        _recommendations.value = PlaylistRecommendationsUi(status = status, items = items)
    }

    fun addRecommendation(track: RemoteTrack) {
        val playlistId = _detail.value.playlistId ?: return
        if (_recommendations.value.status != PlaylistRecommendationStatus.Ready) return
        if (track.sourceId in _recommendations.value.addedIds) return
        _recommendations.update { it.copy(addedIds = it.addedIds + track.sourceId, message = null) }
        viewModelScope.launch {
            val added = runCatching { playlistRepository.addResolvedOnlineTracks(playlistId, listOf(track)) }
            if (added.isFailure) {
                _recommendations.update {
                    it.copy(
                        addedIds = it.addedIds - track.sourceId,
                        message = added.exceptionOrNull()?.userMessage ?: "Couldn’t add that song.",
                    )
                }
                return@launch
            }
            delay(RECOMMENDATION_ADD_FEEDBACK_MS)
            if (_detail.value.playlistId != playlistId) return@launch
            _recommendations.update { state ->
                val remaining = state.items.filterNot { item -> item.sourceId == track.sourceId }
                state.copy(
                    status = if (remaining.isEmpty()) {
                        PlaylistRecommendationStatus.Hidden
                    } else {
                        PlaylistRecommendationStatus.Ready
                    },
                    items = remaining,
                    addedIds = state.addedIds - track.sourceId,
                )
            }
        }
    }

    fun refreshPlaylistRecommendations() {
        recommendationPlaylistId = _detail.value.playlistId ?: return
        recommendationRound++
        startRecommendationLoad()
    }

    fun playRecommendation(track: RemoteTrack) {
        val shown = _recommendations.value.items
        val index = shown.indexOfFirst { it.sourceId == track.sourceId }
        val queue = if (index < 0) listOf(track) else shown
        val start = if (index < 0) 0 else index
        playerController.setPendingStreamQueue(
            items = queue.map { it.toPendingStreamSpec() },
            startIndex = start,
            suggestionPlaylist = _detail.value.playlist?.let { playlist ->
                com.tanos.inami.model.SuggestionPlaylist(
                    playlistId = playlist.id,
                    playlistName = playlist.name,
                    trackIds = queue.mapTo(HashSet()) { it.sourceId },
                )
            },
        )
    }

    /** A rail song added from anywhere, including the player's plus, leaves the rail instead of lingering on it. */
    private fun pruneAddedRecommendations(onlineTracks: List<RemoteTrack>) {
        val state = _recommendations.value
        if (state.items.isEmpty()) return
        val presentIds = onlineTracks.mapTo(hashSetOf()) { it.sourceId }
        val remaining = state.items.filterNot { it.sourceId in presentIds }
        if (remaining.size == state.items.size) return
        _recommendations.update {
            it.copy(
                status = if (remaining.isEmpty()) PlaylistRecommendationStatus.Hidden else it.status,
                items = remaining,
                addedIds = it.addedIds - presentIds,
            )
        }
    }

    fun dismissRecommendationMessage() {
        _recommendations.update { it.copy(message = null) }
    }

    private fun resetRecommendations() {
        recommendationJob?.cancel()
        recommendationJob = null
        recommendationPlaylistId = null
        recommendationRound = 0
        shownRecommendationIds.clear()
        _recommendations.value = PlaylistRecommendationsUi()
    }

    private fun RecommendationCandidate.toRemoteTrack(): RemoteTrack = RemoteTrack(
        sourceId = remoteId,
        sourceUrl = sourceUrl ?: "https://www.youtube.com/watch?v=$remoteId",
        title = title,
        artist = artists.filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
        album = album,
        durationMs = durationMs ?: 0L,
        thumbnailUrl = artworkUrl,
        backend = StreamSource.NEWPIPE,
        youtubeInfo = com.tanos.inami.model.YouTubeMusicResultInfo(
            resultType = "song".takeIf { contentType == com.tanos.inami.model.RecommendationContentType.SONG },
            videoId = remoteId,
        ),
    )

    fun removeFromPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch { playlistRepository.removeFromPlaylist(playlistId, songId) }
    }

    fun retryPendingCrossSyncTrack(pending: PendingPlaylistTrack, retry: CrossSyncRetry) {
        viewModelScope.launch { crossSyncTrackDownloader.retry(pending, retry) }
    }

    fun removePendingCrossSyncTrack(pending: PendingPlaylistTrack) {
        viewModelScope.launch { crossSyncTrackDownloader.remove(pending) }
    }

    private val completedInitialSyncs = MutableStateFlow<Set<Long>>(emptySet())

    fun observeDetail(playlistId: Long) {
        clearDetailObservers()
        _detail.value = PlaylistDetailState(playlistId = playlistId)
        resetRecommendations()
        observeDetailRecoveries(playlistId)
        observeDetailSpotifyLink(playlistId)
        resolveController.fillMissingCovers(playlistId)

        detailPlaylistJob = viewModelScope.launch {
            val stored = combine(
                playlistRepository.observePlaylist(playlistId),
                playlistRepository.observePlaylistTracks(playlistId),
                playlistRepository.observeCrossSyncLinks().map { links -> links.firstOrNull { it.localPlaylistId == playlistId } }
                    .distinctUntilChanged(),
                playlistRepository.observeOnlineRows(playlistId),
                playlistRepository.observeUnavailableSongIds(playlistId),
                ::StoredPlaylist,
            )
            val changes = playlistRepository.observePlaylistChanges()
                .map { all -> all.filter { it.playlistId == playlistId } }
                .distinctUntilChanged()
            combine(
                stored,
                observePendingItems(playlistId),
                combine(changes, offlineController.preparing) { list, preparing -> list to (playlistId in preparing) },
                completedInitialSyncs,
                settings.map { it.streamingEnabled to it.minimalQuickFilterEnabled }.distinctUntilChanged(),
            ) { playlist, pending, (outgoing, preparing), completedSyncs, (streaming, minimal) ->
                playlist.toDetailUpdate(pending, outgoing, preparing, streaming, minimal, playlistId in completedSyncs)
            }
                .conflate()
                .flowOn(defaultDispatcher)
                .catch { error ->
                    updateDetailIfCurrent(playlistId) {
                        it.copy(loaded = true, error = error.userMessage ?: "Could not load playlist details")
                    }
                }
                .collect { update ->
                    updateDetailIfCurrent(playlistId) { state ->
                        // A drag owns the order until it is saved.
                        if (state.isReordering && update.movesRows == state.movesRows) state.copy(playlist = update.playlist, crossSyncLink = update.crossSyncLink)
                        else update.applyTo(state)
                    }
                    pruneAddedRecommendations(update.onlineTracks)
                    prefetchStreamingTracks(update.onlineTracks)
                    if (update.crossSyncLink != null) refreshLinkedOnlineTracksIfNeeded(playlistId)
                }
        }
    }

    private fun observePendingItems(playlistId: Long): Flow<Map<String, PendingPlaylistTrackItem>> =
        playlistRepository.observePendingCrossSyncDownloads(playlistId).flatMapLatest { pending ->
            if (pending.isEmpty()) {
                flowOf(emptyMap())
            } else {
                downloadRepository.observeAllDownloads().map { downloads ->
                    val states = downloads.associate { it.id to it.state }
                    pending.associate { association ->
                        // The saved outcome wins: a finished download whose file never turned up did fail.
                        val state = states[association.downloadId].takeIf { association.state == PendingCrossSyncState.ACTIVE }
                        association.remoteTrack.sourceId to
                            PendingPlaylistTrackItem(association, state ?: association.fallbackDownloadState())
                    }
                }
            }
        }

    private data class StoredPlaylist(
        val playlist: Playlist?,
        val members: List<Song>,
        val link: CrossSyncPlaylistLink?,
        val onlineRows: List<PlaylistOnlineRow>,
        val unavailable: Set<Long>,
    )

    private fun StoredPlaylist.toDetailUpdate(
        pending: Map<String, PendingPlaylistTrackItem>,
        changes: List<PlaylistChange>,
        preparing: Boolean,
        streaming: Boolean,
        minimalFilter: Boolean,
        initialSyncDone: Boolean,
    ): PlaylistDetailState {
        val plan = planPlaylistRows(members, unavailable, onlineRows, pending, streaming)
        val rows = if (!minimalFilter) {
            plan.rows
        } else {
            plan.rows.mapNotNull { row ->
                if (row is PlaylistDisplayRow.Online) row.track.applyMinimalQuickFilter(true)?.let { row.copy(track = it) } else row
            }
        }
        val shown = plan.songs.mapTo(HashSet()) { it.id }
        val saved = onlineRows.count { it.localSongId in shown && it.localSongId !in unavailable }
        return PlaylistDetailState(
            playlist = playlist,
            crossSyncLink = link,
            tracks = plan.songs,
            memberIds = members.map { it.id },
            rows = rows,
            onlineTracks = rows.mapNotNull { (it as? PlaylistDisplayRow.Online)?.track },
            pendingTracks = rows.mapNotNull { (it as? PlaylistDisplayRow.Pending)?.item },
            offline = playlistOfflineUi(rows, saved, link, changes, preparing).takeIf { streaming || pending.isNotEmpty() },
            unavailableSongIds = unavailable,
            loaded = link == null || link.lastSyncedAtSec != null || initialSyncDone,
        )
    }

    private fun PlaylistDetailState.applyTo(state: PlaylistDetailState) = state.copy(
        playlist = playlist,
        crossSyncLink = crossSyncLink,
        tracks = tracks,
        memberIds = memberIds,
        rows = rows,
        onlineTracks = onlineTracks,
        pendingTracks = pendingTracks,
        offline = offline,
        unavailableSongIds = unavailableSongIds,
        loaded = loaded,
        error = null,
    )

    /** What the library holds of the online playlist on screen: files of its songs and running downloads. */
    val onlineCopy: StateFlow<OnlinePlaylistCopy> = _youtubeMusicDetail
        .map { it.playlist?.id?.removePrefix("VL") }
        .distinctUntilChanged()
        .flatMapLatest { remoteId ->
            if (remoteId == null) flowOf(null)
            else playlistRepository.observeCrossSyncLinks().map { links ->
                links.firstOrNull { it.remotePlaylistId.removePrefix("VL") == remoteId }
            }
        }
        .distinctUntilChanged()
        .flatMapLatest { link -> link?.let(::observeOnlineCopy) ?: flowOf(OnlinePlaylistCopy()) }
        .flowOn(defaultDispatcher)
        .catch { emit(OnlinePlaylistCopy()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, OnlinePlaylistCopy())

    private fun observeOnlineCopy(link: CrossSyncPlaylistLink): Flow<OnlinePlaylistCopy> = combine(
        playlistRepository.observePlaylistTracks(link.localPlaylistId),
        playlistRepository.observeUnavailableSongIds(link.localPlaylistId),
        playlistRepository.observeOnlineRows(link.localPlaylistId),
        observePendingItems(link.localPlaylistId),
        offlineController.preparing,
    ) { members, unavailable, rows, pending, preparing ->
        val files = members.filterNot { it.id in unavailable }.associateBy { it.id }
        OnlinePlaylistCopy(
            link = link,
            songs = buildMap { rows.forEach { row -> files[row.localSongId]?.let { put(row.track.sourceId, it) } } },
            pending = pending.filterValues { it.pending.state != PendingCrossSyncState.CANCELLED },
            preparing = link.localPlaylistId in preparing,
        )
    }

    private fun clearDetailObservers() {
        detailPlaylistJob?.cancel()
        detailTracksJob?.cancel()
        detailOnlineJob?.cancel()
        detailAvailabilityJob?.cancel()
        detailSpotifyJob?.cancel()
        detailPlaylistJob = null
        detailTracksJob = null
        detailOnlineJob = null
        detailAvailabilityJob = null
        detailSpotifyJob = null
    }

    private fun observeDetailSpotifyLink(playlistId: Long) {
        detailSpotifyJob = viewModelScope.launch {
            playlistRepository.observeSpotifyPlaylistLink(playlistId)
                .catch { emit(null) }
                .combine(spotifySyncing) { link, syncing -> link to link?.let { syncing[it.spotifyPlaylistId] } }
                .collect { (link, syncing) ->
                    updateDetailIfCurrent(playlistId) { it.copy(spotifyLink = link, spotifySyncProgress = syncing) }
                    if (link != null) refreshSpotifyPlaylistIfStale(link)
                }
        }
    }

    private fun observeDetailRecoveries(playlistId: Long) {
        detailAvailabilityJob = viewModelScope.launch {
            missingSongRecovery.states.collect { recoveries ->
                updateDetailIfCurrent(playlistId) { it.copy(recoveries = recoveries) }
            }
        }
    }

    private fun updateDetailIfCurrent(
        playlistId: Long,
        update: (PlaylistDetailState) -> PlaylistDetailState,
    ) {
        val current = _detail.value
        if (current.playlistId == playlistId) {
            _detail.value = update(current)
        }
    }

    private fun refreshLinkedOnlineTracksIfNeeded(playlistId: Long) {
        if (!linkedPlaylistRefreshes.add(playlistId)) return
        viewModelScope.launch {
            val link = playlistRepository.crossSyncLinks().firstOrNull { it.localPlaylistId == playlistId }
            if (link == null) {
                linkedPlaylistRefreshes.remove(playlistId)
                return@launch
            }
            syncYouTubeMusicPlaylistItems(
                playlistId = playlistId,
                remotePlaylistId = link.remotePlaylistId,
                firstLoad = link.lastSyncedAtSec == null,
                // An old copy would undo what changed since on either side.
                preferCache = link.autoLinked,
            )
                .onFailure {
                    linkedPlaylistRefreshes.remove(playlistId)
                }
        }
    }

    private fun refreshYouTubeMusicPlaylistItemsIfNeeded(
        playlistId: Long,
        remotePlaylistId: String,
        firstLoad: Boolean,
    ) {
        if (!linkedPlaylistRefreshes.add(playlistId)) return
        viewModelScope.launch {
            syncYouTubeMusicPlaylistItems(
                playlistId = playlistId,
                remotePlaylistId = remotePlaylistId,
                firstLoad = firstLoad,
            )
                .onFailure {
                    linkedPlaylistRefreshes.remove(playlistId)
                }
        }
    }

    private suspend fun syncYouTubeMusicPlaylistItems(
        playlistId: Long,
        remotePlaylistId: String,
        firstLoad: Boolean,
        preferCache: Boolean = true,
        prefetch: Boolean = true,
    ): Result<Unit> {
        updateDetailIfCurrent(playlistId) { it.copy(onlineLoading = true) }
        return try {
            val syncedAtSec = Instant.now().epochSecond
            val tracks = if (preferCache) {
                accounts.ofPlaylist(remotePlaylistId).playlistTracks(remotePlaylistId, preferCache = true).getOrThrow()
            } else {
                accounts.ofPlaylist(remotePlaylistId).currentPlaylistTracks(remotePlaylistId).getOrThrow()
            }
            playlistRepository.recordYouTubeMusicRemoteItems(
                remotePlaylistId = remotePlaylistId,
                tracks = tracks,
                firstLoad = firstLoad,
                loadedAtSec = syncedAtSec,
            )
            playlistRepository.markYouTubeMusicPlaylistSynced(playlistId, syncedAtSec)
            if (prefetch) prefetchStreamingTracks(tracks)
            completedInitialSyncs.value = completedInitialSyncs.value + playlistId
            updateDetailIfCurrent(playlistId) { it.copy(onlineError = null) }
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            completedInitialSyncs.value = completedInitialSyncs.value + playlistId
            updateDetailIfCurrent(playlistId) {
                it.copy(onlineError = error.userMessage ?: "Couldn't load this playlist from ${OnlineService.ofPlaylist(remotePlaylistId).label}.")
            }
            Result.failure(error)
        } finally {
            updateDetailIfCurrent(playlistId) { it.copy(onlineLoading = false) }
        }
    }

    fun moveTrack(fromIndex: Int, toIndex: Int) {
        val state = _detail.value
        if (state.movesRows) {
            _detail.value = state.withRowMoved(fromIndex, toIndex)
            return
        }
        val list = state.tracks.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        list.add(toIndex, list.removeAt(fromIndex))
        val songs = list.iterator()
        var index = 0
        val rows = state.rows.map { row ->
            if (row is PlaylistDisplayRow.Local) PlaylistDisplayRow.Local(index++, songs.next()) else row
        }
        _detail.value = state.copy(tracks = list, rows = rows, isReordering = true)
    }

    fun commitReorder() {
        val state = _detail.value
        val playlistId = state.playlistId ?: return
        if (!state.isReordering) return
        viewModelScope.launch {
            if (state.movesRows) {
                playlistRepository.reorderRows(playlistId, state.rows.map { it.rowId })
            } else {
                playlistRepository.reorder(playlistId, mergeReorder(state.memberIds, state.tracks.map { it.id }))
            }
            _detail.value = _detail.value.copy(isReordering = false)
        }
    }

    private fun prefetchStreamingTracks(tracks: List<RemoteTrack>) {
        val window = settings.value.newPipeResolveAmount.coerceIn(1, MAX_STREAM_PREFETCH_COUNT)
        // filtering means repeated invocations can never roll through the whole
        val targets = tracks
            .take(window)
            .filterNot { track -> track.sourceId in _youtubeMusicDetail.value.resolved }
            .filter { track -> streamPrefetches.add(track.sourceId) }
        if (targets.isEmpty()) return

        prefetchJobs += viewModelScope.launch {
            targets.forEach { track ->
                runCatching { launchResolve(track, newPipeOnly = true).await() }
                    .onSuccess { result ->
                        if (result is InamiResult.Success) {
                            val current = _youtubeMusicDetail.value
                            _youtubeMusicDetail.value = current.copy(
                                resolved = current.resolved + (track.sourceId to result.data),
                            )
                            backfillOnlineArtistIfMissing(track, result.data.artist)
                        }
                    }
                    .onFailure {
                        streamPrefetches.remove(track.sourceId)
                    }
            }
        }
    }

    private fun cancelPrefetches() {
        prefetchJobs.forEach { it.cancel() }
        prefetchJobs.clear()
    }

    private fun backfillOnlineArtistIfMissing(track: RemoteTrack, resolvedArtist: String?) {
        if (!track.artist.isNullOrBlank()) return
        val artist = resolvedArtist?.takeIf { it.isNotBlank() && it != "Unknown" } ?: return
        _youtubeMusicDetail.update { state ->
            if (state.tracks.none { it.sourceId == track.sourceId && it.artist.isNullOrBlank() }) state
            else state.copy(
                tracks = state.tracks.map {
                    if (it.sourceId == track.sourceId && it.artist.isNullOrBlank()) it.copy(artist = artist) else it
                },
            )
        }
        viewModelScope.launch {
            runCatching { playlistRepository.backfillOnlineTrackArtist(track.sourceId, artist) }
        }
    }

    private fun launchResolve(track: RemoteTrack, newPipeOnly: Boolean = false): Deferred<InamiResult<MediaItemSpec>> {
        activeResolves[track.sourceId]?.let { return it }
        if (newPipeOnly) newPipeOnlyResolves.add(track.sourceId) else newPipeOnlyResolves.remove(track.sourceId)
        return viewModelScope.async {
            try {
                if (newPipeOnly) {
                    streamingRepository.prefetchToSpec(track)
                } else {
                    streamingRepository.resolveToSpec(track)
                }
            } finally {
                activeResolves.remove(track.sourceId)
            }
        }.also { activeResolves[track.sourceId] = it }
    }

    private companion object {
        const val MAX_STREAM_PREFETCH_COUNT = 24
        const val BULK_IMPORT_CONCURRENCY = 3
        const val RECOMMENDATION_SEED_LIMIT = 20
        const val PLAYLIST_RECOMMENDATION_SEEDS = 2
        const val RECOMMENDATION_ADD_FEEDBACK_MS = 650L
    }
}

data class PlaylistDetailState(
    val playlistId: Long? = null,
    val playlist: Playlist? = null,
    val crossSyncLink: CrossSyncPlaylistLink? = null,
    val spotifyLink: SpotifyPlaylistLink? = null,
    /** Share of songs searched while a Spotify playlist is still being matched; null when idle. */
    val spotifySyncProgress: Float? = null,
    /** Songs shown as files; their online stand-ins and the other online songs are in [rows]. */
    val tracks: List<Song> = emptyList(),
    /** Every stored song in order, also those whose online row plays because the file is gone. */
    val memberIds: List<Long> = emptyList(),
    val rows: List<PlaylistDisplayRow> = emptyList(),
    val offline: PlaylistOfflineUi? = null,
    val loaded: Boolean = false,
    val isReordering: Boolean = false,
    val onlineTracks: List<RemoteTrack> = emptyList(),
    val pendingTracks: List<PendingPlaylistTrackItem> = emptyList(),
    val onlineLoading: Boolean = false,
    val onlineError: String? = null,
    val error: String? = null,
    val unavailableSongIds: Set<Long> = emptySet(),
    val recoveries: Map<Long, MissingSongRecoveryState> = emptyMap(),
    val refreshing: Boolean = false,
) {
    /** The order goes online, so files and online songs move alike. */
    val movesRows: Boolean get() = crossSyncLink?.editsOnline == true
}

data class PendingPlaylistTrackItem(
    val pending: PendingPlaylistTrack,
    val downloadState: DownloadState,
)

data class OnlinePlaylistCopy(
    val link: CrossSyncPlaylistLink? = null,
    val songs: Map<String, Song> = emptyMap(),
    val pending: Map<String, PendingPlaylistTrackItem> = emptyMap(),
    val preparing: Boolean = false,
) {
    val playlistId: Long? get() = link?.localPlaylistId
}

private fun PendingPlaylistTrack.fallbackDownloadState(): DownloadState = when (state) {
    PendingCrossSyncState.ACTIVE -> DownloadState.Queued
    PendingCrossSyncState.FAILED -> DownloadState.Failed(errorReason ?: "Download failed")
    PendingCrossSyncState.CANCELLED -> DownloadState.Cancelled
}

data class SpotifyPlaylistOpenState(
    val loading: Boolean = false,
    val localPlaylistId: Long? = null,
    val error: String? = null,
)

/** One Spotify sync at a time across screens, so a bulk import and an open never create the same playlist twice. */
private val spotifySyncLocks = ConcurrentHashMap<String, Mutex>()

private fun spotifySyncLock(playlistId: String): Mutex = spotifySyncLocks.getOrPut(playlistId) { Mutex() }

/** Spotify playlists whose songs are still being matched, so their page can say so. */
private val spotifySyncing = MutableStateFlow<Map<String, Float>>(emptyMap())

private data class SpotifyPlaylistImport(
    val playlist: YouTubeMusicPlaylist,
    val localPlaylistId: Long,
    val note: String?,
)

data class YouTubeMusicPlaylistDetailState(
    val playlist: YouTubeMusicPlaylist? = null,
    val tracks: List<RemoteTrack> = emptyList(),
    val resolved: Map<String, MediaItemSpec> = emptyMap(),
    val resolvingIds: Set<String> = emptySet(),
    val loading: Boolean = false,
    val isAccountLibraryPlaylist: Boolean = false,
    val libraryPlaylistId: Long? = null,
    val libraryUpdating: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
) {
    val isInLibrary: Boolean get() = isAccountLibraryPlaylist || libraryPlaylistId != null
}

sealed interface PlaylistImportState {
    data object Idle : PlaylistImportState
    data object Importing : PlaylistImportState
    data class Complete(val playlistId: Long, val playlistName: String, val log: PlaylistImportLog) : PlaylistImportState
    data class Error(val message: String, val title: String = "Import failed") : PlaylistImportState
}

/** The playlist's own page lists another cover than the account's list, so the one already on screen stays. */
internal fun YouTubeMusicPlaylist.withDetailsOf(page: YouTubeMusicPlaylist): YouTubeMusicPlaylist =
    page.copy(isLikedSongs = isLikedSongs, thumbnailUrl = thumbnailUrl ?: page.thumbnailUrl)
