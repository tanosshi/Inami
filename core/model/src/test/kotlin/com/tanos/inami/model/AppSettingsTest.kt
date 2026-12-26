package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {
    @Test
    fun `online recommendations autoplay by default`() {
        assertEquals(QueueEnd.SIMILAR, AppSettings().queueEnd)
    }

    @Test
    fun `opt-in behaviours default off`() {
        assertFalse(AppSettings().autoEnrichOnlineOnly)
        assertFalse(AppSettings().smartShuffleEnabled)
    }
}
