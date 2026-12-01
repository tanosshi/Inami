package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64
import com.tanos.inami.data.metadata.fetchers.LyricsFetcher
import com.tanos.inami.data.metadata.fetchers.MetadataHttp

class LyricsFetcherProvidersTest {

    private fun fetcher(route: (okhttp3.HttpUrl) -> String) = LyricsFetcher(
        MetadataHttp(
            OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(route(chain.request().url).toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build(),
        ),
        listOf(
            NeteaseLyricsSource(),
            QqLyricsSource(),
            KugouLyricsSource(),
            LrcRedLyricsSource(),
            GeniusLyricsSource(),
            MusixmatchLyricsSource(MusixmatchSession()),
            BetterLyricsSource(wordSynced),
            LyricsPlusSource(wordSynced),
            AppleMusicLyricsSource(wordSynced),
        ),
    )

    private val wordSynced = WordSyncedSources()

    @Test
    fun `Kugou picks the closest candidate and decodes its synced lyrics`() = runBlocking {
        val lrc = "[ti:Yellow]\n[00:08.39]Look at the stars\n[00:13.20]Look how they shine for you"
        val result = fetcher { url ->
            when (url.encodedPath) {
                "/search" -> """
                    {"candidates":[
                      {"id":"1","accesskey":"a","song":"Yellow (Live)","singer":"Coldplay","duration":300000},
                      {"id":"2","accesskey":"b","song":"Yellow","singer":"Coldplay","duration":266000}
                    ]}
                """.trimIndent()
                "/download" -> {
                    assertEquals("2", url.queryParameter("id"))
                    """{"content":"${Base64.getEncoder().encodeToString(lrc.toByteArray())}"}"""
                }
                else -> "{}"
            }
        }.fetchDetailed(
            artist = "Coldplay",
            track = "Yellow",
            playbackDurationMs = 266_000L,
            enabledOptions = setOf(MetadataEnricherOption.LYRICS_KUGOU),
        )

        assertEquals(listOf("Kugou"), result.providers)
        assertEquals(true, result.lyrics?.contains("[00:13.20]Look how they shine for you"))
    }

    @Test
    fun `Kugou plain text without timestamps is ignored`() = runBlocking {
        val result = fetcher { url ->
            when (url.encodedPath) {
                "/search" -> """{"candidates":[{"id":"1","accesskey":"a","song":"Yellow","singer":"Coldplay"}]}"""
                "/download" -> """{"content":"${Base64.getEncoder().encodeToString("no timing".toByteArray())}"}"""
                else -> "{}"
            }
        }.fetchDetailed("Coldplay", "Yellow", enabledOptions = setOf(MetadataEnricherOption.LYRICS_KUGOU))

        assertNull(result.lyrics)
    }

    @Test
    fun `Genius skips translation accounts and reads every lyrics container`() = runBlocking {
        val page = """
            <html><body>
            <div data-lyrics-container="true" class="a"><div data-exclude-from-selection="true"><span>158 Contributors</span><div>Yellow Lyrics</div></div>[Verse 1]<br/>Look at the stars<br><a href="#"><span>Look how they shine</span></a> for you</div>
            <div class="ad">Advertisement</div>
            <div data-lyrics-container="true"><div><i>And everything you do</i></div><br/>[Chorus]<br/>It&#x27;s all yellow</div>
            </body></html>
        """.trimIndent()
        val result = fetcher { url ->
            when (url.encodedPath) {
                "/api/search/song" -> """
                    {"response":{"sections":[{"hits":[
                      {"result":{"title":"Coldplay - Yellow (Traducción)","artist_names":"Genius Traducciones al Español","url":"https://genius.com/translation"}},
                      {"result":{"title":"Yellow","artist_names":"Coldplay","url":"https://genius.com/Coldplay-yellow-lyrics"}}
                    ]}]}}
                """.trimIndent()
                "/Coldplay-yellow-lyrics" -> page
                else -> error("unexpected ${url.encodedPath}")
            }
        }.fetchDetailed("Coldplay", "Yellow", enabledOptions = setOf(MetadataEnricherOption.LYRICS_GENIUS))

        assertEquals(listOf("Genius"), result.providers)
        assertEquals(
            "Look at the stars\nLook how they shine for you\nAnd everything you do\nIt's all yellow",
            result.lyrics,
        )
    }

    @Test
    fun `Genius page without lyrics containers yields nothing`() {
        assertNull(extractGeniusLyrics("<html><div class=\"lyrics\">Look at the stars</div></html>"))
    }

    @Test
    fun `lrc red picks the version closest in length and reads its word timed ttml`() = runBlocking {
        val requested = mutableListOf<String>()
        val result = fetcher { url ->
            if (url.host == "api.deezer.com") return@fetcher """{"data":[]}"""
            requested += url.encodedPath
            when (url.encodedPath) {
                "/search.json" -> """
                    {"hits":[
                      {"isrc":"GBAYE1600170","title":"Yellow","artist":"Coldplay","duration":289.2},
                      {"isrc":"../etc/passwd","title":"Yellow","artist":"Coldplay","duration":266.7},
                      {"isrc":"GBAYE0000267","title":"Yellow","artist":"Coldplay","duration":266.773}
                    ],"next":null}
                """.trimIndent()
                "/s/GBAYE0000267.ttml" -> YELLOW_TTML
                else -> error("unexpected ${url.encodedPath}")
            }
        }.fetchDetailed(
            artist = "Coldplay",
            track = "Yellow",
            playbackDurationMs = 266_000L,
            enabledOptions = setOf(MetadataEnricherOption.LYRICS_LRC_RED),
        )

        assertEquals(listOf("lrc.red"), result.providers)
        assertEquals(listOf("/search.json", "/s/GBAYE0000267.ttml"), requested)
        assertEquals(true, result.lyrics?.startsWith("[00:33.52]<00:33.52>Look <00:33.85>at <00:34.17>the <00:34.28>stars<00:35.78>"))
    }

    @Test
    fun `lrc red falls back to its line lrc when the ttml is unusable`() = runBlocking {
        val result = fetcher { url ->
            when (url.encodedPath) {
                "/search.json" -> """{"hits":[{"isrc":"GBAYE0000267","title":"Yellow","artist":"Coldplay","duration":266.7}]}"""
                "/s/GBAYE0000267.ttml" -> ""
                "/s/GBAYE0000267.lrc" -> "[ti:Yellow]\n[00:33.52]Look at the stars\n[00:36.26]Look how they shine"
                else -> error("unexpected ${url.encodedPath}")
            }
        }.fetchDetailed("Coldplay", "Yellow", playbackDurationMs = 266_000L, enabledOptions = setOf(MetadataEnricherOption.LYRICS_LRC_RED))

        assertEquals(true, result.lyrics?.contains("[00:36.26]Look how they shine"))
    }

    @Test
    fun `BetterLyrics turns its ttml into word stamps and takes the length from it`() = runBlocking {
        val result = fetcher { url ->
            assertEquals("/getLyrics", url.encodedPath)
            assertEquals("266", url.queryParameter("d"))
            org.json.JSONObject().put("ttml", YELLOW_TTML).toString()
        }.fetchDetailed("Coldplay", "Yellow", playbackDurationMs = 266_000L, enabledOptions = setOf(MetadataEnricherOption.LYRICS_BETTER_LYRICS))

        assertEquals(listOf("BetterLyrics"), result.providers)
        assertEquals(true, result.lyrics?.contains("[00:36.26]<00:36.26>Look <00:36.64>how<00:37.02>"))
    }

    @Test
    fun `LyricsPlus moves to its next server only when one fails`() = runBlocking {
        val hosts = mutableListOf<String>()
        val result = fetcher { url ->
            if (url.host == "api.deezer.com") return@fetcher """{"data":[]}"""
            hosts += url.host
            if (url.host == "lyricsplus.binimum.org") error("server down")
            """
                {"type":"Word","metadata":{"title":"Yellow","artist":"Coldplay"},"lyrics":[
                  {"time":33520,"duration":2270,"text":"Look at the stars","syllabus":[
                    {"time":33520,"duration":330,"text":"Look "},{"time":33850,"duration":320,"text":"at "},
                    {"time":34170,"duration":110,"text":"the "},{"time":34280,"duration":1500,"text":"stars"},
                    {"time":35000,"duration":500,"text":"(stars)","isBackground":true}]}
                ]}
            """.trimIndent()
        }.fetchDetailed("Coldplay", "Yellow", playbackDurationMs = 266_000L, enabledOptions = setOf(MetadataEnricherOption.LYRICS_LYRICS_PLUS))

        assertEquals(listOf("lyricsplus.binimum.org", "lyricsplus.prjktla.my.id"), hosts.distinct())
        assertEquals("[00:33.52]<00:33.52>Look <00:33.85>at <00:34.17>the <00:34.28>stars <00:35.00>(stars)<00:35.50>", result.lyrics)
    }

    @Test
    fun `Apple Music finds the catalog id through iTunes and reads PaxSenix ttml`() = runBlocking {
        val result = fetcher { url ->
            when (url.host) {
                "itunes.apple.com" -> """
                    {"results":[
                      {"trackId":11,"trackName":"Yellow (Live)","artistName":"Coldplay","trackTimeMillis":330000},
                      {"trackId":22,"trackName":"Yellow","artistName":"Coldplay","trackTimeMillis":266773}
                    ]}
                """.trimIndent()
                "lyrics.paxsenix.org" -> {
                    assertEquals("22", url.queryParameter("id"))
                    org.json.JSONObject().put("type", "Syllable").put("ttmlContent", YELLOW_TTML).toString()
                }
                else -> error("unexpected ${url.host}")
            }
        }.fetchDetailed("Coldplay", "Yellow", playbackDurationMs = 266_000L, enabledOptions = setOf(MetadataEnricherOption.LYRICS_APPLE_MUSIC))

        assertEquals(listOf("Apple Music"), result.providers)
        assertEquals(true, result.lyrics?.startsWith("[00:33.52]<00:33.52>Look "))
    }

    @Test
    fun `Kugou prefers word timed krc over plain lrc`() = runBlocking {
        val krc = "[8390,2000]<0,500,0>Look <500,700,0>at"
        val result = fetcher { url ->
            when (url.encodedPath) {
                "/search" -> """{"candidates":[{"id":"9","accesskey":"k","song":"Yellow","singer":"Coldplay","duration":266000}]}"""
                "/download" -> if (url.queryParameter("fmt") == "krc") {
                    """{"content":"${encodeTestKrc(krc)}"}"""
                } else {
                    error("plain lrc should not be needed")
                }
                else -> "{}"
            }
        }.fetchDetailed("Coldplay", "Yellow", playbackDurationMs = 266_000L, enabledOptions = setOf(MetadataEnricherOption.LYRICS_KUGOU))

        assertEquals("[00:08.39]<00:08.39>Look <00:08.89>at<00:09.59>", result.lyrics)
    }

    @Test
    fun `NetEase prefers yrc word timing over its line lyrics`() = runBlocking {
        val result = fetcher { url ->
            when (url.encodedPath) {
                "/api/search/get" -> """{"result":{"songs":[{"id":5,"name":"Yellow","duration":266000,"artists":[{"name":"Coldplay"}]}]}}"""
                "/api/song/lyric/v1" -> """
                    {"lrc":{"lyric":"[00:33.52]Look at the stars"},
                     "yrc":{"lyric":"[33520,2520](33520,420,0)Look (33940,270,0)at"}}
                """.trimIndent()
                else -> "{}"
            }
        }.fetchDetailed("Coldplay", "Yellow", playbackDurationMs = 266_000L, enabledOptions = setOf(MetadataEnricherOption.LYRICS_NETEASE))

        assertEquals("[00:33.52]<00:33.52>Look <00:33.94>at<00:34.21>", result.lyrics)
    }

    @Test
    fun `lrc red without a valid hit makes no lyrics request`() = runBlocking {
        val requested = mutableListOf<String>()
        val result = fetcher { url ->
            if (url.host == "api.deezer.com") return@fetcher """{"data":[]}"""
            requested += url.encodedPath
            """{"hits":[{"isrc":"not-an-isrc","title":"Yellow","artist":"Coldplay"}],"next":null}"""
        }.fetchDetailed("Coldplay", "Yellow", enabledOptions = setOf(MetadataEnricherOption.LYRICS_LRC_RED))

        assertNull(result.lyrics)
        assertEquals(listOf("/search.json"), requested)
    }

    @Test
    fun `lrc red reads an identified recording by its ISRC without searching`() = runBlocking {
        val requested = mutableListOf<String>()
        val result = fetcher { url ->
            requested += "${url.host}${url.encodedPath}"
            when (url.host) {
                "api.deezer.com" -> DEEZER_YELLOW
                "lrc.red" -> if (url.encodedPath == "/s/GBAYE0000267.ttml") YELLOW_TTML else error("unexpected ${url.encodedPath}")
                else -> error("unexpected ${url.host}")
            }
        }.fetchDetailed("Coldplay", "Yellow", playbackDurationMs = 266_000L, enabledOptions = setOf(MetadataEnricherOption.LYRICS_LRC_RED))

        assertEquals(listOf("api.deezer.com/search", "lrc.red/s/GBAYE0000267.ttml"), requested)
        assertEquals(true, result.lyrics?.startsWith("[00:33.52]<00:33.52>Look "))
    }

    @Test
    fun `ISRC sources are told the identified recording`() = runBlocking {
        val isrcs = mutableListOf<String?>()
        fetcher { url ->
            when (url.host) {
                "api.deezer.com" -> DEEZER_YELLOW
                "apic-desktop.musixmatch.com" -> {
                    if (url.encodedPath.endsWith("macro.subtitles.get")) isrcs += url.queryParameter("track_isrc")
                    """{"message":{"header":{"status_code":200},"body":{"user_token":"t"}}}"""
                }
                else -> {
                    isrcs += url.queryParameter("isrc")
                    "{}"
                }
            }
        }.fetchDetailed(
            "Coldplay",
            "Yellow",
            playbackDurationMs = 266_000L,
            enabledOptions = setOf(MetadataEnricherOption.LYRICS_LYRICS_PLUS, MetadataEnricherOption.LYRICS_MUSIXMATCH),
        )

        assertEquals(true, isrcs.isNotEmpty())
        assertEquals(setOf("GBAYE0000267"), isrcs.toSet())
    }

    private companion object {
        val DEEZER_YELLOW = """
            {"data":[
              {"isrc":"GBAYE0000999","title":"Yellow (Live)","duration":310,"artist":{"name":"Coldplay"}},
              {"isrc":"USXXX0000001","title":"Yellow","duration":266,"artist":{"name":"Some Cover Band"}},
              {"isrc":"GBAYE0000267","title":"Yellow","duration":266,"artist":{"name":"Coldplay"}}
            ]}
        """.trimIndent()

        val YELLOW_TTML = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
            <body dur="4:26.773"><div begin="33.522" end="49.846">
            <p begin="33.522" end="35.789" itunes:key="L1" ttm:agent="v1"><span begin="33.522" end="33.855">Look</span> <span begin="33.855" end="34.176">at</span> <span begin="34.176" end="34.284">the</span> <span begin="34.284" end="35.789">stars</span></p>
            <p begin="36.261" end="37.028" itunes:key="L2" ttm:agent="v1"><span begin="36.261" end="36.642">Look</span> <span begin="36.642" end="37.028">how</span></p>
            </div></body></tt>
        """.trimIndent()
    }
}
