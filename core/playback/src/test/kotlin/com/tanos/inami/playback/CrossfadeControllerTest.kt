package com.tanos.inami.playback

import com.tanos.inami.model.CrossfadeCurve
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeControllerTest {
    @Test
    fun `linear curve has expected endpoints`() {
        assertEquals(1f, fadeOutVolume(CrossfadeCurve.LINEAR, 0f), 0.0001f)
        assertEquals(0f, fadeOutVolume(CrossfadeCurve.LINEAR, 1f), 0.0001f)
        assertEquals(0f, fadeInVolume(CrossfadeCurve.LINEAR, 0f), 0.0001f)
        assertEquals(1f, fadeInVolume(CrossfadeCurve.LINEAR, 1f), 0.0001f)
    }

    @Test
    fun `equal power curve maintains power through midpoint`() {
        val outgoing = fadeOutVolume(CrossfadeCurve.EQUAL_POWER, 0.5f)
        val incoming = fadeInVolume(CrossfadeCurve.EQUAL_POWER, 0.5f)

        assertEquals(1f, outgoing * outgoing + incoming * incoming, 0.0001f)
    }

    @Test
    fun `smooth curve meets at half volume`() {
        assertEquals(0.5f, fadeOutVolume(CrossfadeCurve.SMOOTH, 0.5f), 0.0001f)
        assertEquals(0.5f, fadeInVolume(CrossfadeCurve.SMOOTH, 0.5f), 0.0001f)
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

    @Test
    fun `custom curve uses configured strength`() {
        assertEquals(0.25f, fadeInVolume(CrossfadeCurve.CUSTOM, 0.5f, 2f), 0.0001f)
        assertEquals(0.25f, fadeOutVolume(CrossfadeCurve.CUSTOM, 0.5f, 2f), 0.0001f)
    }
}
