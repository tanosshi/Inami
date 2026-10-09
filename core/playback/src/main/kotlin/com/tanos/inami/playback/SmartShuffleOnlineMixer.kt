package com.tanos.inami.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.OnlineMixPick
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.data.OnlineMixRequest
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.model.OnlineMixSettings
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.StreamMediaCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Every call happens on the player's (main) thread. */
@UnstableApi
internal class SmartShuffleOnlineMixer(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val onlineMix: OnlineMixRepository,
    private val streamingRepository: StreamingRepository,
    private val streamCache: StreamMediaCache,
) {
    private val picksByMediaId = LinkedHashMap<String, OnlineMixPick>()
    private val pickedKeys = LinkedHashSet<String>()
    private var librarySongsSinceMix = 0
    private var failedAttempts = 0
    private var pendingMediaId: String? = null
    private var pickJob: Job? = null
    private var preloadJob: Job? = null

    /** Queue song ids of the online picks, for marking them in the queue. Rebuilt only when picks change. */
    var mixedInSongIds: Set<Long> = emptySet()
        private set

    fun isMixSong(mediaId: String?): Boolean = mediaId != null && mediaId in picksByMediaId

    fun onTransition(player: Player, item: MediaItem?, settings: OnlineMixSettings, active: Boolean): String? {
        if (!active || item == null) {
            if (!active) cancelWork()
            return null
        }
        picksByMediaId[item.mediaId]?.let { pick ->
            if (pendingMediaId == item.mediaId) pendingMediaId = null
            librarySongsSinceMix = 0
            return "Online pick · ${pick.reason}"
        }
        if (MediaItemMapper.sourceOf(item) != SongSource.LOCAL) return null
        librarySongsSinceMix++
        if (pendingMediaId?.let { player.indexOf(it) } == null) pendingMediaId = null
        val due = librarySongsSinceMix >= settings.interval.coerceAtLeast(1) + backoff()
        if (due && pendingMediaId == null && pickJob?.isActive != true) {
            startPick(player, item, settings)
        }
        return null
    }

    fun reset() {
        cancelWork()
        librarySongsSinceMix = 0
        failedAttempts = 0
        pendingMediaId = null
    }

    fun release() {
        reset()
        picksByMediaId.clear()
        pickedKeys.clear()
        mixedInSongIds = emptySet()
    }

    private fun startPick(player: Player, seed: MediaItem, settings: OnlineMixSettings) {
        val seedMediaId = seed.mediaId
        val queuedKeys = (0 until player.mediaItemCount).mapNotNullTo(HashSet()) { index ->
            player.getMediaItemAt(index).mediaMetadata.let { metadata ->
                val title = metadata.title?.toString().orEmpty()
                val artist = metadata.artist?.toString().orEmpty()
                if (title.isBlank() || artist.isBlank()) null else LastFmTrackIdentity.trackKey(null, artist, title)
            }
        }
        val request = OnlineMixRequest(
            seedTitle = seed.mediaMetadata.title?.toString().orEmpty(),
            seedArtist = seed.mediaMetadata.artist?.toString().orEmpty(),
            kinds = settings.kinds,
            excludedKeys = queuedKeys + pickedKeys,
            randomSeed = Random.nextLong(),
        )
        pickJob = scope.launch {
            try {
                val pick = onlineMix.pick(request) ?: return@launch onPickFailed()
                val resolved = streamingRepository.resolveToSpec(pick.track)
                if (resolved !is InamiResult.Success) return@launch onPickFailed()
                // The user may have moved on or rebuilt the queue meanwhile; only insert after the same song.
                if (player.currentMediaItem?.mediaId != seedMediaId) return@launch
                val spec = resolved.data
                if (player.indexOf(spec.id) != null) return@launch onPickFailed()
                // Registered before inserting: the controller publishes the new queue synchronously.
                picksByMediaId[spec.id] = pick
                pickedKeys += pick.identityKey
                trimHistory()
                player.addMediaItem(player.currentMediaItemIndex + 1, MediaItemMapper.fromSpec(spec))
                pendingMediaId = spec.id
                failedAttempts = 0
                preloadJob?.cancel()
                preloadJob = scope.launch {
                    try {
                        streamCache.preloadFully(spec, ioDispatcher)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onPickFailed()
            }
        }
    }

    private fun onPickFailed() {
        failedAttempts = (failedAttempts + 1).coerceAtMost(MAX_BACKOFF_SONGS)
    }

    private fun backoff(): Int = failedAttempts

    private fun cancelWork() {
        pickJob?.cancel()
        pickJob = null
        preloadJob?.cancel()
        preloadJob = null
    }

    private fun trimHistory() {
        while (pickedKeys.size > MAX_REMEMBERED_PICKS) pickedKeys.remove(pickedKeys.first())
        if (picksByMediaId.size > MAX_REMEMBERED_PICKS) {
            picksByMediaId.keys.take(picksByMediaId.size - MAX_REMEMBERED_PICKS).forEach(picksByMediaId::remove)
        }
        mixedInSongIds = picksByMediaId.keys.mapTo(HashSet(picksByMediaId.size), MediaItemMapper::songIdOf)
    }

    private fun Player.indexOf(mediaId: String): Int? =
        (0 until mediaItemCount).firstOrNull { getMediaItemAt(it).mediaId == mediaId }

    private companion object {
        const val MAX_BACKOFF_SONGS = 3
        const val MAX_REMEMBERED_PICKS = 200
    }
}
