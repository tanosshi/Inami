package com.tanos.inami.data.metadata.fetchers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
    fun `identical requests in flight together share one call`() {
        val calls = AtomicInteger()
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                calls.incrementAndGet()
                release.await(5, TimeUnit.SECONDS)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val http = MetadataHttp(client)
        val url = "https://api.deezer.com/search?q=yellow"
        val pool = Executors.newFixedThreadPool(3)
        try {
            val requests = listOf("Agent A", "Agent B", "Agent C").map { agent ->
                pool.submit<String?> { http.getText(url, mapOf("User-Agent" to agent)) }
            }
            Thread.sleep(200)
            release.countDown()
            assertEquals(List(3) { """{"ok":true}""" }, requests.map { it.get(5, TimeUnit.SECONDS) })
            assertEquals(1, calls.get())

            assertEquals("""{"ok":true}""", http.getText(url))
            assertEquals("finished requests are not reused", 2, calls.get())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `a not found answer is conclusive but a failing server is not`() = kotlinx.coroutines.runBlocking {
        val notFound = MetadataHttp(clientReturning(AtomicInteger(), 404))
        val overloaded = MetadataHttp(clientReturning(AtomicInteger(), 503))

        assertEquals(RequestOutcome(null, conclusive = true), notFound.withOutcome { notFound.getText("https://lrclib.net/api/get") })
        assertEquals(RequestOutcome(null, conclusive = false), overloaded.withOutcome { overloaded.getText("https://lrclib.net/api/get") })
    }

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

    @Test
    fun `songs looked up side by side don't answer for each other's failures`() = runBlocking<Unit> {
        val http = MetadataHttp(clientReturning(AtomicInteger(), 503))
        val checkpoint = http.checkpoint()

        http.abortOnCancel {
            http.withOutcome { http.getText("https://one.test/item") }
            assertEquals(1, http.failuresSince(checkpoint).size)
        }
        http.abortOnCancel { assertTrue(http.failuresSince(checkpoint).isEmpty()) }
        assertEquals(1, http.failuresSince(checkpoint).size)
    }

    @Test
    fun `cancelling one song ends its requests and nobody else's`() = runBlocking<Unit> {
        val entered = CountDownLatch(2)
        val release = CountDownLatch(1)
        val cancelled = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val http = MetadataHttp(
            OkHttpClient.Builder().addInterceptor(
                Interceptor { chain ->
                    entered.countDown()
                    while (release.count > 0) {
                        if (chain.call().isCanceled()) {
                            cancelled += chain.request().url.host
                            throw IOException("cancelled")
                        }
                        Thread.sleep(1)
                    }
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("test")
                        .body("ok".toResponseBody("text/plain".toMediaType())).build()
                },
            ).build(),
        )
        val skipped = launch(Dispatchers.IO) {
            http.abortOnCancel { http.withOutcome { http.getText("https://one.test/item") } }
        }
        val kept = async(Dispatchers.IO) {
            http.abortOnCancel { http.withOutcome { http.getText("https://two.test/item") } }
        }
        assertTrue(entered.await(5, TimeUnit.SECONDS))

        skipped.cancelAndJoin()
        release.countDown()

        assertEquals(RequestOutcome("ok", conclusive = true), kept.await())
        assertEquals(setOf("one.test"), cancelled)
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
