package com.tanos.inami.data.metadata.fetchers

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
    )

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
    fun `lrc red picks the version closest in length and keeps word stamps`() = runBlocking {
        val requested = mutableListOf<String>()
        val result = fetcher { url ->
            requested += url.encodedPath
            when (url.encodedPath) {
                "/search.json" -> """
                    {"hits":[
                      {"isrc":"GBAYE1600170","title":"Yellow","artist":"Coldplay","duration":289.2},
                      {"isrc":"../etc/passwd","title":"Yellow","artist":"Coldplay","duration":266.7},
                      {"isrc":"GBAYE0000267","title":"Yellow","artist":"Coldplay","duration":266.773}
                    ],"next":null}
                """.trimIndent()
                "/s/GBAYE0000267.lrc" ->
                    "[ti:Yellow]\n[length:04:26]\n\n[00:33.52]<00:33.52>Look <00:33.90>at <00:34.20>the <00:34.70>stars <00:35.90>\n" +
                        "[00:36.26]<00:36.26>Look <00:36.80>how <00:37.10>they <00:37.40>shine <00:38.00>"
                else -> error("unexpected ${url.encodedPath}")
            }
        }.fetchDetailed(
            artist = "Coldplay",
            track = "Yellow",
            playbackDurationMs = 266_000L,
            enabledOptions = setOf(MetadataEnricherOption.LYRICS_LRC_RED),
        )

        assertEquals(listOf("lrc.red"), result.providers)
        assertEquals(listOf("/search.json", "/s/GBAYE0000267.lrc"), requested)
        assertEquals(true, result.lyrics?.contains("[00:33.52]<00:33.52>Look <00:33.90>at <00:34.20>the <00:34.70>stars"))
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
            requested += url.encodedPath
            """{"hits":[{"isrc":"not-an-isrc","title":"Yellow","artist":"Coldplay"}],"next":null}"""
        }.fetchDetailed("Coldplay", "Yellow", enabledOptions = setOf(MetadataEnricherOption.LYRICS_LRC_RED))

        assertNull(result.lyrics)
        assertEquals(listOf("/search.json"), requested)
    }
}
