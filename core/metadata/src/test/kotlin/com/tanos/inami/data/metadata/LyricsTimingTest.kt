package com.tanos.inami.data.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTimingTest {

    @Test
    fun `timestamps stay unchanged within two second duration tolerance`() {
        val raw = "[00:10.00]Line one\n[03:00.00]Line two"

        assertEquals(raw, adjustOnlineLyrics(raw, 181_999L, 180_000L, "Song", false))
    }

    @Test
    fun `normal timestamps are compressed for sped up playback`() {
        val adjusted = adjustOnlineLyrics(
            lyrics = "[01:00.00]Line",
            playbackDurationMs = 150_000L,
            referenceDurationMs = 180_000L,
            fetchedTitle = "Song",
            uncertainNormalTitleDelay = false,
        )

        assertEquals("[00:50.00]Line", adjusted)
    }

    @Test
    fun `normal timestamps are expanded for slowed playback`() {
        val adjusted = adjustOnlineLyrics(
            lyrics = "[01:00.00]Line",
            playbackDurationMs = 210_000L,
            referenceDurationMs = 180_000L,
            fetchedTitle = "Song",
            uncertainNormalTitleDelay = false,
        )

        assertEquals("[01:10.00]Line", adjusted)
    }

    @Test
    fun `word stamps scale with their line for sped up playback`() {
        val adjusted = adjustOnlineLyrics(
            lyrics = "[01:00.00]<01:00.00>Hey <01:06.00>you<01:12.00>",
            playbackDurationMs = 150_000L,
            referenceDurationMs = 180_000L,
            fetchedTitle = "Song",
            uncertainNormalTitleDelay = false,
        )

        assertEquals("[00:50.00]<00:50.00>Hey <00:55.00>you<01:00.00>", adjusted)
    }

    @Test
    fun `uncertain normal result receives two second delay`() {
        val adjusted = adjustOnlineLyrics("[00:10.00]Line", 150_000L, null, "Song", true)

        assertEquals("[00:12.00]Line", adjusted)
    }

    @Test
    fun `speed version detection and cleanup handle common labels`() {
        assertTrue(isSpeedVariant("Song (sped up + reverb)"))
        assertTrue(isSpeedVariant("Song - nightcore"))
        assertFalse(isSpeedVariant("Song (acoustic)"))
        assertEquals("Song", normalVersionTitle("Song (sped up + reverb)"))
    }

    @Test
    fun `speed version detection covers expanded marker set`() {
        assertTrue(isSpeedVariant("Song (night-core)"))
        assertTrue(isSpeedVariant("Song [day core]"))
        assertTrue(isSpeedVariant("Song 0.8x"))
        assertTrue(isSpeedVariant("Song (x1.25)"))
        assertTrue(isSpeedVariant("Song (chopped and screwed)"))
        assertTrue(isSpeedVariant("Song - spedup"))
        assertTrue(isSpeedVariant("Song (slower)"))
        assertTrue(isSpeedVariant("Song (pitch-down)"))
        assertFalse(isSpeedVariant("Song (remix)"))
        assertFalse(isSpeedVariant("Song (instrumental cover)"))
    }
}
