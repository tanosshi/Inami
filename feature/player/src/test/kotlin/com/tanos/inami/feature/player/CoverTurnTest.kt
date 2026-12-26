package com.tanos.inami.feature.player

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTurnTest {
    @Test
    fun `a round frame never enlarges the cover`() {
        listOf(0f, 45f, 120f).forEach { assertEquals(1f, turningScale(it, reach = 1f, enlarged = 1f), 0.001f) }
    }

    @Test
    fun `a square frame stays filled at every angle, also before the cover has grown`() {
        assertEquals(1f, turningScale(0f, SquareReach, enlarged = 0f), 0.001f)
        assertEquals(SquareReach, turningScale(45f, SquareReach, enlarged = 0f), 0.001f)
        assertTrue(turningScale(10f, SquareReach, enlarged = 0f) > 1.1f)
        assertEquals(SquareReach, turningScale(0f, SquareReach, enlarged = 1f), 0.001f)
    }

    @Test
    fun `rounder corners need less room to turn`() {
        assertEquals(SquareReach, frameReach(300f, 300f, corner = 0f), 0.001f)
        assertEquals(1f, frameReach(300f, 300f, corner = 150f), 0.001f)
        assertTrue(frameReach(300f, 300f, corner = 60f) in 1.1f..1.35f)
    }

    @Test
    fun `angles stay on the short way round`() {
        assertEquals(-170f, wrapDegrees(190f), 0.001f)
        assertEquals(170f, wrapDegrees(-190f), 0.001f)
        assertEquals(20f, wrapDegrees(380f), 0.001f)
    }

    private companion object {
        val SquareReach = sqrt(2f)
    }
}
