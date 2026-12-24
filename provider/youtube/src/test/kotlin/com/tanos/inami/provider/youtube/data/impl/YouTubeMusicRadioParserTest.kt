package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.model.RecommendationContentType
import com.tanos.inami.model.YouTubeRecommendationMode
import com.tanos.inami.data.YouTubeMusicParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeMusicRadioParserTest {
    @Test
    fun `radio body uses seed and RDAMVM playlist convention`() {
        val id = "j1DnOm0DdQU"
        val body = buildRadioBody(id)

        assertEquals(id, body.getValue("videoId").jsonPrimitive.content)
        assertEquals("RDAMVM$id", body.getValue("playlistId").jsonPrimitive.content)
    }

    @Test
    fun `watch response parses ordered tracks playlist and continuation`() {
        val root = Json.parseToJsonElement(
            """
            {
              "contents": {
                "playlistPanelRenderer": {
                  "playlistId": "RDAMVMj1DnOm0DdQU",
                  "contents": [
                    {"playlistPanelVideoRenderer": {
                      "videoId": "candidate01",
                      "title": {"runs": [{"text": "First song"}]},
                      "shortBylineText": {"runs": [{"text": "Artist One"}]},
                      "lengthText": {"runs": [{"text": "3:15"}]},
                      "navigationEndpoint": {"watchEndpoint": {"videoId": "candidate01",
                        "watchEndpointMusicSupportedConfigs": {"watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}}}}
                    }},
                    {"playlistPanelVideoRenderer": {
                      "videoId": "candidate02",
                      "title": {"runs": [{"text": "Second song"}]},
                      "shortBylineText": {"runs": [{"text": "Artist Two"}]}
                    }}
                  ],
                  "continuations": [
                    {"nextContinuationData": {"continuation": "radio-token"}}
                  ]
                }
              }
            }
            """.trimIndent(),
        )

        val page = YouTubeMusicParser.parseRadioPage(
            root = root,
            mode = YouTubeRecommendationMode.ANONYMOUS,
            requestedPlaylistId = null,
            limit = 25,
        )

        assertEquals(listOf("candidate01", "candidate02"), page.candidates.map { it.remoteId })
        assertEquals(listOf("First song", "Second song"), page.candidates.map { it.title })
        assertEquals(
            listOf(RecommendationContentType.SONG, RecommendationContentType.UNKNOWN),
            page.candidates.map { it.contentType },
        )
        assertEquals(195_000L, page.candidates.first().durationMs)
        assertEquals("RDAMVMj1DnOm0DdQU", page.providerPlaylistId)
        assertEquals("radio-token", page.continuation)
        assertEquals(YouTubeRecommendationMode.ANONYMOUS, page.youtubeMode)
    }
}
