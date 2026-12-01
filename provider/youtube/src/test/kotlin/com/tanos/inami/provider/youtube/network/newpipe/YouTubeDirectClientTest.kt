package com.tanos.inami.provider.youtube.network.newpipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeDirectClientTest {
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

        assertEquals(140, selectDirectAudioFormat(formats, preferredItag = 140)?.itag)
    }

    @Test
    fun `a pinned format no longer offered falls back to the best one`() {
        val formats = listOf(format("opus", bitrate = 160_000, itag = 251), format("drc", bitrate = 170_000, itag = 140, isDrc = true))

        assertEquals(251, selectDirectAudioFormat(formats, preferredItag = 140)?.itag)
        assertEquals(251, selectDirectAudioFormat(formats, preferredItag = 18)?.itag)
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
