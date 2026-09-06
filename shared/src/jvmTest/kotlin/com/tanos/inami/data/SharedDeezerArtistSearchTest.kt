package com.tanos.inami.data

import com.tanos.inami.network.deezer.SharedDeezerArtistSearchService
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SharedDeezerArtistSearchTest {
    @Test
    fun `shared artist search starts lazily and filters duplicate and placeholder artwork`() = runBlocking {
        val requests = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests.incrementAndGet()
            assertEquals("Massive Attack", chain.request().url.queryParameter("q"))
            assertEquals("8", chain.request().url.queryParameter("limit"))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"data":[
                    {"id":1,"name":"Massive Attack","picture_xl":"https://example.invalid/cover.jpg"},
                    {"id":2,"name":" massive attack ","picture_medium":"https://example.invalid/duplicate.jpg"},
                    {"id":3,"name":"Placeholder","picture_medium":"https://example.invalid/d41d8cd98f00b204e9800998ecf8427e.jpg"},
                    {"id":4,"name":"Another artist","picture_medium":"https://example.invalid/another.jpg"}
                ]}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val service = SharedDeezerArtistSearchService(client)
            assertEquals(0, requests.get())
            val artists = service.search("Massive Attack", 2)
            assertEquals(listOf("Massive Attack", "Another artist"), artists.map { it.name })
            assertEquals("deezer:1", artists.first().sourceId)
            assertEquals("https://example.invalid/cover.jpg", artists.first().imageUrl)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}
