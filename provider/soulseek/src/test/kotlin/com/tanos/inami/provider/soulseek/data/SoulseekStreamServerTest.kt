package com.tanos.inami.provider.soulseek.data

import android.util.Log
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class SoulseekStreamServerTest {

    private val server = SoulseekStreamServer()
    private val files = mutableListOf<File>()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
    }

    @After
    fun tearDown() {
        files.forEach { it.delete() }
        unmockkStatic(Log::class)
    }

    @Test
    fun `body trails the peer instead of waiting for the whole file`() {
        val peer = FakePeer(total = 512L * 1024)
        val url = server.register("stream-a", peer)
        peer.sendAfter(delayMs = 200, chunkDelayMs = 10)
        val start = System.nanoTime()

        val response = fetch(url).get(10, TimeUnit.SECONDS)

        assertEquals(200, response.code)
        assertEquals(peer.total, response.bytes)
        assertTrue("first byte must arrive long before the transfer ends", response.firstByteMs < response.doneMs / 2)
        assertTrue(elapsedMs(start) >= 200)
    }

    @Test
    fun `peer registered under the same key takes over a request that got no bytes`() {
        val silent = FakePeer(total = 999)
        val url = server.register("stream-b", silent)
        val pending = fetch(url)
        Thread.sleep(150)
        silent.fail()
        Thread.sleep(150)

        val replacement = FakePeer(total = 64L * 1024)
        server.register("stream-b", replacement)
        replacement.sendAfter(delayMs = 0, chunkDelayMs = 0)

        val response = pending.get(10, TimeUnit.SECONDS)
        assertEquals(200, response.code)
        assertEquals(replacement.total, response.bytes)
    }

    @Test
    fun `waiting request ends with 503 once the stream is given up`() {
        val silent = FakePeer(total = 999)
        val url = server.register("stream-c", silent)
        val pending = fetch(url)
        Thread.sleep(150)
        silent.fail()
        server.unregister("stream-c")

        assertEquals(503, pending.get(10, TimeUnit.SECONDS).code)
    }

    private data class Response(val code: Int, val bytes: Long, val firstByteMs: Long, val doneMs: Long)

    private fun fetch(url: String): CompletableFuture<Response> = CompletableFuture.supplyAsync {
        val start = System.nanoTime()
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.readTimeout = 0
        val code = connection.responseCode
        if (code != 200) return@supplyAsync Response(code, 0, -1, elapsedMs(start))
        var bytes = 0L
        var firstByteMs = -1L
        connection.inputStream.use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (firstByteMs < 0) firstByteMs = elapsedMs(start)
                bytes += read
            }
        }
        Response(code, bytes, firstByteMs, elapsedMs(start))
    }

    private fun elapsedMs(startNs: Long) = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

    private inner class FakePeer(override val total: Long) : SoulseekStreamHandle {
        override val id: String = "peer-${files.size}"
        override val cacheFile: File = File.createTempFile("slsk", ".flac").apply { delete() }.also(files::add)
        private val received = MutableStateFlow(0L)
        private val done = MutableStateFlow<SoulseekStreamCompletion?>(null)
        override val watermark: StateFlow<Long> = received
        override val completion: StateFlow<SoulseekStreamCompletion?> = done

        fun sendAfter(delayMs: Long, chunkDelayMs: Long) {
            thread {
                Thread.sleep(delayMs)
                cacheFile.outputStream().use { out ->
                    val chunk = ByteArray(16 * 1024) { 7 }
                    while (received.value < total) {
                        val size = minOf(chunk.size.toLong(), total - received.value).toInt()
                        out.write(chunk, 0, size)
                        received.value += size
                        if (chunkDelayMs > 0) Thread.sleep(chunkDelayMs)
                    }
                }
                done.value = SoulseekStreamCompletion(SoulseekStreamStatus.COMPLETED, null, null)
            }
        }

        fun fail() {
            done.value = SoulseekStreamCompletion(SoulseekStreamStatus.FAILED, null, "silent peer")
        }

        override fun cancel() = fail()
    }
}
