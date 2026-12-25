package com.tanos.inami.data.onlinecopy

import com.tanos.inami.data.OnlineCopyException
import com.tanos.inami.data.OnlineCopyLifetime
import com.tanos.inami.data.OnlineCopyProblem
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnlineCopyHostsTest {
    private fun hosts(answer: (Request) -> Pair<Int, String>) = OnlineCopyHosts(
        OkHttpClient.Builder().addInterceptor { chain ->
            val (code, body) = answer(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody()).build()
        }.build(),
    )

    @Test
    fun `litterbox takes the copy first`() = runTest {
        val copy = hosts { 200 to "https://litter.catbox.moe/3nz7n9.bin" }.upload(byteArrayOf(1), OnlineCopyLifetime.THREE_DAYS)
        assertEquals("https://litter.catbox.moe/3nz7n9.bin", copy.link)
        assertEquals(72, copy.hours)
    }

    @Test
    fun `tmpfiles steps in and says how long it really keeps the copy`() = runTest {
        val copy = hosts { request ->
            if (request.url.host == "tmpfiles.org") {
                200 to """{"status":"success","data":{"url":"https:\/\/tmpfiles.org\/wLABqXHuBhvD\/copy.bin"}}"""
            } else {
                412 to "No file!"
            }
        }.upload(byteArrayOf(1), OnlineCopyLifetime.THREE_DAYS)
        assertEquals("https://tmpfiles.org/wLABqXHuBhvD/copy.bin", copy.link)
        assertEquals(48, copy.hours)
    }

    @Test
    fun `a tmpfiles link is followed to the file itself`() = runTest {
        val bytes = hosts { request ->
            200 to if (request.url.encodedPath.startsWith("/dl/")) {
                "content"
            } else {
                """<a class="download" href="https://tmpfiles.org/dl/1798211973.b32ceb/wLABqXHuBhvD/copy.bin">Download</a>"""
            }
        }.download("https://tmpfiles.org/wLABqXHuBhvD/copy.bin")
        assertArrayEquals("content".encodeToByteArray(), bytes)
    }

    @Test
    fun `an expired link says so`() = runTest {
        val error = runCatching { hosts { 404 to "" }.download("https://litter.catbox.moe/3nz7n9.bin") }.exceptionOrNull()
        assertTrue(error is OnlineCopyException && error.problem == OnlineCopyProblem.GONE)
    }

    @Test
    fun `only links to the two hosts are found, also inside a message`() {
        assertEquals("https://litter.catbox.moe/3nz7n9.bin", OnlineCopyHosts.findLink("My data: https://litter.catbox.moe/3nz7n9.bin\nTap Receive."))
        assertNull(OnlineCopyHosts.findLink("https://example.org/3nz7n9.bin"))
        assertNull(OnlineCopyHosts.findLink("https://litter.catbox.moe.example.org/3nz7n9.bin"))
        assertNull(OnlineCopyHosts.findLink("http://litter.catbox.moe/3nz7n9.bin"))
    }
}
