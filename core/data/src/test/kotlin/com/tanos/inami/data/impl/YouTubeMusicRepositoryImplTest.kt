package com.tanos.inami.data.impl

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class YouTubeMusicRepositoryImplTest {
    @Test
    fun `lyrics default is local only`() {
        assertEquals(LyricsSource.LOCAL_ONLY, AppSettings().lyricsSource)
    }

    @Test
    fun `normalizes Netscape cookies for youtube only`() {
        val cookies = normalizeCookies(
            """
            # Netscape HTTP Cookie File
            .youtube.com\tTRUE\t/\tTRUE\t0\tSID\tsigned-in
            .example.com\tTRUE\t/\tTRUE\t0\tignored\tsecret
            .youtube.com\tTRUE\t/\tTRUE\t0\tSAPISID\tapi-secret
            """.trimIndent().replace("\\t", "\t"),
        )

        assertEquals("SID=signed-in; SAPISID=api-secret", cookies)
    }

    @Test
    fun `normalizes HttpOnly Netscape cookies instead of treating them as comments`() {
        val cookies = normalizeCookies(
            """
            # Netscape HTTP Cookie File
            #HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\t__Secure-3PSID\tsession-secret
            .youtube.com\tTRUE\t/\tTRUE\t0\t__Secure-3PAPISID\tapi-secret
            #HttpOnly_.example.com\tTRUE\t/\tTRUE\t0\tSID\tignored
            """.trimIndent().replace("\\t", "\t"),
        )

        assertEquals(
            "__Secure-3PSID=session-secret; __Secure-3PAPISID=api-secret",
            cookies,
        )
    }

    @Test
    fun `normalizes copied browser headers and keeps auth user`() {
        val headers = """
            {
              "cookie": "SID=one; __Secure-3PAPISID=secret; PREF=two",
              "x-goog-authuser": "2",
              "authorization": "SAPISIDHASH redacted"
            }
        """.trimIndent()

        assertEquals("SID=one; __Secure-3PAPISID=secret; PREF=two", normalizeCookies(headers))
        assertEquals("2", extractAuthUser(headers))
    }

    @Test
    fun `builds the Innertube SAPISIDHASH authorization header`() {
        assertEquals(
            "SAPISIDHASH 1700000000_17d748c166afd876ceb872a291e5befdca771528",
            buildSapisidAuthorization("test-sapisid", 1_700_000_000L),
        )
    }

    @Test
    fun `extracts balanced initial data and parses playlists and tracks`() {
        val html = """
            <script>var ytInitialData = {
              "contents": [
                {"musicTwoRowItemRenderer": {
                  "title": {"runs": [{"text": "Road trip"}]},
                  "subtitle": {"runs": [{"text": "1,234 songs"}]},
                  "navigationEndpoint": {"browseEndpoint": {"browseId": "VLPL123"}},
                  "thumbnailRenderer": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/cover.jpg"}]}}}
                }},
                {"musicResponsiveListItemRenderer": {
                  "playlistItemData": {"videoId": "video123"},
                  "flexColumns": [
                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Track title"}]}}},
                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Artist"}]}}}
                  ],
                  "fixedColumns": [{"text": {"runs": [{"text": "3:42"}]}}]
                }}
              ]
            };</script>
        """.trimIndent()

        val initial = extractInitialData(html)
        assertNotNull(initial)
        val parsed = requireNotNull(initial)
        val playlist = parsePlaylists(parsed).single()
        val track = parseTracks(parsed).single()

        assertEquals("PL123", playlist.id)
        assertEquals(1234, playlist.trackCount)
        assertEquals("video123", track.sourceId)
        assertEquals("Track title", track.title)
        assertEquals("Artist", track.artist)
        assertEquals(222_000L, track.durationMs)
    }

}
