package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.runBlocking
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

class LyricsReadingsTest {

    private val requests = mutableListOf<Pair<String, String>>()

    /** Answers like LRCLIB: only the exact artist and title, ignoring case. */
    private fun fetch(artist: String, track: String, durationMs: Long? = 272_000L, storedArtist: String = "Mars Argo") = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val url = chain.request().url
            val wanted = url.queryParameter("artist_name").orEmpty() to url.queryParameter("track_name").orEmpty()
            synchronized(requests) { requests += wanted }
            val hit = wanted.first.equals(storedArtist, true) && wanted.second.equals("Nothing Without You", true)
            val body = if (hit) {
                JSONObject().put("trackName", "Nothing Without You").put("artistName", storedArtist).put("duration", 273)
                    .put("plainLyrics", "When I lost my voice last night I knew").toString()
            } else {
                "{\"statusCode\":404}"
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (hit) 200 else 404).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }).build()
        LyricsFetcher(MetadataHttp(client))
            .fetch(artist, track, durationMs, enabledOptions = setOf(MetadataEnricherOption.LYRICS_LRCLIB))
    }

    @Test
    fun `fan uploads of a song find its lyrics`() {
        listOf(
            "SemperVictor" to "Mars Argo - Nothing Without You [Original Video] HD",
            "Jenn Blue" to "Mars Argo - Nothing Without You - with LYRICS.",
            "MARS EDIT$" to "Mars Argo - Nothing Without You (Audio)",
            "Queen Kiki" to "Nothing Without You - Mars Argo",
            "bathtub" to "Nothing Without You by Mars Argo Lyric Video",
            "kayyy" to "mars argo \"nothing without you\" slowed",
            "Elferrie-san" to "Nothing Without You - Mars Argo (sped up)",
            "Mars Argo - Topic" to "Nothing Without You",
            "Mars Argo" to "Nothing Without You (Official Audio)",
            "" to "Mars Argo - Nothing Without You",
            "Mars Argo" to "Mars Argo - Nothing Without You [NuPFPLHYVpE]",
        ).forEach { (artist, track) ->
            assertTrue("$artist | $track", fetch(artist, track).orEmpty().startsWith("When I lost my voice"))
        }
    }

    @Test
    fun `exact names need one request`() {
        fetch("Mars Argo", "Nothing Without You")
        assertEquals(listOf("Mars Argo" to "Nothing Without You"), requests)
    }

    @Test
    fun `a guessed name still has to fit the length of the song`() {
        assertNull(fetch("Someone", "Mars Argo - Nothing Without You", durationMs = 120_000L))
    }

    @Test
    fun `plain titles are read one way only`() {
        listOf("Stand by Me", "Rock 'n' Roll", "My Destiny - 2026 Edit", "Thank You for the Music").forEach {
            assertEquals(listOf(LyricsReading("Artist", it)), LyricsReadings.of("Artist", it))
        }
    }

    @Test
    fun `a joined credit also tries its first artist`() {
        assertEquals(
            listOf(LyricsReading("A, B", "Song"), LyricsReading("A", "Song")),
            LyricsReadings.of("A, B", "Song"),
        )
    }
}
