package com.tanos.inami.data.metadata.fetchers

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistRelationsFetcherTest {

    @Test
    fun `genres come with the relations lookup, most voted first`() = runBlocking {
        val lookups = mutableListOf<String?>()
        val http = MetadataHttp(
            OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val url = chain.request().url
                    val body = if (url.encodedPath == "/ws/2/artist") {
                        """{"artists":[{"id":"cc197bad","name":"Coldplay"}]}"""
                    } else {
                        lookups += url.queryParameter("inc")
                        """
                            {"genres":[{"name":"pop","count":15},{"name":"alternative rock","count":36},{"name":"art pop","count":0}],
                             "relations":[{"type":"wikidata","url":{"resource":"https://www.wikidata.org/wiki/Q45188"}}]}
                        """.trimIndent()
                    }
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build(),
        )

        val relations = ArtistRelationsFetcher(http) {}.fetch("Coldplay")

        assertEquals(listOf("url-rels genres"), lookups)
        assertEquals(listOf("alternative rock", "pop"), relations.genres)
        assertEquals("Q45188", relations.wikidataId)
    }
}
