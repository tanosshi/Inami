package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.common.ListMove
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.YouTubeMusicParser
import com.tanos.inami.data.findPlaylistContinuationToken
import com.tanos.inami.data.stringValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeMusicRepositoryImplTest {
    @Test
    fun `library cache stays fresh for three minutes`() {
        val cachedAtMs = 1_000L

        assertTrue(isYouTubeMusicLibraryCacheFresh(cachedAtMs, cachedAtMs))
        assertTrue(isYouTubeMusicLibraryCacheFresh(cachedAtMs, cachedAtMs + 179_999L))
        assertTrue(!isYouTubeMusicLibraryCacheFresh(cachedAtMs, cachedAtMs + 180_000L))
    }

    @Test
    fun `library cache rejects missing or future timestamps`() {
        assertTrue(!isYouTubeMusicLibraryCacheFresh(cachedAtMs = 0L, nowMs = 10_000L))
        assertTrue(!isYouTubeMusicLibraryCacheFresh(cachedAtMs = 20_000L, nowMs = 10_000L))
    }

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
    fun `merges rotated Set-Cookie values into the stored cookie header`() {
        val merged = mergeSetCookies(
            "SID=old-sid; SAPISID=api; SIDCC=old-rotating",
            listOf(
                "SIDCC=new-rotating; Path=/; Domain=.youtube.com; Max-Age=31536000",
                "NEW=fresh; Path=/; Secure",
            ),
        )

        assertEquals("SID=old-sid; SAPISID=api; SIDCC=new-rotating; NEW=fresh", merged)
    }

    @Test
    fun `drops cookies the server expires and keeps the rest untouched`() {
        val merged = mergeSetCookies(
            "SID=keep; STALE=bye",
            listOf(
                "STALE=; Path=/; Max-Age=0",
                "GONE=x; Expires=Thu, 01 Jan 1970 00:00:00 GMT",
            ),
        )

        assertEquals("SID=keep", merged)
    }

    @Test
    fun `ignores malformed Set-Cookie headers`() {
        assertEquals(
            "SID=keep",
            mergeSetCookies("SID=keep", listOf("nonsense-without-equals; Path=/", "")),
        )
    }

    @Test
    fun `upscales tiny google thumbnail urls and leaves others alone`() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj",
            YouTubeMusicParser.upscaleThumbnailUrl("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj"),
        )
        assertEquals(
            "https://i.ytimg.com/vi/xyz/hqdefault.jpg",
            YouTubeMusicParser.upscaleThumbnailUrl("https://i.ytimg.com/vi/xyz/mqdefault.jpg"),
        )
        assertEquals(
            "https://example.com/cover.jpg",
            YouTubeMusicParser.upscaleThumbnailUrl("https://example.com/cover.jpg"),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc/w544-h544-l90-rj",
            YouTubeMusicParser.upscaleThumbnailUrl("//lh3.googleusercontent.com/abc/w60-h60-l90-rj"),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc=s544-c-k-c0x00ffffff-no-rj",
            YouTubeMusicParser.upscaleThumbnailUrl("//lh3.googleusercontent.com/abc=s60"),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc/s544-c-k-c0x00ffffff-no-rj",
            YouTubeMusicParser.upscaleThumbnailUrl("https://lh3.googleusercontent.com/abc/s60"),
        )
        assertEquals(null, YouTubeMusicParser.upscaleThumbnailUrl(null))
    }

    @Test
    fun `never shrinks a google image that is already large enough`() {
        val cover = "https://yt3.googleusercontent.com/abc=s1200"
        assertEquals(cover, YouTubeMusicParser.upscaleThumbnailUrl(cover))
        assertEquals(
            "https://yt3.googleusercontent.com/abc=s1200-c-k-c0x00ffffff-no-rj",
            YouTubeMusicParser.upscaleThumbnailUrl("https://yt3.googleusercontent.com/abc=s192", size = 1200),
        )
    }

    @Test
    fun `builds a delete playlist body`() {
        assertEquals("{\"playlistId\":\"PL123\"}", buildDeletePlaylistBody("PL123").toString())
    }

    @Test
    fun `builds an add-video edit_playlist body with dedupe`() {
        val body = buildEditPlaylistAddBody("PL123", listOf("vidA", "vidB")).toString()
        assertTrue(body.contains("\"playlistId\":\"PL123\""))
        assertEquals(2, Regex("ACTION_ADD_VIDEO").findAll(body).count())
        assertTrue(body.contains("\"addedVideoId\":\"vidA\""))
        assertTrue(body.contains("\"addedVideoId\":\"vidB\""))
        assertTrue(body.contains("\"dedupeOption\":\"DEDUPE_OPTION_SKIP\""))
    }

    @Test
    fun `builds a remove-video edit_playlist body pairing videoId with setVideoId`() {
        val body = buildEditPlaylistRemoveBody("PL9", listOf(PlaylistEntryId("vidA", "setA"))).toString()
        assertTrue(body.contains("\"playlistId\":\"PL9\""))
        assertTrue(body.contains("ACTION_REMOVE_VIDEO"))
        assertTrue(body.contains("\"removedVideoId\":\"vidA\""))
        assertTrue(body.contains("\"setVideoId\":\"setA\""))
    }

    @Test
    fun `reads the entry id of every copy of a song from a listing`() {
        val listing = Json.parseToJsonElement(
            """
            {"contents": [
              {"playlistItemData": {"playlistSetVideoId": "set1", "videoId": "vidA"}},
              {"playlistItemData": {"playlistSetVideoId": "set2", "videoId": "vidA"}},
              {"watchEndpoint": {"videoId": "vidB"}}
            ]}
            """.trimIndent(),
        )
        assertEquals(setOf(PlaylistEntryId("vidA", "set1"), PlaylistEntryId("vidA", "set2")), parsePlaylistEntryIds(listing))
    }

    @Test
    fun `a new order takes the fewest moves, each in front of an entry that is in place`() {
        fun entries(ids: String) = ids.mapIndexed { index, id -> PlaylistEntryId(id.toString(), "$id$index") }
        fun ids(text: String) = text.map(Char::toString)
        fun applied(now: String, order: String): Pair<String, Int> {
            val list = entries(now).toMutableList()
            val moves = planPlaylistMoves(list.toList(), ids(order))
            moves.forEach { move ->
                list.remove(move.item)
                list.add(move.before?.let(list::indexOf) ?: list.size, move.item)
            }
            return list.joinToString("") { it.videoId } to moves.size
        }
        assertEquals("abcde" to 0, applied("abcde", "abcde"))
        assertEquals("eabcd" to 1, applied("abcde", "eabcd"))
        assertEquals("edcba" to 4, applied("abcde", "edcba"))
        assertEquals("bcdea" to 1, applied("abcde", "bcdea"))
        // Unknown and unlisted songs, and the second copy of a song, stay behind their neighbour.
        assertEquals("caxb" to 1, applied("axbc", "czab"))
        assertEquals("baa" to 1, applied("aab", "ba"))
        val random = kotlin.random.Random(7)
        repeat(200) {
            val now = ('a'..'p').shuffled(random).joinToString("")
            val wanted = ('a'..'p').shuffled(random).joinToString("")
            assertEquals(wanted, applied(now, wanted).first)
        }
    }

    @Test
    fun `builds move and rename bodies`() {
        val move = ListMove(PlaylistEntryId("a", "setA"), before = PlaylistEntryId("b", "setB"))
        assertEquals(
            """{"playlistId":"PL9","actions":[{"action":"ACTION_MOVE_VIDEO_BEFORE","setVideoId":"setA","movedSetVideoIdSuccessor":"setB"}]}""",
            buildEditPlaylistMoveBody("PL9", listOf(move)).toString(),
        )
        assertEquals(
            """{"playlistId":"PL9","actions":[{"action":"ACTION_SET_PLAYLIST_NAME","playlistName":"New"}]}""",
            buildEditPlaylistNameBody("PL9", "New").toString(),
        )
    }

    @Test
    fun `new playlists are private`() {
        val body = buildCreatePlaylistBody("Road trip").toString()
        assertTrue(body.contains("\"title\":\"Road trip\""))
        assertTrue(body.contains("\"privacyStatus\":\"PRIVATE\""))
    }

    @Test
    fun `parses setVideoId mapping from an add response`() {
        val response = Json.parseToJsonElement(
            """
            {
              "status": "STATUS_SUCCEEDED",
              "playlistEditResults": [
                {"playlistEditVideoAddedResultData": {"setVideoId": "setABC", "videoId": "vidABC"}}
              ]
            }
            """.trimIndent(),
        )
        assertEquals(mapOf("vidABC" to "setABC"), parseSetVideoIds(response))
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
                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                      {"text": "Artist"},
                      {"text": " • "},
                      {"text": "Actual Album", "navigationEndpoint": {"browseEndpoint": {"browseId": "MPREalbum"}}}
                    ]}}}
                  ],
                  "fixedColumns": [{"text": {"runs": [{"text": "3:42"}]}}]
                }}
              ]
            };</script>
        """.trimIndent()

        val initial = YouTubeMusicParser.extractInitialData(html)
        assertNotNull(initial)
        val parsed = requireNotNull(initial)
        val playlist = YouTubeMusicParser.parsePlaylists(parsed).single()
        val track = YouTubeMusicParser.parseTracks(parsed).single()

        assertEquals("PL123", playlist.id)
        assertEquals(1234, playlist.trackCount)
        assertEquals("video123", track.sourceId)
        assertEquals("Track title", track.title)
        assertEquals("Artist", track.artist)
        assertEquals("Actual Album", track.album)
        assertEquals(222_000L, track.durationMs)
    }

    @Test
    fun `parses playlist search responsive rows after channel browse ids`() {
        val response = Json.parseToJsonElement(
            """
            {
              "musicResponsiveListItemRenderer": {
                "flexColumns": [
                  {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Road trip mix"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Creator"}, {"text": " • "}, {"text": "24 songs"}]}}}
                ],
                "navigationEndpoint": {"browseEndpoint": {"browseId": "UCcreator"}},
                "overlay": {"musicItemThumbnailOverlayRenderer": {"content": {"musicPlayButtonRenderer": {
                  "playNavigationEndpoint": {"watchPlaylistEndpoint": {"playlistId": "PLignored"}}
                }}}},
                "menu": {"menuRenderer": {"items": [{"menuNavigationItemRenderer": {
                  "navigationEndpoint": {"browseEndpoint": {"browseId": "VLPLroadtrip"}}
                }}]}},
                "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/playlist.jpg"}]}}}
              }
            }
            """.trimIndent(),
        )

        val playlist = YouTubeMusicParser.parsePlaylists(response).single()

        assertEquals("PLroadtrip", playlist.id)
        assertEquals("Road trip mix", playlist.title)
        assertEquals(24, playlist.trackCount)
        assertEquals("https://i.ytimg.com/playlist.jpg", playlist.thumbnailUrl)
    }

    @Test
    fun `parses playlist metadata from a public browse response`() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {"musicResponsiveHeaderRenderer": {
                "title": {"runs": [{"text": "probably jazz idk"}]},
                "secondSubtitle": {"runs": [{"text": "6 tracks"}]}
              }},
              "microformat": {"microformatDataRenderer": {
                "title": "probably jazz idk",
                "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/playlist.jpg"}]}
              }}
            }
            """.trimIndent(),
        )

        val playlist = requireNotNull(YouTubeMusicParser.parsePlaylistMetadata(response, "VLPL123"))

        assertEquals("PL123", playlist.id)
        assertEquals("probably jazz idk", playlist.title)
        assertEquals(6, playlist.trackCount)
        assertEquals("https://i.ytimg.com/playlist.jpg", playlist.thumbnailUrl)
    }

    @Test
    fun `playlist metadata prefers visible header title over microformat slogan`() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {"musicResponsiveHeaderRenderer": {
                "title": {"runs": [{"text": "Liked songs"}]},
                "secondSubtitle": {"runs": [{"text": "42 songs"}]}
              }},
              "microformat": {"microformatDataRenderer": {
                "title": "Listen to your favorite songs and discover more music"
              }}
            }
            """.trimIndent(),
        )

        val playlist = requireNotNull(YouTubeMusicParser.parsePlaylistMetadata(response, "VLLM"))

        assertEquals("LM", playlist.id)
        assertEquals("Liked songs", playlist.title)
        assertEquals(42, playlist.trackCount)
    }

    @Test
    fun `cached playlist survives refresh failure`() {
        val cached = listOf("one", "two")
        var preserved = false

        val result = Result.failure<List<String>>(IllegalStateException("provider down"))
            .preserveCachedValue(cached) { _, value -> preserved = value === cached }

        assertEquals(cached, result.getOrThrow())
        assertTrue(preserved)
    }

    @Test
    fun `cached playlist does not swallow cancellation`() {
        try {
            Result.failure<List<String>>(CancellationException("replaced"))
                .preserveCachedValue(listOf("cached"))
            error("CancellationException was swallowed")
        } catch (error: CancellationException) {
            assertEquals("replaced", error.message)
        }
    }

    @Test
    fun `playlist search uses the YouTube Music playlist filter`() {
        val body = buildPlaylistSearchBody("road trip")

        assertEquals("road trip", body["query"]?.jsonPrimitive?.content)
        assertEquals(
            "EgWKAQIoAWoKEAkQChAFEAMQBA%3D%3D",
            body["params"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `account cache keys separate auth users and sessions`() {
        val first = youtubeMusicAccountKey("__Secure-3PAPISID=session-a", "0")

        assertEquals(first, youtubeMusicAccountKey("__Secure-3PAPISID=session-a", "0"))
        assertTrue(first != youtubeMusicAccountKey("__Secure-3PAPISID=session-a", "1"))
        assertTrue(first != youtubeMusicAccountKey("__Secure-3PAPISID=session-b", "0"))
    }

    @Test
    fun `complete library rejects empty partial and duplicate snapshots`() {
        val playlist = YouTubeMusicPlaylist(id = "PL1", title = "Saved")

        assertEquals(
            listOf(playlist),
            YouTubeMusicLibrary(listOf(playlist)).requireCompleteLibrary().playlists,
        )
        assertTrue(runCatching { YouTubeMusicLibrary().requireCompleteLibrary() }.isFailure)
        assertTrue(
            runCatching {
                YouTubeMusicLibrary(listOf(playlist, playlist)).requireCompleteLibrary()
            }.isFailure,
        )
    }

    @Test
    fun `playlist continuation token comes from the playlist shelf only`() {
        val firstPage = Json.parseToJsonElement(
            """
            {"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{
              "contents":[{"musicPlaylistShelfRenderer":{
                "contents":[{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"one"}}}],
                "continuations":[{"nextContinuationData":{"continuation":"token-1"}}]
              }}]
            }}}}]}}}
            """.trimIndent(),
        )
        val nextPage = Json.parseToJsonElement(
            """
            {"continuationContents":{"musicPlaylistShelfContinuation":{
              "contents":[
                {"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"two"}}},
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"token-2"}}}}
              ]
            }}}
            """.trimIndent(),
        )
        val lastPage = Json.parseToJsonElement(
            """
            {
              "contents":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{
                "contents":[{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"three"}}}]
              }}]}},
              "header":{"continuations":[{"nextContinuationData":{"continuation":"unrelated"}}]}
            }
            """.trimIndent(),
        )

        assertEquals("token-1", firstPage.findPlaylistContinuationToken())
        assertEquals("token-2", nextPage.findPlaylistContinuationToken())
        assertNull(lastPage.findPlaylistContinuationToken())
    }

    @Test
    fun `playlist token lookup skips a shelf without a continuation`() {
        val page = Json.parseToJsonElement(
            """
            {"contents":{"sectionListRenderer":{"contents":[
              {"musicShelfRenderer":{"contents":[{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"one"}}}]}},
              {"musicPlaylistShelfRenderer":{
                "contents":[{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"two"}}}],
                "continuations":[{"nextContinuationData":{"continuation":"token-later"}}]
              }}
            ]}}}
            """.trimIndent(),
        )

        assertEquals("token-later", page.findPlaylistContinuationToken())
    }

    @Test
    fun `playlist tracks follow continuation pages and drop duplicates`() = runBlocking {
        val first = firstPlaylistPage(listOf("one", "two"), "token-1")
        val second = nextPlaylistPage(listOf("two", "three"), "token-2")
        val last = nextPlaylistPage(listOf("four"), null)
        val pages = mapOf("token-1" to second, "token-2" to last)
        val requested = mutableListOf<String>()

        val tracks = fetchPlaylistTrackPages(
            firstPage = { first },
            nextPage = { token ->
                requested += token
                pages.getValue(token)
            },
        )

        assertEquals(listOf("one", "two", "three", "four"), tracks.map { it.sourceId })
        assertEquals(listOf("token-1", "token-2"), requested)
    }

    @Test
    fun `library songs are read to the last page, with their explicit marks`() = runBlocking {
        fun row(id: String, badge: String = "") =
            """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[{"text":{"runs":[{"text":"Song $id"}]}}]$badge}}"""
        val explicit = ""","badges":[{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}]"""
        val more = """"continuations":[{"nextContinuationData":{"continuation":"next"}}]"""
        val first = """{"contents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[${row("one", explicit)},${row("two")}],$more}}]}}}"""
        val last = """{"continuationContents":{"musicShelfContinuation":{"contents":[${row("three")}]}}}"""

        val tracks = fetchPlaylistTrackPages(
            firstPage = { Json.parseToJsonElement(first) },
            nextPage = { token -> Json.parseToJsonElement(last).takeIf { token == "next" } },
        )

        assertEquals(listOf("one", "two", "three"), tracks.map { it.sourceId })
        assertEquals(listOf(true, false, false), tracks.map { it.explicit })
    }

    private fun firstPlaylistPage(ids: List<String>, continuation: String?): JsonElement {
        val rows = playlistRows(ids)
        val cont = continuation?.let { playlistContinuationRow(it) }.orEmpty()
        return Json.parseToJsonElement(
            """{"contents":{"twoColumnBrowseResultsRenderer":{"secondaryContents":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{"contents":[$rows$cont]}}]}}}}}""",
        )
    }

    private fun nextPlaylistPage(ids: List<String>, continuation: String?): JsonElement {
        val rows = playlistRows(ids)
        val cont = continuation?.let { playlistContinuationRow(it) }.orEmpty()
        return Json.parseToJsonElement(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[$rows$cont]}}]}""",
        )
    }

    private fun playlistRows(ids: List<String>): String = ids.joinToString(",") { id ->
        """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Title $id"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist $id"}]}}}],"fixedColumns":[{"text":{"runs":[{"text":"3:00"}]}}]}}"""
    }

    private fun playlistContinuationRow(token: String): String =
        """,{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$token"}}}}"""

}
