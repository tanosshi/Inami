package com.tanos.inami.data.update

import com.tanos.inami.data.AppUpdateFile
import java.io.File
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateDownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val content = "0123456789"
    private val requests = mutableListOf<Request>()
    private val target get() = File(folder.root, "2027.1.apk")
    private val part get() = File(folder.root, "2027.1.apk.part")
    private val file = AppUpdateFile("https://example.org/a.apk", content.length.toLong())

    private fun download(answer: Response.Builder.() -> Response.Builder) = UpdateDownload(
        OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("").answer().build()
        }.build(),
    )

    @Test
    fun `a download reports its progress and leaves only the finished file`() {
        val seen = mutableListOf<Long>()
        download { body(content.toResponseBody()) }.fetch(file, target) { bytes, _ -> seen += bytes }
        assertEquals(content, target.readText())
        assertFalse(part.exists())
        assertEquals(listOf(0L, 10L), seen)
    }

    @Test
    fun `a broken download goes on where it stopped`() {
        assertThrows(IOException::class.java) {
            download { body("0123".toResponseBody()) }.fetch(file, target) { _, _ -> }
        }
        assertFalse(target.exists())
        download { code(206).header("Content-Range", "bytes 4-9/10").body("456789".toResponseBody()) }.fetch(file, target) { _, _ -> }
        assertEquals("bytes=4-", requests.last().header("Range"))
        assertEquals(content, target.readText())
    }

    @Test
    fun `a server that sends everything again doesn't double the start`() {
        part.writeText("0123")
        download { body(content.toResponseBody()) }.fetch(file, target) { _, _ -> }
        assertEquals(content, target.readText())
    }

    @Test
    fun `a finished file isn't fetched twice`() {
        target.writeText(content)
        download { body("".toResponseBody()) }.fetch(file, target) { _, _ -> }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `an error page never becomes the update`() {
        assertThrows(IllegalStateException::class.java) {
            download { code(404).body("Not Found".toResponseBody()) }.fetch(file, target) { _, _ -> }
        }
        assertFalse(target.exists() || part.exists())
    }
}
