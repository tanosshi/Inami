package com.tanos.inami.feature.library.playlist

import com.tanos.inami.feature.library.browse.ALBUM_NOT_FOUND
import com.tanos.inami.feature.library.browse.albumOf
import java.io.IOException
import android.util.Log
import com.tanos.inami.feature.library.browse.namedLike
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.service
import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.OnlineAccounts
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
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.PlayerController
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
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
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
import com.tanos.inami.data.PlaylistOfflineController
import com.tanos.inami.data.PlaylistOnlineRow
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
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
    private val musicServers: MusicServerRepository,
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

    private val suggestions = PlaylistSuggestions(
        viewModelScope, detail, playlistRepository, recommendationRepository, autoPlaylistRepository,
    )
    val recommendations: StateFlow<PlaylistRecommendationsUi> = suggestions.state

    private val _importState = MutableStateFlow<PlaylistImportState>(PlaylistImportState.Idle)
    val importState: StateFlow<PlaylistImportState> = _importState.asStateFlow()

    private val _deletingOnline = MutableStateFlow<String?>(null)

    /** Id of the online playlist its service is deleting right now. */
    val deletingOnline: StateFlow<String?> = _deletingOnline.asStateFlow()

    private val spotifySync = SpotifyPlaylistSync(applicationScope, playlistRepository, spotifyPlaylistSource, streamingRepository)
    private val bulkImporter = BulkPlaylistImporter(viewModelScope, settings, playlistRepository, youtubeMusicRepository, spotifySync)
    val bulkImportItems: StateFlow<List<BulkPlaylistImportItem>> = bulkImporter.items

    private val _spotifyOpen = MutableStateFlow(SpotifyPlaylistOpenState())
    val spotifyOpen: StateFlow<SpotifyPlaylistOpenState> = _spotifyOpen.asStateFlow()
    private var spotifyOpenJob: Job? = null

    private val _youtubeMusicDetail = MutableStateFlow(YouTubeMusicPlaylistDetailState())
    val youtubeMusicDetail: StateFlow<YouTubeMusicPlaylistDetailState> =
        combine(_youtubeMusicDetail, settings.map { it.minimalQuickFilterEnabled }.distinctUntilChanged()) { detail, minimal ->
            if (minimal) detail.copy(tracks = detail.tracks.mapNotNull { it.applyMinimalQuickFilter(true) }) else detail
        }.stateIn(viewModelScope, SharingStarted.Eagerly, YouTubeMusicPlaylistDetailState())

    private val linkedPlaylistRefreshes = mutableSetOf<Long>()
    private val linkedOnlineRefreshStarted = AtomicBoolean(false)
    private val openOnlineLock = Mutex()
    private var detailPlaylistJob: Job? = null
    private var detailTracksJob: Job? = null
    private var detailOnlineJob: Job? = null
    private var detailAvailabilityJob: Job? = null
    private var detailSpotifyJob: Job? = null
    private val streamPrefetches = mutableSetOf<String>()
    private val newPipeOnlyResolves = mutableSetOf<String>()
    private val prefetchJobs = mutableListOf<Job>()
    private val activeResolves = mutableMapOf<String, Deferred<InamiResult<MediaItemSpec>>>()

    init {
        viewModelScope.launch {
            settingsRepository.observeSettings().map { it.streamingEnabled }.distinctUntilChanged().collect { enabled ->
                suggestions.streamingEnabled = enabled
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
                        launch { spotifySync.refresh(spotify.spotifyPlaylistId) }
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
                            else current.copy(error = error.userMessage ?: "Couldn't refresh this playlist.")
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

    fun reAddAsOnlineEntry(track: RemoteTrack) {
        val playlistId = _detail.value.playlistId ?: return
        missingSongRecovery.replaceOnlineEntry(playlistId, onlineTrackPlaybackSongId(track), track)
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
            val account = accounts.ofPlaylist(playlist.id)
            account.playlistTracks(playlist.id)
                .onSuccess { tracks ->
                    // Sync bookkeeping keeps the provider's own rows; only what the screen shows is cleaned.
                    val shown = displayRows(tracks)
                    updateIfOpen { it.copy(tracks = shown, loading = false, error = null) }
                    if (_youtubeMusicDetail.value.playlist?.id == playlist.id) prefetchStreamingTracks(shown)
                    if (existingLink != null) {
                        runCatching {
                            // The user's playlist follows this list, so an old copy would take songs out of it.
                            val current = if (existingLink.autoLinked) {
                                tracks
                            } else {
                                account.currentPlaylistTracks(playlist.id).getOrThrow()
                            }
                            val syncedAtSec = Instant.now().epochSecond
                            playlistRepository.recordYouTubeMusicRemoteItems(
                                remotePlaylistId = existingLink.remotePlaylistId,
                                tracks = current,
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
                    updateIfOpen { it.copy(loading = false, error = error.userMessage ?: "Couldn't load this playlist.") }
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
                    val link = playlistRepository.crossSyncLinks().firstOrNull { it.localPlaylistId == localPlaylistId }
                    // The user's own playlist stays, with its songs; only the connection goes.
                    if (link != null && !link.fromYouTubeMusic) {
                        playlistRepository.unlinkYouTubeMusicPlaylist(localPlaylistId)
                    } else {
                        discardLocalPlaylist(localPlaylistId)
                    }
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
                        error = error.userMessage ?: "Couldn't update this playlist in your library.",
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
                    Triple(playlistId, firstLoad, existing?.autoLinked ?: true)
                }
            } finally {
                openOnlineLock.unlock()
            }
            opened.onSuccess { (playlistId, firstLoad, onlyOnline) ->
                onOpenPlaylist(playlistId)
                refreshYouTubeMusicPlaylistItemsIfNeeded(
                    playlistId = playlistId,
                    remotePlaylistId = playlist.id,
                    firstLoad = firstLoad,
                    preferCache = onlyOnline,
                )
            }.onFailure { error ->
                _importState.value = PlaylistImportState.Error(
                    error.userMessage ?: "Couldn't open this playlist.",
                )
            }
        }
    }

    /** A YouTube Music playlist as the detail screen shows it: search's title and credit clean-up, every row kept. */
    private suspend fun displayRows(tracks: List<RemoteTrack>): List<RemoteTrack> =
        withContext(Dispatchers.Default) { streamingRepository.cleanOnlineRows(tracks, OnlineRowPurpose.COLLECTION) }

    fun playYouTubeMusicPlaylist(playlist: YouTubeMusicPlaylist, shuffled: Boolean = false) {
        viewModelScope.launch {
            accounts.ofPlaylist(playlist.id).playlistTracks(playlist.id)
                .map { displayRows(it) }
                .onSuccess { tracks ->
                    val first = if (shuffled) tracks.randomOrNull() else tracks.firstOrNull()
                    if (first == null) {
                        _notices.tryEmit(EMPTY_PLAYLIST)
                        return@onSuccess
                    }
                    _youtubeMusicDetail.value = YouTubeMusicPlaylistDetailState(
                        playlist = playlist,
                        tracks = tracks,
                        isAccountLibraryPlaylist = true,
                    )
                    playerController.setShuffleEnabled(shuffled)
                    playYouTubeMusicTrack(first)
                }
                .onFailure { error ->
                    _importState.value = PlaylistImportState.Error(
                        error.userMessage ?: "Couldn't play this playlist.",
                        title = "Couldn't play",
                    )
                }
        }
    }

    fun keepOnlinePlaylistOffline(playlist: YouTubeMusicPlaylist) = offlineController.keepOffline(playlist)

    fun setKeepOffline(playlistId: Long, enabled: Boolean) = offlineController.setKeepOffline(playlistId, enabled)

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
        onFailed: (String) -> Unit = { _notices.tryEmit(it) },
    ) {
        // The service can take seconds; another tap must not ask it twice.
        if (_deletingOnline.value != null) return
        _deletingOnline.value = playlist.id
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
            }.also {
                _deletingOnline.value = null
            }.onSuccess {
                onDeleted()
            }.onFailure { error ->
                if (error is CancellationException) throw error
                onFailed(error.userMessage ?: "Couldn't delete this playlist.")
            }
        }
    }

    fun showDeleteProblem(message: String) {
        _importState.value = PlaylistImportState.Error(message, title = "Couldn't delete")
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

    /** Remembers when a playlist was played last; [id] is its id on this phone or its online one. */
    fun recordPlay(id: String) {
        applicationScope.launch {
            try {
                playlistRepository.recordPlaylistPlayed(id)
            } catch (error: IOException) {
                Log.w("PlaylistViewModel", "play not remembered: ${error.javaClass.simpleName}")
            }
        }
    }

    private fun playlistShowing(track: RemoteTrack): String? = when {
        shownOnlineTracks().any { it.sourceId == track.sourceId || it.sourceUrl == track.sourceUrl } ->
            _youtubeMusicDetail.value.playlist?.id
        shownRows().any { it.trackId == track.sourceId } -> _detail.value.playlistId?.toString()
        else -> null
    }

    fun playYouTubeMusicTrack(track: RemoteTrack) {
        if (track.sourceId in _youtubeMusicDetail.value.resolvingIds) return
        playlistShowing(track)?.let(::recordPlay)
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

    fun playOnlineTrackNext(track: RemoteTrack, onFailed: (String) -> Unit = { _notices.tryEmit(it) }) {
        viewModelScope.launch {
            val cached = _youtubeMusicDetail.value.resolved[track.sourceId]
            val spec = cached ?: (streamingRepository.resolveToSpecForLater(track) as? InamiResult.Success)?.data
            if (spec != null) playerController.playNext(spec) else onFailed("Couldn't play \"${track.title}\" next.")
        }
    }

    fun setPlaylistCover(playlistId: Long, uri: String?) {
        viewModelScope.launch { playlistRepository.setPlaylistCover(playlistId, uri) }
    }

    /** Through the library being shown: another device's songs go to its recycle bin, never this phone's. */
    fun recycleSong(song: Song, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(runCatching { musicRepository.recycleSongs(listOf(song.id)) }.getOrDefault(false))
        }
    }

    fun forceDeleteSong(song: Song) {
        viewModelScope.launch { musicRepository.deleteSongsFromDevice(listOf(song.id)) }
    }

    fun openArtist(name: String, onFound: (Long) -> Unit, onMissing: () -> Unit) {
        viewModelScope.launch {
            val artist = musicRepository.observeArtists().first().namedLike(name)
            if (artist != null) onFound(artist.id) else onMissing()
        }
    }

    fun openAlbumFor(song: Song, onFound: (Long) -> Unit) {
        viewModelScope.launch {
            val album = musicRepository.albumOf(song)
            if (album != null) onFound(album.id) else _notices.tryEmit(ALBUM_NOT_FOUND)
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
                is PlaylistDisplayRow.Online -> when {
                    row.localSong != null -> row.track.sourceId to row.localSong.toSpec()
                    row.track.isOnRemovedServer(musicServers.servers.value) -> null
                    else -> row.track.sourceId to row.track.toPendingStreamSpec()
                }
                is PlaylistDisplayRow.Pending ->
                    if (settings.value.streamingEnabled) row.trackId to row.item.pending.remoteTrack.toPendingStreamSpec() else null
            }
        }

    /** Plays a playlist that mixes files and online songs, from [songId] or its first song. */
    fun playMixed(songId: Long? = null, shuffled: Boolean = false) {
        playRows(_detail.value.playlistId, shownRows(), _detail.value.unavailableSongIds, songId, shuffled)
    }

    private fun playRows(
        playlistId: Long?,
        rows: List<PlaylistDisplayRow>,
        unavailable: Set<Long>,
        songId: Long?,
        shuffled: Boolean,
    ) {
        val queue = rows.toQueue(unavailable)
        if (queue.isEmpty()) {
            if (rows.isNotEmpty()) _notices.tryEmit(NOTHING_PLAYABLE)
            return
        }
        playlistId?.let { recordPlay(it.toString()) }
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
            durationMs = durationMs,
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
                    _importState.value = PlaylistImportState.Error(error.userMessage ?: "Couldn't import playlist")
                }
        }
    }

    fun reportImportError(message: String) {
        _importState.value = PlaylistImportState.Error(message)
    }

    fun clearImportState() {
        _importState.value = PlaylistImportState.Idle
    }

    fun startBulkPlaylistImport(rawUrls: String) = bulkImporter.start(rawUrls)

    fun retryBulkPlaylistImport(key: String) = bulkImporter.retry(key)

    fun clearBulkPlaylistImport() = bulkImporter.clear()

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
                    ?: spotifySync.start(playlistId).await()
                _spotifyOpen.value = SpotifyPlaylistOpenState(localPlaylistId = localPlaylistId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                _spotifyOpen.value = SpotifyPlaylistOpenState(
                    error = error.userMessage ?: "Couldn't open this from Spotify.",
                )
            }
        }
    }

    fun retryOpenSpotifyPlaylist(playlistId: String) {
        if (spotifyOpenJob?.isActive == true) return
        openSpotifyPlaylist(playlistId)
    }

    fun playPlaylist(playlistId: Long, shuffled: Boolean = false) {
        viewModelScope.launch {
            val unavailable = playlistRepository.observeUnavailableSongIds(playlistId).first()
            val plan = planPlaylistRows(
                members = playlistRepository.observePlaylistTracks(playlistId).first(),
                unavailable = unavailable,
                onlineRows = playlistRepository.observeOnlineRows(playlistId).first(),
                pending = emptyMap(),
                showOnline = settings.first().streamingEnabled,
            )
            if (plan.rows.isEmpty()) _notices.tryEmit(EMPTY_PLAYLIST)
            playRows(playlistId, plan.rows, unavailable, songId = null, shuffled = shuffled)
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
        if (queue.isEmpty()) {
            _notices.tryEmit(NOTHING_PLAYABLE)
            return
        }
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
    fun deletePlaylist(playlistId: Long, onDeleted: () -> Unit = {}, onFailed: (String) -> Unit = { _notices.tryEmit(it) }) {
        viewModelScope.launch {
            val link = playlistRepository.crossSyncLinks().firstOrNull { it.localPlaylistId == playlistId }
            if (link != null && link.fromYouTubeMusic && link.editsOnline) {
                accounts.ofPlaylist(link.remotePlaylistId).deletePlaylist(link.remotePlaylistId).onFailure { error ->
                    onFailed(
                        (error.userMessage ?: "Couldn't delete this playlist on ${link.service.label}.") +
                            " Nothing was removed. To delete it only here, stop its sync first.",
                    )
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

    fun loadRecommendations() = suggestions.load()

    fun addRecommendation(track: RemoteTrack) = suggestions.add(track)

    fun refreshPlaylistRecommendations() = suggestions.refresh()

    fun dismissRecommendationMessage() = suggestions.dismissMessage()

    fun playRecommendation(track: RemoteTrack) {
        val shown = recommendations.value.items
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
        suggestions.reset()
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
            combine(
                stored,
                observePendingItems(playlistId),
                offlineController.preparing.map { playlistId in it }.distinctUntilChanged(),
                completedInitialSyncs,
                combine(
                    settings.map { it.streamingEnabled to it.minimalQuickFilterEnabled }.distinctUntilChanged(),
                    musicServers.servers,
                    ::Pair,
                ),
            ) { playlist, pending, preparing, completedSyncs, (shown, servers) ->
                val (streaming, minimal) = shown
                playlist.toDetailUpdate(pending, preparing, streaming, minimal, playlistId in completedSyncs, servers)
            }
                .conflate()
                .flowOn(defaultDispatcher)
                .catch { error ->
                    updateDetailIfCurrent(playlistId) {
                        it.copy(loaded = true, error = error.userMessage ?: "Couldn't load playlist details")
                    }
                }
                .collect { update ->
                    updateDetailIfCurrent(playlistId) { state ->
                        // A drag owns the order until it is saved.
                        if (state.isReordering && update.movesRows == state.movesRows) state.copy(playlist = update.playlist, crossSyncLink = update.crossSyncLink)
                        else update.applyTo(state)
                    }
                    suggestions.removeAdded(update.onlineTracks)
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
        preparing: Boolean,
        streaming: Boolean,
        minimalFilter: Boolean,
        initialSyncDone: Boolean,
        servers: List<MusicServer>?,
    ): PlaylistDetailState {
        // Trying a failed download again can't work without its server; the plain row offers what can.
        val open = pending.filterNot { (_, item) -> item.isStopped && item.pending.remoteTrack.isOnRemovedServer(servers) }
        val plan = planPlaylistRows(members, unavailable, onlineRows, open, streaming)
        val rows = if (!minimalFilter) {
            plan.rows
        } else {
            plan.rows.mapNotNull { row ->
                if (row is PlaylistDisplayRow.Online) row.track.applyMinimalQuickFilter(true)?.let { row.copy(track = it) } else row
            }
        }
        val shown = plan.songs.mapTo(HashSet()) { it.id }
        val saved = onlineRows.count { it.localSongId in shown && it.localSongId !in unavailable }
        val onlineTracks = rows.mapNotNull { (it as? PlaylistDisplayRow.Online)?.track }
        val unavailableTracks = onlineTracks.filter { it.isOnRemovedServer(servers) }.mapTo(HashSet()) { it.sourceId }
        return PlaylistDetailState(
            playlist = playlist,
            crossSyncLink = link,
            tracks = plan.songs,
            memberIds = members.map { it.id },
            rows = rows,
            onlineTracks = onlineTracks,
            pendingTracks = rows.mapNotNull { (it as? PlaylistDisplayRow.Pending)?.item },
            offline = playlistOfflineUi(rows, saved, link, preparing, unavailableTracks).takeIf { streaming || pending.isNotEmpty() },
            unavailableSongIds = unavailable,
            unavailableTrackIds = unavailableTracks,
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
        unavailableTrackIds = unavailableTrackIds,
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
                    if (link != null) spotifySync.refreshIfStale(link)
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
        preferCache: Boolean,
    ) {
        if (!linkedPlaylistRefreshes.add(playlistId)) return
        viewModelScope.launch {
            syncYouTubeMusicPlaylistItems(
                playlistId = playlistId,
                remotePlaylistId = remotePlaylistId,
                firstLoad = firstLoad,
                preferCache = preferCache,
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
        preferCache: Boolean,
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
        const val NOTHING_PLAYABLE = "None of these songs can play right now."
        const val EMPTY_PLAYLIST = "This playlist is empty."
        const val MAX_STREAM_PREFETCH_COUNT = 24
    }
}
