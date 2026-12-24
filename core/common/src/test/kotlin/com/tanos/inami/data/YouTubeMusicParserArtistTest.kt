package com.tanos.inami.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeMusicParserArtistTest {
    private fun row(artistColumn: String) = Json.parseToJsonElement(
        """
        {"musicResponsiveListItemRenderer":{"flexColumns":[
          {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Breathe.",
            "navigationEndpoint":{"watchEndpoint":{"videoId":"EW7A_0SqsVk"}}}]}}},
          $artistColumn
        ]}}
        """.trimIndent(),
    )

    @Test
    fun `reads artist from second column`() {
        val tracks = YouTubeMusicParser.parseTracks(
            row("""{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"TOKYOPILL"}]}}}"""),
        )
        assertEquals("TOKYOPILL", tracks.single().artist)
    }

    @Test
    fun `marks official songs and leaves uploads unmarked`() {
        fun resultType(videoType: String) = YouTubeMusicParser.parseTracks(
            row(
                """{"musicResponsiveListItemFlexColumnRenderer":{}},
                {"watchEndpointMusicConfig":{"musicVideoType":"$videoType"}}""",
            ),
        ).single().youtubeInfo?.resultType

        assertEquals("song", resultType("MUSIC_VIDEO_TYPE_ATV"))
        assertNull(resultType("MUSIC_VIDEO_TYPE_UGC"))
    }

    @Test
    fun `falls back to artist-linked run in a later column`() {
        val tracks = YouTubeMusicParser.parseTracks(
            row(
                """{"musicResponsiveListItemFlexColumnRenderer":{}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"TOKYOPILL",
                  "navigationEndpoint":{"browseEndpoint":{"browseId":"UCac17BxWI9Dp94EEJ3hvRXQ",
                  "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":
                  {"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}}]}}}""",
            ),
        )
        assertEquals("TOKYOPILL", tracks.single().artist)
    }

    @Test
    fun `leaves artist null when no column credits one`() {
        val tracks = YouTubeMusicParser.parseTracks(row("""{"musicResponsiveListItemFlexColumnRenderer":{}}"""))
        assertNull(tracks.single().artist)
    }

    @Test
    fun `reads artist from next endpoint panel`() {
        val root = Json.parseToJsonElement(
            """
            {"playlistPanelVideoRenderer":{"videoId":"EW7A_0SqsVk","title":{"runs":[{"text":"Breathe."}]},
             "longBylineText":{"runs":[{"text":"TOKYOPILL","navigationEndpoint":{"browseEndpoint":{
               "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":
               {"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}},{"text":" • "},{"text":"2021"}]}}}
            """.trimIndent(),
        )
        assertEquals("TOKYOPILL", YouTubeMusicParser.parseTracks(root).single().artist)
    }
}
