package com.tanos.inami.data.metadata.fetchers

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

class AlbumFromTrackFetcherTest {

    @Test
    fun `selects exact Mars Argo result instead of first title-only match`() {
        val results = JSONArray()
            .put(song("Runaway Runaway", "Lullaby Layla & Keevin", "Loving Mars Argo - Single"))
            .put(song("Using You", "Mars Argo", "Using You - Single"))
            .put(song("Runaway Runaway", "Mars Argo", "Runaway Runaway - Single"))

        val selected = AlbumFromTrackFetcher.selectBestItunesSong(results, "Mars Argo", "Runaway Runaway")

        assertEquals("Mars Argo", selected?.result?.optString("artistName"))
        assertEquals("Runaway Runaway - Single", selected?.result?.optString("collectionName"))
        assertTrue(selected?.confidence == 1.0)
    }

    @Test
    fun `rejects exact title when artist does not match`() {
        val results = JSONArray().put(
            song("Runaway Runaway", "Lullaby Layla & Keevin", "Loving Mars Argo - Single"),
        )

        val selected = AlbumFromTrackFetcher.selectBestItunesSong(results, "Mars Argo", "Runaway Runaway")

        assertNull(selected)
    }

    @Test
    fun `search artist removes contributors after ampersand or comma`() {
        assertEquals("Artist One", "Artist One & Artist Two".substringBeforeContributorSeparator())
        assertEquals("Artist One", "Artist One, Artist Two".substringBeforeContributorSeparator())
        assertEquals("Artist One", "Artist One".substringBeforeContributorSeparator())
        assertEquals("COOL&CREATE", "COOL&CREATE".substringBeforeContributorSeparator())
    }

    @Test
    fun `prefers canonical recording over mixed variants`() {
        val results = JSONArray()
            .put(song("Freestyler (Mixed)", "Bomfunk MC's", "Tomorrowland 2022", 54_419L))
            .put(song("Freestyler", "Bomfunk MC's", "In Stereo", 306_000L))

        val selected = AlbumFromTrackFetcher.selectBestItunesSong(
            results = results,
            artist = "Bomfunk MC's",
            track = "Freestyler",
        )

        assertEquals("Freestyler", selected?.result?.optString("trackName"))
        assertEquals("In Stereo", selected?.result?.optString("collectionName"))
    }

    @Test
    fun `uses duration to break otherwise identical recording ties`() {
        val results = JSONArray()
            .put(song("Freestyler", "Bomfunk MC's", "Short DJ Mix", 54_419L))
            .put(song("Freestyler", "Bomfunk MC's", "In Stereo", 306_000L))

        val selected = AlbumFromTrackFetcher.selectBestItunesSong(
            results = results,
            artist = "Bomfunk MC's",
            track = "Freestyler",
            expectedDurationMs = 305_500L,
        )

        assertEquals("In Stereo", selected?.result?.optString("collectionName"))
    }

    @Test
    fun `musicbrainz fallback corrects artist typo and prefers canonical album`() = runTest {
        var rateLimitCalls = 0
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val body = JSONObject()
                    .put(
                        "recordings",
                        JSONArray()
                            .put(musicBrainzRecording(
                                title = "Gate openerz",
                                artist = "DJ SHARPNEL",
                                album = "BASTARD POP TERRORISTS VOL.10",
                                secondaryTypes = listOf("Compilation"),
                            ))
                            .put(musicBrainzRecording(
                                title = "GATE OPENERZ",
                                artist = "DJ SHARPNEL",
                                album = "Cyclick: 再帰進化論",
                                secondaryTypes = emptyList(),
                            )),
                    )
                    .toString()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val fetcher = AlbumFromTrackFetcher(MetadataHttp(client)) { rateLimitCalls += 1 }

        val result = fetcher.fetch(
            artist = "Dj Shaprnel",
            track = "Gate openerz",
            allowItunes = false,
        )

        assertEquals(1, rateLimitCalls)
        assertEquals("DJ SHARPNEL", result?.canonicalArtist)
        assertEquals("GATE OPENERZ", result?.canonicalTitle)
        assertEquals("Cyclick", result?.colName)
        assertEquals("release-id", result?.musicBrainzReleaseId)
        assertTrue((result?.confidence ?: 0.0) >= 0.9)
    }

    @Test
    fun `retries full contributor artist when primary artist search has no valid result`() = runTest {
        val terms = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val term = chain.request().url.queryParameter("term").orEmpty()
                terms += term
                val body = if ('&' in term) {
                    JSONObject()
                        .put("results", JSONArray().put(song("Shared Song", "Artist One & Artist Two", "Album")))
                        .toString()
                } else {
                    JSONObject().put("results", JSONArray()).toString()
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val fetcher = AlbumFromTrackFetcher(MetadataHttp(client)) {}

        val result = fetcher.fetch("Artist One & Artist Two", "Shared Song")

        assertEquals(listOf("Artist One Shared Song", "Artist One & Artist Two Shared Song"), terms)
        assertEquals("Artist One & Artist Two", result?.songResult?.optString("artistName"))
    }

    @Test
    fun `prefers studio album over Boiler Room session`() {
        val results = JSONArray()
            .put(song("Kerosene", "Crystal Castles", "Yaeji | Boiler Room: New York"))
            .put(song("Kerosene", "Crystal Castles", "(III)"))

        val selected = AlbumFromTrackFetcher.selectBestItunesSong(
            results = results,
            artist = "Crystal Castles",
            track = "Kerosene",
        )

        assertEquals("(III)", selected?.result?.optString("collectionName"))
    }

    @Test
    fun `prefers Loveless over All Tomorrow's Parties live recording`() {
        val results = JSONArray()
            .put(song("When You Sleep", "My Bloody Valentine", "2008-09-21: All Tomorrow's Parties NY, Monticello, NY, USA"))
            .put(song("When You Sleep", "My Bloody Valentine", "Loveless"))

        val selected = AlbumFromTrackFetcher.selectBestItunesSong(
            results = results,
            artist = "My Bloody Valentine",
            track = "When You Sleep",
        )

        assertEquals("Loveless", selected?.result?.optString("collectionName"))
    }

    private fun song(
        track: String,
        artist: String,
        album: String,
        durationMs: Long? = null,
    ) = JSONObject()
        .put("trackName", track)
        .put("artistName", artist)
        .put("collectionName", album)
        .apply { durationMs?.let { put("trackTimeMillis", it) } }

    private fun musicBrainzRecording(
        title: String,
        artist: String,
        album: String,
        secondaryTypes: List<String>,
    ) = JSONObject()
        .put("title", title)
        .put("artist-credit", JSONArray().put(JSONObject().put("name", artist)))
        .put(
            "releases",
            JSONArray().put(
                JSONObject()
                    .put("title", album)
                    .put("id", "release-id")
                    .put("status", "Official")
                    .put(
                        "release-group",
                        JSONObject()
                            .put("primary-type", "Album")
                            .put("secondary-types", JSONArray(secondaryTypes)),
                    ),
            ),
        )
}
