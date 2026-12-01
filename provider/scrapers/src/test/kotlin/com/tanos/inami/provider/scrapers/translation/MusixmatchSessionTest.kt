package com.tanos.inami.provider.scrapers.translation

import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.provider.scrapers.fetchers.MusixmatchSession
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest

class MusixmatchSessionTest {

    private val ua = "test-agent"

    private fun session(calls: AtomicInteger, vararg bodies: String): SessionUnderTest {
        val queue = bodies.toMutableList()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                calls.incrementAndGet()
                val body = if (queue.isEmpty()) "" else queue.removeAt(0)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("test")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        return SessionUnderTest(MusixmatchSession(), MetadataHttp(client))
    }

    private fun tokenBody(token: String) =
        """{"message":{"header":{"status_code":200},"body":{"user_token":"$token"}}}"""

    @Test
    fun `token is cached within the ttl`() = runTest {
        val calls = AtomicInteger()
        val session = session(calls, tokenBody("tok-1"), tokenBody("tok-2"))

        assertEquals("tok-1", session.token(ua))
        assertEquals("tok-1", session.token(ua))
        assertEquals("second call must be served from cache", 1, calls.get())
    }

    @Test
    fun `upgrade-only token is rejected and not cached`() = runTest {
        val calls = AtomicInteger()
        val session = session(calls, tokenBody("UpgradeOnlyUpgradeOnly"), tokenBody("tok-good"))

        assertNull(session.token(ua))
        assertEquals("tok-good", session.token(ua))
        assertEquals(2, calls.get())
    }

    @Test
    fun `captcha status code fails gracefully`() = runTest {
        val calls = AtomicInteger()
        val session = session(
            calls,
            """{"message":{"header":{"status_code":401},"body":{}}}""",
        )
        assertNull(session.token(ua))
    }

    @Test
    fun `invalidate forces a refetch`() = runTest {
        val calls = AtomicInteger()
        val session = session(calls, tokenBody("tok-1"), tokenBody("tok-2"))

        assertEquals("tok-1", session.token(ua))
        session.invalidate()
        assertEquals("tok-2", session.token(ua))
        assertEquals(2, calls.get())
    }

    @Test
    fun `force refresh skips the cache`() = runTest {
        val calls = AtomicInteger()
        val session = session(calls, tokenBody("tok-1"), tokenBody("tok-2"))

        assertEquals("tok-1", session.token(ua))
        assertEquals("tok-2", session.token(ua, forceRefresh = true))
        assertEquals(2, calls.get())
    }

    @Test
    fun `headers carry the aws cookies musixmatch requires`() {
        val session = session(AtomicInteger())
        val headers = session.headers(ua)
        assertEquals(ua, headers["User-Agent"])
        assertEquals("AWSELB=0; AWSELBCORS=0", headers["Cookie"])
    }
}

private class SessionUnderTest(private val session: MusixmatchSession, private val http: MetadataHttp) {
    suspend fun token(ua: String, forceRefresh: Boolean = false): String? = session.token(ua, http, forceRefresh)

    fun invalidate() = session.invalidate()

    fun headers(ua: String) = session.headers(ua)
}
