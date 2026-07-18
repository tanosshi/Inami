package com.tanos.inami.data.metadata.fetchers

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkFetcherTest {

    @Test
    fun `resolves high resolution cover art archive image`() {
        var requestedUrl: String? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                requestedUrl = chain.request().url.toString()
                Response.Builder()
                    .request(
                        chain.request()
                            .newBuilder()
                            .url("https://archive.org/canonical-cover.jpg")
                            .build(),
                    )
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("".toResponseBody("image/jpeg".toMediaType()))
                    .build()
            })
            .build()

        val result = ArtworkFetcher(MetadataHttp(client)).fetchMusicBrainzCover("release-id")

        assertEquals(
            "https://coverartarchive.org/release/release-id/front-1200",
            requestedUrl,
        )
        assertEquals("https://archive.org/canonical-cover.jpg", result.imageUrl)
        assertEquals("Cover Art Archive", result.source)
    }
}
