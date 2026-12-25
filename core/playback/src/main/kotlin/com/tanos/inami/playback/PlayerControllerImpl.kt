package com.tanos.inami.playback

import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.common.LocalBackend
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import java.util.IdentityHashMap
import kotlin.math.abs
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaybackSourceResolver
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartShuffleFallbackRequest
import com.tanos.inami.data.SmartShuffleFallbackResult
import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SmartShuffleSourceType
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.FreshMixChoice
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.network.youtubeVideoIdOf
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.playback.freshmix.FreshMixSeedPicker
import com.tanos.inami.playback.freshmix.ListeningStreakTracker
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekPeerStream
import com.tanos.inami.model.streamFailures
import com.tanos.inami.model.StreamSource
import com.tanos.inami.data.AiMusicBlockedException
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.isAiMusicBlock
import com.tanos.inami.model.AiMusicFilter
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.playback.queue.StreamMediaCache
import com.tanos.inami.playback.session.InamiCommands
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.PendingStreamDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.plus
import javax.inject.Inject
import javax.inject.Singleton


@UnstableApi
@Singleton
class PlayerControllerImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.Main) private val mainDispatcher: CoroutineDispatcher,
    @param:Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    @param:LocalBackend private val favoritesRepository: FavoritesRepository,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    private val recommendationRepository: Lazy<RecommendationRepository>,
    private val settingsRepository: SettingsRepository,
    private val smartShuffleRepository: SmartShuffleRepository,
    private val onlinePickSchedule: OnlinePickSchedule,
    private val smartShuffleReadiness: SmartShuffleReadiness,
    private val onlineMixRepository: OnlineMixRepository,
    private val streamMediaCache: StreamMediaCache,
    private val artworkPrefetcher: com.tanos.inami.data.ArtworkPrefetcher,
    private val artworkMatcherProvider: Lazy<com.tanos.inami.data.metadata.StreamArtworkMatcher>,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val freshMixSeedPicker: FreshMixSeedPicker,
    private val distributionFeatures: com.tanos.inami.common.DistributionFeatures,
    private val adaptiveRepository: com.tanos.inami.data.AdaptiveRepository,
    private val aiMusicBlocklist: AiMusicBlocklist,
) : PlayerController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private var pendingSeekMs: Long? = null
    private var pendingSeekAtMs = 0L
    private var seekCount = 0

    private val _positionState = MutableStateFlow(PlaybackPositionState())
    override val positionState: StateFlow<PlaybackPositionState> = _positionState.asStateFlow()

    private val artworkMatcher by lazy { artworkMatcherProvider.get() }
    private var artworkJob: Job? = null
    private var artworkItem: MediaItem? = null
    private var artworkSettings = com.tanos.inami.model.AppSettings()
    private var controller: MediaController? = null
    private var connectJob: Job? = null
    private var tickerJob: Job? = null
    private var activeSongObserverJob: Job? = null
    private var observedSongId: Long? = null
    private var streamPreloadJob: Job? = null
    private var metadataPolishJob: Job? = null
    private var radioRefillJob: Job? = null
    private var lastRadioRefillAttemptMs: Long = 0L
    private var streamPreloadAnchorMediaId: String? = null
    private var crossfadeTarget: CrossfadeTarget? = null
    private val crossfadeTargetMediaId: String? get() = crossfadeTarget?.mediaId
    private var pendingStreamMediaId: String? = null
    /** Play here's resolver; another device's songs never open without it (I01). */
    @Volatile private var remoteSources: PlaybackSourceResolver? = null
    private var remoteStartAt: Pair<String, Long>? = null
    private var smartFallbackJob: Job? = null
    private var smartFallbackAnchorMediaId: String? = null
    @Volatile private var reservedSmartFallback: ReservedSmartFallback? = null
    private val smartFallbackSession = SmartShuffleFallbackSession()
    private val smartFallbackUnavailableRemoteIds = mutableSetOf<String>()
    private val smartShuffleHistory = ArrayDeque<SmartShuffleHistoryItem>()
    private var lastSuccessfulSmartSeed: SmartShuffleQueueItem? = null
    private var insertedFallbackLocalSongId: Long? = null
    private val pendingControllerActions = mutableListOf<(MediaController) -> Unit>()
    private var bufferingIndicatorJob: Job? = null
    private var bufferingIndicatorMediaId: String? = null
    private var bufferingIndicatorVisible: Boolean = false
    @Volatile private var minimalQuickFilterEnabled: Boolean = false
    @Volatile private var autoEnrichMetadataEnabled: Boolean = false
    @Volatile private var smartShuffleEnabled: Boolean = false
    @Volatile private var onlineSongPreloadingEnabled: Boolean = true
    @Volatile private var earlyStreamPreload: Boolean = false
    @Volatile private var offlineMode: Boolean = false
    @Volatile private var prefersStreamedCopy: Boolean = false
    @Volatile private var soulseekStreaming: Boolean = false
    @Volatile private var skipUnplayableStreams: Boolean = true
    private var skippedToMediaId: String? = null
    private var consecutiveUnplayableSkips = 0
    @Volatile private var autoplaySimilarSongs: Boolean = true
    @Volatile private var freshMixSuggestions: Boolean = true
    @Volatile private var freshMixSurfaceVisible: Boolean = false
    private var repeatAffinityArtist: String? = null
    private val listeningStreak = ListeningStreakTracker()
    private var streakItemIndex = C.INDEX_UNSET
    private var freshMixJob: Job? = null
    private var freshMixOfferId = 0L

    private val scope = appScope + mainDispatcher
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val onlineMixer = SmartShuffleOnlineMixer(
        scope = scope,
        ioDispatcher = ioDispatcher,
        computeDispatcher = defaultDispatcher,
        onlineMix = onlineMixRepository,
        streamingRepository = streamingRepository,
        streamCache = streamMediaCache,
        schedule = onlinePickSchedule,
        onPickAdded = { player -> polishUpcomingMetadata(player) },
        queueForm = { spec -> spec.awaitingPeerResolve(keepPeer = false) },
    )
    @Volatile private var onlineMixSettings = com.tanos.inami.model.OnlineMixSettings()
    private var onlineRadioJob: Job? = null
    private var onlineRadioSession = false
    private var onlineRadioArmed = false
    private var onlineRadioRetryAtMs = 0L

    init {
        favoritesRepository.observeFavorites()
            .onEach { ids -> _state.value = _state.value.copy(favoriteSongIds = ids) }
            .launchIn(scope)
        smartShuffleReadiness.preparing
            .onEach { preparing -> _state.value = _state.value.copy(smartQueuePreparing = preparing) }
            .launchIn(scope)
        adaptiveRepository.state
            .map { it.enabled && it.tuning.earlyStreamPreload }
            .distinctUntilChanged()
            .onEach { earlyStreamPreload = it }
            .launchIn(scope)
        recommendationRepository.get().songRadioState
            .onEach { radio ->
                if (radio == SongRadioState.Idle && onlineRadioJob?.isActive != true) onlineRadioSession = false
                _state.value = _state.value.copy(songRadioState = radio)
            }
            .launchIn(scope)
        settingsRepository.observeSettings()
            .onEach { settings ->
                val coversWereEnabled = com.tanos.inami.data.metadata.StreamArtworkMatcher.enabled(artworkSettings)
                artworkSettings = settings
                if (!com.tanos.inami.data.metadata.StreamArtworkMatcher.enabled(settings)) {
                    artworkJob?.cancel()
                    artworkJob = null
                } else if (!coversWereEnabled) {
                    controller?.let(::improveStreamArtwork)
                }
                minimalQuickFilterEnabled = settings.minimalQuickFilterEnabled
                autoEnrichMetadataEnabled = settings.looksUp(EnrichmentContext.STREAMING)
                smartShuffleEnabled = settings.smartShuffleEnabled
                onlineSongPreloadingEnabled = settings.networking.preloadsOnlineSongs
                offlineMode = settings.networking.isOffline
                prefersStreamedCopy = settings.networking.holdsBack(SaverTopic.STREAMS)
                soulseekStreaming = settings.streamsFromPeers
                skipUnplayableStreams = settings.streamingFallbacks.skipUnplayable
                autoplaySimilarSongs = settings.autoplaySimilarSongs
                freshMixSuggestions = settings.freshMixSuggestions
                if (!freshMixAvailable() || !freshMixSuggestions) hideFreshMixOffer()
                onlineMixSettings = settings.listeningHabits.onlineMix
                if (!onlineMixSettings.enabled || !smartShuffleEnabled || offlineMode) onlineMixer.reset()
                _state.value = _state.value.copy(smartShuffleEnabled = smartShuffleEnabled)
                publishOnlineRadioState()
                controller?.let(::maybeStartOnlineRadio)
                if (!onlineSongPreloadingEnabled || offlineMode) resetStreamPreload()
                if (!smartShuffleEnabled) resetSmartFallbackPreparation()
            }
            .launchIn(scope)
    }

    private var streamResolveJob: Job? = null
    private var streamResolveMediaId: String? = null
    private val reResolvingStream: Boolean get() = streamResolveJob?.isActive == true
    private var streamRecoveryMediaId: String? = null
    private var streamRecoveries = 0
    private var streamRecoveryLastAtMs = 0L
    private var streamHealthySinceMs = 0L
    private var streamRefreshMediaId: String? = null
    private var streamRefreshAtMs = 0L

    private val silentSwaps = HashMap<String, MediaItemSpec>()
    private var peerFailoverMediaId: String? = null

    private fun peerStreamingOn(): Boolean = soulseekStreaming && !offlineMode && streamingRepository.isAvailable

    private fun MediaItemSpec.awaitingPeerResolve(keepPeer: Boolean): MediaItemSpec {
        if (!peerStreamingOn() || source != SongSource.STREAM) return this
        val page = sourceUrl ?: return this
        if (uri == page || sourceBackend == null || sourceBackend == StreamSource.SOULSEEK.name) return this
        if (uri.startsWith("file://") || uri.startsWith("content://")) return this
        if (keepPeer && SoulseekPeerStream.isPeerUri(uri)) return this
        return copy(uri = page, httpHeaders = emptyMap(), mimeType = null, deliveryMethod = null, streamExpiresAtMillis = null)
    }

    private fun keepPeerStreams(player: Player?, current: MediaItem? = player?.currentMediaItem) {
        val next = player?.nextMediaItemIndex
            ?.takeIf { it != C.INDEX_UNSET && it in 0 until player.mediaItemCount }
            ?.let(player::getMediaItemAt)
        streamingRepository.keepPeerStreams(
            currentSourceUrl = current?.let(MediaItemMapper::streamSourceUrlOf),
            nextSourceUrl = next?.let(MediaItemMapper::streamSourceUrlOf),
        )
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackState == Player.STATE_READY) {
                streamRecoveryMediaId = null
                consecutiveUnplayableSkips = 0
                if (streamHealthySinceMs == 0L) streamHealthySinceMs = SystemClock.elapsedRealtime()
            } else {
                streamHealthySinceMs = 0L
            }
            applySilentSwaps(player)
            pushState(player)
            improveStreamArtwork(player)
            manageTicker(player)
            if (player.currentMediaItemIndex == streakItemIndex) listeningStreak.onDurationChanged(player.duration)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            listeningStreak.onIsPlayingChanged(isPlaying, SystemClock.elapsedRealtime())
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!shuffleModeEnabled) {
                resetSmartFallbackPreparation()
                onlineRadioArmed = false
            }
            publishOnlineRadioState()
            controller?.let(::maybeStartOnlineRadio)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (repeatMode == Player.REPEAT_MODE_ONE) resetSmartFallbackPreparation()
            publishOnlineRadioState()
        }

        override fun onPlayerError(error: PlaybackException) {
            val liveController = controller
            val mediaItem = liveController?.currentMediaItem
            if (liveController != null && mediaItem != null && MediaItemMapper.isPendingStream(mediaItem) &&
                PendingStreamDataSource.isPendingFailure(error)
            ) {
                val index = liveController.currentMediaItemIndex
                mainHandler.post { startPendingItem(mediaItem, index) }
                return
            }
            if (mediaItem != null && MediaItemMapper.isPeerStream(mediaItem) && peerFailoverMediaId != mediaItem.mediaId) {
                peerFailoverMediaId = mediaItem.mediaId
                MediaItemMapper.streamSourceUrlOf(mediaItem)?.let(streamingRepository::peerStreamFailed)
                Log.i(TAG, "Soulseek peer stream broke for ${mediaItem.mediaId}; continuing from the catalog")
                reResolveCurrentStream()
                return
            }
            // A Soulseek song was picked by hand and its controller explains the failure: no fallback, skip or
            // re-resolve may replace it, and its reason must not be overwritten by the loopback's HTTP status.
            if (mediaItem != null && MediaItemMapper.streamBackendOf(mediaItem) == StreamSource.SOULSEEK.name) {
                if (_state.value.playbackError == null) {
                    _state.value = _state.value.copy(playbackError = error.userFacingMessage(), playbackNotice = null)
                }
                return
            }
            _state.value = _state.value.copy(playbackError = error.userFacingMessage())
            if (liveController == null || mediaItem == null) return
            val mediaId = mediaItem.mediaId
            localSongId(mediaItem)?.takeIf { it == insertedFallbackLocalSongId }?.let { failedId ->
                smartFallbackSession.rejectLocal(failedId)
                insertedFallbackLocalSongId = null
            }
            if (mediaId != streamRecoveryMediaId && MediaItemMapper.sourceOf(mediaItem) == SongSource.REMOTE &&
                pendingStreamMediaId != mediaId) {
                streamRecoveryMediaId = mediaId
                reloadCurrentRemote()
                return
            }
            val nowMs = SystemClock.elapsedRealtime()
            if (streamHealthySinceMs != 0L && nowMs - streamHealthySinceMs >= STREAM_HEALTHY_RESET_MS) {
                streamRecoveries = 0
                streamRecoveryMediaId = null
            }
            val recoveriesSoFar = if (mediaId == streamRecoveryMediaId) streamRecoveries else 0
            val budget = if (MediaItemMapper.streamBackendOf(mediaItem) == StreamSource.SOUNDCLOUD.name) {
                MAX_SOUNDCLOUD_RECOVERIES
            } else {
                MAX_STREAM_RECOVERIES
            }
            val tooSoon = nowMs - streamRecoveryLastAtMs < STREAM_RECOVERY_MIN_GAP_MS
            if (recoveriesSoFar < budget && !tooSoon && shouldReResolveStream(error)) {
                streamRecoveryMediaId = mediaId
                streamRecoveries = recoveriesSoFar + 1
                streamRecoveryLastAtMs = nowMs
                reResolveCurrentStream()
                return
            }
            if (skipUnplayableStream(liveController, mediaItem)) return
            recoverFailedRemote(
                player = liveController,
                failedIndex = liveController.currentMediaItemIndex,
                failedItem = mediaItem,
                failureKind = SmartShuffleFallbackPolicy.classifyPlaybackError(error.errorCode),
            )
            settleUnplayable(liveController)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            trackListeningStreak(mediaItem, reason)
            resetStreamPreload()
            if (mediaItem?.mediaId != peerFailoverMediaId) peerFailoverMediaId = null
            keepPeerStreams(controller, mediaItem)
            if (mediaItem?.mediaId != streamRecoveryMediaId) streamRecoveryMediaId = null
            val keepFallbackNotice = mediaItem?.let(::localSongId) == insertedFallbackLocalSongId
            if (!keepFallbackNotice) insertedFallbackLocalSongId = null
            val keepSkipNotice = mediaItem != null && mediaItem.mediaId == skippedToMediaId
            if (!keepSkipNotice) skippedToMediaId = null
            _state.value = _state.value.copy(
                playbackError = null,
                playbackNotice = _state.value.playbackNotice.takeIf { keepFallbackNotice || keepSkipNotice },
            )
            observeActiveSong(mediaItem)
            controller?.let { liveController ->
                onlineMixer.onTransition(liveController, mediaItem, reason, onlineMixSettings, isOnlineMixActive(liveController))
                    ?.let { notice -> _state.value = _state.value.copy(playbackNotice = notice) }
                maybeStartOnlineRadio(liveController)
            }
            if (mediaItem != null && !MediaItemMapper.isPendingStream(mediaItem)) {
                rememberSuccessfulSmartSeed(mediaItem)
            }
            val restoredPaused = mediaItem != null && MediaItemMapper.isRestored(mediaItem) &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            if (mediaItem != null && !restoredPaused && aiMusicBlocklist.filter.value.blocks(mediaItem)) {
                mainHandler.post {
                    controller?.takeIf { it.currentMediaItem?.mediaId == mediaItem.mediaId }?.let { dropAiMusic(it, mediaItem) }
                }
            } else if (
                mediaItem != null && !restoredPaused &&
                (MediaItemMapper.isPendingStream(mediaItem) || MediaItemMapper.isPendingRemote(mediaItem))
            ) {
                val transitionIndex = controller?.currentMediaItemIndex ?: C.INDEX_UNSET
                mainHandler.post { startPendingItem(mediaItem, transitionIndex) }
            }
            controller?.let(::polishUpcomingMetadata)
            maybeRefillSongRadio(player = controller ?: return)
        }

    }

    private fun startPendingItem(mediaItem: MediaItem, transitionIndex: Int) {
        val liveController = controller ?: return
        if (
            liveController.currentMediaItemIndex != transitionIndex ||
            liveController.currentMediaItem?.mediaId != mediaItem.mediaId
        ) {
            return
        }
        val current = liveController.currentMediaItem ?: return
        // A caller holding the URL already (a playlist's resolved cache) may have swapped it in before this posted
        if (!MediaItemMapper.isPendingStream(current) && !MediaItemMapper.isPendingRemote(current)) return
        pendingStreamMediaId = current.mediaId
        liveController.stop()
        liveController.playWhenReady = true
        when {
            MediaItemMapper.isPendingStream(current) -> if (isSmartFallbackActive(liveController)) {
                prepareDemandedRemote(liveController, current)
            } else {
                resolveStreamItem(index = transitionIndex, item = current, positionMs = 0L, playAfter = true)
            }
            MediaItemMapper.isPendingRemote(current) -> {
                val start = remoteStartAt?.takeIf { it.first == current.mediaId }?.second ?: 0L
                remoteStartAt = null
                resolveRemoteItem(transitionIndex, current, start, playAfter = true)
            }
            else -> pendingStreamMediaId = null
        }
    }

    private val sessionListener = object : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
            crossfadeTarget = extras.crossfadeTarget()
            pushState(controller)
        }

        override fun onDisconnected(controller: MediaController) {
            if (this@PlayerControllerImpl.controller === controller) forgetController()
        }
    }

    /**
     * Lets go of the playback service while nothing plays. The connection alone keeps a stopped service alive, so
     * without this a paused app swiped out of recents would hold its player forever. The next command reconnects.
     */
    fun disconnectWhileIdle() {
        val current = controller ?: return
        if (current.playWhenReady && current.playbackState != Player.STATE_ENDED) return
        forgetController()
        current.removeListener(listener)
        current.release()
    }

    private fun forgetController() {
        controller = null
        connectJob = null
        tickerJob?.cancel()
        tickerJob = null
        activeSongObserverJob?.cancel()
        observedSongId = null
        _state.value = _state.value.copy(isPlaying = false, isBuffering = false)
    }

    private fun shouldReResolveStream(error: PlaybackException): Boolean {
        val current = controller?.currentMediaItem ?: return false
        if (MediaItemMapper.sourceOf(current) != SongSource.STREAM) return false
        if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) return true
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                val code = cause.responseCode
                if (code == 403 || code == 401 || code == 410) return true
            }
            cause = cause.cause
        }
        return false
    }

    private fun ensureConnected(onReady: (MediaController) -> Unit = {}) {
        controller?.let { c ->
            if (Looper.myLooper() == Looper.getMainLooper()) onReady(c) else scope.launch { onReady(c) }
            return
        }
        pendingControllerActions += onReady
        if (connectJob?.isActive == true) return
        connectJob = scope.launch {
            val token = SessionToken(
                context,
                ComponentName(context, InamiPlaybackService::class.java),
            )
            val future: ListenableFuture<MediaController> =
                MediaController.Builder(context, token)
                    .setListener(sessionListener)
                    .buildAsync()
            val c = future.await()
            controller = c
            c.addListener(listener)
            crossfadeTarget = c.sessionExtras.crossfadeTarget()
            pushState(c)
            observeActiveSong(c.currentMediaItem)
            pendingControllerActions.toList().also { pendingControllerActions.clear() }
                .forEach { action -> action(c) }
        }
    }

    override fun setRemoteSourceResolver(resolver: PlaybackSourceResolver?) {
        remoteSources = resolver
    }

    override fun reloadCurrentRemote() {
        ensureConnected { c ->
            val item = c.currentMediaItem ?: return@ensureConnected
            if (MediaItemMapper.sourceOf(item) != SongSource.REMOTE) return@ensureConnected
            resolveRemoteItem(c.currentMediaItemIndex, item, c.currentPosition.coerceAtLeast(0L), c.playWhenReady)
        }
    }

    override fun setQueueAt(items: List<MediaItemSpec>, startIndex: Int, startPositionMs: Long) {
        val start = items.getOrNull(startIndex)
        if (start?.source != SongSource.REMOTE || startPositionMs <= 0) return super.setQueueAt(items, startIndex, startPositionMs)
        remoteStartAt = start.id to startPositionMs
        setQueue(items, startIndex)
    }

    /**
     * Another device's song gets its audio from Play here's resolver: this phone's copy, a saved copy, a stream
     * from the device or an online match (D3). Without a resolver it fails closed (I01).
     */
    private fun resolveRemoteItem(index: Int, item: MediaItem, positionMs: Long, playAfter: Boolean) {
        val origin = MediaItemMapper.remoteOriginOf(item) ?: return
        val spec = MediaItemSpec(
            id = item.mediaId,
            uri = origin,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
            artworkUri = item.mediaMetadata.artworkUri?.toString(),
            source = SongSource.REMOTE,
        )
        scope.launch {
            val resolved = try {
                val resolver = remoteSources
                    ?: throw RemotePlaybackUnavailableException("This song is on another device. Choose Play here for it to play")
                resolver.resolve(spec)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (pendingStreamMediaId == item.mediaId) pendingStreamMediaId = null
                _state.value = _state.value.copy(
                    playbackError = failure.message?.takeIf { failure is RemotePlaybackUnavailableException }
                        ?: "This song can't be played here right now",
                )
                return@launch
            }
            val newItem = MediaItemMapper.withRemoteOrigin(
                MediaItemMapper.fromSpec(resolved.copy(id = item.mediaId, source = SongSource.REMOTE)), origin,
            )
            controller?.let { ctrl ->
                if (index in 0 until ctrl.mediaItemCount && ctrl.getMediaItemAt(index).mediaId == item.mediaId) {
                    if (pendingStreamMediaId == item.mediaId) pendingStreamMediaId = null
                    ctrl.replaceMediaItem(index, newItem)
                    ctrl.seekTo(index, positionMs)
                    ctrl.prepare()
                    if (playAfter) ctrl.play()
                }
            }
        }
    }

    /**
     * Without a streaming engine (the play build) online songs can't play: they never enter the queue, and
     * starting on one only explains why. Returns null when nothing is left to play.
     */
    private fun playableQueue(
        candidates: List<MediaItemSpec>,
        startIndex: Int,
        peerAt: Int? = startIndex,
    ): Pair<List<MediaItemSpec>, Int>? {
        val items = if (peerStreamingOn()) {
            candidates.mapIndexed { index, spec -> spec.awaitingPeerResolve(keepPeer = index == peerAt) }
        } else {
            candidates
        }
        if (streamingRepository.isAvailable) return items to startIndex
        val start = items.getOrNull(startIndex)
        if (start?.source == SongSource.STREAM) {
            _state.value = _state.value.copy(playbackNotice = "“${start.title}” isn't in your library")
            return null
        }
        val playable = items.filter { it.source != SongSource.STREAM }
        if (playable.isEmpty()) return null
        return playable to (start?.let(playable::indexOf) ?: 0).coerceAtLeast(0)
    }

    override fun consumePlaybackNotice() {
        _state.value = _state.value.copy(playbackNotice = null)
    }

    override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) {
        val (queue, start) = playableQueue(items, startIndex) ?: return
        // A new queue may reuse an id (the same song streamed again); an old pending swap must not land on it.
        ensureConnected { silentSwaps.clear() }
        recommendationRepository.get().clearSongRadio()
        setQueueInternal(queue, start)
    }

    override fun setRadioSeed(seed: MediaItemSpec) {
        val (queue, start) = playableQueue(listOf(seed), startIndex = 0) ?: return
        setQueueInternal(queue, start)
    }

    private fun cancelStreamResolve() {
        streamResolveJob?.cancel()
        streamResolveJob = null
        streamResolveMediaId = null
    }

    private fun setQueueInternal(items: List<MediaItemSpec>, startIndex: Int) {
        restartListeningStreak()
        cancelStreamResolve()
        onlineMixer.reset()
        endOnlineRadio()
        resetStreamPreload()
        resetSmartFallbackPreparation(resetSession = true)
        pendingStreamMediaId = null
        if (_state.value.suggestionPlaylist != null) {
            _state.value = _state.value.copy(suggestionPlaylist = null)
        }
        ensureConnected { c ->
            val mediaItems = items.map(MediaItemMapper::fromSpec)
            val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
            c.setMediaItems(mediaItems, safeIndex,  0L)
            c.prepare()
            c.play()
        }
    }

    override fun appendRadioItems(items: List<RecommendationCandidate>) {
        if (items.isEmpty() || !streamingRepository.isAvailable) return
        ensureConnected { controller ->
            val existingIds = (0 until controller.mediaItemCount)
                .mapTo(hashSetOf()) { controller.getMediaItemAt(it).mediaId }
            val additions = items
                .filter { it.remoteId !in existingIds && aiMusicBlocklist.filter.value?.blocks(it) != true }
                .mapNotNull { it.applyMinimalQuickFilter(minimalQuickFilterEnabled) }
                .map { MediaItemMapper.fromSpec(it.toPendingSpec()) }
            if (additions.isNotEmpty()) {
                controller.addMediaItems(additions)
                polishUpcomingMetadata(controller)
            }
        }
    }

    override fun retrySongRadio() {
        scope.launch {
            val unknownOnly = onlineRadioSession
            recommendationRepository.get().retrySongRadio(RADIO_TARGET_SIZE, requireAutoplay = !unknownOnly)
                ?.candidates
                ?.let { if (unknownOnly) onlineMixRepository.notInLibrary(it) else it }
                ?.let(::appendRadioItems)
        }
    }

    override fun dismissSongRadio() {
        recommendationRepository.get().clearSongRadio()
    }

    override fun startFreshMix(choice: FreshMixChoice) {
        if (!freshMixAvailable()) {
            _state.value = _state.value.copy(
                freshMixPrompt = FreshMixPrompt.Hidden,
                playbackNotice = "Fresh mixes need online recommendations turned on",
            )
            return
        }
        val recent = recentQueueSongs()
        _state.value = _state.value.copy(freshMixPrompt = choice.startingPrompt())
        freshMixJob?.cancel()
        freshMixJob = scope.launch {
            val built = try {
                buildFreshMix(choice, recent)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Fresh mix failed", error)
                FreshMixBuild.Failed("Couldn't build a fresh mix. Check your connection and try again.")
            }
            when (built) {
                is FreshMixBuild.Failed -> {
                    recommendationRepository.get().clearSongRadio()
                    _state.value = _state.value.copy(freshMixPrompt = FreshMixPrompt.Failed(built.message, ++freshMixOfferId))
                }
                is FreshMixBuild.Ready -> {
                    setRadioSeed(built.seed)
                    play()
                    built.radio?.let(::appendRadioItems)
                    _state.value = _state.value.copy(
                        freshMixPrompt = FreshMixPrompt.Hidden,
                        playbackNotice = if (built.radio == null) {
                            "Couldn't find similar songs, so only “${built.seed.title}” will play"
                        } else {
                            _state.value.playbackNotice
                        },
                    )
                }
            }
        }
    }

    /** Finds the seed, then waits for its radio, so the mix starts whole instead of trickling in. */
    private suspend fun buildFreshMix(choice: FreshMixChoice, recent: List<Song>): FreshMixBuild = coroutineScope {
        when (choice) {
            FreshMixChoice.Surprise -> {
                val song = freshMixSeedPicker.pick(
                    recentArtists = recent.map(Song::artist),
                    recentSongIds = recent.mapTo(hashSetOf(), Song::id),
                    preferredArtist = repeatAffinityArtist,
                )
                    ?: return@coroutineScope FreshMixBuild.Failed("Play or favourite a few songs from your library first")
                _state.value = _state.value.copy(freshMixPrompt = FreshMixPrompt.Starting(song.title, song.artworkUri))
                buildLibraryMix(song)
            }
            is FreshMixChoice.Library -> buildLibraryMix(choice.song)
            is FreshMixChoice.Online -> {
                val track = choice.track
                val radio = async { freshMixRadio(track.toFreshMixSeed()) }
                val resolved = withTimeoutOrNull(FRESH_MIX_RESOLVE_TIMEOUT_MS) { streamingRepository.resolveToSpec(track) }
                val spec = (resolved as? InamiResult.Success)?.data
                if (spec == null) {
                    radio.cancel()
                    return@coroutineScope FreshMixBuild.Failed("Couldn't play “${track.title}”. Try another song.")
                }
                FreshMixBuild.Ready(
                    seed = spec.copy(
                        title = track.title.ifBlank { spec.title },
                        artist = track.artist?.takeIf(String::isNotBlank) ?: spec.artist,
                        artworkUri = track.thumbnailUrl ?: spec.artworkUri,
                    ),
                    radio = radio.await(),
                )
            }
        }
    }

    override fun insertRadioItem(item: RecommendationCandidate, next: Boolean) {
        if (!streamingRepository.isAvailable) return
        ensureConnected { controller ->
            val existing = (0 until controller.mediaItemCount)
                .firstOrNull { controller.getMediaItemAt(it).mediaId == item.remoteId }
            if (existing != null && existing == controller.currentMediaItemIndex) return@ensureConnected
            val target = if (next) controller.currentMediaItemIndex + 1 else controller.mediaItemCount
            if (existing != null) {
                val to = (if (existing < target) target - 1 else target).coerceIn(0, controller.mediaItemCount - 1)
                controller.moveMediaItem(existing, to)
                return@ensureConnected
            }
            controller.addMediaItem(
                target.coerceIn(0, controller.mediaItemCount),
                MediaItemMapper.fromSpec(item.toPendingSpec()),
            )
            polishUpcomingMetadata(controller)
        }
    }

    private suspend fun buildLibraryMix(song: Song): FreshMixBuild {
        val seed = try {
            freshMixSeedPicker.radioSeed(song)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Fresh mix YouTube match failed", error)
            RecommendationSeed(videoId = null, title = song.title, artist = song.artist, localSongId = song.id)
        }
        return FreshMixBuild.Ready(song.toFreshMixSpec(), freshMixRadio(seed))
    }

    private suspend fun freshMixRadio(seed: RecommendationSeed): List<RecommendationCandidate>? = try {
        recommendationRepository.get().startSongRadio(seed, RADIO_TARGET_SIZE)?.candidates?.takeIf(List<*>::isNotEmpty)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Log.w(TAG, "Fresh mix radio failed", error)
        null
    }

    override fun cancelFreshMix() {
        if (_state.value.freshMixPrompt !is FreshMixPrompt.Starting) return
        freshMixJob?.cancel()
        freshMixJob = null
        recommendationRepository.get().clearSongRadio()
        _state.value = _state.value.copy(freshMixPrompt = FreshMixPrompt.Hidden)
    }

    override fun dismissFreshMix() {
        val prompt = _state.value.freshMixPrompt
        if (prompt is FreshMixPrompt.Offer || prompt is FreshMixPrompt.Failed) {
            _state.value = _state.value.copy(freshMixPrompt = FreshMixPrompt.Hidden)
        }
    }

    override fun queueSimilarSongs(song: Song) {
        if (!freshMixAvailable()) {
            _state.value = _state.value.copy(
                freshMixPrompt = FreshMixPrompt.Hidden,
                playbackNotice = "Queueing similar songs needs online recommendations turned on",
            )
            return
        }
        freshMixJob?.cancel()
        freshMixJob = scope.launch {
            _state.value = _state.value.copy(
                freshMixPrompt = FreshMixPrompt.Starting(song.title, song.artworkUri, similar = true),
            )
            val radio = try {
                freshMixRadio(song.similarSongsSeed())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Similar songs radio failed", error)
                null
            }
            radio?.let(::appendRadioItems)
            _state.value = _state.value.copy(
                freshMixPrompt = FreshMixPrompt.Hidden,
                playbackNotice = when {
                    radio == null -> "Couldn't find songs similar to “${song.title}”"
                    radio.size == 1 -> "Found 1 similar song and added it to the queue"
                    else -> "Found ${radio.size} similar songs and added them to the queue"
                },
            )
        }
    }

    private suspend fun Song.similarSongsSeed(): RecommendationSeed = if (source == SongSource.STREAM) {
        RecommendationSeed(
            videoId = null,
            title = title,
            artist = artist,
            album = album.takeIf(String::isNotBlank),
            sourceUrl = streamSourceUrl,
        )
    } else {
        try {
            freshMixSeedPicker.radioSeed(this)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Similar songs seed match failed", error)
            RecommendationSeed(videoId = null, title = title, artist = artist, localSongId = id)
        }
    }

    private fun FreshMixChoice.startingPrompt(): FreshMixPrompt.Starting = when (this) {
        FreshMixChoice.Surprise -> FreshMixPrompt.Starting()
        is FreshMixChoice.Library -> FreshMixPrompt.Starting(song.title, song.artworkUri)
        is FreshMixChoice.Online -> FreshMixPrompt.Starting(track.title, track.thumbnailUrl)
    }

    private fun RemoteTrack.toFreshMixSeed() = RecommendationSeed(
        videoId = youtubeInfo?.videoId ?: youtubeVideoIdOf(sourceUrl),
        title = title,
        artist = artist.orEmpty(),
        album = album,
        sourceUrl = sourceUrl,
    )

    private sealed interface FreshMixBuild {
        data class Ready(val seed: MediaItemSpec, val radio: List<RecommendationCandidate>?) : FreshMixBuild
        data class Failed(val message: String) : FreshMixBuild
    }

    private fun freshMixAvailable(): Boolean =
        autoplaySimilarSongs && !offlineMode && streamingRepository.isAvailable

    private fun hideFreshMixOffer() {
        if (_state.value.freshMixPrompt is FreshMixPrompt.Offer) {
            _state.value = _state.value.copy(freshMixPrompt = FreshMixPrompt.Hidden)
        }
    }

    private fun restartListeningStreak() {
        listeningStreak.reset(SystemClock.elapsedRealtime())
        streakItemIndex = C.INDEX_UNSET
        repeatAffinityArtist = null
        hideFreshMixOffer()
    }

    private fun trackListeningStreak(mediaItem: MediaItem?, reason: Int) {
        val player = controller ?: return
        val index = player.currentMediaItemIndex
        val previousIndex = streakItemIndex
        streakItemIndex = index
        if (mediaItem == null || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
        val maskedAutoSkip = mediaItem.mediaId == skippedToMediaId
        val kind = when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> ListeningStreakTracker.Transition.REPEAT
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> ListeningStreakTracker.Transition.COMPLETED
            else -> when {
                previousIndex == C.INDEX_UNSET || previousIndex == index -> return
                maskedAutoSkip -> ListeningStreakTracker.Transition.COMPLETED
                forwardInPlayOrder(player, previousIndex, index) -> ListeningStreakTracker.Transition.FORWARD_SKIP
                else -> ListeningStreakTracker.Transition.JUMP
            }
        }
        val streak = listeningStreak.onTransition(
            kind = kind,
            nowMs = SystemClock.elapsedRealtime(),
            consumesGrace = !maskedAutoSkip,
        )
        if (streak.sameTrackRepeats >= REPEAT_AFFINITY_REPEATS) {
            repeatAffinityArtist = mediaItem.mediaMetadata.artist?.toString()?.takeIf(String::isNotBlank)
        }
        if (kind == ListeningStreakTracker.Transition.FORWARD_SKIP) offerFreshMix(streak)
    }

    private fun forwardInPlayOrder(player: Player, from: Int, to: Int): Boolean {
        if (player.previousMediaItemIndex == from) return true
        val timeline = player.currentTimeline.takeUnless { it.isEmpty } ?: return false
        val next = timeline.getNextWindowIndex(from, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        if (next == C.INDEX_UNSET) return false
        return timeline.getNextWindowIndex(next, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled) == to
    }

    private fun offerFreshMix(streak: ListeningStreakTracker.Streak) {
        if (!streak.canOffer || !freshMixSurfaceVisible || !freshMixSuggestions || !freshMixAvailable()) return
        if (_state.value.freshMixPrompt != FreshMixPrompt.Hidden) return
        if (_state.value.songRadioState is SongRadioState.Building) return
        val signal = recommendationRepository.get().evaluateBored(
            skipsInWindow = streak.skipsInWindow,
            spanMs = streak.spanMs,
            rage = streak.rage,
        )
        if (signal == BoredSignal.NONE) return
        listeningStreak.markOffered(SystemClock.elapsedRealtime())
        _state.value = _state.value.copy(freshMixPrompt = FreshMixPrompt.Offer(signal, ++freshMixOfferId))
    }

    override fun setFreshMixSurfaceVisible(visible: Boolean) {
        if (freshMixSurfaceVisible == visible) return
        freshMixSurfaceVisible = visible
        if (!visible) hideFreshMixOffer()
    }

    private fun recentQueueSongs(): List<Song> {
        val state = _state.value
        val current = state.currentIndex.takeIf { it >= 0 } ?: return listOfNotNull(state.currentSong)
        val window = state.playOrder.takeIf { current in it }?.let { order ->
            val at = order.indexOf(current)
            order.subList((at - RECENT_QUEUE_WINDOW).coerceAtLeast(0), (at + 2).coerceAtMost(order.size))
                .mapNotNull(state.queue::getOrNull)
        } ?: state.queue.subList(
            (current - RECENT_QUEUE_WINDOW).coerceAtLeast(0),
            (current + 2).coerceAtMost(state.queue.size),
        )
        return (window + listOfNotNull(state.currentSong)).distinctBy(Song::id)
    }

    private fun Song.toFreshMixSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )

    override fun playNext(spec: MediaItemSpec) {
        val queued = playableQueue(listOf(spec), startIndex = 0, peerAt = null)?.first?.firstOrNull() ?: return
        ensureConnected { c ->
            val item = MediaItemMapper.fromSpec(queued)
            if (c.mediaItemCount == 0) {
                c.setMediaItems(listOf(item), 0, 0L)
                c.prepare()
                c.play()
            } else {
                val insertAt = (c.currentMediaItemIndex + 1).coerceIn(0, c.mediaItemCount)
                c.addMediaItem(insertAt, item)
            }
        }
    }

    override fun setPendingStreamQueue(
        items: List<MediaItemSpec>,
        startIndex: Int,
        suggestionPlaylist: com.tanos.inami.model.SuggestionPlaylist?,
    ) {
        if (!streamingRepository.isAvailable) return setQueue(items, startIndex)
        restartListeningStreak()
        recommendationRepository.get().clearSongRadio()
        cancelStreamResolve()
        onlineMixer.reset()
        endOnlineRadio()
        resetStreamPreload()
        resetSmartFallbackPreparation(resetSession = true)
        val queue = items.map { it.toPendingSong() }
        val safeIndex = startIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        pendingStreamMediaId = items.getOrNull(safeIndex)?.id
        _state.value = _state.value.copy(
            suggestionPlaylist = suggestionPlaylist,
            currentSong = queue.getOrNull(safeIndex),
            queue = queue,
            currentIndex = safeIndex,
            isPlaying = false,
            isBuffering = true,
            isBufferingIndicatorVisible = true,
            positionMs = 0L,
            durationMs = 0L,
            playbackError = null,
        )
        val peerReady = peerStreamingOn()
        ensureConnected { c ->
            c.stop()
            val mediaItems = items.mapIndexed { index, spec ->
                MediaItemMapper.fromSpec(if (peerReady) spec.awaitingPeerResolve(keepPeer = index == safeIndex) else spec)
            }
            c.setMediaItems(mediaItems, safeIndex,  0L)
            c.playWhenReady = true
        }
    }

    override fun connect() = ensureConnected()

    override fun play() = ensureConnected {
        if (!resolveRestoredCurrent(it)) it.play()
        PlaybackHaptics.playMasterPlay(context)
    }

    private fun resolveRestoredCurrent(c: MediaController): Boolean {
        val item = c.currentMediaItem ?: return false
        if (c.playbackState != Player.STATE_IDLE) return false
        val isStream = MediaItemMapper.isPendingStream(item)
        // A pending remote song is resolved on play whether restored or left pending by a failed resolve.
        if (!MediaItemMapper.isRestored(item) && !MediaItemMapper.isPendingRemote(item)) return false
        if (!isStream && !MediaItemMapper.isPendingRemote(item)) return false
        if (pendingStreamMediaId == item.mediaId) return true
        pendingStreamMediaId = item.mediaId
        c.playWhenReady = true
        val index = c.currentMediaItemIndex
        val positionMs = c.currentPosition.coerceAtLeast(0L)
        if (isStream) {
            resolveStreamItem(index, item, positionMs, playAfter = true)
        } else {
            resolveRemoteItem(index, item, positionMs, playAfter = true)
        }
        return true
    }

    override fun retryCurrent() = ensureConnected {
        _state.value = _state.value.copy(playbackError = null)
        val current = it.currentMediaItem
        // Another device's song always goes back through its resolver; its pending URI is never playable itself.
        if (current != null && MediaItemMapper.sourceOf(current) == SongSource.REMOTE) {
            streamRecoveryMediaId = null
            pendingStreamMediaId = current.mediaId
            it.playWhenReady = true
            resolveRemoteItem(it.currentMediaItemIndex, current, it.currentPosition.coerceAtLeast(0L), playAfter = true)
            return@ensureConnected
        }
        // A failed stream's URL is what failed: retrying asks for a new one instead of replaying the refused one.
        if (it.playerError != null && current != null && MediaItemMapper.sourceOf(current) == SongSource.STREAM) {
            streamRecoveryMediaId = null
            streamRecoveries = 0
            reResolveCurrentStream()
            return@ensureConnected
        }
        it.prepare()
        it.play()
    }

    override fun pause() = ensureConnected {
        it.pause()
        PlaybackHaptics.playMasterPause(context)
    }

    override fun seekTo(positionMs: Long) = ensureConnected {
        val fadeTargetIndex = it.audibleCrossfadeTargetIndex()
        if (fadeTargetIndex != null) it.seekTo(fadeTargetIndex, positionMs) else it.seekTo(positionMs)
        pendingSeekMs = positionMs.coerceAtLeast(0L)
        pendingSeekAtMs = SystemClock.elapsedRealtime()
        seekCount++
        publishPosition(it, positionMs)
    }

    override fun seekToExact(positionMs: Long) = ensureConnected {
        it.sendCustomCommand(InamiCommands.EXACT_NEXT_SEEK, Bundle.EMPTY)
        seekTo(positionMs)
    }

    override fun seekToIndex(index: Int) = ensureConnected {
        if (index in 0 until it.mediaItemCount) it.seekToDefaultPosition(index)
    }

    override fun moveQueueItem(from: Int, to: Int) = ensureConnected {
        val count = it.mediaItemCount
        if (from in 0 until count && to in 0 until count && from != to) it.moveMediaItem(from, to)
    }

    override fun removeQueueItem(index: Int) = ensureConnected {
        if (index in 0 until it.mediaItemCount) it.removeMediaItem(index)
    }

    override fun removeRemoteSongs() = ensureConnected { player ->
        val leaving = (0 until player.mediaItemCount).filterTo(HashSet()) { index ->
            val item = player.getMediaItemAt(index)
            MediaItemMapper.sourceOf(item) == SongSource.REMOTE && !item.playsFromThisPhone()
        }
        if (leaving.isEmpty()) return@ensureConnected
        pendingStreamMediaId = null
        streamRecoveryMediaId = null
        _state.value = _state.value.copy(playbackError = null)
        if (leaving.size == player.mediaItemCount) {
            player.stop()
            player.clearMediaItems()
            return@ensureConnected
        }
        val current = player.currentMediaItemIndex
        if (current in leaving) {
            val next = ((current + 1) until player.mediaItemCount).firstOrNull { it !in leaving }
                ?: (0 until current).first { it !in leaving }
            player.seekTo(next, 0L)
        }
        leaving.sortedDescending().forEach(player::removeMediaItem)
    }

    private fun MediaItem.playsFromThisPhone(): Boolean =
        localConfiguration?.uri?.scheme.let { it == "content" || it == "file" }

    override fun removeRecycledSongs(songIds: Set<Long>) {
        if (songIds.isEmpty() || _state.value.queue.none { it.id in songIds }) return
        ensureConnected { player ->
            val queueLocalSongIds = (0 until player.mediaItemCount)
                .map { index -> localSongId(player.getMediaItemAt(index)) }
            val currentIndex = player.displayedMediaItemIndex(crossfadeTargetMediaId)
            val forwardTraversal = buildList {
                val timeline = player.currentTimeline
                if (!timeline.isEmpty && currentIndex in 0 until timeline.windowCount) {
                    var index = timeline.getNextWindowIndex(
                        currentIndex,
                        if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode,
                        player.shuffleModeEnabled,
                    )
                    while (index != C.INDEX_UNSET && index !in this) {
                        add(index)
                        index = timeline.getNextWindowIndex(
                            index,
                            Player.REPEAT_MODE_OFF,
                            player.shuffleModeEnabled,
                        )
                    }
                }
            }
            val transition = planRecycledQueueTransition(
                queueLocalSongIds = queueLocalSongIds,
                currentIndex = currentIndex,
                forwardTraversal = forwardTraversal,
                recycledSongIds = songIds,
            )
            if (transition.removalIndicesDescending.isEmpty()) return@ensureConnected

            if (transition.clearPlayback) {
                recommendationRepository.get().clearSongRadio()
                radioRefillJob?.cancel()
                radioRefillJob = null
                resetStreamPreload()
                resetSmartFallbackPreparation(resetSession = true)
                pendingStreamMediaId = null
                crossfadeTarget = null
                player.playWhenReady = false
                player.stop()
                player.clearMediaItems()
                pushState(player)
                _state.value = _state.value.copy(
                    playbackError = null,
                    playbackNotice = null,
                )
                observeActiveSong(null)
                return@ensureConnected
            }

            if (transition.nextIndex != null) {
                listeningStreak.suppressNextTransition()
                player.seekToDefaultPosition(transition.nextIndex)
            }
            transition.removalIndicesDescending.forEach(player::removeMediaItem)
            pushState(player)
            observeActiveSong(player.currentMediaItem)
        }
    }

    override fun skipToNext() = ensureConnected {
        it.currentMediaItem?.mediaId?.let(recommendationRepository.get()::recordSongRadioSkip)
        it.seekToNextMediaItem()
        PlaybackHaptics.playSkipNext(context)
    }

    override fun skipToPrevious() = ensureConnected {
        it.seekToPreviousMediaItem()
        PlaybackHaptics.playSkipPrev(context)
    }

    override fun setRepeatMode(mode: RepeatMode) = ensureConnected {
        it.repeatMode = mode.toPlayerRepeat()
        if (mode != RepeatMode.OFF) {
            PlaybackHaptics.playRewindSlip(context)
        }
    }

    override fun setShuffleEnabled(enabled: Boolean) = ensureConnected {
        it.shuffleModeEnabled = enabled
        PlaybackHaptics.playSmartShuffle(context)
    }

    override fun setFavorite(mediaId: Long, favorite: Boolean) {
        _state.value = _state.value.copy(
            favoriteSongIds = _state.value.favoriteSongIds.let {
                if (favorite) it + mediaId else it - mediaId
            },
        )
        scope.launch { favoritesRepository.setFavorite(mediaId, favorite) }
    }

    override fun enqueueResolved(spec: MediaItemSpec) {
        val queued = playableQueue(listOf(spec), startIndex = 0, peerAt = null)?.first?.firstOrNull() ?: return
        ensureConnected { c ->
            val item = MediaItemMapper.fromSpec(queued)
            c.addMediaItem(item)
            if (c.mediaItemCount == 1) {
                c.prepare()
                c.play()
            }
        }
    }

    override fun reResolveCurrentStream() {
        if (reResolvingStream) return
        ensureConnected { c ->
            val index = c.currentMediaItemIndex
            val item = c.currentMediaItem ?: return@ensureConnected
            if (MediaItemMapper.sourceOf(item) != SongSource.STREAM) return@ensureConnected
            resolveStreamItem(
                index = index,
                item = item,
                positionMs = c.currentPosition.coerceAtLeast(0L),
                playAfter = c.playWhenReady,
                forceRefresh = true,
            )
        }
    }

    /**
     * A song already complete in the media cache: played with a [notice] when every resolver failed (offline, YouTube
     * refusing), and without one to save data. Partial copies never play, since they would stop mid-song.
     */
    private suspend fun playCachedCopy(
        index: Int,
        item: MediaItem,
        sourceUrl: String,
        positionMs: Long,
        playAfter: Boolean,
        notice: Boolean = true,
    ): Boolean {
        val copy = withContext(ioDispatcher) { runCatching { streamMediaCache.cachedCopy(sourceUrl) }.getOrNull() }
            ?: return false
        val ctrl = controller ?: return false
        if (index !in 0 until ctrl.mediaItemCount || ctrl.getMediaItemAt(index).mediaId != item.mediaId) return false
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val spec = MediaItemSpec(
            id = item.mediaId,
            uri = copy.uri,
            title = title,
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
            artworkUri = item.mediaMetadata.artworkUri?.toString(),
            source = SongSource.STREAM,
            mimeType = copy.mimeType,
            sourceUrl = sourceUrl,
            sourceBackend = MediaItemMapper.streamBackendOf(item),
        )
        val cachedItem = MediaItemMapper.fromSpec(spec).let { if (MediaItemMapper.isPolished(item)) it.keepingPolishOf(item) else it }
        if (pendingStreamMediaId == item.mediaId) pendingStreamMediaId = null
        ctrl.replaceMediaItem(index, cachedItem)
        ctrl.seekTo(index, positionMs)
        ctrl.prepare()
        if (playAfter) ctrl.play()
        _state.value = _state.value.copy(
            playbackError = null,
            streamErrors = emptyList(),
            playbackNotice = if (!notice) {
                _state.value.playbackNotice
            } else if (title.isNotBlank()) {
                "Playing the saved copy of \u201c$title\u201d: its stream couldn't load."
            } else {
                "Playing a saved copy: the stream couldn't load."
            },
        )
        return true
    }

    private fun resolveStreamItem(
        index: Int,
        item: MediaItem,
        positionMs: Long,
        playAfter: Boolean,
        forceRefresh: Boolean = false,
    ) {
        // A resolve for another item is stale (the user moved on): dropping the new request instead left the
        // tapped song stopped, and the stale one's failure handling could skip within the new queue.
        if (reResolvingStream && streamResolveMediaId == item.mediaId) return
        run {
            val sourceUrl = MediaItemMapper.streamSourceUrlOf(item) ?: return
            val backend = MediaItemMapper.streamBackendOf(item)
                ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() }
                ?: return
            streamResolveJob?.cancel()
            streamResolveMediaId = item.mediaId
            streamResolveJob = scope.launch {
                try {
                    if (aiMusicBlocklist.current().blocks(item)) {
                        controller?.let { dropAiMusic(it, item) }
                        return@launch
                    }
                    if (prefersStreamedCopy && !forceRefresh && playCachedCopy(index, item, sourceUrl, positionMs, playAfter, notice = false)) {
                        return@launch
                    }
                    val rawTrack = RemoteTrack(
                        sourceId = item.mediaId,
                        sourceUrl = sourceUrl,
                        title = item.mediaMetadata.title?.toString().orEmpty(),
                        artist = item.mediaMetadata.artist?.toString(),
                        thumbnailUrl = item.mediaMetadata.artworkUri?.toString(),
                        backend = backend,
                    )
                    val track = rawTrack.applyMinimalQuickFilter(minimalQuickFilterEnabled) ?: rawTrack
                    // Names already cleaned up (also before the app was closed) are reused instead of looked up again.
                    val alreadyPolished = MediaItemMapper.isPolished(item)
                    val enriched = if (autoEnrichMetadataEnabled && !alreadyPolished) {
                        scope.async {
                            runCatching { streamingRepository.cleanTrackMetadata(track) }.getOrDefault(track)
                                .let { it.applyMinimalQuickFilter(minimalQuickFilterEnabled) ?: it }
                        }
                    } else {
                        null
                    }
                    val resolved = async {
                        streamingRepository.resolveToSpec(
                            track = track,
                            forceRefresh = forceRefresh,
                        )
                    }.await()
                    if (resolved is InamiResult.Success) {
                        val enrichedNow = enriched?.takeIf { it.isCompleted }?.await()
                        val metadata = enrichedNow ?: track
                        val spec = resolved.data.copy(
                            title = metadata.title,
                            artist = metadata.artist?.visibleTextOrNull() ?: resolved.data.artist,
                            artworkUri = metadata.thumbnailUrl ?: resolved.data.artworkUri,
                        )
                        val resolvedItem = MediaItemMapper.fromSpec(spec)
                        val newItem = when {
                            alreadyPolished -> resolvedItem.keepingPolishOf(item)
                            enrichedNow != null -> MediaItemMapper.markPolished(resolvedItem)
                            else -> resolvedItem
                        }
                        val sameUri = forceRefresh &&
                            item.localConfiguration?.uri == newItem.localConfiguration?.uri &&
                            item.localConfiguration?.mimeType == newItem.localConfiguration?.mimeType
                        if (sameUri) {
                            val expired = item.localConfiguration?.uri?.toString()
                                ?.let { com.tanos.inami.network.expiryFromUrl(it) }
                                ?.let { it <= System.currentTimeMillis() }
                                ?: false
                            if (expired) {
                                _state.value = _state.value.copy(
                                    playbackError = "Stream refresh returned the same unplayable media URL.",
                                )
                                controller?.let { liveController -> skipUnplayableStream(liveController, item) }
                            }
                            return@launch
                        }
                        controller?.let { ctrl ->
                            if (
                                index in 0 until ctrl.mediaItemCount &&
                                ctrl.getMediaItemAt(index).mediaId == item.mediaId
                            ) {
                                if (pendingStreamMediaId == item.mediaId) pendingStreamMediaId = null
                                smartFallbackUnavailableRemoteIds.remove(item.mediaId)
                                if (_state.value.streamErrors.isNotEmpty()) {
                                    _state.value = _state.value.copy(streamErrors = emptyList())
                                }
                                ctrl.replaceMediaItem(index, newItem)
                                ctrl.seekTo(index, positionMs)
                                ctrl.prepare()
                                if (playAfter) ctrl.play()
                            }
                        }
                        if (enriched != null && !enriched.isCompleted) {
                            scope.launch { applyLateMetadata(item.mediaId, enriched.await()) }
                        }
                    } else if (resolved.isAiMusicBlock()) {
                        controller?.let { dropAiMusic(it, item) }
                    } else if (resolved is InamiResult.Error) {
                        _state.value = _state.value.copy(
                            playbackError = "Stream URL refresh failed: ${resolved.throwable.userFacingMessage()}",
                            streamErrors = resolved.throwable.streamFailures(),
                        )
                        if (playCachedCopy(index, item, sourceUrl, positionMs, playAfter)) return@launch
                        controller?.let { liveController ->
                            if (skipUnplayableStream(liveController, item)) return@let
                            recoverFailedRemote(
                                player = liveController,
                                failedIndex = index,
                                failedItem = item,
                                failureKind = SmartShuffleFallbackPolicy.classifyResolverFailure(
                                    httpStatus = resolved.throwable.httpStatusCode(),
                                    timedOut = false,
                                ),
                            )
                            settleUnplayable(liveController)
                        }
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _state.value = _state.value.copy(
                        playbackError = "Stream URL refresh failed: ${error.userFacingMessage()}",
                        streamErrors = error.streamFailures(),
                    )
                    if (playCachedCopy(index, item, sourceUrl, positionMs, playAfter)) return@launch
                    controller?.let { liveController ->
                        if (skipUnplayableStream(liveController, item)) return@let
                        recoverFailedRemote(
                            player = liveController,
                            failedIndex = index,
                            failedItem = item,
                            failureKind = SmartShuffleFallbackPolicy.classifyResolverFailure(
                                httpStatus = error.httpStatusCode(),
                                timedOut = false,
                            ),
                        )
                        settleUnplayable(liveController)
                    }
                }
            }
        }
    }

    private fun applyLateMetadata(mediaId: String, metadata: RemoteTrack) {
        val live = controller ?: return
        val index = live.indexOfMediaId(mediaId).takeIf { it != C.INDEX_UNSET } ?: return
        val current = live.getMediaItemAt(index)
        if (MediaItemMapper.isPendingStream(current)) return
        live.replaceMediaItem(
            index,
            MediaItemMapper.withPolishedMetadata(current, metadata.title, metadata.artist, metadata.thumbnailUrl),
        )
    }

    override fun preloadArtwork(url: String?) {
        if (!offlineMode) artworkPrefetcher.prefetch(url)
    }

    override fun preloadStreamHead(spec: MediaItemSpec) {
        preloadArtwork(spec.artworkUri)
        if (!onlineSongPreloadingEnabled || offlineMode) return
        appScope.launch(ioDispatcher) {
            try {
                streamMediaCache.preloadHead(spec, ioDispatcher)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
            }
        }
    }

    override fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec) {
        ensureConnected { c ->
            val index = c.currentMediaItemIndex
                .takeIf { it in 0 until c.mediaItemCount }
                ?: _state.value.currentIndex.takeIf { it in 0 until c.mediaItemCount }
                ?: return@ensureConnected
            val current = c.currentMediaItem ?: c.getMediaItemAt(index)
            if (current.mediaId != mediaId) return@ensureConnected
            if (MediaItemMapper.isPendingStream(current) && spec.awaitingPeerResolve(keepPeer = true) !== spec) {
                if (streamResolveJob?.isActive != true || streamResolveMediaId != current.mediaId) {
                    resolveStreamItem(index = index, item = current, positionMs = 0L, playAfter = true)
                }
                return@ensureConnected
            }
            // The controller may have resolved and started this item itself while the caller was still
            val alreadyPlayable = !MediaItemMapper.isPendingStream(current) &&
                c.playbackState != Player.STATE_IDLE && c.playerError == null
            if (alreadyPlayable) {
                c.replaceMediaItem(index, MediaItemMapper.withPolishedMetadata(current, spec.title, spec.artist, spec.artworkUri))
                return@ensureConnected
            }
            pendingStreamMediaId = null
            val positionMs = c.currentPosition.coerceAtLeast(0L)
            val wasPlaying = c.playWhenReady
            val newItem = MediaItemMapper.fromSpec(spec)
            if (index in 0 until c.mediaItemCount) {
                c.replaceMediaItem(index, newItem)
                c.seekTo(index, positionMs)
                c.prepare()
                if (wasPlaying) c.play()
            }
        }
    }

    override fun replaceWhenSilent(mediaId: String, spec: MediaItemSpec) {
        ensureConnected { c ->
            silentSwaps[mediaId] = spec
            applySilentSwaps(c)
        }
    }

    private fun applySilentSwaps(player: Player) {
        if (silentSwaps.isEmpty()) return
        val pending = silentSwaps.entries.iterator()
        while (pending.hasNext()) {
            val (mediaId, spec) = pending.next()
            val index = player.indexOfMediaId(mediaId)
            if (index == C.INDEX_UNSET) {
                pending.remove()
                continue
            }
            val isCurrent = index == player.currentMediaItemIndex
            val state = player.playbackState
            if (isCurrent && player.playWhenReady && state != Player.STATE_ENDED && state != Player.STATE_IDLE) continue
            pending.remove()
            val positionMs = player.currentPosition.coerceAtLeast(0L)
            player.replaceMediaItem(index, MediaItemMapper.fromSpec(spec))
            if (isCurrent && state != Player.STATE_ENDED) {
                player.seekTo(index, positionMs)
                player.prepare()
            }
        }
    }

    override fun failStream(mediaId: String, message: String) {
        ensureConnected { c ->
            if (c.currentMediaItem?.mediaId != mediaId) return@ensureConnected
            pendingStreamMediaId = null
            c.stop()
            _state.value = _state.value.copy(playbackError = message, playbackNotice = null)
        }
    }

    override fun release() {
        freshMixJob?.cancel()
        onlineMixer.release()
        endOnlineRadio()
        recommendationRepository.get().clearSongRadio()
        radioRefillJob?.cancel()
        tickerJob?.cancel()
        activeSongObserverJob?.cancel()
        observedSongId = null
        connectJob?.cancel()
        scope.launch {
            controller?.let {
                it.removeListener(listener)
                it.release()
            }
            controller = null
        }
    }

    private fun observeActiveSong(mediaItem: MediaItem?) {
        val songId = mediaItem?.mediaId?.toLongOrNull()
        if (songId == observedSongId) return

        observedSongId = songId
        activeSongObserverJob?.cancel()
        activeSongObserverJob = songId?.let { id ->
            musicRepository.observeSong(id)
                .onEach { song -> song?.let(::refreshQueuedSongMetadata) }
                .launchIn(scope)
        }
    }

    private fun refreshQueuedSongMetadata(song: Song) {
        val liveController = controller ?: return
        val mediaId = song.id.toString()
        for (index in 0 until liveController.mediaItemCount) {
            val item = liveController.getMediaItemAt(index)
            if (item.mediaId == mediaId && !MediaItemMapper.hasSongMetadata(item, song)) {
                liveController.replaceMediaItem(index, MediaItemMapper.withSongMetadata(item, song))
            }
        }
    }

    /** Reuses Song instances so queue comparisons hit the identity check instead of deep equals. */
    private var queueSongs = IdentityHashMap<MediaItem, Song>()

    private fun queueSongsOf(player: Player): List<Song> {
        val previous = queueSongs
        val next = IdentityHashMap<MediaItem, Song>(player.mediaItemCount)
        val songs = List(player.mediaItemCount) { index ->
            val item = player.getMediaItemAt(index)
            (previous[item] ?: item.toSong()).also { next[item] = it }
        }
        queueSongs = next
        return songs
    }

    private var loggedQueueSignature: String? = null

    private fun logQueueChange(order: List<Int>, current: Int, size: Int, shuffling: Boolean, smart: Boolean) {
        val signature = "$size|$current|$shuffling|$smart|" + order.take(10) + "|" + order.hashCode()
        if (signature == loggedQueueSignature) return
        loggedQueueSignature = signature
        Log.i(
            "InamiQueue",
            "order=${order.take(10)} size=$size current=$current shuffle=$shuffling smart=$smart hash=${order.hashCode()}",
        )
    }

    private fun pushState(player: Player) {
        val items = queueSongsOf(player)
        val displayedIndex = player.displayedMediaItemIndex(crossfadeTargetMediaId)
        val displayedItem = displayedIndex.takeIf { it in 0 until player.mediaItemCount }
            ?.let(player::getMediaItemAt)
        val pendingId = pendingStreamMediaId
        if (pendingId != null && player.playbackState == Player.STATE_IDLE) {
            resetBufferingIndicator()
            val pendingSong = displayedItem?.takeIf { it.mediaId == pendingId }?.toSong()
                ?: _state.value.currentSong
            val queue = if (items.isNotEmpty()) items else _state.value.queue
            _state.value = _state.value.copy(
                currentSong = pendingSong,
                queue = queue,
                currentIndex = if (displayedItem?.mediaId == pendingId) displayedIndex else _state.value.currentIndex,
                isPlaying = false,
                isBuffering = true,
                isBufferingIndicatorVisible = true,
                positionMs = 0L,
                durationMs = 0L,
                playbackError = null,
            )
            return
        }
        val playOrder = buildList {
            val timeline = player.currentTimeline
            if (!timeline.isEmpty && displayedIndex in 0 until timeline.windowCount) {
                var index = timeline.getFirstWindowIndex(player.shuffleModeEnabled)
                while (index != C.INDEX_UNSET && size < timeline.windowCount) {
                    add(index)
                    index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                }
            }
        }
        logQueueChange(playOrder, displayedIndex, items.size, player.shuffleModeEnabled, smartShuffleEnabled)
        val isStream = displayedItem?.let { MediaItemMapper.sourceOf(it) == SongSource.STREAM } ?: false
        val isBufferingNow = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        val visibleStreamBuffering = updateBufferingIndicator(
            player = player,
            mediaId = displayedItem?.mediaId,
            isStream = isStream,
            isBuffering = isBufferingNow,
        )
        val publishedBuffering = if (isStream) visibleStreamBuffering else isBufferingNow
        val fadeTarget = player.crossfadeDisplayedTarget()

        _state.value = _state.value.copy(
            currentSong = displayedItem?.let { queueSongs[it] ?: it.toSong() },
            queue = items,
            currentIndex = displayedIndex,
            playOrder = playOrder,
            mixedInSongIds = onlineMixer.mixedInSongIds,
            onlineRadioShuffle = isOnlineRadioActive(player),
            onlineRadioOnHold = onlineRadioHoldAvailable(),
            isPlaying = player.isPlaying,
            isBuffering = isBufferingNow,
            isBufferingIndicatorVisible = publishedBuffering,
            positionMs = fadeTarget?.positionAt(SystemClock.elapsedRealtime()) ?: player.currentPosition.coerceAtLeast(0L),
            durationMs = fadeTarget?.durationMs?.takeIf { it > 0L } ?: player.duration.coerceAtLeast(0L),
            repeatMode = player.repeatMode.toDomainRepeat(),
            shuffleEnabled = player.shuffleModeEnabled,
            playbackError = if (player.playbackState == Player.STATE_READY) null else _state.value.playbackError,
        )
        publishPosition(player)
    }

    private fun improveStreamArtwork(player: Player) {
        val item = player.currentMediaItem
        if (item !== artworkItem) {
            artworkJob?.cancel()
            artworkJob = null
            artworkItem = item
        }
        if (!player.playWhenReady || item == null || artworkJob != null ||
            MediaItemMapper.sourceOf(item) != SongSource.STREAM || MediaItemMapper.isPendingStream(item)) return
        if (MediaItemMapper.streamBackendOf(item) == StreamSource.SOULSEEK.name && item.mediaMetadata.artworkUri != null) return
        if (com.tanos.inami.common.LibraryStreams.isLibraryId(item.mediaId.toLongOrNull()) && item.mediaMetadata.artworkUri != null) return
        artworkJob = scope.launch {
            val song = item.toSong()
            val artwork = artworkMatcher.match(song.artist, song.title, song.album, song.durationMs, artworkSettings) ?: return@launch
            artworkPrefetcher.prefetch(artwork)
            if (player.currentMediaItem !== item ||
                !com.tanos.inami.data.metadata.StreamArtworkMatcher.enabled(artworkSettings) ||
                item.mediaMetadata.artworkUri?.toString() == artwork) return@launch
            val replacement = item.buildUpon().setMediaMetadata(
                item.mediaMetadata.buildUpon().setArtworkUri(android.net.Uri.parse(artwork)).build()
            ).build()
            artworkItem = replacement
            player.replaceMediaItem(player.currentMediaItemIndex, replacement)
        }
    }

    private fun updateBufferingIndicator(
        player: Player,
        mediaId: String?,
        isStream: Boolean,
        isBuffering: Boolean,
    ): Boolean {
        if (!isStream || !isBuffering || mediaId == null) {
            resetBufferingIndicator()
            return false
        }
        if (bufferingIndicatorMediaId != mediaId) {
            resetBufferingIndicator()
            bufferingIndicatorMediaId = mediaId
        }
        if (bufferingIndicatorVisible) return true
        if (bufferingIndicatorJob?.isActive != true) {
            bufferingIndicatorJob = scope.launch {
                delay(BUFFERING_INDICATOR_DELAY_MS)
                bufferingIndicatorJob = null
                val liveItem = player.currentMediaItem
                val stillBuffering = liveItem?.mediaId == mediaId &&
                    MediaItemMapper.sourceOf(liveItem) == SongSource.STREAM &&
                    player.playWhenReady &&
                    player.playbackState == Player.STATE_BUFFERING
                if (stillBuffering) {
                    bufferingIndicatorVisible = true
                    PlaybackHaptics.playBufferStutter(context)
                    pushState(player)
                }
            }
        }
        return false
    }

    private fun resetBufferingIndicator() {
        bufferingIndicatorJob?.cancel()
        bufferingIndicatorJob = null
        bufferingIndicatorMediaId = null
        bufferingIndicatorVisible = false
    }

    private fun Player.audibleCrossfadeTargetIndex(): Int? {
        val target = crossfadeTarget?.takeIf { currentMediaItem?.mediaId != it.mediaId } ?: return null
        return displayedMediaItemIndex(target.mediaId).takeIf { it != currentMediaItemIndex }
    }

    private fun Player.crossfadeDisplayedTarget(): CrossfadeTarget? = resolveDisplayedCrossfadeTarget(
        target = crossfadeTarget,
        currentIndex = currentMediaItemIndex,
        currentMediaId = currentMediaItem?.mediaId,
        mediaIds = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId },
    )

    private fun Player.displayedMediaItemIndex(crossfadeMediaId: String?): Int {
        return resolveDisplayedMediaItemIndex(
            currentIndex = currentMediaItemIndex,
            mediaIds = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId },
            crossfadeMediaId = crossfadeMediaId,
        )
    }

    private fun manageTicker(player: Player) {
        if (player.isPlaying) {
            if (tickerJob?.isActive == true) return
            tickerJob = scope.launch {
                while (isActive) {
                    delay(POSITION_POLL_MS)
                    publishPosition(player)
                    maybeRefreshExpiringStream(player)
                    maybePreloadUpcomingStreams(player)
                    onlineMixer.onTick(player, player.currentPosition, onlineMixSettings, isOnlineMixActive(player))
                    maybeStartOnlineRadio(player)
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun publishPosition(player: Player, explicitPositionMs: Long? = null) {
        val nowMs = SystemClock.elapsedRealtime()
        val requested = pendingSeekMs
        val heldPositionMs = if (explicitPositionMs != null || requested == null) {
            null
        } else if (
            abs(player.currentPosition - requested) <= PENDING_SEEK_TOLERANCE_MS ||
            nowMs - pendingSeekAtMs >= PENDING_SEEK_TIMEOUT_MS
        ) {
            pendingSeekMs = null
            null
        } else {
            requested
        }
        val fadeTarget = if (explicitPositionMs == null && heldPositionMs == null) {
            player.crossfadeDisplayedTarget()
        } else {
            null
        }
        val positionMs = (explicitPositionMs ?: heldPositionMs ?: fadeTarget?.positionAt(nowMs) ?: player.currentPosition)
            .coerceAtLeast(0L)
        _positionState.value = PlaybackPositionState(
            positionMs = positionMs,
            bufferedPositionMs = if (fadeTarget != null) positionMs else player.bufferedPosition.coerceAtLeast(0L),
            sampledAtElapsedRealtimeMs = nowMs,
            seekCount = seekCount,
        )
    }

    /**
     * A signed stream URL dies before a long song ends. Refreshing shortly before it expires keeps the player on a
     * live URL instead of waiting for the 403 that would stop the song.
     */
    private fun maybeRefreshExpiringStream(player: Player) {
        if (reResolvingStream) return
        val item = player.currentMediaItem ?: return
        if (MediaItemMapper.sourceOf(item) != SongSource.STREAM) return
        val uri = item.localConfiguration?.uri?.toString() ?: return
        val expiresAt = com.tanos.inami.network.expiryFromUrl(uri) ?: return
        val remaining = expiresAt - System.currentTimeMillis()
        if (remaining !in 1..STREAM_REFRESH_AHEAD_MS) return
        val now = SystemClock.elapsedRealtime()
        if (item.mediaId == streamRefreshMediaId && now - streamRefreshAtMs < STREAM_REFRESH_RETRY_MS) return
        streamRefreshMediaId = item.mediaId
        streamRefreshAtMs = now
        reResolveCurrentStream()
    }

    private fun maybePreloadUpcomingStreams(player: Player) {
        if (!onlineSongPreloadingEnabled || offlineMode) return
        if (isSmartFallbackActive(player)) {
            maybePrepareSmartShuffleFallback(player)
            return
        }
        val currentItem = player.currentMediaItem ?: return
        val early = earlyStreamPreload
        val peers = peerStreamingOn()
        val preloadAfterMs = when {
            peers -> PEER_PRELOAD_DELAY_MS
            early -> EARLY_STREAM_PRELOAD_DELAY_MS
            else -> STREAM_PRELOAD_DELAY_MS
        }
        if (
            player.currentPosition < preloadAfterMs ||
            (!early && !peers && !MediaItemMapper.isStream(currentItem)) ||
            streamPreloadAnchorMediaId == currentItem.mediaId
        ) {
            return
        }
        val targetIndices = if (peers) {
            listOfNotNull(
                player.nextMediaItemIndex.takeIf { index ->
                    index != C.INDEX_UNSET && index in 0 until player.mediaItemCount &&
                        MediaItemMapper.isStream(player.getMediaItemAt(index))
                },
            )
        } else {
            streamPreloadIndices(
                currentIndex = player.currentMediaItemIndex,
                streamItems = (0 until player.mediaItemCount).map { index ->
                    MediaItemMapper.isStream(player.getMediaItemAt(index))
                },
            )
        }
        if (peers) keepPeerStreams(player)
        if (targetIndices.isEmpty()) return
        streamPreloadAnchorMediaId = currentItem.mediaId
        streamPreloadJob?.cancel()
        streamPreloadJob = scope.launch {
            targetIndices.forEachIndexed { order, index ->
                if (order > 0) delay(STREAM_PRELOAD_STAGGER_MS)
                val liveController = controller ?: return@launch
                if (index !in 0 until liveController.mediaItemCount) return@forEachIndexed
                val pendingItem = liveController.getMediaItemAt(index)
                if (!MediaItemMapper.isPendingStream(pendingItem)) return@forEachIndexed
                val track = pendingItem.toRemoteTrack() ?: return@forEachIndexed
                if (track.backend == StreamSource.SOUNDCLOUD && !peers) return@forEachIndexed
                val resolved = if (peers) streamingRepository.preresolveToSpec(track) else streamingRepository.prefetchToSpec(track)
                if (resolved is InamiResult.Success) {
                    if (
                        index in 0 until liveController.mediaItemCount &&
                        liveController.getMediaItemAt(index).mediaId == pendingItem.mediaId
                    ) {
                        val live = liveController.getMediaItemAt(index)
                        val resolvedItem = MediaItemMapper.fromSpec(resolved.data).keepingPolishOf(live)
                        liveController.replaceMediaItem(index, resolvedItem)
                        preloadStreamHead(resolved.data)
                    }
                }
            }
        }
    }

    private fun isOnlineMixActive(player: Player): Boolean =
        distributionFeatures.onlineMusic && onlineMixSettings.enabled && !onlineRadioSession &&
            !offlineMode && isSmartFallbackActive(player)

    private fun onlineRadioAvailable(): Boolean =
        distributionFeatures.onlineMusic && onlineMixSettings.holdToStart && smartShuffleEnabled && !offlineMode &&
            streamingRepository.isAvailable

    private fun onlineRadioHoldAvailable(): Boolean = onlineRadioAvailable()

    private fun isOnlineRadioActive(player: Player): Boolean =
        onlineRadioAvailable() && onlineRadioArmed && isSmartFallbackActive(player)

    private fun publishOnlineRadioState() {
        val active = controller?.let(::isOnlineRadioActive) ?: false
        val onHold = onlineRadioHoldAvailable()
        val current = _state.value
        if (current.onlineRadioShuffle != active || current.onlineRadioOnHold != onHold) {
            _state.value = current.copy(onlineRadioShuffle = active, onlineRadioOnHold = onHold)
        }
    }

    override fun startOnlineRadioShuffle() {
        if (!onlineRadioHoldAvailable()) return
        onlineRadioArmed = true
        ensureConnected { player ->
            if (player.repeatMode == Player.REPEAT_MODE_ONE) player.repeatMode = Player.REPEAT_MODE_OFF
            if (!player.shuffleModeEnabled) player.shuffleModeEnabled = true
            publishOnlineRadioState()
            maybeStartOnlineRadio(player)
        }
    }

    private fun endOnlineRadio() {
        onlineRadioJob?.cancel()
        onlineRadioJob = null
        onlineRadioSession = false
        onlineRadioRetryAtMs = 0L
    }

    private fun maybeStartOnlineRadio(player: Player) {
        if (onlineRadioSession || !isOnlineRadioActive(player)) return
        // A start that failed (no connection, no match) is tried again a little later instead of never.
        val radioState = _state.value.songRadioState
        val retrying = radioState is SongRadioState.Failed || radioState is SongRadioState.WaitingForConnection
        if (radioState != SongRadioState.Idle && !retrying) return
        if (SystemClock.elapsedRealtime() < onlineRadioRetryAtMs) return
        val item = player.currentMediaItem ?: return
        if (MediaItemMapper.isPendingStream(item) || MediaItemMapper.isPendingRemote(item)) return
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val artist = item.mediaMetadata.artist?.toString().orEmpty()
        if (title.isBlank() || artist.isBlank()) return
        val seedMediaId = item.mediaId
        val localSongId = MediaItemMapper.songIdOf(seedMediaId).takeUnless { MediaItemMapper.isStream(item) }
        onlineRadioSession = true
        onlineRadioJob?.cancel()
        onlineRadioJob = scope.launch {
            val unknown = try {
                val radio = recommendationRepository.get()
                val seed = freshMixSeedPicker.radioSeed(title, artist, item.mediaMetadata.albumTitle?.toString(), localSongId)
                var found = radio.startSongRadio(seed, RADIO_TARGET_SIZE, requireAutoplay = false)
                    ?.candidates?.let { onlineMixRepository.notInLibrary(it) }
                // A page made only of library songs moves on to the next page instead of starting nothing.
                repeat(ONLINE_RADIO_EXTRA_PAGES) {
                    if (found?.isEmpty() == true) {
                        found = radio.continueSongRadio(RADIO_TARGET_SIZE, requireAutoplay = false)
                            ?.candidates?.let { onlineMixRepository.notInLibrary(it) }
                    }
                }
                found
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Online radio failed", error)
                null
            }
            val live = controller ?: return@launch
            if (unknown.isNullOrEmpty()) {
                onlineRadioRetryAtMs = SystemClock.elapsedRealtime() + ONLINE_RADIO_RETRY_MS
                onlineRadioSession = false
                if (_state.value.songRadioState is SongRadioState.Ready) recommendationRepository.get().clearSongRadio()
                return@launch
            }
            if (live.currentMediaItem?.mediaId != seedMediaId) return@launch
            val current = live.currentMediaItemIndex
            if (current + 1 < live.mediaItemCount) live.removeMediaItems(current + 1, live.mediaItemCount)
            if (current > 0) live.removeMediaItems(0, current)
            appendRadioItems(unknown)
        }
    }

    private fun isSmartFallbackActive(player: Player): Boolean =
        smartShuffleEnabled &&
            player.shuffleModeEnabled &&
            player.repeatMode != Player.REPEAT_MODE_ONE

    private fun maybePrepareSmartShuffleFallback(player: Player) {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex !in 0 until player.mediaItemCount) {
            resetSmartFallbackPreparation()
            return
        }
        val remoteItem = player.getMediaItemAt(nextIndex)
        if (remoteItem.mediaId in smartFallbackUnavailableRemoteIds) return
        if (
            !MediaItemMapper.isPendingStream(remoteItem) ||
            !SmartShuffleFallbackPolicy.shouldPrepare(
                durationMs = player.duration,
                positionMs = player.currentPosition,
                isPendingRemote = true,
            )
        ) {
            if (!MediaItemMapper.isPendingStream(remoteItem)) resetSmartFallbackPreparation()
            return
        }
        if (
            smartFallbackAnchorMediaId == remoteItem.mediaId &&
            smartFallbackJob?.isActive == true
        ) {
            return
        }
        startSmartFallbackPreparation(
            player = player,
            remoteItem = remoteItem,
            deadlineMs = SmartShuffleFallbackPolicy.readinessDeadlineMs(
                durationMs = player.duration,
                positionMs = player.currentPosition,
            ),
        )
    }

    private fun prepareDemandedRemote(player: MediaController, remoteItem: MediaItem) {
        if (remoteItem.mediaId in smartFallbackUnavailableRemoteIds) {
            resolveStreamItem(
                index = player.currentMediaItemIndex,
                item = remoteItem,
                positionMs = 0L,
                playAfter = true,
            )
            return
        }
        if (
            smartFallbackAnchorMediaId == remoteItem.mediaId &&
            smartFallbackJob?.isActive == true
        ) {
            return
        }
        startSmartFallbackPreparation(
            player = player,
            remoteItem = remoteItem,
            deadlineMs = SmartShuffleFallbackPolicy.DEMANDED_REMOTE_TIMEOUT_MS,
        )
    }

    private fun startSmartFallbackPreparation(
        player: Player,
        remoteItem: MediaItem,
        deadlineMs: Long,
    ) {
        resetSmartFallbackPreparation()
        smartFallbackAnchorMediaId = remoteItem.mediaId
        val fallbackRequest = buildSmartFallbackRequest(player, remoteItem)
        val readinessStartedAtNs = System.nanoTime()
        val waitMs = if (peerStreamingOn()) deadlineMs.coerceAtLeast(PEER_READY_BUDGET_MS) else deadlineMs
        smartFallbackJob = scope.launch {
            try {
                val fallbackDeferred = async(defaultDispatcher) {
                    fallbackRequest?.let { reserveRelatedLocalFallback(it, remoteItem.mediaId) }
                }
                val remoteDeferred = async {
                    val track = remoteItem.toRemoteTrack()
                    when {
                        track == null -> null
                        peerStreamingOn() -> streamingRepository.preresolveToSpec(track)
                        else -> streamingRepository.prefetchToSpec(track)
                    }
                }
                var resolved = withTimeoutOrNull(waitMs) { remoteDeferred.await() }
                if (resolved.isAiMusicBlock()) {
                    fallbackDeferred.cancel()
                    dropAiMusic(player, remoteItem)
                    return@launch
                }
                if (resolved !is InamiResult.Success && player.currentMediaItem?.mediaId == remoteItem.mediaId) {
                    remoteDeferred.cancel()
                    delay(SECOND_TRY_DELAY_MS)
                    val track = remoteItem.toRemoteTrack()
                    resolved = if (track == null) {
                        resolved
                    } else {
                        withTimeoutOrNull(waitMs) { streamingRepository.resolveToSpec(track = track, forceRefresh = true) }
                    }
                }
                when (resolved) {
                    is InamiResult.Success -> {
                        fallbackDeferred.cancel()
                        replacePreparedRemote(player, remoteItem, resolved.data)
                        smartFallbackSession.resolved(remoteItem.mediaId)
                        recordSmartFallbackDiagnostic(
                            request = fallbackRequest,
                            reason = "RESOLVED",
                            readinessStartedAtNs = readinessStartedAtNs,
                            reservation = null,
                        )
                    }
                    is InamiResult.Error -> {
                        val reservation = fallbackDeferred.await()
                        val failureKind = SmartShuffleFallbackPolicy.classifyResolverFailure(
                            httpStatus = resolved.throwable.httpStatusCode(),
                            timedOut = false,
                        )
                        recordSmartFallbackDiagnostic(
                            request = fallbackRequest,
                            reason = failureKind.name,
                            readinessStartedAtNs = readinessStartedAtNs,
                            reservation = reservation,
                        )
                        recoverWithReservation(
                            player = player,
                            failedItem = remoteItem,
                            reservation = reservation,
                            failureKind = failureKind,
                        )
                    }
                    null, InamiResult.Loading -> {
                        remoteDeferred.cancel()
                        val reservation = fallbackDeferred.await()
                        recordSmartFallbackDiagnostic(
                            request = fallbackRequest,
                            reason = "TIMEOUT",
                            readinessStartedAtNs = readinessStartedAtNs,
                            reservation = reservation,
                        )
                        recoverWithReservation(
                            player = player,
                            failedItem = remoteItem,
                            reservation = reservation,
                            failureKind = SmartShuffleRemoteFailureKind.TEMPORARY,
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } finally {
                if (smartFallbackAnchorMediaId == remoteItem.mediaId) {
                    smartFallbackAnchorMediaId = null
                    smartFallbackJob = null
                    reservedSmartFallback = null
                }
            }
        }
    }

    private fun replacePreparedRemote(
        player: Player,
        expectedItem: MediaItem,
        resolvedSpec: MediaItemSpec,
    ) {
        // The playing entry first (a song can be queued twice); its index may have moved since the lookup began.
        val liveIndex = if (player.currentMediaItem?.mediaId == expectedItem.mediaId) {
            player.currentMediaItemIndex
        } else {
            player.indexOfMediaId(expectedItem.mediaId)
        }
        if (liveIndex == C.INDEX_UNSET) return
        if (player.getMediaItemAt(liveIndex).localConfiguration?.uri != expectedItem.localConfiguration?.uri) return
        val wasCurrent = liveIndex == player.currentMediaItemIndex
        val resolvedItem = MediaItemMapper.fromSpec(resolvedSpec)
        player.replaceMediaItem(liveIndex, resolvedItem)
        if (wasCurrent) {
            player.seekTo(liveIndex, 0L)
            player.prepare()
            player.play()
        }
        if (pendingStreamMediaId == expectedItem.mediaId) pendingStreamMediaId = null
        smartFallbackUnavailableRemoteIds.remove(expectedItem.mediaId)
    }

    private fun buildSmartFallbackRequest(
        player: Player,
        remoteItem: MediaItem,
    ): SmartShuffleFallbackRequest? {
        val primary = lastSuccessfulSmartSeed
            ?: player.currentMediaItem?.let { current ->
                current.toSmartShuffleQueueItem(player.currentMediaItemIndex)
            }
            ?: return null
        val secondary = remoteItem.toSmartShuffleQueueItem(player.indexOfMediaId(remoteItem.mediaId))
            .takeIf { it.title.isNotBlank() || it.artists.isNotEmpty() }
        val nearbyLocalIds = (0 until player.mediaItemCount)
            .mapNotNull { index -> player.getMediaItemAt(index).mediaId.toLongOrNull() }
            .toSet()
        val queueId = (0 until player.mediaItemCount)
            .joinToString(separator = "|") { index -> player.getMediaItemAt(index).mediaId }
        return SmartShuffleFallbackRequest(
            primarySeed = primary,
            secondarySeed = secondary,
            recentHistory = smartShuffleHistory.toList(),
            nearbyLocalSongIds = nearbyLocalIds,
            rejectedLocalSongIds = smartFallbackSession.rejectedLocalSongIds(),
            queueGeneration = queueId.hashCode().toLong(),
            stableQueueId = queueId,
            seed = queueId.hashCode().toLong(),
        )
    }

    private fun MediaItem.titleOrSong(): String = mediaMetadata.title?.toString()?.takeIf(String::isNotBlank) ?: "the song"

    private fun SmartShuffleRemoteFailureKind.reason(): String = when (this) {
        SmartShuffleRemoteFailureKind.TEMPORARY -> "its sources didn't answer in time"
        SmartShuffleRemoteFailureKind.PERMANENT -> "every source refused it"
        SmartShuffleRemoteFailureKind.NOT_ELIGIBLE -> "it can't be streamed"
    }

    private suspend fun reserveRelatedLocalFallback(
        initialRequest: SmartShuffleFallbackRequest,
        remoteMediaId: String,
    ): ReservedSmartFallback? {
        val startedAtNs = System.nanoTime()
        val rejected = initialRequest.rejectedLocalSongIds.toMutableSet()
        repeat(MAX_LOCAL_FALLBACK_ATTEMPTS) { attempt ->
            val result = smartShuffleRepository.selectLocalFallback(
                initialRequest.copy(
                    rejectedLocalSongIds = rejected,
                    seed = initialRequest.seed xor attempt.toLong(),
                ),
            )
            if (result !is SmartShuffleFallbackResult.Found) return null
            val song = musicRepository.getSong(result.localSongId)
            if (song != null && song.sourceUri.isNotBlank() && song.source == SongSource.LOCAL) {
                val reservation = ReservedSmartFallback(
                    remoteMediaId = remoteMediaId,
                    song = song,
                    selectionTimeMs = (System.nanoTime() - startedAtNs) / 1_000_000L,
                )
                reservedSmartFallback = reservation
                return reservation
            }
            rejected += result.localSongId
            smartFallbackSession.rejectLocal(result.localSongId)
        }
        return null
    }

    /**
     * No source could play this online song: move on to the next one with a notice instead of stopping on an error.
     * Smart Shuffle's local stand-in takes precedence, and a run of dead songs stops after a few skips so a queue of
     * broken links cannot loop forever.
     */
    /**
     * No source left and no skip possible (queue end or the skip limit): park the player in an error state instead of
     * leaving the bar spinning on a stream that will never start.
     */
    private fun settleUnplayable(player: Player) {
        if (isSmartFallbackActive(player)) return
        pendingStreamMediaId = null
        if (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE) {
            player.stop()
        }
    }

    private fun skipUnplayableStream(player: Player, failedItem: MediaItem): Boolean {
        if (
            !skipUnplayableStreams ||
            isSmartFallbackActive(player) ||
            MediaItemMapper.sourceOf(failedItem) != SongSource.STREAM ||
            player.currentMediaItem?.mediaId != failedItem.mediaId ||
            !player.hasNextMediaItem() ||
            consecutiveUnplayableSkips >= MAX_CONSECUTIVE_UNPLAYABLE_SKIPS
        ) {
            return false
        }
        consecutiveUnplayableSkips++
        val title = failedItem.mediaMetadata.title?.toString()?.takeIf(String::isNotBlank)
        val nextIndex = player.nextMediaItemIndex
        skippedToMediaId = player.getMediaItemAt(nextIndex).mediaId
        if (pendingStreamMediaId == failedItem.mediaId) pendingStreamMediaId = null
        _state.value = _state.value.copy(
            playbackError = null,
            playbackNotice = if (title != null) {
                "Skipped \u201c$title\u201d because no source could play it."
            } else {
                "Skipped a song no source could play."
            },
        )
        player.seekTo(nextIndex, 0L)
        player.prepare()
        player.play()
        return true
    }

    private fun AiMusicFilter?.blocks(item: MediaItem): Boolean =
        this != null && !isEmpty && MediaItemMapper.sourceOf(item) == SongSource.STREAM &&
            item.toRemoteTrack()?.let { track -> blocks(track) } == true

    private fun InamiResult<*>?.isAiMusicBlock(): Boolean = this is InamiResult.Error && throwable.isAiMusicBlock()

    /** Takes a song by a listed AI artist out of the queue, so a repeated queue never comes back to it. */
    private fun dropAiMusic(player: Player, item: MediaItem) {
        if (pendingStreamMediaId == item.mediaId) pendingStreamMediaId = null
        val isCurrent = player.currentMediaItem?.mediaId == item.mediaId
        val index = if (isCurrent) player.currentMediaItemIndex else player.indexOfMediaId(item.mediaId)
        if (index == C.INDEX_UNSET) return
        if (!isCurrent) {
            player.removeMediaItem(index)
            return
        }
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val next = player.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next == index) {
            player.stop()
            _state.value = _state.value.copy(playbackError = AiMusicBlockedException(title).message)
            return
        }
        skippedToMediaId = player.getMediaItemAt(next).mediaId
        _state.value = _state.value.copy(
            playbackError = null,
            playbackNotice = if (title.isBlank()) "Skipped a song by an AI artist." else "Skipped \u201c$title\u201d: its artist is on your AI music lists.",
        )
        player.seekTo(next, 0L)
        player.removeMediaItem(index)
        player.prepare()
        player.play()
    }

    private fun recoverFailedRemote(
        player: Player,
        failedIndex: Int,
        failedItem: MediaItem,
        failureKind: SmartShuffleRemoteFailureKind,
    ) {
        if (
            failureKind == SmartShuffleRemoteFailureKind.NOT_ELIGIBLE ||
            !isSmartFallbackActive(player) ||
            MediaItemMapper.sourceOf(failedItem) != SongSource.STREAM ||
            failedIndex !in 0 until player.mediaItemCount
        ) {
            return
        }
        val existing = reservedSmartFallback
        if (existing?.remoteMediaId == failedItem.mediaId) {
            activateSmartFallback(player, failedItem, existing, failureKind)
            return
        }
        if (smartFallbackJob?.isActive == true) return
        val fallbackRequest = buildSmartFallbackRequest(player, failedItem) ?: return
        val readinessStartedAtNs = System.nanoTime()
        smartFallbackAnchorMediaId = failedItem.mediaId
        smartFallbackJob = scope.launch {
            try {
                val reservation = withContext(defaultDispatcher) {
                    reserveRelatedLocalFallback(fallbackRequest, failedItem.mediaId)
                }
                recordSmartFallbackDiagnostic(
                    request = fallbackRequest,
                    reason = failureKind.name,
                    readinessStartedAtNs = readinessStartedAtNs,
                    reservation = reservation,
                )
                recoverWithReservation(
                    player = player,
                    failedItem = failedItem,
                    reservation = reservation,
                    failureKind = failureKind,
                )
            } finally {
                if (smartFallbackAnchorMediaId == failedItem.mediaId) {
                    smartFallbackAnchorMediaId = null
                    smartFallbackJob = null
                    reservedSmartFallback = null
                }
            }
        }
    }

    private fun recordSmartFallbackDiagnostic(
        request: SmartShuffleFallbackRequest?,
        reason: String,
        readinessStartedAtNs: Long,
        reservation: ReservedSmartFallback?,
    ) {
        SmartShuffleDiagnostics.recordFallback(
            SmartShuffleFallbackDiagnostic(
                queueGeneration = request?.queueGeneration ?: 0L,
                reason = reason,
                readinessDurationMs = (System.nanoTime() - readinessStartedAtNs) / 1_000_000L,
                localSelectionTimeMs = reservation?.selectionTimeMs ?: 0L,
                localAvailable = reservation != null,
            ),
        )
    }

    private fun recoverWithReservation(
        player: Player,
        failedItem: MediaItem,
        reservation: ReservedSmartFallback?,
        failureKind: SmartShuffleRemoteFailureKind,
    ) {
        if (reservation == null) {
            smartFallbackUnavailableRemoteIds += failedItem.mediaId
            if (player.currentMediaItem?.mediaId == failedItem.mediaId) {
                if (pendingStreamMediaId == failedItem.mediaId) pendingStreamMediaId = null
                _state.value = _state.value.copy(
                    playbackError = "Stream URL refresh failed: no source could play \u201c${failedItem.titleOrSong()}\u201d " +
                        "after two tries (${failureKind.reason()}).",
                )
            }
            return
        }
        activateSmartFallback(player, failedItem, reservation, failureKind)
    }

    private fun activateSmartFallback(
        player: Player,
        failedItem: MediaItem,
        reservation: ReservedSmartFallback,
        failureKind: SmartShuffleRemoteFailureKind,
    ) {
        if (!isSmartFallbackActive(player) || reservation.remoteMediaId != failedItem.mediaId) return
        val failedIndex = player.indexOfMediaId(failedItem.mediaId)
        if (
            failedIndex == C.INDEX_UNSET ||
            failedIndex != player.currentMediaItemIndex && failedIndex != player.nextMediaItemIndex
        ) {
            return
        }
        val disposition = smartFallbackSession.disposition(failedItem.mediaId, failureKind)
        if (disposition == SmartShuffleRemoteDisposition.KEEP_NORMAL_HANDLING) return
        val fallbackItem = MediaItemMapper.fromSong(reservation.song)
        val replacingCurrent = failedIndex == player.currentMediaItemIndex
        player.replaceMediaItem(failedIndex, fallbackItem)
        if (disposition == SmartShuffleRemoteDisposition.DEFER_ONCE) {
            val insertionIndex = SmartShuffleFallbackPolicy.deferredInsertionIndex(
                failedIndex = failedIndex,
                queueSizeAfterReplacement = player.mediaItemCount,
            )
            player.addMediaItem(insertionIndex, failedItem)
        }
        pendingStreamMediaId = null
        insertedFallbackLocalSongId = reservation.song.id
        _state.value = _state.value.copy(
            playbackError = null,
            playbackNotice = "\u201c${failedItem.titleOrSong()}\u201d couldn't stream (${failureKind.reason()}), " +
                "so Smart Shuffle played \u201c${reservation.song.title}\u201d from your library instead.",
        )
        if (replacingCurrent) {
            player.seekTo(failedIndex, 0L)
            player.prepare()
            player.play()
        }
    }

    private fun rememberSuccessfulSmartSeed(item: MediaItem) {
        val index = controller?.indexOfMediaId(item.mediaId) ?: C.INDEX_UNSET
        val seed = item.toSmartShuffleQueueItem(index)
        val previous = lastSuccessfulSmartSeed
        if (previous != null && previous.stableQueueId != seed.stableQueueId) {
            smartShuffleHistory.addLast(
                SmartShuffleHistoryItem(
                    localSongId = previous.localSongId,
                    stableQueueId = previous.stableQueueId,
                    primaryArtist = previous.artists.firstOrNull(),
                    album = previous.album,
                    emittedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            while (smartShuffleHistory.size > MAX_SMART_SHUFFLE_HISTORY) {
                smartShuffleHistory.removeFirst()
            }
        }
        lastSuccessfulSmartSeed = seed
    }

    private fun MediaItem.toSmartShuffleQueueItem(queueIndex: Int): SmartShuffleQueueItem {
        val source = MediaItemMapper.sourceOf(this)
        return SmartShuffleQueueItem(
            queueIndex = queueIndex,
            stableQueueId = mediaId,
            localSongId = localSongId(this),
            sourceType = if (source == SongSource.LOCAL) {
                SmartShuffleSourceType.LOCAL
            } else {
                SmartShuffleSourceType.REMOTE
            },
            title = mediaMetadata.title?.toString().orEmpty(),
            artists = mediaMetadata.artist?.toString()?.let { ArtistCredit.splitOn(it, ARTIST_SEPARATORS) }.orEmpty(),
            albumArtist = mediaMetadata.albumArtist?.toString(),
            album = mediaMetadata.albumTitle?.toString(),
            genres = mediaMetadata.genre?.toString()?.takeIf(String::isNotBlank)?.let(::setOf).orEmpty(),
            year = mediaMetadata.recordingYear,
            durationMs = null,
            folderKey = null,
            isPlayable = mediaMetadata.isPlayable != false,
            isUnavailable = false,
            wasManuallyPinned = false,
        )
    }

    private fun Player.indexOfMediaId(mediaId: String): Int =
        (0 until mediaItemCount).firstOrNull { getMediaItemAt(it).mediaId == mediaId } ?: C.INDEX_UNSET

    private fun localSongId(item: MediaItem): Long? =
        item.mediaId.toLongOrNull().takeIf { MediaItemMapper.sourceOf(item) == SongSource.LOCAL }

    private fun resetSmartFallbackPreparation(resetSession: Boolean = false) {
        smartFallbackJob?.cancel()
        smartFallbackJob = null
        smartFallbackAnchorMediaId = null
        reservedSmartFallback = null
        if (resetSession) {
            smartFallbackSession.reset()
            smartFallbackUnavailableRemoteIds.clear()
            smartShuffleHistory.clear()
            lastSuccessfulSmartSeed = null
            insertedFallbackLocalSongId = null
        }
    }

    private fun maybeRefillSongRadio(player: Player) {
        val itemsAhead = player.mediaItemCount - player.currentMediaItemIndex - 1
        if (itemsAhead >= RADIO_LOW_WATER_MARK || radioRefillJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (now - lastRadioRefillAttemptMs < RADIO_REFILL_RETRY_COOLDOWN_MS) return
        lastRadioRefillAttemptMs = now
        radioRefillJob = scope.launch {
            val unknownOnly = onlineRadioSession
            recommendationRepository.get().continueSongRadio(RADIO_TARGET_SIZE - itemsAhead, requireAutoplay = !unknownOnly)
                ?.candidates
                ?.let { if (unknownOnly) onlineMixRepository.notInLibrary(it) else it }
                ?.take(RADIO_TARGET_SIZE - itemsAhead)
                ?.let(::appendRadioItems)
        }
    }

    private fun MediaItem.keepingPolishOf(previous: MediaItem): MediaItem =
        if (!MediaItemMapper.isPolished(previous)) {
            this
        } else {
            MediaItemMapper.withPolishedMetadata(
                item = this,
                title = previous.mediaMetadata.title?.toString(),
                // A placeholder never hides a name the resolve found (a nameless upload credited from its stand-in).
                artist = previous.mediaMetadata.artist?.toString()?.takeUnless { it.isPlaceholderArtist() },
                artworkUri = previous.mediaMetadata.artworkUri?.toString(),
            )
        }

    /**
     * Online songs ahead in the queue get readable names: upload labels like "(Official Video)" always go, and the
     * enricher (when allowed) finds the real artist and title. Covers the whole lookahead the radio and Smart Shuffle
     * line up, nearest first, so the queue never lists raw upload titles.
     */
    private fun polishUpcomingMetadata(player: Player) {
        val targets = upcomingIndices(player, UPCOMING_POLISHED_ITEMS).filter { index ->
            val item = player.getMediaItemAt(index)
            MediaItemMapper.sourceOf(item) == SongSource.STREAM && !MediaItemMapper.isPolished(item)
        }
        if (targets.isEmpty()) return
        metadataPolishJob?.cancel()
        metadataPolishJob = scope.launch {
            val online = !offlineMode
            val improvesCovers = online && com.tanos.inami.data.metadata.StreamArtworkMatcher.enabled(artworkSettings)
            // Lookups run a few at a time, nearest songs first; one after another left the queue sheet renaming
            // a row every few seconds. Rate-limited sources still queue their own requests.
            val permits = kotlinx.coroutines.sync.Semaphore(POLISH_PARALLELISM)
            for ((position, index) in targets.withIndex()) launch { permits.withPermit {
                val item = controller?.takeIf { index in 0 until it.mediaItemCount }?.getMediaItemAt(index) ?: return@withPermit
                val raw = item.toRemoteTrack() ?: return@withPermit
                val filtered = raw.applyMinimalQuickFilter(true) ?: raw
                val polished = if (online && autoEnrichMetadataEnabled) {
                    runCatching { streamingRepository.cleanTrackMetadata(filtered) }.getOrDefault(filtered)
                        .let { it.applyMinimalQuickFilter(true) ?: it }
                } else {
                    filtered
                }
                val matchedArtwork = if (improvesCovers) {
                    runCatching {
                        artworkMatcher.match(polished.artist.orEmpty(), polished.title, polished.album.orEmpty(), 0L, artworkSettings)
                    }.getOrNull()
                } else {
                    null
                }
                val artwork = matchedArtwork ?: polished.thumbnailUrl
                if (position < PREFETCHED_POLISHED_COVERS) artworkPrefetcher.prefetch(artwork)
                val live = controller ?: return@withPermit
                // Earlier replacements or queue edits may have moved the song; find it again by id.
                val at = index.takeIf { it in 0 until live.mediaItemCount && live.getMediaItemAt(it).mediaId == item.mediaId }
                    ?: return@withPermit
                if (at == live.currentMediaItemIndex) return@withPermit
                val current = live.getMediaItemAt(at)
                if (MediaItemMapper.isPolished(current)) return@withPermit
                live.replaceMediaItem(
                    at,
                    MediaItemMapper.withPolishedMetadata(current, polished.title, polished.artist, artwork),
                )
            } }
        }
    }

    private fun String.isPlaceholderArtist(): Boolean =
        isBlank() || equals("Unknown", ignoreCase = true) || equals("Unknown Artist", ignoreCase = true)

    private fun upcomingIndices(player: Player, count: Int): List<Int> = buildList {
        val timeline = player.currentTimeline
        var index = player.currentMediaItemIndex
        if (timeline.isEmpty || index !in 0 until timeline.windowCount) return@buildList
        repeat(count) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) return@buildList
            add(index)
        }
    }

    private fun resetStreamPreload() {
        streamPreloadJob?.cancel()
        streamPreloadJob = null
        streamPreloadAnchorMediaId = null
    }

    private fun MediaItem.toRemoteTrack(): RemoteTrack? {
        val sourceUrl = MediaItemMapper.streamSourceUrlOf(this) ?: return null
        val backend = MediaItemMapper.streamBackendOf(this)
            ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() }
            ?: return null
        return RemoteTrack(
            sourceId = mediaId,
            sourceUrl = sourceUrl,
            title = mediaMetadata.title?.toString().orEmpty(),
            artist = mediaMetadata.artist?.toString(),
            thumbnailUrl = mediaMetadata.artworkUri?.toString(),
            backend = backend,
        )
    }

    private fun MediaItem.toSong(): Song {
        val md = mediaMetadata
        return Song(
            id = MediaItemMapper.songIdOf(mediaId),
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            album = md.albumTitle?.toString().orEmpty(),
            durationMs = 0L,
            trackNumber = md.trackNumber ?: 0,
            year = md.recordingYear ?: 0,
            artworkUri = md.artworkUri?.toString(),
            sourceUri = localConfiguration?.uri?.toString().orEmpty(),
            source = MediaItemMapper.sourceOf(this),
            streamSourceUrl = MediaItemMapper.streamSourceUrlOf(this),
            streamSourceBackend = MediaItemMapper.streamBackendOf(this)
                ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() },
        )
    }

    private fun MediaItemSpec.toPendingSong(): Song =
        Song(
            id = id.toLongOrNull() ?: id.hashCode().toLong(),
            title = title,
            artist = artist,
            album = "",
            durationMs = 0L,
            trackNumber = 0,
            year = 0,
            artworkUri = artworkUri,
            sourceUri = uri,
            source = source,
            streamSourceUrl = sourceUrl,
            streamSourceBackend = sourceBackend
                ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() },
        )

    private fun RecommendationCandidate.toPendingSpec(): MediaItemSpec {
        val watchUrl = sourceUrl ?: "https://www.youtube.com/watch?v=$remoteId"
        return MediaItemSpec(
            id = remoteId,
            uri = watchUrl,
            title = title,
            artist = artists.joinToString().ifBlank { "Unknown artist" },
            artworkUri = artworkUrl,
            source = SongSource.STREAM,
            sourceUrl = watchUrl,
            sourceBackend = StreamSource.NEWPIPE.name,
        )
    }

    private fun Int.toDomainRepeat(): RepeatMode = when (this) {
        Player.REPEAT_MODE_ONE -> RepeatMode.ONE
        Player.REPEAT_MODE_ALL -> RepeatMode.ALL
        else -> RepeatMode.OFF
    }

    private fun RepeatMode.toPlayerRepeat(): Int = when (this) {
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    }

    private fun Throwable.userFacingMessage(): String {
        val details = buildList {
            if (this@userFacingMessage is PlaybackException) add(errorCodeName)
            var current: Throwable? = this@userFacingMessage
            while (current != null) {
                if (current is HttpDataSource.InvalidResponseCodeException) {
                    add("HTTP ${current.responseCode}")
                }
                current.message?.takeIf(String::isNotBlank)?.let(::add)
                current = current.cause
            }
        }
        return details.distinct().joinToString(": ").ifBlank { javaClass.simpleName }
    }

    private fun Throwable.httpStatusCode(): Int? {
        var current: Throwable? = this
        while (current != null) {
            if (current is HttpDataSource.InvalidResponseCodeException) return current.responseCode
            current = current.cause
        }
        return null
    }

    private data class ReservedSmartFallback(
        val remoteMediaId: String,
        val song: Song,
        val selectionTimeMs: Long,
    )

    private companion object {
        const val POSITION_POLL_MS = 500L
        const val PENDING_SEEK_TOLERANCE_MS = 1_000L
        const val PENDING_SEEK_TIMEOUT_MS = 750L
        const val BUFFERING_INDICATOR_DELAY_MS = 300L
        const val STREAM_PRELOAD_DELAY_MS = 10_000L
        const val PEER_PRELOAD_DELAY_MS = 8_000L
        const val PEER_READY_BUDGET_MS = 14_000L
        const val EARLY_STREAM_PRELOAD_DELAY_MS = 2_000L
        const val STREAM_PRELOAD_STAGGER_MS = 750L
        const val UPCOMING_POLISHED_ITEMS = 30
        const val PREFETCHED_POLISHED_COVERS = 3
        const val POLISH_PARALLELISM = 4
        const val MAX_STREAM_RECOVERIES = 2
        const val MAX_SOUNDCLOUD_RECOVERIES = 12
        const val STREAM_RECOVERY_MIN_GAP_MS = 2_000L
        const val STREAM_HEALTHY_RESET_MS = 30_000L
        const val STREAM_REFRESH_AHEAD_MS = 90_000L
        const val STREAM_REFRESH_RETRY_MS = 60_000L
        const val SECOND_TRY_DELAY_MS = 1_500L
        const val RADIO_LOW_WATER_MARK = 8
        const val RADIO_TARGET_SIZE = 25
        private const val FRESH_MIX_RESOLVE_TIMEOUT_MS = 30_000L
        const val RADIO_REFILL_RETRY_COOLDOWN_MS = 30_000L
        const val ONLINE_RADIO_RETRY_MS = 10_000L
        const val ONLINE_RADIO_EXTRA_PAGES = 2
        const val RECENT_QUEUE_WINDOW = 8
        const val REPEAT_AFFINITY_REPEATS = 4
        const val TAG = "PlayerController"
        const val MAX_LOCAL_FALLBACK_ATTEMPTS = 4
        const val MAX_SMART_SHUFFLE_HISTORY = 100
        const val MAX_CONSECUTIVE_UNPLAYABLE_SKIPS = 5
        val ARTIST_SEPARATORS = Regex("[,;&/]")
    }
}

internal fun resolveDisplayedMediaItemIndex(
    currentIndex: Int,
    mediaIds: List<String>,
    crossfadeMediaId: String?,
): Int = crossfadeMediaId?.let(mediaIds::indexOf)?.takeIf { it >= 0 } ?: currentIndex

internal fun resolveDisplayedCrossfadeTarget(
    target: CrossfadeTarget?,
    currentIndex: Int,
    currentMediaId: String?,
    mediaIds: List<String>,
): CrossfadeTarget? {
    if (target == null) return null
    if (currentMediaId != null && currentMediaId == target.mediaId) return target
    val index = mediaIds.indexOf(target.mediaId)
    return target.takeIf { index >= 0 && index != currentIndex }
}
