package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeControllerTest {
    @Test
    fun `smooth curve has expected endpoints`() {
        assertEquals(1f, fadeOutVolume(0f), 0.0001f)
        assertEquals(0f, fadeOutVolume(1f), 0.0001f)
        assertEquals(0f, fadeInVolume(0f), 0.0001f)
        assertEquals(1f, fadeInVolume(1f), 0.0001f)
    }

    @Test
    fun `smooth curve meets at half volume`() {
        assertEquals(0.5f, fadeOutVolume(0.5f), 0.0001f)
        assertEquals(0.5f, fadeInVolume(0.5f), 0.0001f)
    }

    @Test
    fun `fractions outside the range are clamped`() {
        assertEquals(1f, fadeOutVolume(-0.5f), 0.0001f)
        assertEquals(1f, fadeInVolume(1.5f), 0.0001f)
    }

    @Test
    fun `fade in and fade out always add up to full volume`() {
        listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1f).forEach { fraction ->
            assertEquals(1f, fadeInVolume(fraction) + fadeOutVolume(fraction), 0.0001f)
        }
    }

    @Test
    fun `handoff ramp keeps continuous total gain across intermediate ticks`() {
        val baseVolume = 0.8f
        listOf(0f, 0.08f, 0.25f, 0.5f, 0.75f, 0.92f, 1f).forEach { fraction ->
            val primary = handoffPrimaryVolume(baseVolume, fraction)
            val secondary = handoffSecondaryVolume(baseVolume, fraction)

            assertEquals(baseVolume, primary + secondary, 0.0001f)
        }
    }
}
