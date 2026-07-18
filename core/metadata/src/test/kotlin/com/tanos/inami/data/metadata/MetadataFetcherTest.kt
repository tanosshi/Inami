package com.tanos.inami.data.metadata

import com.tanos.inami.model.MetadataEnricherOption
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
import org.junit.Test

class MetadataFetcherTest {

    @Test
    fun `trusted Gate Openerz album survives stale cached LastFm album`() = runTest {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val body = if (chain.request().url.encodedPath.endsWith("/recording")) {
                    JSONObject()
                        .put(
                            "recordings",
                            JSONArray().put(
                                JSONObject()
                                    .put("title", "GATE OPENERZ")
                                    .put(
                                        "artist-credit",
                                        JSONArray().put(JSONObject().put("name", "DJ SHARPNEL")),
                                    )
                                    .put(
                                        "releases",
                                        JSONArray().put(
                                            JSONObject()
                                                .put("title", "Cyclick: 再帰進化論")
                                                .put("id", "72b0e38b-cac6-4122-a861-f6393f2a2299")
                                                .put("status", "Official")
                                                .put(
                                                    "release-group",
                                                    JSONObject()
                                                        .put("primary-type", "Album")
                                                        .put("secondary-types", JSONArray()),
                                                ),
                                        ),
                                    ),
                            ),
                        )
                } else {
                    JSONObject().put("artists", JSONArray())
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toString().toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val existing = MetadataResult(
            title = "Gate openerz",
            artist = "Dj Sharpnel",
            album = "Gate openerz - Signle",
            artworkUrl = null,
            lyrics = "Cached lyrics",
            releaseDate = null,
            genres = listOf("J-Core"),
            artistMbid = null,
            artistCountry = null,
            sources = listOf("Existing cache"),
            notes = emptyList(),
            listeners = 1L,
            trackSmallInfo = "Cached Last.fm track info",
        )

        val result = MetadataFetcher(client = client).fetch(
            input = MetadataInput(
                title = "Gate openerz",
                artist = "Dj Sharpnel",
                album = "Gate openerz - Signle",
            ),
            existing = existing,
            options = setOf(
                MetadataEnricherOption.TAGS_LAST_FM,
                MetadataEnricherOption.TAGS_MUSICBRAINZ,
            ),
        )

        assertEquals("Cyclick", result.album)
    }
}
