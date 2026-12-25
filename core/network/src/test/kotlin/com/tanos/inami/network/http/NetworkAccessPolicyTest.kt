package com.tanos.inami.network.http

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkAccessPolicyTest {
    private val policy = NetworkAccessPolicy()
    private val server = MockWebServer()
    private val client = OkHttpClient.Builder().addInterceptor(OfflineModeInterceptor(policy)).build()

    @After
    fun tearDown() = server.shutdown()

    private fun call() = client.newCall(Request.Builder().url(server.url("/")).build())

    @Test
    fun `offline policy rejects network access and can be re-enabled`() {
        assertFalse(policy.isOffline)
        policy.setOffline(true)
        assertTrue(policy.isOffline)

        val error = runCatching { policy.requireOnline() }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(NetworkAccessPolicy.OFFLINE_MESSAGE, error?.message)

        policy.setOffline(false)
        policy.requireOnline()
    }

    @Test
    fun `nothing leaves the phone in offline mode and everything does again afterwards`() {
        server.enqueue(MockResponse().setBody("song"))
        policy.setOffline(true)
        assertEquals(NetworkAccessPolicy.OFFLINE_MESSAGE, runCatching { call().execute() }.exceptionOrNull()?.message)
        assertEquals(0, server.requestCount)

        policy.setOffline(false)
        assertEquals("song", call().execute().use { it.body?.string() })
    }

    @Test
    fun `turning offline mode on ends a file that is still loading`() {
        server.enqueue(MockResponse().setBody("x".repeat(64 * 1024)).throttleBody(1024, 1, TimeUnit.SECONDS))
        val response = call().execute()
        val source = response.body!!.source()
        source.require(512)

        policy.setOffline(true)
        val error = runCatching { while (!source.exhausted()) source.buffer.clear() }.exceptionOrNull()
        assertEquals(NetworkAccessPolicy.OFFLINE_MESSAGE, error?.message)
        response.close()
    }

    @Test
    fun `turning offline mode on ends a request that waits for its answer`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val failed = CountDownLatch(1)
        var message: String? = null
        thread {
            message = runCatching { call().execute() }.exceptionOrNull()?.message
            failed.countDown()
        }
        server.takeRequest(5, TimeUnit.SECONDS)
        policy.setOffline(true)
        assertTrue(failed.await(5, TimeUnit.SECONDS))
        assertEquals(NetworkAccessPolicy.OFFLINE_MESSAGE, message)
    }

    @Test
    fun `at the start a request waits until the settings say whether it may go`() {
        policy.waitForSettings()
        val answered = CountDownLatch(1)
        var message: String? = null
        thread {
            message = runCatching { policy.requireOnline() }.exceptionOrNull()?.message
            answered.countDown()
        }
        assertFalse(answered.await(100, TimeUnit.MILLISECONDS))
        policy.setOffline(true)
        assertTrue(answered.await(2, TimeUnit.SECONDS))
        assertEquals(NetworkAccessPolicy.OFFLINE_MESSAGE, message)
    }
}
