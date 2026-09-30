package com.tanos.inami.remote.audio

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.host.RemoteAccessPolicy
import com.tanos.inami.remote.host.RemoteHostAudioBackend
import com.tanos.inami.remote.host.RemoteHostAudioFile
import com.tanos.inami.remote.host.RemoteHostAudioSource
import com.tanos.inami.remote.host.RemoteHostBackend
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteHostServer
import com.tanos.inami.remote.server.RemoteServerFixture
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RemoteAudioRoutesTest {
    private val fixture = RemoteServerFixture()
    private val bytes = ByteArray(100_000) { (it % 251).toByte() }
    private var readDelayMs = 0L
    private val recorded = mutableListOf<String>()
    private val audio = object : RemoteHostAudioSource {
        override suspend fun open(songId: String): RemoteHostAudioFile? = if (songId != "1") null else
            RemoteHostAudioFile(bytes.size.toLong(), "audio/flac", "r1") { SlowStream(ByteArrayInputStream(bytes)) }
        override suspend fun recordPlay(songId: String, startedAtMs: Long, playedMs: Long, completed: Boolean): Boolean {
            recorded += songId
            return true
        }
    }
    private val backend = object : RemoteHostAudioBackend, RemoteHostBackend by fixture.backend {
        override val platformCapabilities = MutableStateFlow(fixture.backend.platformCapabilities.value.copy(streamAudio = true, saveAudio = true))
        override val audio = this@RemoteAudioRoutesTest.audio
    }
    private val full = fixture.registry.issue(RemoteClientInfo("full", "Full"), RemoteAccessLevel.FULL_CONTROL,
        RemoteClientPermissions(RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.FULL_CONTROL))).token
    private val saver = fixture.registry.issue(RemoteClientInfo("saver", "Saver"), RemoteAccessLevel.CUSTOM,
        RemoteClientPermissions(setOf(RemotePermission.LIBRARY_BROWSE, RemotePermission.AUDIO_DOWNLOAD))).token
    private val server = RemoteHostServer(backend, fixture.registry, fixture.pairing)
    private val port = runBlocking { server.start("127.0.0.1", 0) }
    private val http = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()

    private inner class SlowStream(private val inner: InputStream) : InputStream() {
        override fun read(): Int = inner.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (readDelayMs > 0) Thread.sleep(readDelayMs)
            return inner.read(b, off, minOf(len, 8_192))
        }
        override fun close() = inner.close()
    }

    @After fun cleanup() = runBlocking {
        server.stop()
        http.dispatcher.executorService.shutdown()
    }

    private fun url(path: String) = "http://127.0.0.1:$port/api/v1/$path"

    private fun createSession(token: String, songId: String = "1", mode: RemoteAudioMode = RemoteAudioMode.STREAM): okhttp3.Response {
        val body = RemoteProtocol.json.encodeToString(RemoteAudioSessionRequest.serializer(), RemoteAudioSessionRequest(songId, mode))
        return http.newCall(Request.Builder().url(url("audio/sessions")).header("Authorization", "Bearer $token")
            .post(body.toRequestBody("application/json".toMediaType())).build()).execute()
    }

    private fun session(token: String = full, mode: RemoteAudioMode = RemoteAudioMode.STREAM): RemoteAudioSessionDto =
        createSession(token, mode = mode).use { response ->
            assertEquals(200, response.code)
            RemoteProtocol.json.decodeFromString(RemoteAudioSessionDto.serializer(), response.body!!.string())
        }

    private fun read(sessionId: String, range: String? = null, head: Boolean = false): okhttp3.Response =
        http.newCall(Request.Builder().url(url("audio/sessions/$sessionId"))
            .apply { if (range != null) header("Range", range) }
            .apply { if (head) head() }.build()).execute()

    @Test fun aSessionServesTheWholeFileAndEveryKindOfRange() {
        val created = session()
        assertEquals(100_000L, created.sizeBytes)
        assertEquals("audio/flac", created.mimeType)
        assertFalse(created.toString().contains(full))
        read(created.sessionId).use { response ->
            assertEquals(200, response.code)
            assertEquals("bytes", response.header("Accept-Ranges"))
            assertEquals("\"r1\"", response.header("ETag"))
            assertArrayEquals(bytes, response.body!!.bytes())
        }
        read(created.sessionId, "bytes=10-19").use { response ->
            assertEquals(206, response.code)
            assertEquals("bytes 10-19/100000", response.header("Content-Range"))
            assertArrayEquals(bytes.copyOfRange(10, 20), response.body!!.bytes())
        }
        read(created.sessionId, "bytes=99990-").use { assertArrayEquals(bytes.copyOfRange(99_990, 100_000), it.body!!.bytes()) }
        read(created.sessionId, "bytes=-5").use { assertArrayEquals(bytes.copyOfRange(99_995, 100_000), it.body!!.bytes()) }
        read(created.sessionId, "bytes=nonsense").use { assertEquals(200, it.code); assertEquals(100_000, it.body!!.bytes().size) }
        read(created.sessionId, "bytes=100000-").use {
            assertEquals(416, it.code)
            assertEquals("bytes */100000", it.header("Content-Range"))
        }
        read(created.sessionId, head = true).use {
            assertEquals(200, it.code)
            assertEquals("100000", it.header("Content-Length"))
            assertEquals(0, it.body!!.bytes().size)
        }
    }

    @Test fun readsNeedALiveSessionAndCreatingOneNeedsTheRightForItsMode() {
        read("x".repeat(32)).use { assertEquals(401, it.code) }
        read("short").use { assertEquals(401, it.code) }
        createSession(fixture.token).use { assertEquals(403, it.code) } // Library and playlists: no audio.
        createSession(full, mode = RemoteAudioMode.SAVE).use { // Full access streams, never saves.
            assertEquals(403, it.code)
            assertTrue(it.body!!.string().contains("\"right\":\"save\""))
        }
        createSession(full, songId = "2").use { assertEquals(404, it.code) }
        createSession(saver, mode = RemoteAudioMode.STREAM).use { assertEquals(403, it.code) }
        val saved = session(saver, RemoteAudioMode.SAVE)
        read(saved.sessionId).use { assertEquals(200, it.code) }

        // Turning streaming off on the host ends existing streams at their next read.
        val streamed = session()
        fixture.sharing.value = fixture.sharing.value.copy(audio = fixture.sharing.value.audio.copy(allowStreaming = false))
        read(streamed.sessionId).use { assertEquals(403, it.code) }
        read(streamed.sessionId).use { assertEquals(401, it.code) }
    }

    @Test fun revokingAClientStopsATransferMidStream() {
        val created = session()
        readDelayMs = 50
        val response = read(created.sessionId)
        val stream = response.body!!.byteStream()
        assertTrue(stream.read(ByteArray(8_192)) > 0)
        fixture.registry.revoke("full")
        val received = try { stream.readBytes().size } catch (_: java.io.IOException) { -1 }
        response.close()
        assertTrue("received $received", received < 90_000)
        read(created.sessionId).use { assertTrue(it.code == 401 || it.code == 403) }
    }

    @Test fun playReportsAreStoredOnceAndNeedAnAudioRight() {
        fun report(token: String, eventId: String): okhttp3.Response {
            val body = RemoteProtocol.json.encodeToString(RemotePlayReport.serializer(), RemotePlayReport(eventId, "1", 1_000, 60_000, true))
            return http.newCall(Request.Builder().url(url("history/plays")).header("Authorization", "Bearer $token")
                .post(body.toRequestBody("application/json".toMediaType())).build()).execute()
        }
        report(full, "event-0001").use {
            assertEquals(200, it.code)
            assertFalse(it.body!!.string().contains("true,\"duplicate\":true"))
        }
        report(full, "event-0001").use { assertTrue(it.body!!.string().contains("\"duplicate\":true")) }
        report(fixture.token, "event-0002").use { assertEquals(403, it.code) }
        assertEquals(listOf("1"), recorded)
    }

    @Test fun creatingSessionsIsRateLimitedPerClient() {
        repeat(60) { createSession(full).use { assertEquals(200, it.code) } }
        createSession(full).use {
            assertEquals(429, it.code)
            assertNotNull(it.header("Retry-After"))
        }
        createSession(saver, mode = RemoteAudioMode.SAVE).use { assertEquals(200, it.code) }
    }
}
