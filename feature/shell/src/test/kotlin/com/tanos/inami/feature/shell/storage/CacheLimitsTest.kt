package com.tanos.inami.feature.shell.storage

import com.tanos.inami.feature.shell.settings.data.dataSaverSummary
import com.tanos.inami.model.CacheLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `the saver only promises what the installed sources do`() {
        val local = dataSaverSummary(streams = false, youTube = false, soulseek = false)
        assertFalse(local.contains("YouTube") || local.contains("Soulseek") || local.contains("stream"))
        assertTrue(dataSaverSummary(streams = true, youTube = true, soulseek = true).contains("Soulseek"))
    }
}
