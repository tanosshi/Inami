package com.tanos.inami.data.internal

import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.GenrePlayCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationAlgorithmsTest {

    @Test
    fun `bored detector counts early skips inside the window and honors rage`() {
        assertEquals(BoredSignal.NONE, BoredDetector.evaluate(0, 0L, rage = false))
        assertEquals(BoredSignal.NONE, BoredDetector.evaluate(2, 1_000L, rage = false))
        assertEquals(BoredSignal.CONSECUTIVE_SKIPS, BoredDetector.evaluate(3, 60_000L, rage = false))
        assertEquals(BoredSignal.NONE, BoredDetector.evaluate(3, 60_001L, rage = false))
        assertEquals(BoredSignal.CONSECUTIVE_SKIPS, BoredDetector.evaluate(2, 6_000L, rage = true))
        assertEquals(BoredSignal.CONSECUTIVE_SKIPS, BoredDetector.evaluate(0, 0L, rage = true))
    }

    @Test
    fun `daily score handles empty mixed unknown and clamped skip rates`() {
        val empty = DailyScoreCalculator.calculate(emptyList(), 0f, "2026-01-01")
        assertEquals(0, empty.energy)
        assertEquals(emptyList<String>(), empty.topGenres)

        val histogram = listOf(GenrePlayCount("Metal", 3), GenrePlayCount("Ambient", 1), GenrePlayCount("Unknown", 2))
        val normal = DailyScoreCalculator.calculate(histogram, .5f, "2026-01-01")
        assertEquals(listOf("Metal", "Unknown", "Ambient"), normal.topGenres)
        assertEquals(100, normal.mainstream)
        assertTrue(normal.energy in 0..100)
        assertTrue(DailyScoreCalculator.calculate(histogram, 2f).energy <= normal.energy)
    }

}
