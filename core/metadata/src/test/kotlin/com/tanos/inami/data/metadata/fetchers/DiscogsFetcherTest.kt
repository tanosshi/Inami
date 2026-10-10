package com.tanos.inami.data.metadata.fetchers

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscogsFetcherTest {

    private val requested = mutableListOf<String>()
    private var clock = 0L

    private fun fetcher(route: (String) -> Pair<Int, String>) = DiscogsFetcher(
        MetadataHttp(
            OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val url = chain.request().url.toString()
                    requested += url
                    val (code, body) = route(url)
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("status")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build(),
        ),
        nowMs = { clock },
    )

    @Test
    fun `master match yields styles before genres and the original year`() = runTest {
        val body = """
            {"results":[
              {"title":"Coldplay Tribute (2) - Parachutes","year":"2004","genre":["Pop"],"style":[]},
              {"title":"Coldplay - Parachutes","year":"2000","genre":["Rock"],"style":["Alternative Rock","Pop Rock"]}
            ]}
        """.trimIndent()

        val release = fetcher { 200 to body }.fetch("Coldplay", "Yellow", "Parachutes")

        assertEquals(listOf("alternative rock", "pop rock", "rock"), release?.genres)
        assertEquals("2000", release?.year)
        assertEquals(1, requested.size)
        assertEquals(true, "type=master" in requested.single() && "release_title=Parachutes" in requested.single())
    }

    @Test
    fun `falls back to release search when no master matches`() = runTest {
        val release = fetcher { url ->
            if ("type=master" in url) {
                200 to """{"results":[]}"""
            } else {
                200 to """{"results":[{"title":"Artist (3) - Demo Tape","year":"1999","genre":["Electronic"],"style":["IDM"]}]}"""
            }
        }.fetch("Artist", "Track", "Demo Tape")

        assertEquals(listOf("idm", "electronic"), release?.genres)
        assertEquals(2, requested.size)
    }

    @Test
    fun `rate limit stops further searches for a cooldown`() = runTest {
        val discogs = fetcher { 429 to "" }

        assertNull(discogs.fetch("Coldplay", "Yellow", "Parachutes"))
        assertEquals(1, requested.size)

        assertNull(discogs.fetch("Coldplay", "Yellow", "Parachutes"))
        assertEquals(1, requested.size)

        clock += 61_000L
        discogs.fetch("Coldplay", "Yellow", "Parachutes")
        assertEquals(2, requested.size)
    }

    @Test
    fun `unknown artist makes no request`() = runTest {
        assertNull(fetcher { 200 to "" }.fetch("Unknown Artist", "Track", "Album"))
        assertEquals(emptyList<String>(), requested)
    }
}
