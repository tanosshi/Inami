package com.tanos.inami.provider.youtube.network.newpipe

import com.tanos.inami.network.StreamPick
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class YouTubeDirectClientTest {
    @Test
    fun `an address refused past its first megabyte is turned down before it plays`() {
        fun clientAnswering(code: Int) = OkHttpClient.Builder().addInterceptor { chain ->
            assertEquals("bytes=2097152-2099199", chain.request().header("Range"))
            assertEquals("agent", chain.request().header("User-Agent"))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(ByteArray(0).toResponseBody()).build()
        }.build()
        val url = "https://rr1.googlevideo.com/videoplayback?clen=4500000"

        clientAnswering(206).requireServedMedia(url, mapOf("User-Agent" to "agent"), "NewPipe")
        assertThrows(IOException::class.java) {
            clientAnswering(403).requireServedMedia(url, mapOf("User-Agent" to "agent"), "NewPipe")
        }
    }

    @Test
    fun `media probe reads past the first megabyte that token-less urls still serve`() {
        val base = "https://rr1.googlevideo.com/videoplayback?c=VISIONOS"
        assertEquals("bytes=2097152-2099199", mediaProbeRange("$base&clen=4500000"))
        assertEquals("bytes=1497952-1499999", mediaProbeRange("$base&clen=1500000"))
        assertEquals("bytes=0-999", mediaProbeRange("$base&clen=1000"))
        assertEquals("bytes=0-2047", mediaProbeRange(base))
    }

    @Test
    fun `prefers full range default audio over a higher bitrate dub or drc copy`() {
        val chosen = selectDirectAudioFormat(
            listOf(
                format("drc", bitrate = 160_000, isDrc = true),
                format("dub", bitrate = 150_000, isDefaultTrack = false),
                format("main", bitrate = 130_000),
                format("low", bitrate = 50_000),
            ),
        )

        assertEquals("https://rr.googlevideo.com/main", chosen?.url)
    }

    @Test
    fun `a refresh keeps the format that was playing`() {
        val formats = listOf(format("opus", bitrate = 160_000, itag = 251), format("aac", bitrate = 128_000, itag = 140))

        assertEquals(140, selectDirectAudioFormat(formats, StreamPick(itag = 140))?.itag)
    }

    @Test
    fun `a pinned format no longer offered falls back to the best one`() {
        val formats = listOf(format("opus", bitrate = 160_000, itag = 251), format("drc", bitrate = 170_000, itag = 140, isDrc = true))

        assertEquals(251, selectDirectAudioFormat(formats, StreamPick(itag = 140))?.itag)
        assertEquals(251, selectDirectAudioFormat(formats, StreamPick(itag = 18))?.itag)
    }

    @Test
    fun `saving data picks the best small format, never a dubbed or flattened one`() {
        val formats = listOf(
            format("best", bitrate = 150_000, itag = 251),
            format("small", bitrate = 66_000, itag = 250),
            format("smallest", bitrate = 49_000, itag = 249),
            format("dub", bitrate = 70_000, itag = 250, isDefaultTrack = false),
            format("drc", bitrate = 72_000, itag = 250, isDrc = true),
        )

        assertEquals("https://rr.googlevideo.com/small", selectDirectAudioFormat(formats, StreamPick(light = true))?.url)
        assertEquals("a refresh keeps what plays", 251, selectDirectAudioFormat(formats, StreamPick(itag = 251, light = true))?.itag)
    }

    @Test
    fun `saving data takes the smallest when every format is large, and the best when no size is known`() {
        val large = listOf(format("a", bitrate = 256_000, itag = 141), format("b", bitrate = 128_000, itag = 140))
        assertEquals(140, selectDirectAudioFormat(large, StreamPick(light = true))?.itag)

        val unknown = listOf(format("a", bitrate = 0, itag = 251))
        assertEquals(251, selectDirectAudioFormat(unknown, StreamPick(light = true))?.itag)
    }

    @Test
    fun `no formats means no choice`() {
        assertNull(selectDirectAudioFormat(emptyList()))
    }

    private fun format(
        name: String,
        bitrate: Long,
        itag: Int? = null,
        isDrc: Boolean = false,
        isDefaultTrack: Boolean = true,
    ) = DirectAudioFormat(
        url = "https://rr.googlevideo.com/$name",
        itag = itag,
        mimeType = "audio/webm",
        bitrate = bitrate,
        isDrc = isDrc,
        isDefaultTrack = isDefaultTrack,
    )
}
