package com.tanos.inami.network.http

import com.tanos.inami.network.health.ProviderHealthRegistry
import com.tanos.inami.network.health.ProviderHealthState
import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedRetryInterceptorTest {
    @Test
    fun `retryable server errors stop after success`() {
        val calls = AtomicInteger()
        val waits = mutableListOf<Long>()
        val client = client(
            outcomes = ArrayDeque(listOf(500, 503, 200)),
            calls = calls,
            waits = waits,
        )

        client.newCall(request()).execute().use { response ->
            assertEquals(200, response.code)
        }
        assertEquals(3, calls.get())
        assertEquals(listOf(500L, 1_000L), waits)
    }

    @Test
    fun `rate limit respects retry after`() {
        val calls = AtomicInteger()
        val waits = mutableListOf<Long>()
        val client = client(
            outcomes = ArrayDeque(listOf(429, 200)),
            calls = calls,
            waits = waits,
            retryAfterSeconds = 2,
        )

        client.newCall(request()).execute().use { response ->
            assertEquals(200, response.code)
        }
        assertEquals(2, calls.get())
        assertEquals(listOf(2_000L), waits)
    }

    @Test
    fun `captcha wall host fails fast on rate limit`() {
        val calls = AtomicInteger()
        val waits = mutableListOf<Long>()
        val client = client(
            outcomes = ArrayDeque(listOf(429, 200)),
            calls = calls,
            waits = waits,
            retryAfterSeconds = 2,
            captchaWallHost = "video.example",
        )

        client.newCall(request("https://video.example/search")).execute().use { response ->
            assertEquals(429, response.code)
        }
        assertEquals(1, calls.get())
        assertTrue(waits.isEmpty())
    }

    @Test
    fun `authentication failure is not retried`() {
        val calls = AtomicInteger()
        val waits = mutableListOf<Long>()
        val client = client(
            outcomes = ArrayDeque(listOf(401, 200)),
            calls = calls,
            waits = waits,
        )

        client.newCall(request()).execute().use { response ->
            assertEquals(401, response.code)
        }
        assertEquals(1, calls.get())
        assertTrue(waits.isEmpty())
    }

    @Test
    fun `per request 403 refusal is returned without hurting provider health`() {
        val calls = AtomicInteger()
        val waits = mutableListOf<Long>()
        val registry = healthRegistry(failureThreshold = 1)
        val client = client(
            outcomes = ArrayDeque(listOf(403)),
            calls = calls,
            waits = waits,
            healthRegistry = registry,
            isPerRequestRefusal = playerRefusal,
        )

        client.newCall(request("https://video.example/youtubei/v1/player?id=one")).execute().use { response ->
            assertEquals(403, response.code)
        }

        assertEquals(1, calls.get())
        assertTrue(waits.isEmpty())
        assertEquals(ProviderHealthState.HEALTHY, registry.snapshot("video.example").state)
        assertTrue(registry.requestPermit("video.example").allowed)
    }

    @Test
    fun `403 outside a per request refusal still requires reconnection`() {
        val calls = AtomicInteger()
        val waits = mutableListOf<Long>()
        val registry = healthRegistry(failureThreshold = 1)
        val client = client(
            outcomes = ArrayDeque(listOf(403)),
            calls = calls,
            waits = waits,
            healthRegistry = registry,
            isPerRequestRefusal = playerRefusal,
        )

        client.newCall(request("https://video.example/account")).execute().use { response ->
            assertEquals(403, response.code)
        }

        assertEquals(1, calls.get())
        assertTrue(waits.isEmpty())
        assertEquals(ProviderHealthState.AUTHENTICATION_REQUIRED, registry.snapshot("video.example").state)
        assertTrue(!registry.requestPermit("video.example").allowed)
    }

    @Test
    fun `transient IO failure is retried`() {
        val calls = AtomicInteger()
        val waits = mutableListOf<Long>()
        val outcomes = ArrayDeque(listOf(-1, 200))
        val policy = ProviderRetryPolicy(baseDelayMillis = 500L, jitterRatio = 0.0)
        val client = OkHttpClient.Builder()
            .retryOnConnectionFailure(false)
            .addInterceptor(BoundedRetryInterceptor(policy, RetryWaiter { delay, _ -> waits += delay }))
            .addInterceptor(Interceptor { chain ->
                calls.incrementAndGet()
                val status = outcomes.removeFirst()
                if (status == -1) throw IOException("temporary")
                response(chain, status)
            })
            .build()

        client.newCall(request()).execute().use { response ->
            assertEquals(200, response.code)
        }
        assertEquals(2, calls.get())
        assertEquals(listOf(500L), waits)
    }

    private fun healthRegistry(failureThreshold: Int): ProviderHealthRegistry = ProviderHealthRegistry(
        nowMillis = { 1_000L },
        failureThreshold = failureThreshold,
        defaultCooldownMillis = 5_000L,
        slowThresholdMillis = 2_000L,
    )

    private val playerRefusal: (String, String) -> Boolean = { host, path ->
        host == "video.example" && path == "/youtubei/v1/player"
    }

    private fun client(
        outcomes: ArrayDeque<Int>,
        calls: AtomicInteger,
        waits: MutableList<Long>,
        retryAfterSeconds: Int? = null,
        captchaWallHost: String? = null,
        healthRegistry: ProviderHealthRegistry? = null,
        isPerRequestRefusal: ((String, String) -> Boolean)? = null,
    ): OkHttpClient {
        val policy = ProviderRetryPolicy(baseDelayMillis = 500L, jitterRatio = 0.0)
        return OkHttpClient.Builder()
            .retryOnConnectionFailure(false)
            .addInterceptor(
                BoundedRetryInterceptor(
                    policy,
                    RetryWaiter { delay, _ -> waits += delay },
                    healthRegistry = healthRegistry ?: ProviderHealthRegistry(),
                    isCaptchaWallHost = { it == captchaWallHost },
                    isPerRequestRefusal = isPerRequestRefusal ?: { _, _ -> false },
                ),
            )
            .addInterceptor(Interceptor { chain ->
                calls.incrementAndGet()
                response(chain, outcomes.removeFirst(), retryAfterSeconds)
            })
            .build()
    }

    private fun request(url: String = "https://provider.test/item"): Request = Request.Builder()
        .url(url)
        .build()

    private fun response(
        chain: Interceptor.Chain,
        status: Int,
        retryAfterSeconds: Int? = null,
    ): Response = Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(status)
        .message("test")
        .apply {
            retryAfterSeconds?.let { header("Retry-After", it.toString()) }
        }
        .body("".toResponseBody("text/plain".toMediaType()))
        .build()
}
