package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRateTest {
    @Test
    fun steppingAwayAndBackIsExactlyNormal() {
        var rate = PlaybackRate()
        repeat(7) { rate = rate.withSpeed(rate.speed + PlaybackRate.SPEED_STEP) }
        assertEquals(1.35f, rate.speed, 0f)
        repeat(7) { rate = rate.withSpeed(rate.speed - PlaybackRate.SPEED_STEP) }
        assertTrue(rate.isNormal)
    }

    @Test
    fun pitchFollowsSemitonesOrTheSpeed() {
        assertEquals(2f, PlaybackRate(semitones = 12).pitch, 0.0001f)
        assertEquals(1f, PlaybackRate(speed = 1.5f).pitch, 0f)
        assertEquals(1.5f, PlaybackRate(speed = 1.5f, semitones = 3, linked = true).pitch, 0f)
        assertTrue(PlaybackRate(semitones = 3, linked = true).isNormal)
        assertFalse(PlaybackRate(semitones = 3).isNormal)
    }

    @Test
    fun storedNonsenseIsBroughtBackIntoRange() {
        assertEquals(PlaybackRate(speed = 4f, semitones = -12), PlaybackRate.of(90f, -40, null))
        assertEquals(PlaybackRate(), PlaybackRate.of(Float.NaN, null, null))
        assertEquals(0.25f, PlaybackRate.of(0f, 0, false).speed, 0f)
    }

    @Test
    fun songTakesLessTimeWhenFaster() {
        assertEquals(120_000L, PlaybackRate(speed = 2f).playedDurationMs(240_000L))
    }
}
