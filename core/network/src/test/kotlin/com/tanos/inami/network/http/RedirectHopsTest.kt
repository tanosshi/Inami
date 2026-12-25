package com.tanos.inami.network.http

import com.tanos.inami.network.health.ProviderCircuitOpenException
import com.tanos.inami.network.health.ProviderHealthRegistry
import com.tanos.inami.network.health.ProviderHealthState
import java.net.InetAddress
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** One server under two names: `pages.test` sends every visitor on to `music.test`. */
class RedirectHopsTest {
    private val server = MockWebServer()
    private val health = ProviderHealthRegistry()
    private var answer = 200
    private var reached = 0

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val host = request.getHeader("Host").orEmpty().substringBefore(':')
                if (host == "pages.test") {
                    return MockResponse().setResponseCode(301).setHeader("Location", "http://music.test:${server.port}${request.path}")
                }
                reached++
                return MockResponse().setResponseCode(answer).setBody("{}")
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun dns(find: (String) -> List<InetAddress>) = object : Dns {
        override fun lookup(hostname: String) = find(hostname)
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .dns(dns { listOf(InetAddress.getLoopbackAddress()) })
            .addInterceptor(
                BoundedRetryInterceptor(ProviderRetryPolicy(maxAttempts = 1), RetryWaiter { _, _ -> }, healthRegistry = health),
            )
            .addNetworkInterceptor(RedirectHops(health))
            .build()
    }

    private fun load(byPerson: Boolean = false): Int {
        val request = Request.Builder().url("http://pages.test:${server.port}/index.json").apply { if (byPerson) askedByPerson() }.build()
        return client.newCall(request).execute().use { it.code }
    }

    @Test
    fun `a referral isn't a failure of the host that refers`() {
        answer = 500
        repeat(5) { runCatching { load() } }

        assertEquals(ProviderHealthState.HEALTHY, health.snapshot("pages.test").state)
        assertTrue(health.requestPermit("pages.test").allowed)
        assertEquals(ProviderHealthState.TEMPORARILY_UNAVAILABLE, health.snapshot("music.test").state)
        assertFalse(health.requestPermit("music.test").allowed)
    }

    @Test
    fun `a host that can't be reached after a referral takes the blame`() {
        val noMusic = client.newBuilder()
            .dns(dns { host -> if (host == "music.test") throw java.net.ConnectException("refused") else listOf(InetAddress.getLoopbackAddress()) })
            .build()
        repeat(3) {
            runCatching { noMusic.newCall(Request.Builder().url("http://pages.test:${server.port}/").build()).execute().close() }
        }
        assertEquals(0, health.snapshot("pages.test").recentFailureCount)
        assertEquals(3, health.snapshot("music.test").recentFailureCount)
    }

    @Test
    fun `background work leaves a cooling host alone, a person gets through`() {
        answer = 500
        repeat(3) { load() }
        assertEquals(3, reached)

        val refused = assertThrows(ProviderCircuitOpenException::class.java) { load() }
        assertEquals("music.test", refused.provider)
        assertEquals(3, reached)

        answer = 200
        assertEquals(200, load(byPerson = true))
        assertEquals(200, load())
        assertEquals(5, reached)
    }
}
