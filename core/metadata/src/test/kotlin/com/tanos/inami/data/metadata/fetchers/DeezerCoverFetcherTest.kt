package com.tanos.inami.data.metadata.fetchers

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeezerCoverFetcherTest {

    private fun fetcher(body: String) = DeezerCoverFetcher(
        MetadataHttp(
            OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build(),
        ),
    )

    @Test
    fun `track cover comes from the same act's song of matching length`() {
        val cover = fetcher(
            """
            {"data":[
              {"title":"Sunday Morning","duration":245,"artist":{"name":"Maroon 5"},"album":{"md5_image":"aa","cover_xl":"https://cdn/maroon.jpg"}},
              {"title":"Sunday Morning","duration":190,"artist":{"name":"ILLIT"},"album":{"md5_image":"bb","cover_xl":"https://cdn/illit.jpg"}}
            ]}
            """.trimIndent(),
        ).fetchTrack("ILLIT", "Sunday Morning", 191_000L)

        assertEquals("https://cdn/illit.jpg", cover?.imageUrl)
    }

    @Test
    fun `albums without art are skipped instead of returning the placeholder`() {
        val cover = fetcher(
            """{"data":[{"title":"Parachutes","md5_image":"","cover_xl":"https://cdn/images/cover//1000x1000.jpg","artist":{"name":"Coldplay"}}]}""",
        ).fetchAlbum("Coldplay", "Parachutes")

        assertNull(cover)
    }
}
