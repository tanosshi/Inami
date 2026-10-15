package com.tanos.inami.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {
    @Test
    fun `online recommendations autoplay by default`() {
        assertTrue(AppSettings().autoplaySimilarSongs)
    }

    @Test
    fun `opt-in behaviours default off`() {
        assertFalse(AppSettings().autoEnrichOnlineOnly)
        assertFalse(AppSettings().smartShuffleEnabled)
    }
}
