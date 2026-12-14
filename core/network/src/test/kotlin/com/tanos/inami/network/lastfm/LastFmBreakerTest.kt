package com.tanos.inami.network.lastfm

import com.tanos.inami.network.lastfm.LastFmBreakerSnapshot.Companion.FIRST_PAUSE_MS
import com.tanos.inami.network.lastfm.LastFmBreakerSnapshot.Companion.SECOND_PAUSE_MS
import com.tanos.inami.network.lastfm.LastFmBreakerSnapshot.Companion.WINDOW_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmBreakerTest {

    private fun LastFmBreakerSnapshot.fail(times: Int, at: Long, gapMs: Long = 1_000L): LastFmBreakerSnapshot =
        (0 until times).fold(this) { state, i -> state.withFailure(at + i * gapMs) }

    @Test
    fun fiveFailuresInAnHourPauseForFourHours() {
        val start = 1_000_000L
        val four = LastFmBreakerSnapshot().fail(4, start)
        assertFalse(four.isPaused(start + 4_000L))
        val tripped = four.withFailure(start + 4_000L)
        assertEquals(start + 4_000L + FIRST_PAUSE_MS, tripped.pausedUntilMs)
        assertFalse(tripped.longPause)
        assertEquals(10, tripped.failureLimit)
    }

    @Test
    fun failuresSpreadBeyondAnHourNeverTrip() {
        val spread = LastFmBreakerSnapshot().fail(20, 0L, gapMs = WINDOW_MS / 4)
        assertFalse(spread.isPaused(20 * WINDOW_MS / 4))
    }

    @Test
    fun failuresWhilePausedAreIgnored() {
        val tripped = LastFmBreakerSnapshot().fail(5, 0L)
        val during = tripped.fail(30, 10_000L)
        assertEquals(tripped, during)
    }

    @Test
    fun tenMoreAfterFirstPauseTurnsOffForADay() {
        val tripped = LastFmBreakerSnapshot().fail(5, 0L)
        val after = tripped.pausedUntilMs + 1_000L
        val nine = tripped.fail(9, after)
        assertFalse(nine.isPaused(after + 9_000L))
        val day = nine.withFailure(after + 9_000L)
        assertEquals(after + 9_000L + SECOND_PAUSE_MS, day.pausedUntilMs)
        assertTrue(day.longPause)
    }

    @Test
    fun calmDayStepsBackToFive() {
        val tripped = LastFmBreakerSnapshot().fail(5, 0L)
        val calm = tripped.settled(tripped.pausedUntilMs + SECOND_PAUSE_MS)
        assertEquals(0, calm.step)
        assertEquals(5, calm.failureLimit)
    }

    @Test
    fun resumeKeepsStep() {
        val resumed = LastFmBreakerSnapshot().fail(5, 0L).resumed()
        assertFalse(resumed.isPaused(1L))
        assertEquals(10, resumed.failureLimit)
    }
}
