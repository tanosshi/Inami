package com.tanos.inami.playback

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.ArtworkPrefetcher
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.data.PlaybackSourceResolver
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.metadata.StreamArtworkMatcher
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FreshMixChoice
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SuggestionPlaylist
import com.tanos.inami.playback.controller.PeerStreams
import com.tanos.inami.playback.controller.PlaybackStatePublisher
import com.tanos.inami.playback.controller.PlayerPreferences
import com.tanos.inami.playback.controller.PlayerSession
import com.tanos.inami.playback.controller.QueueContinuation
import com.tanos.inami.playback.controller.QueueSongDetails
import com.tanos.inami.playback.controller.QueueSwaps
import com.tanos.inami.playback.controller.RemoteSongs
import com.tanos.inami.playback.controller.SmartShuffleStandIn
import com.tanos.inami.playback.controller.SongRadio
import com.tanos.inami.playback.controller.StreamLoader
import com.tanos.inami.playback.controller.StreamPreloader
import com.tanos.inami.playback.controller.StreamRecovery
import com.tanos.inami.playback.controller.UnplayableSongs
import com.tanos.inami.playback.controller.UploadNotice
import com.tanos.inami.playback.controller.blocks
import com.tanos.inami.playback.controller.localSongId
import com.tanos.inami.playback.controller.toPendingSong
import com.tanos.inami.playback.controller.toPlayerRepeat
import com.tanos.inami.playback.freshmix.FreshMixPlayer
import com.tanos.inami.playback.freshmix.FreshMixSeedPicker
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.StreamMediaCache
import com.tanos.inami.playback.session.InamiCommands
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext

@UnstableApi
@Singleton
class PlayerControllerImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @ApplicationScope appScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.Main) mainDispatcher: CoroutineDispatcher,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
    @param:LocalBackend private val favoritesRepository: FavoritesRepository,
    @LocalBackend musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    private val recommendationRepository: Lazy<RecommendationRepository>,
    settingsRepository: SettingsRepository,
    smartShuffleRepository: SmartShuffleRepository,
    onlinePickSchedule: OnlinePickSchedule,
    smartShuffleReadiness: SmartShuffleReadiness,
    onlineMixRepository: OnlineMixRepository,
    streamMediaCache: StreamMediaCache,
    artworkPrefetcher: ArtworkPrefetcher,
    artworkMatcherProvider: Lazy<StreamArtworkMatcher>,
    @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
    freshMixSeedPicker: FreshMixSeedPicker,
    distributionFeatures: DistributionFeatures,
    adaptiveRepository: AdaptiveRepository,
    private val aiMusicBlocklist: AiMusicBlocklist,
    trackGap: TrackGap,
) : PlayerController {

    private val session = PlayerSession(context, appScope + mainDispatcher)
    private val scope = session.scope
    private val mainHandler = Handler(Looper.getMainLooper())
    private val preferences = PlayerPreferences()
    private val peerStreams = PeerStreams(preferences, streamingRepository)
    private val unplayable = UnplayableSongs(session, preferences)
    private val uploadNotice = UploadNotice()
    private val remoteSongs = RemoteSongs(session)
    private val songDetails = QueueSongDetails(
        session, preferences, streamingRepository, musicRepository, artworkPrefetcher, artworkMatcherProvider,
    )
    private val standIn = SmartShuffleStandIn(
        session, preferences, peerStreams, unplayable, streamingRepository, smartShuffleRepository, musicRepository, defaultDispatcher,
    )
    private val streams = StreamLoader(
        session, preferences, remoteSongs, unplayable, standIn, songDetails, streamingRepository, streamMediaCache,
        aiMusicBlocklist, ioDispatcher,
    )
    private val preloader = StreamPreloader(
        session, preferences, peerStreams, standIn, streamingRepository, streamMediaCache, artworkPrefetcher, appScope, ioDispatcher,
    )
    private val recovery = StreamRecovery(session, streams, remoteSongs, unplayable, standIn, streamingRepository, mainHandler)
    private val swaps = QueueSwaps(session, streams, peerStreams)
    private val songRadio = SongRadio(
        session, preferences, songDetails, streamingRepository, recommendationRepository, onlineMixRepository,
        freshMixSeedPicker, distributionFeatures, aiMusicBlocklist,
    )
    private val continuation = QueueContinuation(
        session, preferences, songRadio, streamingRepository, musicRepository, recommendationRepository, defaultDispatcher,
    )
    private val freshMix = FreshMixPlayer(
        session, preferences, songRadio, unplayable, streamingRepository, recommendationRepository, freshMixSeedPicker,
        playSeed = ::setRadioSeed,
        play = ::play,
    )
    private val onlineMixer = SmartShuffleOnlineMixer(
        scope = scope,
        ioDispatcher = ioDispatcher,
        computeDispatcher = defaultDispatcher,
        onlineMix = onlineMixRepository,
        streamingRepository = streamingRepository,
        streamCache = streamMediaCache,
        schedule = onlinePickSchedule,
        onPickAdded = { player -> songDetails.polishUpcoming(player) },
        queueForm = { spec -> peerStreams.awaitingPeer(spec, keepPeer = false) },
    )
    private val publisher = PlaybackStatePublisher(
        context, session, preferences, songRadio, onlineMixer, continuation, trackGap, isLoadingAddress = streams::isLoading, onTick = ::onTick,
    )

    override val state: StateFlow<PlaybackState> = session.state.asStateFlow()
    override val positionState: StateFlow<PlaybackPositionState> = publisher.position.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            recovery.onPlaybackStateChecked(player)
            swaps.applyWaiting(player)
            publisher.publish(player)
            songDetails.improveCover(player)
            publisher.updateTicker(player)
            freshMix.onDurationKnown(player)
            continuation.continueIfEnding(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            freshMix.listeningStreak.onIsPlayingChanged(isPlaying, SystemClock.elapsedRealtime())
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!shuffleModeEnabled) {
                standIn.reset()
                songRadio.onShuffleTurnedOff()
            }
            songRadio.publishOnlineRadioState()
            session.controller?.let(songRadio::startOnlineRadioIfNeeded)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (repeatMode == Player.REPEAT_MODE_ONE) standIn.reset()
            songRadio.publishOnlineRadioState()
        }

        override fun onPlayerError(error: PlaybackException) = recovery.onPlayerError(error)

        override fun onTracksChanged(tracks: Tracks) = recovery.onTracksChanged(tracks)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = onSongChanged(mediaItem, reason)
    }

    init {
        session.events = object : PlayerSession.Events {
            override val playerListener = this@PlayerControllerImpl.playerListener

            override fun onConnected(controller: MediaController) {
                publisher.crossfadeTarget = controller.sessionExtras.crossfadeTarget()
                publisher.publish(controller)
                songDetails.observeActiveSong(controller.currentMediaItem)
            }

            override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                publisher.crossfadeTarget = extras.crossfadeTarget()
                publisher.publish(controller)
            }

            override fun onDisconnected() {
                publisher.stopTicker()
                songDetails.stopObservingSong()
            }
        }
        favoritesRepository.observeFavorites()
            .onEach { ids -> session.state.value = session.state.value.copy(favoriteSongIds = ids) }
            .launchIn(scope)
        trackGap.waiting
            .drop(1)
            .onEach { session.controller?.let(publisher::publish) }
            .launchIn(scope)
        smartShuffleReadiness.preparing
            .onEach { preparing -> session.state.value = session.state.value.copy(smartQueuePreparing = preparing) }
            .launchIn(scope)
        adaptiveRepository.state
            .map { it.enabled && it.tuning.earlyStreamPreload }
            .distinctUntilChanged()
            .onEach { preferences.earlyStreamPreload = it }
            .launchIn(scope)
        // Built off Main and after the player: it opens the YouTube Music login, which the first screen must not wait for.
        flow { emitAll(withContext(defaultDispatcher) { recommendationRepository.get() }.songRadioState) }
            .onEach { radio ->
                songRadio.onRadioStateChanged(radio)
                session.state.value = session.state.value.copy(songRadioState = radio)
            }
            .launchIn(scope)
        settingsRepository.observeSettings()
            .onEach(::onSettingsChanged)
            .launchIn(scope)
    }

    private fun onSettingsChanged(settings: AppSettings) {
        val coversWereEnabled = StreamArtworkMatcher.enabled(preferences.artworkSettings)
        val queueEndBefore = preferences.queueEnd
        preferences.update(settings)
        if (preferences.queueEnd != queueEndBefore) continuation.onChoiceChanged()
        songDetails.onCoverSettingChanged(coversWereEnabled, StreamArtworkMatcher.enabled(settings))
        if (!freshMix.isAvailable() || !preferences.freshMixSuggestions) freshMix.hideOffer()
        if (!preferences.onlineMixSettings.enabled || !preferences.smartShuffleEnabled || preferences.offlineMode) onlineMixer.reset()
        session.state.value = session.state.value.copy(smartShuffleEnabled = preferences.smartShuffleEnabled)
        songRadio.publishOnlineRadioState()
        session.controller?.let(songRadio::startOnlineRadioIfNeeded)
        if (!preferences.onlineSongPreloadingEnabled || preferences.offlineMode) preloader.reset()
        if (!preferences.smartShuffleEnabled) standIn.reset()
    }

    private fun onTick(player: Player) {
        recovery.refreshBeforeExpiry(player)
        preloader.preloadUpcoming(player)
        onlineMixer.onTick(player, player.currentPosition, preferences.onlineMixSettings, songRadio.isOnlineMixActive(player))
        songRadio.startOnlineRadioIfNeeded(player)
    }

    private fun onSongChanged(mediaItem: MediaItem?, reason: Int) {
        freshMix.onSongChanged(mediaItem, reason)
        preloader.reset()
        peerStreams.keepCurrentAndNext(session.controller, mediaItem)
        recovery.onSongChanged(mediaItem?.mediaId)
        val keepStandInNotice = mediaItem?.let(::localSongId) == standIn.insertedSongId
        if (!keepStandInNotice) standIn.insertedSongId = null
        val keepSkipNotice = mediaItem != null && mediaItem.mediaId == unplayable.skippedToMediaId
        if (!keepSkipNotice) unplayable.skippedToMediaId = null
        session.state.value = session.state.value.copy(
            playbackError = null,
            playbackNotice = session.state.value.playbackNotice.takeIf { keepStandInNotice || keepSkipNotice }
                ?: mediaItem?.let(uploadNotice::next),
        )
        songDetails.observeActiveSong(mediaItem)
        session.controller?.let { player ->
            onlineMixer.onTransition(player, mediaItem, reason, preferences.onlineMixSettings, songRadio.isOnlineMixActive(player))
                ?.let { notice -> session.state.value = session.state.value.copy(playbackNotice = notice) }
            songRadio.startOnlineRadioIfNeeded(player)
        }
        if (mediaItem != null && !MediaItemMapper.isPendingStream(mediaItem)) standIn.rememberPlayed(mediaItem)
        val restoredPaused = mediaItem != null && MediaItemMapper.isRestored(mediaItem) &&
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
        if (mediaItem != null && !restoredPaused && aiMusicBlocklist.filter.value.blocks(mediaItem)) {
            mainHandler.post {
                session.controller?.takeIf { it.currentMediaItem?.mediaId == mediaItem.mediaId }
                    ?.let { unplayable.dropAiMusic(it, mediaItem) }
            }
        } else if (
            mediaItem != null && !restoredPaused &&
            (MediaItemMapper.isPendingStream(mediaItem) || MediaItemMapper.isPendingRemote(mediaItem))
        ) {
            val transitionIndex = session.controller?.currentMediaItemIndex ?: C.INDEX_UNSET
            mainHandler.post { streams.startPending(mediaItem, transitionIndex) }
        }
        session.controller?.let(songDetails::polishUpcoming)
        songRadio.refillIfNeeded(player = session.controller ?: return)
    }

    override fun connect() = session.whenConnected()

    /** See [PlayerSession.disconnectWhileIdle]. */
    fun disconnectWhileIdle() = session.disconnectWhileIdle()

    override fun setQueueAt(items: List<MediaItemSpec>, startIndex: Int, startPositionMs: Long) {
        val start = items.getOrNull(startIndex)
        if (start?.source != SongSource.REMOTE || startPositionMs <= 0) return super.setQueueAt(items, startIndex, startPositionMs)
        remoteSongs.startAt(start.id, startPositionMs)
        setQueue(items, startIndex)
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
        val items = if (peerStreams.isOn()) {
            candidates.mapIndexed { index, spec -> peerStreams.awaitingPeer(spec, keepPeer = index == peerAt) }
        } else {
            candidates
        }
        if (streamingRepository.isAvailable) return items to startIndex
        val start = items.getOrNull(startIndex)
        if (start?.source == SongSource.STREAM && !MediaItemMapper.isOwnNetwork(start.uri)) {
            session.state.value = session.state.value.copy(playbackNotice = "“${start.title}” isn't in your library")
            return null
        }
        val playable = items.filter { it.source != SongSource.STREAM || MediaItemMapper.isOwnNetwork(it.uri) }
        if (playable.isEmpty()) return null
        return playable to (start?.let(playable::indexOf) ?: 0).coerceAtLeast(0)
    }

    override fun consumePlaybackNotice() {
        session.state.value = session.state.value.copy(playbackNotice = null)
    }

    override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) {
        val (queue, start) = playableQueue(items, startIndex) ?: return
        // A new queue may reuse an id (the same song streamed again); an old pending swap must not land on it.
        session.whenConnected { swaps.clear() }
        recommendationRepository.get().clearSongRadio()
        setQueueInternal(queue, start)
    }

    override fun setRadioSeed(seed: MediaItemSpec) {
        val (queue, start) = playableQueue(listOf(seed), startIndex = 0) ?: return
        setQueueInternal(queue, start)
    }

    private fun setQueueInternal(items: List<MediaItemSpec>, startIndex: Int) {
        freshMix.onNewQueue()
        continuation.onNewQueue()
        streams.cancel()
        onlineMixer.reset()
        songRadio.endOnlineRadio()
        preloader.reset()
        standIn.reset(resetSession = true)
        session.pendingStreamMediaId = null
        if (session.state.value.suggestionPlaylist != null) {
            session.state.value = session.state.value.copy(suggestionPlaylist = null)
        }
        session.whenConnected { c ->
            val mediaItems = items.map(MediaItemMapper::fromSpec)
            val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
            c.setMediaItems(mediaItems, safeIndex, C.TIME_UNSET)
            c.prepare()
            c.play()
        }
    }

    override fun playNext(spec: MediaItemSpec) {
        val queued = playableQueue(listOf(spec), startIndex = 0, peerAt = null)?.first?.firstOrNull() ?: return
        session.whenConnected { c ->
            val item = MediaItemMapper.fromSpec(queued)
            if (c.mediaItemCount == 0) {
                c.setMediaItems(listOf(item), 0, C.TIME_UNSET)
                c.prepare()
                c.play()
            } else {
                val insertAt = (c.currentMediaItemIndex + 1).coerceIn(0, c.mediaItemCount)
                c.addMediaItem(insertAt, item)
            }
        }
    }

    override fun enqueueResolved(spec: MediaItemSpec) {
        val queued = playableQueue(listOf(spec), startIndex = 0, peerAt = null)?.first?.firstOrNull() ?: return
        session.whenConnected { c ->
            val item = MediaItemMapper.fromSpec(queued)
            c.addMediaItem(item)
            if (c.mediaItemCount == 1) {
                c.prepare()
                c.play()
            }
        }
    }

    override fun setPendingStreamQueue(
        items: List<MediaItemSpec>,
        startIndex: Int,
        suggestionPlaylist: SuggestionPlaylist?,
    ) {
        // Nothing has to be looked up for a song on the user's own server, so it starts like a library song.
        if (!streamingRepository.isAvailable || MediaItemMapper.isOwnNetwork(items.getOrNull(startIndex)?.uri)) {
            return setQueue(items, startIndex)
        }
        freshMix.onNewQueue()
        continuation.onNewQueue()
        recommendationRepository.get().clearSongRadio()
        streams.cancel()
        onlineMixer.reset()
        songRadio.endOnlineRadio()
        preloader.reset()
        standIn.reset(resetSession = true)
        val queue = items.map { it.toPendingSong() }
        val safeIndex = startIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        session.pendingStreamMediaId = items.getOrNull(safeIndex)?.id
        session.state.value = session.state.value.copy(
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
        val peerReady = peerStreams.isOn()
        session.whenConnected { c ->
            c.stop()
            val mediaItems = items.mapIndexed { index, spec ->
                MediaItemMapper.fromSpec(if (peerReady) peerStreams.awaitingPeer(spec, keepPeer = index == safeIndex) else spec)
            }
            c.setMediaItems(mediaItems, safeIndex, C.TIME_UNSET)
            c.playWhenReady = true
        }
    }

    override fun play() = session.whenConnected {
        if (!streams.startRestored(it)) it.play()
        PlaybackHaptics.playMasterPlay(context)
    }

    override fun pause() = session.whenConnected {
        it.pause()
        PlaybackHaptics.playMasterPause(context)
    }

    override fun seekTo(positionMs: Long) = session.whenConnected {
        val fadeTargetIndex = publisher.audibleCrossfadeTargetIndex(it)
        if (fadeTargetIndex != null) it.seekTo(fadeTargetIndex, positionMs) else it.seekTo(positionMs)
        publisher.onSeek(it, positionMs)
    }

    override fun seekToExact(positionMs: Long) = session.whenConnected {
        it.sendCustomCommand(InamiCommands.EXACT_NEXT_SEEK, Bundle.EMPTY)
        seekTo(positionMs)
    }

    override fun seekToIndex(index: Int) = session.whenConnected {
        if (index in 0 until it.mediaItemCount) it.seekToDefaultPosition(index)
    }

    override fun skipToNext() = session.whenConnected {
        it.currentMediaItem?.mediaId?.let(recommendationRepository.get()::recordSongRadioSkip)
        it.seekToNextMediaItem()
        PlaybackHaptics.playSkipNext(context)
    }

    override fun skipToPrevious() = session.whenConnected {
        it.seekToPreviousMediaItem()
        PlaybackHaptics.playSkipPrev(context)
    }

    override fun setRepeatMode(mode: RepeatMode) = session.whenConnected {
        it.repeatMode = mode.toPlayerRepeat()
        if (mode != RepeatMode.OFF) {
            PlaybackHaptics.playRewindSlip(context)
        }
    }

    override fun setShuffleEnabled(enabled: Boolean) = session.whenConnected {
        it.shuffleModeEnabled = enabled
        PlaybackHaptics.playSmartShuffle(context)
    }

    override fun setFavorite(mediaId: Long, favorite: Boolean) {
        session.state.value = session.state.value.copy(
            favoriteSongIds = session.state.value.favoriteSongIds.let {
                if (favorite) it + mediaId else it - mediaId
            },
        )
        scope.launch { favoritesRepository.setFavorite(mediaId, favorite) }
    }

    override fun moveQueueItem(from: Int, to: Int) = session.whenConnected {
        val count = it.mediaItemCount
        if (from in 0 until count && to in 0 until count && from != to) it.moveMediaItem(from, to)
    }

    override fun removeQueueItem(index: Int) = session.whenConnected {
        if (index in 0 until it.mediaItemCount) it.removeMediaItem(index)
    }

    override fun removeRemoteSongs() = session.whenConnected { player ->
        val leaving = (0 until player.mediaItemCount).filterTo(HashSet()) { index ->
            val item = player.getMediaItemAt(index)
            MediaItemMapper.sourceOf(item) == SongSource.REMOTE && !item.playsFromThisPhone()
        }
        if (leaving.isEmpty()) return@whenConnected
        session.pendingStreamMediaId = null
        recovery.forgetSong()
        session.state.value = session.state.value.copy(playbackError = null)
        if (leaving.size == player.mediaItemCount) {
            player.stop()
            player.clearMediaItems()
            return@whenConnected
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
        if (songIds.isEmpty() || session.state.value.queue.none { it.id in songIds }) return
        session.whenConnected { player ->
            val queueLocalSongIds = (0 until player.mediaItemCount)
                .map { index -> localSongId(player.getMediaItemAt(index)) }
            val currentIndex = publisher.displayedIndex(player)
            val forwardTraversal = buildSet {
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
                forwardTraversal = forwardTraversal.toList(),
                recycledSongIds = songIds,
            )
            if (transition.removalIndicesDescending.isEmpty()) return@whenConnected

            if (transition.clearPlayback) {
                recommendationRepository.get().clearSongRadio()
                songRadio.stopRefill()
                continuation.onNewQueue()
                preloader.reset()
                standIn.reset(resetSession = true)
                session.pendingStreamMediaId = null
                publisher.crossfadeTarget = null
                player.playWhenReady = false
                player.stop()
                player.clearMediaItems()
                publisher.publish(player)
                session.state.value = session.state.value.copy(
                    playbackError = null,
                    playbackNotice = null,
                )
                songDetails.observeActiveSong(null)
                return@whenConnected
            }

            if (transition.nextIndex != null) {
                freshMix.listeningStreak.suppressNextTransition()
                player.seekToDefaultPosition(transition.nextIndex)
            }
            transition.removalIndicesDescending.forEach(player::removeMediaItem)
            publisher.publish(player)
            songDetails.observeActiveSong(player.currentMediaItem)
        }
    }

    override fun failStream(mediaId: String, message: String) {
        session.whenConnected { c ->
            if (c.currentMediaItem?.mediaId != mediaId) return@whenConnected
            session.pendingStreamMediaId = null
            c.stop()
            session.state.value = session.state.value.copy(playbackError = message, playbackNotice = null)
        }
    }

    override fun retryCurrent() = recovery.retryCurrent()

    override fun reResolveCurrentStream() = streams.reloadCurrent()

    override fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec) = swaps.replaceCurrentIfStream(mediaId, spec)

    override fun replaceWhenSilent(mediaId: String, spec: MediaItemSpec) = swaps.replaceWhenSilent(mediaId, spec)

    override fun preloadArtwork(url: String?) = preloader.preloadArtwork(url)

    override fun preloadStreamHead(spec: MediaItemSpec) = preloader.preloadStart(spec)

    override fun setRemoteSourceResolver(resolver: PlaybackSourceResolver?) {
        remoteSongs.sources = resolver
    }

    override fun reloadCurrentRemote() = remoteSongs.reloadCurrent()

    override fun appendRadioItems(items: List<RecommendationCandidate>) = songRadio.append(items)

    override fun insertRadioItem(item: RecommendationCandidate, next: Boolean) = songRadio.insert(item, next)

    override fun retrySongRadio() = songRadio.retry()

    override fun removeQueueEndSongs() = continuation.removeAdded()

    override fun dismissSongRadio() = recommendationRepository.get().clearSongRadio()

    override fun startOnlineRadioShuffle() = songRadio.startOnlineRadioShuffle()

    override fun startFreshMix(choice: FreshMixChoice) = freshMix.start(choice)

    override fun cancelFreshMix() = freshMix.cancel()

    override fun dismissFreshMix() = freshMix.dismiss()

    override fun setFreshMixSurfaceVisible(visible: Boolean) = freshMix.setSurfaceVisible(visible)

    override fun queueSimilarSongs(song: Song) = freshMix.queueSimilarSongs(song)

    override fun release() {
        freshMix.release()
        onlineMixer.release()
        songRadio.endOnlineRadio()
        recommendationRepository.get().clearSongRadio()
        songRadio.stopRefill()
        publisher.stopTicker()
        songDetails.stopObservingSong()
        session.release()
    }
}
