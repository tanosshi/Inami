package com.tanos.inami.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleVideoUrlsTest {
    private val url = "https://rr1---sn-xyz.googlevideo.com/videoplayback?expire=1760000000&ip=203.0.113.9" +
        "&itag=251&mime=audio%2Fwebm&clen=4012345&dur=245.1"

    @Test
    fun `reads format, length and address from a googlevideo URL`() {
        assertEquals(251, streamItagOf(url))
        assertEquals(4_012_345L, streamContentLengthOf(url))
        assertEquals("203.0.113.9", streamClientIpOf(url))
        assertEquals("audio/webm", streamUrlParam(url, "mime"))
    }

    @Test
    fun `only YouTube's media hosts count as googlevideo`() {
        assertTrue(isGoogleVideoUrl(url))
        assertFalse(isGoogleVideoUrl("https://googlevideo.com.evil.example/videoplayback?ip=1.1.1.1"))
        assertNull(streamClientIpOf("https://inv.example/latest_version?id=x&ip=1.1.1.1"))
    }

    @Test
    fun `missing parameters read as null`() {
        assertNull(streamItagOf("https://example.com/a.mp3"))
        assertNull(streamContentLengthOf("https://rr1.googlevideo.com/videoplayback?clen=0"))
    }
}
