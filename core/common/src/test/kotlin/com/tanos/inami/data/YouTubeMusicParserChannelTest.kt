package com.tanos.inami.data

import com.tanos.inami.model.YouTubeRecommendationMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeMusicParserChannelTest {
    @Test
    fun `radio songs keep the channels of their artists`() {
        val root = Json.parseToJsonElement(
            """{"playlistPanelVideoRenderer":{"videoId":"abcdefghijk","title":{"runs":[{"text":"Song"}]},
            "longBylineText":{"runs":[{"text":"Act","navigationEndpoint":{"browseEndpoint":{"browseId":"UC--EHQ0X8Ov3xOmDsxGVgAA"}}},
            {"text":" • "},{"text":"Album","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_x"}}}]},
            "shortBylineText":{"runs":[{"text":"Act"}]},
            "menu":{"items":[{"browseEndpoint":{"browseId":"UC--EHQ0X8Ov3xOmDsxGVgAA"}}]}}}""",
        )
        val page = YouTubeMusicParser.parseRadioPage(root, YouTubeRecommendationMode.ANONYMOUS, null, 5)
        assertEquals(listOf("UC--EHQ0X8Ov3xOmDsxGVgAA"), page.candidates.single().channelIds)
    }
}
