package com.tanos.inami.feature.player

import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.SleepTimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerUiStateTest {

    private fun song(id: Long) = Song(
        id = id,
        title = "Track $id",
        artist = "Artist",
        album = "Album",
        durationMs = 200_000L,
        sourceUri = "content://$id",
    )

    @Test
    fun speedNote_showsOnlyAChangedRateTheLookAllows() {
        val changed = PlayerUiState(
            rate = PlaybackRate(semitones = 2),
            sleepTimer = SleepTimerState.Running(0L, 60_000L),
        )
        assertEquals("+2 st", changed.speedNote(PlayerStyle())?.shortLabel())
        assertNull(PlayerUiState().speedNote(PlayerStyle()))
        val hidden = PlayerStyle(showSpeedNote = false)
        assertNull(changed.speedNote(hidden))
        assertEquals("1:00", changed.timerNote())
    }

    @Test
    fun progressFraction_isClampedAndProportional() {
        val state = PlayerUiState(
            playback = PlaybackState(positionMs = 50_000L, durationMs = 200_000L),
        )
        assertEquals(0.25f, state.progressFraction, 0.0001f)
    }

    @Test
    fun progressFraction_isZeroWhenDurationUnknown() {
        val state = PlayerUiState(playback = PlaybackState(positionMs = 50_000L, durationMs = 0L))
        assertEquals(0f, state.progressFraction, 0.0001f)
    }

    @Test
    fun isPlaying_reflectsPlaybackIntentWhileNewTrackBuffers() {
        assertTrue(PlayerUiState(playback = PlaybackState(isBuffering = true)).isPlaying)
        assertTrue(PlayerUiState(playback = PlaybackState(isPlaying = true)).isPlaying)
        assertFalse(PlayerUiState(playback = PlaybackState()).isPlaying)
    }

    @Test
    fun streamingBufferIndicator_ignoresTransientLoading() {
        val stream = song(1).copy(source = SongSource.STREAM)

        assertFalse(
            PlayerUiState(playback = PlaybackState(currentSong = stream, isBuffering = true))
                .isStreamingBuffering,
        )
        assertTrue(
            PlayerUiState(
                playback = PlaybackState(
                    currentSong = stream,
                    isBuffering = true,
                    isBufferingIndicatorVisible = true,
                ),
            ).isStreamingBuffering,
        )
    }

    @Test
    fun hasNextPrevious_respectIndexBounds_whenRepeatOff() {
        val queue = listOf(song(1), song(2), song(3))
        val middle = PlayerUiState(
            playback = PlaybackState(queue = queue, currentIndex = 1, repeatMode = RepeatMode.OFF),
        )
        assertTrue(middle.hasNext)
        assertTrue(middle.hasPrevious)

        val first = middle.copy(playback = middle.playback.copy(currentIndex = 0))
        assertTrue(first.hasNext)
        assertFalse(first.hasPrevious)

        val last = middle.copy(playback = middle.playback.copy(currentIndex = 2))
        assertFalse(last.hasNext)
        assertTrue(last.hasPrevious)
    }

    @Test
    fun hasNextPrevious_wrapWhenRepeatAll() {
        val queue = listOf(song(1), song(2))
        val last = PlayerUiState(
            playback = PlaybackState(queue = queue, currentIndex = 1, repeatMode = RepeatMode.ALL),
        )
        assertTrue(last.hasNext)
        assertTrue(last.hasPrevious)
    }

    @Test
    fun sleepTimerActive_reflectsState() {
        assertFalse(PlayerUiState(sleepTimer = SleepTimerState.Inactive).sleepTimerActive)
        assertTrue(PlayerUiState(sleepTimer = SleepTimerState.EndOfTrack).sleepTimerActive)
        assertTrue(
            PlayerUiState(sleepTimer = SleepTimerState.Running(0L, 60_000L)).sleepTimerActive,
        )
    }

    @Test
    fun formatTime_rendersMinutesAndHours() {
        assertEquals("0:00", formatTime(0L))
        assertEquals("0:05", formatTime(5_000L))
        assertEquals("1:05", formatTime(65_000L))
        assertEquals("3:20", formatTime(200_000L))
        assertEquals("1:01:05", formatTime(3_665_000L))
    }

    @Test
    fun remainingLabel_matchesTimerMode() {
        assertNull(SleepTimerState.Inactive.remainingLabel())
        assertEquals("End of track", SleepTimerState.EndOfTrack.remainingLabel())
        assertEquals("1:00", SleepTimerState.Running(0L, 60_000L).remainingLabel())
    }

    @Test
    fun shuffleLabel_reportsConfiguredModeAndActiveState() {
        fun label(smart: Boolean, shuffled: Boolean) = PlayerCustomAction.SHUFFLE.displayLabel(
            state = PlayerUiState(
                playback = PlaybackState(
                    shuffleEnabled = shuffled,
                    smartShuffleEnabled = smart,
                ),
            ),
            lyricsShown = false,
        )

        assertEquals("Shuffle off", label(smart = false, shuffled = false))
        assertEquals("Shuffle on", label(smart = false, shuffled = true))
        assertEquals("Smart shuffle off", label(smart = true, shuffled = false))
        assertEquals("Smart shuffle on", label(smart = true, shuffled = true))
    }
}
