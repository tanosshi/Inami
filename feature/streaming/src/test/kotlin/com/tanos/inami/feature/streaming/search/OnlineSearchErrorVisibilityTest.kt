package com.tanos.inami.feature.streaming.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineSearchErrorVisibilityTest {

    @Test
    fun `offline mode search failure stays hidden`() {
        assertFalse(shouldShowOnlineSearchError("Inami is in offline mode"))
    }

    @Test
    fun `real online search failure stays visible`() {
        assertTrue(shouldShowOnlineSearchError("Connection timed out"))
    }
}
