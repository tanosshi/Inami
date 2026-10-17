package com.tanos.inami.playback.queue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamCacheKeysTest {
    private val watchUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

    private fun googleVideo(expire: Long, ip: String = "1.2.3.4", itag: Int = 251, clen: Long = 3_400_000L) =
        "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=$expire&ip=$ip&itag=$itag" +
            "&mime=audio%2Fwebm&clen=$clen&dur=212.061&cpn=xyz"

    @Test
    fun `two resolves of the same file share one key`() {
        assertEquals(
            stableStreamCacheKey(googleVideo(expire = 1L, ip = "1.2.3.4"), watchUrl),
            stableStreamCacheKey(googleVideo(expire = 2L, ip = "5.6.7.8"), watchUrl),
        )
    }

    @Test
    fun `another format is another key`() {
        val opus = stableStreamCacheKey(googleVideo(expire = 1L, itag = 251), watchUrl)
        val aac = stableStreamCacheKey(googleVideo(expire = 1L, itag = 140), watchUrl)

        assertEquals("yt:dQw4w9WgXcQ:251:3400000", opus)
        assertEquals("yt:dQw4w9WgXcQ:140:3400000", aac)
    }

    @Test
    fun `relays and other services keep their URL as the key`() {
        assertNull(stableStreamCacheKey("https://inv.example/latest_version?id=dQw4w9WgXcQ&itag=251", watchUrl))
        assertNull(stableStreamCacheKey(googleVideo(expire = 1L), "https://soundcloud.com/artist/song"))
    }

    @Test
    fun `the head covers the asked seconds from the file's own rate`() {
        val bytes = streamHeadBytes(googleVideo(expire = 1L), seconds = 12)

        assertEquals((3_400_000L / 212.061 * 12).toLong(), bytes)
    }

    @Test
    fun `without length and duration the head falls back to a fixed size`() {
        assertEquals(256L * 1024L, streamHeadBytes("https://cf-media.sndcdn.com/abc.mp3", seconds = 12))
    }
}
