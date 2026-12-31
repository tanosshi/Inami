package com.tanos.inami.provider.youtube.network.newpipe

import com.tanos.inami.provider.youtube.network.potoken.PoTokenMinter
import com.tanos.inami.provider.youtube.network.potoken.SessionPoToken
import com.tanos.inami.provider.youtube.network.recovery.YouTubeClientMemory
import com.tanos.inami.provider.youtube.network.recovery.YouTubeHealth
import com.tanos.inami.provider.youtube.network.recovery.YouTubeRecipeStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class YouTubeClientFallbackTest {
    private val minter = mockk<PoTokenMinter>(relaxed = true) {
        every { cachedToken() } returns null
        coEvery { sessionToken() } returns null
    }
    private val askedAs = mutableListOf<String>()
    private val askedVersions = mutableListOf<String>()
    private var visitorsHandedOut = 0

    @Test
    fun `the iPhone app takes over when the visionOS address is refused`() = runBlocking {
        val stream = client { client, _ -> client == "92" }.resolve("video")

        assertTrue("c=IOS_PRODUCER" in stream.url)
        assertEquals(listOf("101", "92"), askedAs)
    }

    @Test
    fun `the next song starts with the client that worked`() = runBlocking {
        val direct = client { client, _ -> client == "92" }
        direct.resolve("first")
        askedAs.clear()

        direct.resolve("second")

        assertEquals(listOf("92"), askedAs)
    }

    @Test
    fun `an address refused while playing rests the version that gave it`() = runBlocking {
        val direct = client { client, _ -> client == "101" && askedVersions.last() == "0.1" }
        assertTrue("c=VISIONOS" in direct.resolve("first").url)

        direct.refusedDuringPlayback("VISIONOS")
        askedVersions.clear()
        runCatching { direct.resolve("second") }

        val firstPass = askedVersions.take(BUNDLED_RECIPE.clients.size)
        assertTrue(firstPass.indexOf("0.1") > firstPass.indexOf("0.130.3"))
    }

    @Test
    fun `a second pass asks as a new visitor`() = runBlocking {
        val stream = client { _, visitor -> visitor == 2 }.resolve("video")

        assertTrue("c=VISIONOS" in stream.url)
        assertEquals(2, visitorsHandedOut)
    }

    @Test
    fun `a list whose clients need a token is tested with one`() = runBlocking {
        coEvery { minter.sessionToken() } answers { SessionPoToken("visitor", "token", Long.MAX_VALUE, "agent") }
        var asked = 0
        // Every client is refused once, and served when it comes back with the token.
        val direct = client { _, _ -> ++asked > BUNDLED_RECIPE.clients.size }

        assertEquals(true, direct.plays(BUNDLED_RECIPE, "video"))
    }

    private fun client(serves: (client: String, visitor: Int) -> Boolean): YouTubeDirectClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            var code = 200
            val body = when {
                path.endsWith("/visitor_id") -> {
                    visitorsHandedOut++
                    """{"responseContext":{"visitorData":"visitor$visitorsHandedOut"}}"""
                }
                path.endsWith("/player") -> {
                    val id = request.header("X-Youtube-Client-Name").orEmpty()
                    askedAs += id
                    askedVersions += request.header("X-Youtube-Client-Version").orEmpty()
                    val name = when (id) {
                        "101" -> "VISIONOS"
                        "92" -> "IOS_PRODUCER"
                        else -> "OTHER"
                    }
                    val url = "https://rr1.googlevideo.com/videoplayback?c=$name&id=$id"
                    """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[
                        {"itag":140,"url":"$url","mimeType":"audio/mp4","bitrate":128000}]}}"""
                }
                else -> {
                    code = if (serves(request.url.queryParameter("id").orEmpty(), visitorsHandedOut)) 206 else 403
                    ""
                }
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody()).build()
        }.build()
        val context = RuntimeEnvironment.getApplication()
        return YouTubeDirectClient(
            http,
            YouTubeVisitorStore(http, Dispatchers.IO),
            minter,
            YouTubeRecipeStore(context, http, Dispatchers.IO),
            YouTubeClientMemory(context),
            YouTubeHealth(),
            Dispatchers.IO,
        )
    }
}
