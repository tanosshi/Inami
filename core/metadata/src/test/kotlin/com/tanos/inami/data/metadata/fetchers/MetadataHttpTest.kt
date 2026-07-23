package com.tanos.inami.data.metadata.fetchers

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class MetadataHttpTest {

    @Test
    fun `406 does not defer later Lastfm requests`() {
        val calls = AtomicInteger()
        val http = MetadataHttp(clientReturning(calls, 406))
        val url = "https://www.last.fm/music/artist/_/track/+shoutbox"

        assertNull(http.getText(url))
        assertNull(http.getText(url))
        assertEquals("every request must reach the provider", 2, calls.get())
    }

    @Test
    fun `404 does not open circuit`() {
        val calls = AtomicInteger()
        val http = MetadataHttp(clientReturning(calls, 404))
        val url = "https://www.last.fm/music/missing/_/missing/+shoutbox"

        assertNull(http.getText(url))
        assertNull(http.getText(url))

        assertEquals(2, calls.get())
        assertEquals(listOf(404, 404), http.failuresSince(0).map { it.statusCode })
    }

    @Test
    fun `404 shoutbox is complete and will not be retried`() {
        val http = MetadataHttp(clientReturning(AtomicInteger(), 404))

        val result = ShoutboxCommentsFetcher(http).fetchSongCommentsResult("missing", "track")

        assertTrue(result.completed)
        assertTrue(result.notFound)
        assertTrue(result.comments.isEmpty())
    }

    @Test
    fun `cancellation stops owned in flight request`() {
        val entered = CountDownLatch(1)
        val cancelled = AtomicBoolean(false)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                entered.countDown()
                while (!chain.call().isCanceled()) Thread.yield()
                cancelled.set(true)
                throw IOException("cancelled")
            })
            .build()
        val http = MetadataHttp(client)
        val executor = Executors.newSingleThreadExecutor()

        try {
            val request = executor.submit<String?> { http.getText("https://metadata.test/item") }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertEquals(1, http.activeRequestCount())

            http.cancelActiveRequests()

            assertNull(request.get(2, TimeUnit.SECONDS))
            assertTrue(cancelled.get())
            assertEquals(MetadataHttpFailureKind.CANCELLED, http.failuresSince(0).single().kind)
            assertEquals(0, http.activeRequestCount())
        } finally {
            executor.shutdownNow()
        }
    }

    private fun clientReturning(calls: AtomicInteger, status: Int): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                calls.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("test")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()
}
