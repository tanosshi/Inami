package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.ArtworkPrefetcher
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.StreamSource
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.StreamMediaCache
import com.tanos.inami.playback.streamPreloadIndices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Gets the next online songs ready while the current one plays, so there is no wait between songs. */
@UnstableApi
internal class StreamPreloader(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val peerStreams: PeerStreams,
    private val standIn: SmartShuffleStandIn,
    private val streamingRepository: StreamingRepository,
    private val streamMediaCache: StreamMediaCache,
    private val artworkPrefetcher: ArtworkPrefetcher,
    private val appScope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val scope = session.scope
    private var preloadJob: Job? = null
    private var preloadedForMediaId: String? = null

    fun preloadArtwork(url: String?) {
        if (!preferences.offlineMode) artworkPrefetcher.prefetch(url)
    }

    fun preloadStart(spec: MediaItemSpec) {
        preloadArtwork(spec.artworkUri)
        if (!preferences.onlineSongPreloadingEnabled || preferences.offlineMode) return
        appScope.launch(ioDispatcher) {
            try {
                streamMediaCache.preloadHead(spec, ioDispatcher)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
            }
        }
    }

    fun preloadUpcoming(player: Player) {
        if (!preferences.onlineSongPreloadingEnabled || preferences.offlineMode) return
        if (preferences.isSmartShuffling(player)) {
            standIn.prepareNext(player)
            return
        }
        val currentItem = player.currentMediaItem ?: return
        val early = preferences.earlyStreamPreload
        val peers = peerStreams.isOn()
        val preloadAfterMs = when {
            peers -> PEER_PRELOAD_DELAY_MS
            early -> EARLY_STREAM_PRELOAD_DELAY_MS
            else -> STREAM_PRELOAD_DELAY_MS
        }
        if (
            player.currentPosition < preloadAfterMs ||
            (!early && !peers && !MediaItemMapper.isStream(currentItem)) ||
            preloadedForMediaId == currentItem.mediaId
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
        if (peers) peerStreams.keepCurrentAndNext(player)
        if (targetIndices.isEmpty()) return
        preloadedForMediaId = currentItem.mediaId
        preloadJob?.cancel()
        preloadJob = scope.launch {
            targetIndices.forEachIndexed { order, index ->
                if (order > 0) delay(STREAM_PRELOAD_STAGGER_MS)
                val liveController = session.controller ?: return@launch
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
                        preloadStart(resolved.data)
                    }
                }
            }
        }
    }

    fun reset() {
        preloadJob?.cancel()
        preloadJob = null
        preloadedForMediaId = null
    }

    private companion object {
        const val STREAM_PRELOAD_DELAY_MS = 10_000L
        const val PEER_PRELOAD_DELAY_MS = 8_000L
        const val EARLY_STREAM_PRELOAD_DELAY_MS = 2_000L
        const val STREAM_PRELOAD_STAGGER_MS = 750L
    }
}
