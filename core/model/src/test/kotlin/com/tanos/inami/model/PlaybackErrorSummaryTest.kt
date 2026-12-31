package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackErrorSummaryTest {
    @Test
    fun `a song no source has is not called an expired stream`() {
        val summary = PlaybackErrorSummary.from("Stream URL refresh failed: Couldn't find “LEMONADE” online.")

        assertEquals("Couldn't find this song online", summary.title)
        assertTrue(summary.canRetry)
    }
}
