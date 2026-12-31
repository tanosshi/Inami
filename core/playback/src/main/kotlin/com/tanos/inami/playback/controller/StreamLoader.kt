package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.isAiMusicBlock
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.model.streamFailures
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.playback.SmartShuffleFallbackPolicy
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.StreamMediaCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Finds the audio address of an online song and puts it into the queue, ready to play. */
@UnstableApi
internal class StreamLoader(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val remoteSongs: RemoteSongs,
    private val unplayable: UnplayableSongs,
    private val standIn: SmartShuffleStandIn,
    private val songDetails: QueueSongDetails,
    private val streamingRepository: StreamingRepository,
    private val streamMediaCache: StreamMediaCache,
    private val aiMusicBlocklist: AiMusicBlocklist,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val scope = session.scope
    private var loadJob: Job? = null
    private var loadingMediaId: String? = null
    val isLoading: Boolean get() = loadJob?.isActive == true

    fun isLoading(mediaId: String): Boolean = isLoading && loadingMediaId == mediaId

    fun cancel() {
        loadJob?.cancel()
        loadJob = null
        loadingMediaId = null
    }

    /** Starts a song that was queued without its audio address, unless the queue moved on meanwhile. */
    fun startPending(mediaItem: MediaItem, transitionIndex: Int) {
        val liveController = session.controller ?: return
        if (
            liveController.currentMediaItemIndex != transitionIndex ||
            liveController.currentMediaItem?.mediaId != mediaItem.mediaId
        ) {
            return
        }
        val current = liveController.currentMediaItem ?: return
        // A caller holding the URL already (a playlist's resolved cache) may have swapped it in before this posted
        if (!MediaItemMapper.isPendingStream(current) && !MediaItemMapper.isPendingRemote(current)) return
        session.pendingStreamMediaId = current.mediaId
        liveController.stop()
        liveController.playWhenReady = true
        when {
            MediaItemMapper.isPendingStream(current) -> {
                val prepared = preferences.isSmartShuffling(liveController) && standIn.prepareNow(liveController, current)
                if (!prepared) load(index = transitionIndex, item = current, positionMs = 0L, playAfter = true)
            }
            MediaItemMapper.isPendingRemote(current) -> {
                val start = remoteSongs.takeStart(current.mediaId)
                remoteSongs.resolve(transitionIndex, current, start, playAfter = true)
            }
            else -> session.pendingStreamMediaId = null
        }
    }

    /** Looks up the current song of a queue restored after a restart. False when it can just play. */
    fun startRestored(c: MediaController): Boolean {
        val item = c.currentMediaItem ?: return false
        if (c.playbackState != Player.STATE_IDLE) return false
        val isStream = MediaItemMapper.isPendingStream(item)
        // A pending remote song is resolved on play whether restored or left pending by a failed resolve.
        if (!MediaItemMapper.isRestored(item) && !MediaItemMapper.isPendingRemote(item)) return false
        if (!isStream && !MediaItemMapper.isPendingRemote(item)) return false
        if (session.pendingStreamMediaId == item.mediaId) return true
        session.pendingStreamMediaId = item.mediaId
        c.playWhenReady = true
        val index = c.currentMediaItemIndex
        val positionMs = c.currentPosition.coerceAtLeast(0L)
        if (isStream) {
            load(index, item, positionMs, playAfter = true)
        } else {
            remoteSongs.resolve(index, item, positionMs, playAfter = true)
        }
        return true
    }

    /** Asks for a new address for the song that is playing and continues where it was. */
    fun reloadCurrent() {
        session.whenConnected { c ->
            val index = c.currentMediaItemIndex
            val item = c.currentMediaItem ?: return@whenConnected
            if (isLoading(item.mediaId)) return@whenConnected
            if (MediaItemMapper.sourceOf(item) != SongSource.STREAM) return@whenConnected
            load(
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
        val ctrl = session.controller ?: return false
        val at = ctrl.indexOfMediaId(item.mediaId, lastIndex = index)
        if (at == C.INDEX_UNSET) return false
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
            durationMs = MediaItemMapper.wantedDurationMsOf(item),
        )
        val cachedItem = MediaItemMapper.fromSpec(spec).let { if (MediaItemMapper.isPolished(item)) it.keepingPolishOf(item) else it }
        if (session.pendingStreamMediaId == item.mediaId) session.pendingStreamMediaId = null
        ctrl.replaceMediaItem(at, cachedItem)
        ctrl.seekTo(at, positionMs)
        ctrl.prepare()
        if (playAfter) ctrl.play()
        session.state.value = session.state.value.copy(
            playbackError = null,
            streamErrors = emptyList(),
            playbackNotice = if (!notice) {
                session.state.value.playbackNotice
            } else if (title.isNotBlank()) {
                "Playing the saved copy of \u201c$title\u201d: its stream couldn't load."
            } else {
                "Playing a saved copy: the stream couldn't load."
            },
        )
        return true
    }

    fun load(
        index: Int,
        item: MediaItem,
        positionMs: Long,
        playAfter: Boolean,
        forceRefresh: Boolean = false,
    ) {
        // A resolve for another item is stale (the user moved on): dropping the new request instead left the
        // tapped song stopped, and the stale one's failure handling could skip within the new queue.
        if (isLoading && loadingMediaId == item.mediaId) return
        run {
            val sourceUrl = MediaItemMapper.streamSourceUrlOf(item) ?: return
            val backend = MediaItemMapper.streamBackendOf(item)
                ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() }
                ?: return
            loadJob?.cancel()
            loadingMediaId = item.mediaId
            loadJob = scope.launch {
                try {
                    if (aiMusicBlocklist.current().blocks(item)) {
                        session.controller?.let { unplayable.dropAiMusic(it, item) }
                        return@launch
                    }
                    if (preferences.prefersStreamedCopy && !forceRefresh && playCachedCopy(index, item, sourceUrl, positionMs, playAfter, notice = false)) {
                        return@launch
                    }
                    val rawTrack = RemoteTrack(
                        sourceId = item.mediaId,
                        sourceUrl = sourceUrl,
                        title = item.mediaMetadata.title?.toString().orEmpty(),
                        artist = item.mediaMetadata.artist?.toString(),
                        durationMs = MediaItemMapper.wantedDurationMsOf(item),
                        thumbnailUrl = item.mediaMetadata.artworkUri?.toString(),
                        backend = backend,
                    )
                    val track = rawTrack.applyMinimalQuickFilter(preferences.minimalQuickFilterEnabled) ?: rawTrack
                    // Names already cleaned up (also before the app was closed) are reused instead of looked up again.
                    val alreadyPolished = MediaItemMapper.isPolished(item)
                    val enriched = if (preferences.autoEnrichMetadataEnabled && !alreadyPolished) {
                        scope.async {
                            runCatching { streamingRepository.cleanTrackMetadata(track) }.getOrDefault(track)
                                .let { it.applyMinimalQuickFilter(preferences.minimalQuickFilterEnabled) ?: it }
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
                                ?.let { expiryFromUrl(it) }
                                ?.let { it <= System.currentTimeMillis() }
                                ?: false
                            val stopped = session.controller
                                ?.let { it.currentMediaItem?.mediaId == item.mediaId && it.playerError != null } == true
                            if (expired || stopped) {
                                session.state.value = session.state.value.copy(
                                    playbackError = "Stream refresh returned the same unplayable media URL.",
                                    isBuffering = false,
                                    isBufferingIndicatorVisible = false,
                                )
                                session.controller?.let { liveController -> unplayable.skip(liveController, item) }
                            }
                            return@launch
                        }
                        session.controller?.let { ctrl ->
                            val at = ctrl.indexOfMediaId(item.mediaId, lastIndex = index)
                            if (at != C.INDEX_UNSET) {
                                if (session.pendingStreamMediaId == item.mediaId) session.pendingStreamMediaId = null
                                standIn.markAvailable(item.mediaId)
                                if (session.state.value.streamErrors.isNotEmpty()) {
                                    session.state.value = session.state.value.copy(streamErrors = emptyList())
                                }
                                ctrl.replaceMediaItem(at, newItem)
                                ctrl.seekTo(at, positionMs)
                                ctrl.prepare()
                                // Paused while the new address was on its way: stay paused.
                                if (playAfter && (!forceRefresh || ctrl.playWhenReady)) ctrl.play()
                            }
                        }
                        if (enriched != null && !enriched.isCompleted) {
                            scope.launch { songDetails.applyLate(item.mediaId, enriched.await()) }
                        }
                    } else if (resolved.isAiMusicBlock()) {
                        session.controller?.let { unplayable.dropAiMusic(it, item) }
                    } else if (resolved is InamiResult.Error) {
                        session.state.value = session.state.value.copy(
                            playbackError = "Stream URL refresh failed: ${resolved.throwable.userFacingMessage()}",
                            streamErrors = resolved.throwable.streamFailures(),
                            isBuffering = false,
                            isBufferingIndicatorVisible = false,
                        )
                        if (playCachedCopy(index, item, sourceUrl, positionMs, playAfter)) return@launch
                        session.controller?.let { liveController ->
                            if (unplayable.skip(liveController, item)) return@let
                            standIn.replaceFailed(
                                player = liveController,
                                failedIndex = liveController.indexOfMediaId(item.mediaId, lastIndex = index),
                                failedItem = item,
                                failureKind = SmartShuffleFallbackPolicy.classifyResolverFailure(
                                    httpStatus = resolved.throwable.httpStatusCode(),
                                    timedOut = false,
                                ),
                            )
                            unplayable.settle(liveController)
                        }
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    session.state.value = session.state.value.copy(
                        playbackError = "Stream URL refresh failed: ${error.userFacingMessage()}",
                        streamErrors = error.streamFailures(),
                        isBuffering = false,
                        isBufferingIndicatorVisible = false,
                    )
                    if (playCachedCopy(index, item, sourceUrl, positionMs, playAfter)) return@launch
                    session.controller?.let { liveController ->
                        if (unplayable.skip(liveController, item)) return@let
                        standIn.replaceFailed(
                            player = liveController,
                            failedIndex = liveController.indexOfMediaId(item.mediaId, lastIndex = index),
                            failedItem = item,
                            failureKind = SmartShuffleFallbackPolicy.classifyResolverFailure(
                                httpStatus = error.httpStatusCode(),
                                timedOut = false,
                            ),
                        )
                        unplayable.settle(liveController)
                    }
                }
            }
        }
    }
}
