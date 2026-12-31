package com.tanos.inami.network.lastfm

import android.content.Context
import com.tanos.inami.model.LastFmKeyCheck
import com.tanos.inami.model.LastFmKeySlot
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LastFmGuardTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val sent = mutableListOf<String>()

    /** What Last.fm answers a key whose owner has no Pro. */
    private var pro = false

    private fun guard() = LastFmGuard(context) { error("adapting is off") }

    private fun client(guard: LastFmGuard?) = OkHttpClient.Builder()
        .apply { if (guard != null) addInterceptor(LastFmGuardInterceptor(guard, LastFmKeyRouter(MutableLastFmConfigProvider(OWN_KEY, "secret"), guard))) }
        .addInterceptor { chain ->
            val method = chain.request().url.queryParameter("method").orEmpty()
            sent += method
            val body = when {
                method == "auth.getToken" -> """{"token":"abc"}"""
                pro || worksWithoutPro(method) -> "{}"
                else -> """{"error":33,"message":"Pro Required"}"""
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if ("error" in body) 403 else 200).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }
        .build()

    private fun OkHttpClient.ask(method: String, key: String? = null) {
        val url = "https://ws.audioscrobbler.com/2.0/?method=$method" + (key?.let { "&api_key=$it" } ?: "")
        newCall(Request.Builder().url(url).build()).execute().close()
    }

    @Test
    fun `one refused read answers every other read here, and scrobbling goes on`() {
        val guard = guard()
        val client = client(guard)
        client.ask("user.getInfo")
        assertTrue(guard.state.value.main.scrobblesOnly)

        val refused = runCatching { client.ask("track.love") }.exceptionOrNull()
        assertEquals(LASTFM_PRO_REQUIRED, (refused as LastFmApiException).code)
        client.ask("track.scrobble")
        client.ask("track.updateNowPlaying")
        client.ask("auth.getSession")
        assertEquals(listOf("user.getInfo", "track.scrobble", "track.updateNowPlaying", "auth.getSession"), sent)
        assertTrue("a sent play says nothing about reads", guard.state.value.main.scrobblesOnly)

        assertTrue("kept across a restart", guard().state.value.main.scrobblesOnly)
        assertTrue(runCatching { client(guard()).ask("user.getInfo") }.exceptionOrNull() is LastFmApiException)
    }

    @Test
    fun `another key or a new subscription opens the reads again`() {
        val guard = guard()
        val client = client(guard)
        client.ask("user.getInfo")
        pro = true
        guard.reset(LastFmKeySlot.MAIN)
        client.ask("user.getInfo")
        assertFalse(guard.state.value.main.scrobblesOnly)
        assertFalse(guard().state.value.main.scrobblesOnly)
    }

    @Test
    fun `a request with somebody else's key says nothing about Inami's`() {
        val guard = guard()
        val client = client(guard)
        client.ask("artist.getInfo", key = "a plugin's own")
        assertFalse(guard.state.value.main.scrobblesOnly)
        client.ask("artist.getInfo", key = OWN_KEY)
        assertTrue(guard.state.value.main.scrobblesOnly)
        client.ask("artist.getInfo", key = "a plugin's own")
        assertEquals(3, sent.size)
    }

    @Test
    fun `checking a key tells whether it may read`() = runTest {
        val credentials = LastFmCredentials(OWN_KEY, "secret")
        assertEquals(LastFmKeyCheck.Saved(scrobblesOnly = true), LastFmKeyValidator(client(null)).check(credentials))
        pro = true
        assertEquals(LastFmKeyCheck.Saved(scrobblesOnly = false), LastFmKeyValidator(client(null)).check(credentials))
        // First in line: the fake server behind it answers without passing anything on.
        val losing = Interceptor { chain ->
            if (chain.request().url.queryParameter("method") != "auth.getToken") throw IOException("lost")
            chain.proceed(chain.request())
        }
        val dropping = client(null).newBuilder().apply { interceptors().add(0, losing) }.build()
        assertEquals(LastFmKeyCheck.Saved(scrobblesOnly = null), LastFmKeyValidator(dropping).check(credentials))
    }

    @Test
    fun `a key without its secret is asked to read, never to sign in`() = runTest {
        val credentials = LastFmCredentials(OWN_KEY, "")
        assertEquals(LastFmKeyCheck.NeedsSecret, LastFmKeyValidator(client(null)).check(credentials))
        pro = true
        assertEquals(LastFmKeyCheck.Saved(scrobblesOnly = false), LastFmKeyValidator(client(null)).check(credentials))
        assertFalse("auth.getToken" in sent)
    }

    @Test
    fun `reads go out unsigned without a secret, and plays don't go out`() {
        val keys = object : LastFmConfigProvider {
            override fun current() = LastFmConfig(OWN_KEY, "")
            override fun current(slot: LastFmKeySlot) = current()
        }
        val urls = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(LastFmSigningInterceptor(keys))
            .addInterceptor { chain ->
                urls += chain.request().url.toString()
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                    .body("{}".toResponseBody("application/json".toMediaType())).build()
            }
            .build()
        client.ask("user.getInfo")
        assertTrue("api_key=$OWN_KEY" in urls.single())
        assertFalse("api_sig" in urls.single())
        assertTrue(runCatching { client.ask("track.scrobble") }.exceptionOrNull() is IOException)
        assertEquals(1, urls.size)
    }

    private companion object {
        const val OWN_KEY = "own"
    }
}
