package com.tanos.inami.data

import com.tanos.inami.model.FreshMixChoice
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.StructuralPlaybackState
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow

interface PlayerController {
    val state: StateFlow<PlaybackState>
    val structuralState: StateFlow<StructuralPlaybackState>
        get() = state
    val positionState: StateFlow<PlaybackPositionState>
        get() = MutableStateFlow(
            PlaybackPositionState(
                positionMs = state.value.positionMs,
                bufferedPositionMs = state.value.positionMs,
            ),
        )

    fun setQueue(items: List<MediaItemSpec>, startIndex: Int)
    fun setRadioSeed(seed: MediaItemSpec) = setQueue(listOf(seed), startIndex = 0)
    fun appendRadioItems(items: List<RecommendationCandidate>) = Unit

    /** Queues one recommendation the user picked: right after the current song when [next], else at the end. */
    fun insertRadioItem(item: RecommendationCandidate, next: Boolean) = Unit
    fun retrySongRadio() = Unit
    fun dismissSongRadio() = Unit

    /** Takes out the songs that were added because the queue was ending, and lets this queue end. */
    fun removeQueueEndSongs() = Unit

    /** Builds a Song Radio around [choice] and plays it once the radio is ready. */
    fun startFreshMix(choice: FreshMixChoice) = Unit

    /** Appends a Song Radio built around [song] to the queue while the current song keeps playing. */
    fun queueSimilarSongs(song: Song) = Unit

    /** Stops a fresh mix that is still being built. */
    fun cancelFreshMix() = Unit

    /** Hides a shown fresh mix offer or failure. */
    fun dismissFreshMix() = Unit

    /** Whether the player surface can show a fresh mix offer right now; offers are dropped while it cannot. */
    fun setFreshMixSurfaceVisible(visible: Boolean) = Unit
    fun playNext(spec: MediaItemSpec)
    fun setPendingStreamQueue(
        items: List<MediaItemSpec>,
        startIndex: Int,
        suggestionPlaylist: com.tanos.inami.model.SuggestionPlaylist? = null,
    )
    fun connect() = Unit
    fun play()
    fun pause()

    /** Starts the current item again after a playback error. */
    fun retryCurrent() = play()
    fun seekTo(positionMs: Long)

    /** Seeks to [positionMs] itself, not the nearest keyframe; for skips that must not cut into what follows. */
    fun seekToExact(positionMs: Long) = seekTo(positionMs)
    fun seekToIndex(index: Int)
    fun moveQueueItem(from: Int, to: Int)
    fun removeQueueItem(index: Int)
    fun removeRecycledSongs(songIds: Set<Long>) = Unit

    /**
     * Drops another device's songs after leaving it. Songs already playing from a file on this phone (its own
     * copy or a saved copy) stay; when the current song goes, playback moves on to the next one that stays.
     */
    fun removeRemoteSongs() = Unit
    fun skipToNext()
    fun skipToPrevious()

    /** Sets the player's repeat mode (OFF/ONE/ALL); mapped onto the Media3 `Player.RepeatMode`. */
    fun setRepeatMode(mode: RepeatMode)

    fun setShuffleEnabled(enabled: Boolean)

    /** Turns shuffle on as Online radio shuffle, when the hold gesture is enabled. */
    fun startOnlineRadioShuffle() = Unit

    fun setFavorite(mediaId: Long, favorite: Boolean)

    fun enqueueResolved(spec: MediaItemSpec)

    /** Re-resolves the currently playing stream item (used to recover from an expired/403 CDN URL). */
    fun reResolveCurrentStream()

    fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec)

    /**
     * Swaps [mediaId] for [spec] once nobody can hear the switch: right away when it is not playing, otherwise when it
     * pauses, ends or stops being the current song. Re-preparing a playing item is an audible gap.
     */
    fun replaceWhenSilent(mediaId: String, spec: MediaItemSpec) = replaceCurrentIfStream(mediaId, spec)

    fun failStream(mediaId: String, message: String) = Unit

    fun preloadStreamHead(spec: MediaItemSpec) = Unit

    fun preloadArtwork(url: String?) = Unit

    /**
     * Songs from another device ([com.tanos.inami.model.SongSource.REMOTE]) play only through [resolver]
     * (Play here, D1); null makes them fail closed. Players that cannot play them ignore this.
     */
    fun setRemoteSourceResolver(resolver: PlaybackSourceResolver?) = Unit

    /**
     * Resolves the current song from another device again, for example after the user picked another source,
     * and carries on from the same position (D3).
     */
    fun reloadCurrentRemote() = Unit

    /** [setQueue], starting the first song at [startPositionMs] ("Continue here", D1). */
    fun setQueueAt(items: List<MediaItemSpec>, startIndex: Int, startPositionMs: Long) {
        setQueue(items, startIndex)
        if (startPositionMs > 0) seekTo(startPositionMs)
    }

    /** Clears the shown notice so the same notice can show again. */
    fun consumePlaybackNotice() = Unit

    fun release()
}
