package com.tanos.inami.playback.controller

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.EXTERNAL_MEDIA_ID_PREFIX
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.model.mergeRecommendationCandidates
import com.tanos.inami.model.playlistRecommendationSeeds
import com.tanos.inami.model.recommendationIdentityKey
import com.tanos.inami.playback.queue.MediaItemMapper
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Adds more songs while the last one of the queue plays, as chosen under "When the queue ends". */
@UnstableApi
internal class QueueContinuation(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val songRadio: SongRadio,
    private val streamingRepository: StreamingRepository,
    private val musicRepository: MusicRepository,
    private val recommendationRepository: Lazy<RecommendationRepository>,
    private val computeDispatcher: CoroutineDispatcher,
) {
    private var job: Job? = null
    private val addedMediaIds = LinkedHashSet<String>()
    private var round = 0
    private var retryAtMs = 0L
    private var endedByHand = false

    /** Songs this put in the queue, so the list can tell them from the ones the person queued. */
    var addedSongIds: Set<Long> = emptySet()
        private set

    fun onNewQueue() {
        job?.cancel()
        job = null
        addedMediaIds.clear()
        addedSongIds = emptySet()
        round = 0
        retryAtMs = 0L
        endedByHand = false
    }

    fun onChoiceChanged() {
        job?.cancel()
        job = null
        retryAtMs = 0L
        endedByHand = false
        session.controller?.let(::continueIfEnding)
    }

    /** Takes the added songs that have not played yet out again, and leaves this queue alone from then on. */
    fun removeAdded() {
        job?.cancel()
        endedByHand = true
        session.whenConnected { player ->
            for (index in player.mediaItemCount - 1 downTo 0) {
                if (index != player.currentMediaItemIndex && player.getMediaItemAt(index).mediaId in addedMediaIds) {
                    player.removeMediaItem(index)
                }
            }
        }
    }

    fun continueIfEnding(player: Player) {
        if (job?.isActive == true || !isEnding(player)) return
        if (player.playbackState != Player.STATE_ENDED && SystemClock.elapsedRealtime() < retryAtMs) return
        job = session.scope.launch {
            // Skipping quickly through the end of a queue, or a radio that is about to fill it, needs nothing from here.
            if (player.playbackState != Player.STATE_ENDED) delay(SETTLE_MS)
            val live = session.controller ?: return@launch
            if (!isEnding(live)) return@launch
            val choice = preferences.queueEnd
            val added = try {
                if (choice == QueueEnd.SIMILAR) addSimilar() else addFromLibrary()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Continuing the queue failed", error)
                false
            }
            if (added) return@launch
            retryAtMs = SystemClock.elapsedRealtime() + RETRY_MS
            if (session.controller?.playbackState == Player.STATE_ENDED) {
                session.state.value = session.state.value.copy(
                    playbackNotice = if (choice == QueueEnd.SIMILAR) {
                        "The queue ended. No similar songs were found"
                    } else {
                        "The queue ended. Your library has no other songs"
                    },
                )
            }
        }
    }

    private fun isEnding(player: Player): Boolean {
        if (preferences.queueEnd == QueueEnd.STOP || endedByHand) return false
        if (player.mediaItemCount == 0 || !player.playWhenReady || player.repeatMode != Player.REPEAT_MODE_OFF) return false
        if (player.hasNextMediaItem()) return false
        if (player.currentMediaItem?.mediaId?.startsWith(EXTERNAL_MEDIA_ID_PREFIX) == true) return false
        if (songRadio.isRefilling || songRadio.isOnlineRadioActive(player)) return false
        return session.state.value.songRadioState !is SongRadioState.Building
    }

    /** The same picks as a playlist's "More like this", with the queue as the playlist. */
    private suspend fun addSimilar(): Boolean {
        if (!streamingRepository.isAvailable) return false
        val queue = session.state.value.queue
        val own = queue.filterNot { it.id in addedSongIds }.ifEmpty { queue }
        val excludedIds = queuedMediaIds()
        val picks = withContext(computeDispatcher) {
            val seeds = playlistRecommendationSeeds(own, onlineTracks = emptyList(), limit = SEEDS, offset = round * SEEDS)
            val excludedKeys = queue.mapTo(HashSet(queue.size)) { recommendationIdentityKey(it.artist, it.title) }
            val batches: List<List<RecommendationCandidate>> = coroutineScope {
                seeds.map { seed ->
                    async {
                        val result = recommendationRepository.get()
                            .relatedTracks(seed, limit = SONGS_PER_SEED, excludeIds = excludedIds, fresh = round > 0)
                        (result as? RecommendationProviderResult.Success)?.page?.candidates.orEmpty()
                    }
                }.awaitAll()
            }
            mergeRecommendationCandidates(batches, excludedKeys, excludedIds, limit = SONGS_ADDED)
        }
        round++
        return append(picks.map(RecommendationCandidate::remoteId)) { songRadio.append(picks) }
    }

    private suspend fun addFromLibrary(): Boolean {
        val queue = session.state.value.queue
        val picks = withContext(computeDispatcher) {
            val queued = queue.mapTo(HashSet(queue.size), Song::id)
            val sample = musicRepository.songIds(SongPagingRequest()).filterNot(queued::contains).shuffled().take(LIBRARY_SAMPLE)
            val songs = musicRepository.getPlayableSongs(sample)
            pickLibrarySongs(songs, heard = musicRepository.getSongs(queue.takeLast(HEARD_SONGS).map(Song::id)), limit = SONGS_ADDED)
        }
        if (picks.isEmpty()) return false
        val items = withContext(computeDispatcher) { picks.map(MediaItemMapper::fromSong) }
        return append(items.map { it.mediaId }) { session.controller?.addMediaItems(items) }
    }

    /** Runs [add], and starts the first added song if the queue ran out while it was being looked up. */
    private fun append(mediaIds: List<String>, add: () -> Unit): Boolean {
        val player = session.controller ?: return false
        // Something was queued or stopped by hand meanwhile; that comes first.
        if (mediaIds.isEmpty() || !isEnding(player)) return mediaIds.isNotEmpty()
        val before = player.mediaItemCount
        val known = queuedMediaIds()
        addedMediaIds += mediaIds.filterNot(known::contains)
        addedSongIds = addedMediaIds.mapTo(HashSet(addedMediaIds.size), MediaItemMapper::songIdOf)
        add()
        if (player.mediaItemCount == before) return false
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(before, C.TIME_UNSET)
            player.play()
        }
        return true
    }

    private fun queuedMediaIds(): Set<String> {
        val player = session.controller ?: return emptySet()
        return (0 until player.mediaItemCount).mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }
    }

    private companion object {
        const val TAG = "PlayerController"
        const val SETTLE_MS = 2_000L
        const val RETRY_MS = 20_000L
        const val SEEDS = 3
        const val SONGS_PER_SEED = 20
        const val SONGS_ADDED = 25
        const val LIBRARY_SAMPLE = 400
        const val HEARD_SONGS = 50
    }
}
