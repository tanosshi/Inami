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

class CoverArtArchiveFetcherTest {

    private val requested = mutableListOf<String>()

    private fun client(route: (String) -> Pair<Int, String>) = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
            val url = chain.request().url.toString()
            requested += url
            val (code, body) = route(url)
            val finalRequest = if (code == 200 && "coverartarchive.org" in url) {
                chain.request().newBuilder().url("https://archive.org/${url.substringAfter("org/")}.jpg").build()
            } else {
                chain.request()
            }
            Response.Builder()
                .request(finalRequest)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("status")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        })
        .build()

    @Test
    fun `resolves high resolution release cover`() {
        val fetcher = CoverArtArchiveFetcher(MetadataHttp(client { 200 to "" }), musicBrainzRateLimit = {})

        val result = fetcher.fetchRelease("release-id")

        assertEquals(listOf("https://coverartarchive.org/release/release-id/front-1200"), requested)
        assertEquals("https://archive.org/release/release-id/front-1200.jpg", result.imageUrl)
        assertEquals("Cover Art Archive", result.source)
    }

    @Test
    fun `album search skips other artists and falls through to the next cover`() = runTest {
        var rateLimited = 0
        val search = """
            {"release-groups":[
              {"id":"wrong-artist","title":"Parachutes","artist-credit":[{"name":"Someone Else"}]},
              {"id":"no-cover","title":"Parachutes","artist-credit":[{"name":"Coldplay"}]},
              {"id":"with-cover","title":"Parachutes","artist-credit":[{"name":"Coldplay"}]}
            ]}
        """.trimIndent()
        val fetcher = CoverArtArchiveFetcher(
            MetadataHttp(
                client { url ->
                    when {
                        "musicbrainz.org" in url -> 200 to search
                        "no-cover" in url -> 404 to ""
                        else -> 200 to ""
                    }
                },
            ),
            musicBrainzRateLimit = { rateLimited++ },
        )

        val result = fetcher.fetchAlbum("Coldplay", "Parachutes")

        assertEquals(1, rateLimited)
        assertEquals("https://archive.org/release-group/with-cover/front-1200.jpg", result.imageUrl)
        assertEquals(false, requested.any { "wrong-artist" in it })
    }

    @Test
    fun `blank album makes no request`() = runTest {
        val fetcher = CoverArtArchiveFetcher(MetadataHttp(client { 200 to "" }), musicBrainzRateLimit = {})

        assertNull(fetcher.fetchAlbum("Coldplay", " ").imageUrl)
        assertEquals(emptyList<String>(), requested)
    }
}
