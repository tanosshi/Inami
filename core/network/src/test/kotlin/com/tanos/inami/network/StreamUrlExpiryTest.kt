package com.tanos.inami.network

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamUrlExpiryTest {

    @Test
    fun `youtube writes expire`() {
        assertEquals(1_700_000_000_000L, expiryFromUrl("https://rr1.googlevideo.com/videoplayback?expire=1700000000&itag=251"))
    }

    @Test
    fun `soundcloud writes lowercase expires`() {
        assertEquals(
            1_749_632_412_000L,
            expiryFromUrl("https://playback.media-streaming.soundcloud.cloud/x/aac_160k/y/playlist.m3u8?expires=1749632412&Policy=a&Signature=b"),
        )
    }

    @Test
    fun `cloudfront canned policy writes capital expires`() {
        assertEquals(1_749_632_412_000L, expiryFromUrl("https://cdn.example/audio?Expires=1749632412&Signature=b&Key-Pair-Id=c"))
    }

    @Test
    fun `a policy alone carries the expiry`() {
        val policy = Base64.getUrlEncoder().withoutPadding().encodeToString(
            """{"Statement":[{"Condition":{"DateLessThan":{"AWS:EpochTime":1749632412}}}]}""".toByteArray(),
        )

        assertEquals(
            1_749_632_412_000L,
            expiryFromUrl("https://cdn.example/audio?Policy=$policy&Signature=b&Key-Pair-Id=c"),
        )
    }

    @Test
    fun `a URL without an expiry has none`() {
        assertNull(expiryFromUrl("https://cdn.example/audio?token=abc"))
        assertNull(expiryFromUrl(null))
    }
}
