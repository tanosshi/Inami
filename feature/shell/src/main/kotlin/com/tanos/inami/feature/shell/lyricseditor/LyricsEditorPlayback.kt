package com.tanos.inami.feature.shell.lyricseditor

import android.os.SystemClock
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/** How the edited song stands in the player. */
internal data class EditorPlayback(val current: Boolean = false, val playing: Boolean = false, val buffering: Boolean = false) {
    val running: Boolean get() = current && playing && !buffering
}

/** Plays the edited song and tells the time in it the way the lyrics page counts it, timing offset included. */
internal class LyricsEditorPlayback @Inject constructor(
    private val player: PlayerController,
    private val settings: SettingsRepository,
    private val sponsorBlock: SponsorBlockRepository,
) {
    private val offsetMs = settings.observeSettings().map { it.lyricsTimingOffsetMs.toLong() }.distinctUntilChanged()

    fun observe(songId: Long): Flow<EditorPlayback> = player.structuralState.map { state ->
        val current = state.holds(songId)
        EditorPlayback(current, playing = current && state.isPlaying, buffering = current && state.isBuffering)
    }.distinctUntilChanged()

    fun observePosition(songId: Long): Flow<PlaybackPositionState> = combine(player.positionState, offsetMs) { position, offset ->
        if (player.structuralState.value.holds(songId)) {
            position.copy(positionMs = lyricsTime(position.positionMs, offset))
        } else {
            PlaybackPositionState()
        }
    }.distinctUntilChanged()

    /** The position between two samples counts too, because a tap is judged to the hundredth of a second. */
    suspend fun nowMs(at: Long = SystemClock.elapsedRealtime()): Long {
        val position = player.positionState.value
        val state = player.structuralState.value
        val sinceSample = if (state.isPlaying && !state.isBuffering && position.sampledAtElapsedRealtimeMs > 0L) {
            (at - position.sampledAtElapsedRealtimeMs).coerceIn(0L, MAX_SAMPLE_AGE_MS)
        } else {
            0L
        }
        val speed = settings.observeSettings().first().playbackRate.speed
        return lyricsTime(position.positionMs + (sinceSample * speed).toLong(), offsetMs.first())
    }

    suspend fun toggle(song: Song) {
        val state = player.structuralState.value
        when {
            !state.holds(song.id) -> start(song)
            state.isPlaying -> player.pause()
            else -> player.play()
        }
    }

    suspend fun playFrom(song: Song, lyricsMs: Long) {
        if (!player.structuralState.value.holds(song.id) && !start(song)) return
        player.seekToExact(sponsorBlock.playbackPosition((lyricsMs - offsetMs.first()).coerceAtLeast(0L)))
        player.play()
    }

    /** Keeps the queue: the song is found in it or put right after the current one. */
    private suspend fun start(song: Song): Boolean {
        val state = player.structuralState.value
        if (state.queue.isEmpty()) {
            player.setQueue(listOf(song.toSpec()), startIndex = 0)
        } else {
            if (state.queue.none { it.isEdited(song.id) }) player.playNext(song.toSpec())
            val index = withTimeoutOrNull(QUEUE_WAIT_MS) {
                player.structuralState.map { queued -> queued.queue.indexOfFirst { it.isEdited(song.id) } }.first { it >= 0 }
            } ?: return false
            player.seekToIndex(index)
        }
        player.play()
        return withTimeoutOrNull(QUEUE_WAIT_MS) { player.structuralState.first { it.holds(song.id) } } != null
    }

    private fun lyricsTime(positionMs: Long, offset: Long): Long =
        (sponsorBlock.lyricsPosition(positionMs) + offset).coerceAtLeast(0L)

    private fun PlaybackState.holds(songId: Long): Boolean = currentSong?.isEdited(songId) == true

    // Songs from another device can have the same number as one on this phone.
    private fun Song.isEdited(songId: Long): Boolean = id == songId && source != SongSource.REMOTE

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

    private companion object {
        const val MAX_SAMPLE_AGE_MS = 1_500L
        const val QUEUE_WAIT_MS = 4_000L
    }
}
