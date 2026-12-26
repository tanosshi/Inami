package com.tanos.inami.provider.youtube.network.ytdlp

import com.tanos.inami.network.YtDlpAddress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class YtDlpInfoJsonTest {
    @Test
    fun `the address keeps its headers and never leads back to the page`() {
        val json = YtDlpAddress(
            videoId = "dQw4w9WgXcQ",
            url = "https://rr1.googlevideo.com/videoplayback?a=1&b=2",
            mimeType = "audio/webm; codecs=\"opus\"",
            httpHeaders = mapOf("User-Agent" to "agent"),
            title = "Say \"hi\"",
            artist = "Artist",
            thumbnailUrl = null,
        ).toInfoJson()
        val info = Json.parseToJsonElement(json).jsonObject
        val format = info.getValue("formats").jsonArray.single().jsonObject
        assertEquals("Say \"hi\"", info.getValue("title").jsonPrimitive.content)
        assertEquals("webm", format.getValue("ext").jsonPrimitive.content)
        assertEquals("https://rr1.googlevideo.com/videoplayback?a=1&b=2", format.getValue("url").jsonPrimitive.content)
        assertEquals("agent", format.getValue("http_headers").jsonObject.getValue("User-Agent").jsonPrimitive.content)
        assertFalse("webpage_url" in info)
    }
}
