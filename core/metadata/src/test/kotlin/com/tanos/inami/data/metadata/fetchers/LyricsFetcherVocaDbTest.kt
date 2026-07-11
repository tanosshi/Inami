package com.tanos.inami.data.metadata.fetchers

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsFetcherVocaDbTest {

    @Test
    fun `VocaDB retries swapped fields then title without artist`() = runTest {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url
                val query = url.queryParameter("query").orEmpty()
                val artistId = url.queryParameter("artistId[]")
                val body = when {
                    url.encodedPath == "/api/artists" && query == "Artist" -> {
                        requests += "artist:Artist"
                        items(id = 1, name = "Artist")
                    }
                    url.encodedPath == "/api/songs" && query == "Track" && artistId == "1" -> {
                        requests += "song:Track:1"
                        items(id = 101, name = "Track")
                    }
                    url.encodedPath == "/api/songs/101" -> {
                        requests += "lyrics:101"
                        emptyLyrics()
                    }
                    url.encodedPath == "/api/artists" && query == "Track" -> {
                        requests += "artist:Track"
                        items(id = 2, name = "Track")
                    }
                    url.encodedPath == "/api/songs" && query == "Artist" && artistId == "2" -> {
                        requests += "song:Artist:2"
                        items(id = 102, name = "Artist")
                    }
                    url.encodedPath == "/api/songs/102" -> {
                        requests += "lyrics:102"
                        emptyLyrics()
                    }
                    url.encodedPath == "/api/songs" && query == "Track" && artistId == null -> {
                        requests += "song:Track:none"
                        items(id = 103, name = "Track")
                    }
                    url.encodedPath == "/api/songs/103" -> {
                        requests += "lyrics:103"
                        JSONObject()
                            .put("lengthSeconds", 123)
                            .put(
                                "lyrics",
                                JSONArray().put(
                                    JSONObject()
                                        .put("translationType", "Original")
                                        .put("value", "fallback lyrics")
                                        .put("cultureCodes", JSONArray().put("ja")),
                                ),
                            )
                            .toString()
                    }
                    else -> JSONObject().toString()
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

        val lyrics = LyricsFetcher(MetadataHttp(client))
            .fetchVocaDbLyrics("Artist", "Track", "test-agent")

        assertTrue(
            "lyrics=$lyrics requests=$requests",
            lyrics.orEmpty().contains("fallback lyrics"),
        )
        assertEquals(
            listOf(
                "artist:Artist",
                "song:Track:1",
                "lyrics:101",
                "artist:Track",
                "song:Artist:2",
                "lyrics:102",
                "song:Track:none",
                "lyrics:103",
            ),
            requests,
        )
    }

    private fun items(id: Int, name: String): String =
        JSONObject()
            .put("items", JSONArray().put(JSONObject().put("id", id).put("name", name)))
            .toString()

    private fun emptyLyrics(): String =
        JSONObject().put("lyrics", JSONArray()).toString()
}
