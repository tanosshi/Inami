package com.tanos.inami.model

import org.junit.Assert.assertFalse
import org.junit.Test

class AppSettingsTest {
    @Test
    fun `online recommendations default off`() {
        assertFalse(AppSettings().autoplaySimilarSongs)
        assertFalse(AppSettings().autoEnrichOnlineOnly)
        assertFalse(AppSettings().smartShuffleEnabled)
    }
}
