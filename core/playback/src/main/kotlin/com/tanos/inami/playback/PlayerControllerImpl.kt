package com.tanos.inami.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.tanos.inami.common.SharedHaptics
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.playback.queue.InamiMediaSourceFactory
import com.tanos.inami.playback.queue.MediaItemMapper
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import javax.inject.Inject
import javax.inject.Singleton

@UnstableApi
@Singleton
class PlayerControllerImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.Main) private val mainDispatcher: CoroutineDispatcher,
    private val favoritesRepository: FavoritesRepository,
    private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    private val recommendationRepository: Lazy<RecommendationRepository>,
    private val settingsRepository: SettingsRepository,
) : PlayerController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var connectJob: Job? = null
    private var tickerJob: Job? = null
    private var activeSongObserverJob: Job? = null
    private var observedSongId: Long? = null
    private var streamPreloadJob: Job? = null
    private var radioRefillJob: Job? = null
    private var lastRadioRefillAttemptMs: Long = 0L
    private var streamPreloadAnchorMediaId: String? = null
    private var crossfadeTargetMediaId: String? = null
    private var pendingStreamMediaId: String? = null
    private val pendingControllerActions = mutableListOf<(MediaController) -> Unit>()
    private var bufferingIndicatorJob: Job? = null
    private var bufferingIndicatorMediaId: String? = null
    private var bufferingIndicatorVisible: Boolean = false
    @Volatile private var minimalQuickFilterEnabled: Boolean = false
    @Volatile private var autoEnrichMetadataEnabled: Boolean = false

    private val scope = appScope + mainDispatcher

    init {
        favoritesRepository.observeFavorites()
            .onEach { ids -> _state.value = _state.value.copy(favoriteSongIds = ids) }
            .launchIn(scope)
        recommendationRepository.get().songRadioState
            .onEach { radio -> _state.value = _state.value.copy(songRadioState = radio) }
            .launchIn(scope)
        settingsRepository.observeSettings()
            .onEach { settings ->
                minimalQuickFilterEnabled = settings.minimalQuickFilterEnabled
                autoEnrichMetadataEnabled = settings.autoEnrichEnabled
            }
            .launchIn(scope)
    }

    @Volatile
    private var reResolvingStream = false
    private var streamRecoveryMediaId: String? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackState == Player.STATE_READY) streamRecoveryMediaId = null
            pushState(player)
            manageTicker(player)
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.value = _state.value.copy(playbackError = error.userFacingMessage())
            val mediaId = controller?.currentMediaItem?.mediaId
            if (
                mediaId != null &&
                mediaId != streamRecoveryMediaId &&
                shouldReResolveStream(error)
            ) {
                streamRecoveryMediaId = mediaId
                reResolveCurrentStream()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            resetStreamPreload()
            if (mediaItem?.mediaId != streamRecoveryMediaId) streamRecoveryMediaId = null
            if (mediaItem?.mediaId == crossfadeTargetMediaId) crossfadeTargetMediaId = null
            _state.value = _state.value.copy(playbackError = null)
            observeActiveSong(mediaItem)
            if (mediaItem != null && MediaItemMapper.isPendingStream(mediaItem)) {
                // Skipped onto a not-yet-resolved online track: never let the player
                // parse the placeholder watch-page URI — stop, resolve, then swap it in.
                controller?.let { c ->
                    pendingStreamMediaId = mediaItem.mediaId
                    c.stop()
                    c.playWhenReady = true
                    resolveStreamItem(
                        index = c.currentMediaItemIndex,
                        item = mediaItem,
                        positionMs = 0L,
                        playAfter = true,
                    )
                }
            }
            maybeRefillSongRadio(player = controller ?: return)
        }

    }

    private val sessionListener = object : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
            crossfadeTargetMediaId = extras.getString(CROSSFADE_TARGET_MEDIA_ID)
            pushState(controller)
        }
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
            crossfadeTargetMediaId = c.sessionExtras.getString(CROSSFADE_TARGET_MEDIA_ID)
            pushState(c)
            observeActiveSong(c.currentMediaItem)
            pendingControllerActions.toList().also { pendingControllerActions.clear() }
                .forEach { action -> action(c) }
        }
    }

    override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) {
        recommendationRepository.get().clearSongRadio()
        setQueueInternal(items, startIndex)
    }

    override fun setRadioSeed(seed: MediaItemSpec) {
        setQueueInternal(listOf(seed), startIndex = 0)
    }

    private fun setQueueInternal(items: List<MediaItemSpec>, startIndex: Int) {
        resetStreamPreload()
        pendingStreamMediaId = null
        ensureConnected { c ->
            val mediaItems = items.map(MediaItemMapper::fromSpec)
            val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
            c.setMediaItems(mediaItems, safeIndex, /* startPositionMs = */ 0L)
            c.prepare()
            c.play()
        }
    }

    override fun appendRadioItems(items: List<RecommendationCandidate>) {
        if (items.isEmpty()) return
        ensureConnected { controller ->
            val existingIds = (0 until controller.mediaItemCount)
                .mapTo(hashSetOf()) { controller.getMediaItemAt(it).mediaId }
            val additions = items
                .filter { it.remoteId !in existingIds }
                .mapNotNull { it.applyMinimalQuickFilter(minimalQuickFilterEnabled) }
                .map { MediaItemMapper.fromSpec(it.toPendingSpec()) }
            if (additions.isNotEmpty()) controller.addMediaItems(additions)
        }
    }

    override fun retrySongRadio() {
        scope.launch {
            recommendationRepository.get().retrySongRadio(RADIO_TARGET_SIZE)
                ?.candidates
                ?.let(::appendRadioItems)
        }
    }

    override fun dismissSongRadio() {
        recommendationRepository.get().clearSongRadio()
    }

    override fun playNext(spec: MediaItemSpec) {
        ensureConnected { c ->
            val item = MediaItemMapper.fromSpec(spec)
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

    override fun setPendingStreamQueue(items: List<MediaItemSpec>, startIndex: Int) {
        recommendationRepository.get().clearSongRadio()
        resetStreamPreload()
        val queue = items.map { it.toPendingSong() }
        val safeIndex = startIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        pendingStreamMediaId = items.getOrNull(safeIndex)?.id
        _state.value = _state.value.copy(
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
        ensureConnected { c ->
            // Stop first: on a prepared player, setMediaItems immediately starts
            // loading the placeholder watch-page URI, which is not parseable media.
            // In IDLE nothing loads until the resolved URL replaces the item.
            c.stop()
            val mediaItems = items.map(MediaItemMapper::fromSpec)
            c.setMediaItems(mediaItems, safeIndex, /* startPositionMs = */ 0L)
            c.playWhenReady = true
        }
    }

    fun setQueueOfSongs(songs: List<Song>, startIndex: Int) {
        ensureConnected { c ->
            val mediaItems = songs.map(MediaItemMapper::fromSong)
            val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
            c.setMediaItems(mediaItems, safeIndex, 0L)
            c.prepare()
            c.play()
        }
    }

    override fun play() = ensureConnected {
        it.play()
        SharedHaptics.playMasterPlay(context)
    }

    override fun pause() = ensureConnected {
        it.pause()
        SharedHaptics.playMasterPause(context)
    }

    override fun seekTo(positionMs: Long) = ensureConnected { it.seekTo(positionMs) }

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

    override fun skipToNext() = ensureConnected {
        it.currentMediaItem?.mediaId?.let(recommendationRepository.get()::recordSongRadioSkip)
        it.seekToNextMediaItem()
        SharedHaptics.playSkipNext(context)
    }

    override fun skipToPrevious() = ensureConnected {
        it.seekToPreviousMediaItem()
        SharedHaptics.playSkipPrev(context)
    }

    override fun setRepeatMode(mode: RepeatMode) = ensureConnected {
        it.repeatMode = mode.toPlayerRepeat()
        if (mode != RepeatMode.OFF) {
            SharedHaptics.playRewindSlip(context)
        }
    }

    override fun setShuffleEnabled(enabled: Boolean) = ensureConnected {
        it.shuffleModeEnabled = enabled
        SharedHaptics.playSmartShuffle(context)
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
        ensureConnected { c ->
            val item = MediaItemMapper.fromSpec(spec)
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

    private fun resolveStreamItem(
        index: Int,
        item: MediaItem,
        positionMs: Long,
        playAfter: Boolean,
        forceRefresh: Boolean = false,
    ) {
        if (reResolvingStream) return
        run {
            val sourceUrl = MediaItemMapper.streamSourceUrlOf(item) ?: return
            val backend = MediaItemMapper.streamBackendOf(item)
                ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() }
                ?: return
            reResolvingStream = true
            scope.launch {
                try {
                    val rawTrack = RemoteTrack(
                        sourceId = item.mediaId,
                        sourceUrl = sourceUrl,
                        title = item.mediaMetadata.title?.toString().orEmpty(),
                        artist = item.mediaMetadata.artist?.toString(),
                        thumbnailUrl = item.mediaMetadata.artworkUri?.toString(),
                        backend = backend,
                    )
                    val track = rawTrack.applyMinimalQuickFilter(minimalQuickFilterEnabled) ?: rawTrack
                    val enriched = if (autoEnrichMetadataEnabled) {
                        async { runCatching { streamingRepository.cleanTrackMetadata(track) }.getOrDefault(track) }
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
                        val metadata = enriched?.await()
                            ?.applyMinimalQuickFilter(minimalQuickFilterEnabled)
                            ?: track
                        val spec = resolved.data.copy(
                            title = metadata.title,
                            artist = metadata.artist.orEmpty().ifBlank { resolved.data.artist },
                            artworkUri = metadata.thumbnailUrl ?: resolved.data.artworkUri,
                        )
                        val newItem = MediaItemMapper.fromSpec(spec)
                        if (
                            forceRefresh &&
                            item.localConfiguration?.uri == newItem.localConfiguration?.uri &&
                            item.localConfiguration?.mimeType == newItem.localConfiguration?.mimeType
                        ) {
                            _state.value = _state.value.copy(
                                playbackError = "Stream refresh returned the same unplayable media URL.",
                            )
                            return@launch
                        }
                        controller?.let { ctrl ->
                            if (
                                index in 0 until ctrl.mediaItemCount &&
                                ctrl.getMediaItemAt(index).mediaId == item.mediaId
                            ) {
                                if (pendingStreamMediaId == item.mediaId) pendingStreamMediaId = null
                                ctrl.replaceMediaItem(index, newItem)
                                ctrl.seekTo(index, positionMs)
                                ctrl.prepare()
                                if (playAfter) ctrl.play()
                            }
                        }
                    } else if (resolved is InamiResult.Error) {
                        _state.value = _state.value.copy(
                            playbackError = "Stream URL refresh failed: ${resolved.throwable.userFacingMessage()}",
                        )
                    }
                } catch (error: Exception) {
                    _state.value = _state.value.copy(
                        playbackError = "Stream URL refresh failed: ${error.userFacingMessage()}",
                    )
                } finally {
                    reResolvingStream = false
                }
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

    fun enqueueStream(spec: MediaItemSpec, httpHeaders: Map<String, String>) {
        ensureConnected { c ->
            val base = MediaItemMapper.fromSpec(spec.copy(source = SongSource.STREAM))
            val extras = android.os.Bundle().apply {
                httpHeaders.forEach { (k, v) ->
                    putString(InamiMediaSourceFactory.HEADER_PREFIX + k, v)
                }
            }
            val item = base.buildUpon()
                .setRequestMetadata(
                    MediaItem.RequestMetadata.Builder().setExtras(extras).build(),
                )
                .build()
            c.addMediaItem(item)
            if (c.mediaItemCount == 1) {
                c.prepare()
                c.play()
            }
        }
    }

    override fun release() {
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

    private fun pushState(player: Player) {
        val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() }
        val displayedIndex = player.displayedMediaItemIndex(crossfadeTargetMediaId)
        val displayedItem = displayedIndex.takeIf { it in 0 until player.mediaItemCount }
            ?.let(player::getMediaItemAt)
        val pendingId = pendingStreamMediaId
        if (pendingId != null && player.playbackState == Player.STATE_IDLE) {
            resetBufferingIndicator()
            // Keep the optimistic buffering state while the stream URL resolves,
            // even if the controller hasn't applied the pending timeline yet.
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
                var index = displayedIndex
                while (index != C.INDEX_UNSET && size < timeline.windowCount) {
                    add(index)
                    index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                }
            }
        }
        val isStream = displayedItem?.let { MediaItemMapper.sourceOf(it) == SongSource.STREAM } ?: false
        val isBufferingNow = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        val visibleStreamBuffering = updateBufferingIndicator(
            player = player,
            mediaId = displayedItem?.mediaId,
            isStream = isStream,
            isBuffering = isBufferingNow,
        )
        val publishedBuffering = if (isStream) visibleStreamBuffering else isBufferingNow

        _state.value = _state.value.copy(
            currentSong = displayedItem?.toSong(),
            queue = items,
            currentIndex = displayedIndex,
            playOrder = playOrder,
            isPlaying = player.isPlaying,
            isBuffering = isBufferingNow,
            isBufferingIndicatorVisible = publishedBuffering,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(0L),
            repeatMode = player.repeatMode.toDomainRepeat(),
            shuffleEnabled = player.shuffleModeEnabled,
            playbackError = if (player.playbackState == Player.STATE_READY) null else _state.value.playbackError,
        )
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
                    SharedHaptics.playBufferStutter(context)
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
                    _state.value = _state.value.copy(
                        positionMs = player.currentPosition.coerceAtLeast(0L),
                        durationMs = player.duration.coerceAtLeast(0L),
                    )
                    maybePreloadUpcomingStreams(player)
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun maybePreloadUpcomingStreams(player: Player) {
        val currentItem = player.currentMediaItem ?: return
        if (
            player.currentPosition < STREAM_PRELOAD_DELAY_MS ||
            !MediaItemMapper.isStream(currentItem) ||
            streamPreloadAnchorMediaId == currentItem.mediaId
        ) {
            return
        }
        val targetIndices = streamPreloadIndices(
            currentIndex = player.currentMediaItemIndex,
            streamItems = (0 until player.mediaItemCount).map { index ->
                MediaItemMapper.isStream(player.getMediaItemAt(index))
            },
        )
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
                val resolved = streamingRepository.prefetchToSpec(track)
                if (resolved is InamiResult.Success) {
                    val resolvedItem = MediaItemMapper.fromSpec(resolved.data)
                    if (
                        index in 0 until liveController.mediaItemCount &&
                        liveController.getMediaItemAt(index).mediaId == pendingItem.mediaId
                    ) {
                        liveController.replaceMediaItem(index, resolvedItem)
                    }
                }
            }
        }
    }

    private fun maybeRefillSongRadio(player: Player) {
        val itemsAhead = player.mediaItemCount - player.currentMediaItemIndex - 1
        if (itemsAhead >= RADIO_LOW_WATER_MARK || radioRefillJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (now - lastRadioRefillAttemptMs < RADIO_REFILL_RETRY_COOLDOWN_MS) return
        lastRadioRefillAttemptMs = now
        radioRefillJob = scope.launch {
            recommendationRepository.get().continueSongRadio(RADIO_TARGET_SIZE - itemsAhead)
                ?.candidates
                ?.take(RADIO_TARGET_SIZE - itemsAhead)
                ?.let(::appendRadioItems)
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
            id = mediaId.toLongOrNull() ?: mediaId.hashCode().toLong(),
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            album = md.albumTitle?.toString().orEmpty(),
            durationMs = 0L, // authoritative duration comes from the player, not the item.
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

    private companion object {
        const val POSITION_POLL_MS = 500L
        const val BUFFERING_INDICATOR_DELAY_MS = 300L
        const val STREAM_PRELOAD_DELAY_MS = 10_000L
        const val STREAM_PRELOAD_STAGGER_MS = 750L
        const val RADIO_LOW_WATER_MARK = 8
        const val RADIO_TARGET_SIZE = 25
        const val RADIO_REFILL_RETRY_COOLDOWN_MS = 30_000L
    }
}

internal fun resolveDisplayedMediaItemIndex(
    currentIndex: Int,
    mediaIds: List<String>,
    crossfadeMediaId: String?,
): Int = crossfadeMediaId?.let(mediaIds::indexOf)?.takeIf { it >= 0 } ?: currentIndex
