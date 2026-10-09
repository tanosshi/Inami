package com.tanos.inami.network.newpipe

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
    fun `no formats means no choice`() {
        assertNull(selectDirectAudioFormat(emptyList()))
    }

    private fun format(
        name: String,
        bitrate: Long,
        isDrc: Boolean = false,
        isDefaultTrack: Boolean = true,
    ) = DirectAudioFormat(
        url = "https://rr.googlevideo.com/$name",
        mimeType = "audio/webm",
        bitrate = bitrate,
        isDrc = isDrc,
        isDefaultTrack = isDefaultTrack,
    )
}
