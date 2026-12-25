package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnisonLyricsTest {
    private val requests = mutableListOf<HttpUrl>()

    @Test
    fun `word timed lyrics name Unison and the submitter`() {
        val result = fetch(answer("ttml", TTML))

        assertEquals(listOf("Unison"), result.providers)
        assertTrue(result.lyrics.orEmpty(), result.lyrics.orEmpty().contains("[00:36.26]<00:36.26>Look <00:36.64>how<00:37.02>"))
        assertEquals(
            LyricsAttribution(
                source = "Unison",
                sourceUrl = "https://unison.betterlyrics.org/song/9qnqYL0eNNI",
                submitter = "A Dumpling",
                submitterUrl = "https://unison.betterlyrics.org/curator/a0056c",
            ),
            LyricsAttribution.of(result.lyrics),
        )
        val request = requests.first()
        assertEquals(listOf("Yellow", "Coldplay", "266"), listOf("song", "artist", "duration").map(request::queryParameter))
    }

    @Test
    fun `line timed and unsynced lyrics are read as they are`() {
        val lrc = fetch(answer("lrc", "[ti:Yellow]\n[by:someone else]\n\n[00:33.52]Look at the stars")).lyrics.orEmpty()
        assertTrue(lrc, lrc.endsWith("[00:33.52]Look at the stars"))
        assertEquals("A Dumpling", LyricsAttribution.of(lrc)?.submitter)
        assertEquals("Look at the stars", LyricsAttribution.strip(fetch(answer("plain", "Look at the stars")).lyrics.orEmpty()))
    }

    @Test
    fun `a miss and an unknown format are no lyrics`() {
        assertNull(fetch("""{"success":false,"error":"Lyrics not found","code":"NOT_FOUND"}""", code = 404).lyrics)
        assertNull(fetch(answer("srt", "1\n00:00:33,520 --> 00:00:35,000\nLook at the stars")).lyrics)
    }

    @Test
    fun `an instrumental stays recognisable`() {
        assertEquals("instrumental", fetch(answer("plain", "Instrumental")).lyrics?.lowercase())
    }

    private fun fetch(body: String, code: Int = 200): FetchedLyrics = runBlocking {
        requests.clear()
        val client = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val url = chain.request().url
                val unison = url.host == "unison.betterlyrics.org"
                if (unison) requests += url
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("")
                    .code(if (unison) code else 200)
                    .body((if (unison) body else "{}").toResponseBody("application/json".toMediaType()))
                    .build()
            },
        ).build()
        LyricsFetcher(MetadataHttp(client)).fetchDetailed(
            artist = "Coldplay",
            track = "Yellow",
            playbackDurationMs = 266_000L,
            enabledOptions = setOf(MetadataEnricherOption.LYRICS_UNISON),
        )
    }

    private fun answer(format: String, lyrics: String): String = JSONObject()
        .put("success", true)
        .put(
            "data",
            JSONObject()
                .put("videoId", "9qnqYL0eNNI").put("song", "Yellow").put("artist", "Coldplay")
                .put("format", format).put("lyrics", lyrics)
                .put("submitter", JSONObject().put("keyId", "a0056c").put("displayName", "A [Dumpling]")),
        ).toString()

    private companion object {
        const val TTML = """<tt><body dur="4:26.774"><div><p begin="36.26" end="37.02"><span begin="36.26" end="36.64">Look </span><span begin="36.64" end="37.02">how</span></p></div></body></tt>"""
    }
}
