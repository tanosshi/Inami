package com.tanos.inami.playback.headgesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadGestureSensitivityTest {

    @Test
    fun `default lands near the threshold measured on the recording`() {
        assertEquals(19.55, HeadGestureSensitivity.triggerDegrees(HeadGestureSensitivity.DEFAULT), 0.01)
    }

    @Test
    fun `feather triggers far earlier than precise`() {
        val feather = HeadGestureSensitivity.triggerDegrees(0f)
        val precise = HeadGestureSensitivity.triggerDegrees(1f)
        assertEquals(8.0, feather, 0.01)
        assertEquals(23.8, precise, 0.01)
        assertTrue(feather < HeadGestureSensitivity.triggerDegrees(HeadGestureSensitivity.valueOf(1)))
    }

    @Test
    fun `personalised trigger is clamped to 8 to 28 degrees`() {
        assertEquals(8.0, HeadGestureSensitivity.triggerDegrees(0f, peakDegrees = 20.0), 1e-9)
        assertEquals(28.0, HeadGestureSensitivity.triggerDegrees(1f, peakDegrees = 60.0), 1e-9)
        assertEquals(HeadGestureSensitivity.triggerDegrees(1f), HeadGestureSensitivity.triggerDegrees(3f), 1e-9)
    }

    @Test
    fun `stops round trip`() {
        repeat(HeadGestureSensitivity.POSITIONS) {
            assertEquals(it, HeadGestureSensitivity.position(HeadGestureSensitivity.valueOf(it)))
        }
    }
}
