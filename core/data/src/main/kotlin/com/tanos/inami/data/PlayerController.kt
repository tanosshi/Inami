package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RepeatMode
import kotlinx.coroutines.flow.StateFlow

interface PlayerController {
    val state: StateFlow<PlaybackState>

    fun setQueue(items: List<MediaItemSpec>, startIndex: Int)
    fun setRadioSeed(seed: MediaItemSpec) = setQueue(listOf(seed), startIndex = 0)
    fun appendRadioItems(items: List<RecommendationCandidate>) = Unit
    fun retrySongRadio() = Unit
    fun dismissSongRadio() = Unit
    fun playNext(spec: MediaItemSpec)
    fun setPendingStreamQueue(items: List<MediaItemSpec>, startIndex: Int)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun seekToIndex(index: Int)
    fun moveQueueItem(from: Int, to: Int)
    fun removeQueueItem(index: Int)
    fun removeRecycledSongs(songIds: Set<Long>) = Unit
    fun skipToNext()
    fun skipToPrevious()

    /** Sets the player's repeat mode (OFF/ONE/ALL); mapped onto the Media3 `Player.RepeatMode`. */
    fun setRepeatMode(mode: RepeatMode)

    fun setShuffleEnabled(enabled: Boolean)

    fun setFavorite(mediaId: Long, favorite: Boolean)

    fun enqueueResolved(spec: MediaItemSpec)

    /** Re-resolves the currently playing stream item (used to recover from an expired/403 CDN URL). */
    fun reResolveCurrentStream()

    fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec)

    fun release()
}
