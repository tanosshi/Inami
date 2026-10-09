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
    fun `relaxed triggers earlier than precise`() {
        val relaxed = HeadGestureSensitivity.triggerDegrees(0f)
        val precise = HeadGestureSensitivity.triggerDegrees(1f)
        assertEquals(15.3, relaxed, 0.01)
        assertEquals(23.8, precise, 0.01)
        assertTrue(relaxed < precise)
    }

    @Test
    fun `personalised trigger is clamped to 15 to 28 degrees`() {
        assertEquals(15.0, HeadGestureSensitivity.triggerDegrees(0f, peakDegrees = 20.0), 1e-9)
        assertEquals(28.0, HeadGestureSensitivity.triggerDegrees(1f, peakDegrees = 60.0), 1e-9)
        assertEquals(HeadGestureSensitivity.triggerDegrees(1f), HeadGestureSensitivity.triggerDegrees(3f), 1e-9)
    }
}
