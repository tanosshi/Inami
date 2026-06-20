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

    private fun song(track: String, artist: String, album: String) = JSONObject()
        .put("trackName", track)
        .put("artistName", artist)
        .put("collectionName", album)
}
