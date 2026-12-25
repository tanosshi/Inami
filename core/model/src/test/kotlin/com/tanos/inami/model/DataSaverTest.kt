package com.tanos.inami.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSaverTest {
    private val everything = NetworkingSettings(dataSaver = true, metered = true)

    @Test
    fun `saves only on networks that count data`() {
        assertTrue(everything.savingData)
        assertFalse(everything.copy(metered = false).savingData)
        assertFalse(everything.copy(dataSaver = false).savingData)
    }

    @Test
    fun `pauses what loads by itself and keeps the choices`() {
        assertFalse(everything.preloadsOnlineSongs)
        assertFalse(everything.fetchesCommentsAhead)
        assertFalse(everything.showsCommentPictures)
        assertTrue(everything.coversWait)

        val onWifi = everything.copy(metered = false)
        assertTrue(onWifi.preloadsOnlineSongs)
        assertTrue(onWifi.fetchesCommentsAhead)
        assertTrue(onWifi.showsCommentPictures)
        assertFalse(onWifi.coversWait)
    }

    @Test
    fun `lossless peer streams stay on Wi-Fi`() {
        val settings = AppSettings(streamingEnabled = true, soulseekStreamingEnabled = true, networking = everything)
        assertFalse(settings.streamsFromPeers)
        assertTrue("the song that plays now isn't cut off", settings.soulseekStreamingActive)
        assertTrue(settings.copy(networking = everything.copy(metered = false)).streamsFromPeers)
    }

    @Test
    fun `no limit can still be added to`() {
        val unlimited = CacheLimits(coversMb = CacheLimits.NO_LIMIT)
        assertTrue(unlimited.coverBytes + Int.MAX_VALUE > unlimited.coverBytes)
    }
}
