package com.tanos.inami.feature.shell.storage

import com.tanos.inami.model.CacheLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheLimitsTest {
    @Test
    fun `defaults are steps of their sliders`() {
        assertTrue(CacheLimits().coversMb in CacheLimits.COVER_STEPS)
        assertTrue(CacheLimits().streamsMb in CacheLimits.STREAM_STEPS)
    }

    @Test
    fun `an unknown size sits on the closest step and no limit on the last one`() {
        assertEquals(1, CacheLimits.COVER_STEPS.stepOf(300))
        assertEquals(CacheLimits.COVER_STEPS.lastIndex, CacheLimits.COVER_STEPS.stepOf(CacheLimits.NO_LIMIT))
    }
}
