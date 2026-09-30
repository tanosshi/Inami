package com.tanos.inami.remote.server.events

import com.tanos.inami.model.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.*
import com.tanos.inami.remote.server.routes.CommandFixture
import com.tanos.inami.remote.auth.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.*
import org.junit.Test

class RemoteHostEventHubTest {
    private class Probe(port: Int, token: String? = null) : WebSocketListener() {
        private val http = OkHttpClient()
        val messages = CopyOnWriteArrayList<RemoteEventEnvelope>()
        val closed = CompletableDeferred<Unit>()
        val rejected = CompletableDeferred<Pair<Int, String>>()
        private val socket = http.newWebSocket(Request.Builder().url("http://127.0.0.1:$port/api/v1/events")
            .apply { if (token != null) header("Authorization", "Bearer $token") }.build(), this)
        override fun onMessage(webSocket: WebSocket, text: String) {
            messages += RemoteProtocol.json.decodeFromString<RemoteEventEnvelope>(text)
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            rejected.complete((response?.code ?: 0) to runCatching { response?.peekBody(4096)?.string().orEmpty() }.getOrDefault(""))
            closed.complete(Unit)
        }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed.complete(Unit) }
        suspend fun await(type: String): RemoteEventEnvelope = withTimeout(5_000) {
            while (true) { messages.firstOrNull { it.type == type }?.let { return@withTimeout it }; delay(10) }
            error("unreachable")
        }
        fun close() { socket.cancel(); http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll() }
    }

    @Test fun globalLyricsInvalidationReachesPlaybackOnlyClientWithoutSongIds() = runBlocking<Unit> {
        val fixture = CommandFixture()
        fixture.base.registry.changeAccess("pc", RemoteAccessLevel.PLAYBACK_ONLY, RemoteClientPermissions())
        val port = fixture.server.start("127.0.0.1", 0)
        val client = Probe(port, fixture.base.token)
        try {
            client.await(RemoteEventTypes.CONNECTION_READY)
            fixture.server.record(com.tanos.inami.remote.host.RemoteHostChange.Invalidated(RemoteEntityType.LYRICS))
            val event = client.await(RemoteEventTypes.LYRICS_CHANGED)
            assertEquals("*", event.payload.jsonObject["songId"]!!.jsonPrimitive.content)
        } finally { client.close(); fixture.server.stop() }
    }

    @Test fun upgradeErrorsAreHttpEnvelopesForMissingAndRevokedTokens() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        fixture.registry.revoke("pc")
        val port = fixture.server.start("127.0.0.1", 0)
        val missing = Probe(port)
        val revoked = Probe(port, fixture.token)
        try {
            val unauth = withTimeout(5_000) { missing.rejected.await() }
            val denied = withTimeout(5_000) { revoked.rejected.await() }
            assertEquals(401, unauth.first)
            assertTrue(unauth.second.contains("AUTH_REQUIRED"))
            assertEquals(403, denied.first)
            assertTrue(denied.second.contains("AUTH_REVOKED"))
        } finally { missing.close(); revoked.close(); fixture.server.stop() }
    }

    @Test fun revokeClosesOnlyItsClientAndAnotherClientReceivesPlaylistMutation() = runBlocking<Unit> {
        val fixture = CommandFixture()
        val otherToken = fixture.base.registry.issue(RemoteClientInfo("pc2", "Other PC"),
            RemoteAccessLevel.LIBRARY_AND_PLAYLISTS, RemoteClientPermissions()).token
        val port = fixture.server.start("127.0.0.1", 0)
        val a = Probe(port, fixture.base.token)
        val b = Probe(port, otherToken)
        try {
            a.await(RemoteEventTypes.CONNECTION_READY); b.await(RemoteEventTypes.CONNECTION_READY)
            assertEquals(setOf("pc", "pc2"), fixture.server.eventHub!!.connectedClientIds.value)
            val http = OkHttpClient()
            val body = """{"name":"Created by A"}""".toRequestBody("application/json".toMediaType())
            http.newCall(Request.Builder().url("http://127.0.0.1:$port/api/v1/playlists")
                .header("Authorization", "Bearer " + fixture.base.token).post(body).build()).execute().use {
                assertEquals(200, it.code)
            }
            http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll()
            val event = b.await(RemoteEventTypes.PLAYLIST_CHANGED)
            assertEquals(fixture.server.tracker.revision.value, event.revision)
            fixture.base.registry.revoke("pc")
            a.await(RemoteEventTypes.AUTH_REVOKED)
            withTimeout(5_000) { a.closed.await() }
            assertEquals(setOf("pc2"), fixture.server.eventHub!!.connectedClientIds.value)
            assertFalse(b.closed.isCompleted)
            fixture.state.value = fixture.state.value.copy(isPlaying = true)
            b.await(RemoteEventTypes.PLAYBACK_STATE)
            assertFalse(b.messages.any { it.type == RemoteEventTypes.AUTH_REVOKED })
        } finally { a.close(); b.close(); fixture.server.stop() }
    }

    @Test fun permissionChangesInvalidateFirstAndQueuedPayloadsUseCurrentRedaction() = runBlocking<Unit> {
        val fixture = CommandFixture()
        val port = fixture.server.start("127.0.0.1", 0)
        val client = Probe(port, fixture.base.token)
        try {
            client.await(RemoteEventTypes.CONNECTION_READY)
            val before = fixture.server.tracker.revision.value
            fixture.base.sharing.value = fixture.base.sharing.value.copy(sendMetadata = false, playlistAccess = false)
            val changed = client.await(RemoteEventTypes.PERMISSIONS_CHANGED)
            assertTrue(changed.revision!! > before)
            try { fixture.server.tracker.changes(before, 10); fail("Old journal must be invalid") }
            catch (failure: RemoteServerException) { assertEquals(RemoteErrorCode.FULL_RESYNC_REQUIRED, failure.code) }
            fixture.server.tracker.record(RemoteEntityType.PLAYLIST, RemoteChangeOperation.DELETE, "p")
            fixture.state.value = fixture.state.value.copy(isPlaying = true)
            val playback = client.await(RemoteEventTypes.PLAYBACK_STATE)
            val snapshot = RemoteProtocol.json.decodeFromJsonElement<RemotePlaybackSnapshot>(playback.payload)
            assertNull(snapshot.currentSong?.title)
            delay(200)
            assertFalse(client.messages.any { it.type == RemoteEventTypes.PLAYLIST_CHANGED || it.type == RemoteEventTypes.PLAYLIST_DELETED })
        } finally { client.close(); fixture.server.stop() }
    }

    @Test fun ticksRequireConnectedPlayingClientAndLyricsOnlySendLineChanges() = runBlocking<Unit> {
        val fixture = CommandFixture()
        fixture.base.lyricsState.value = Lyrics.Synced(listOf(LyricLine(0, "secret first line"), LyricLine(1_000, "secret second line")))
        fixture.state.value = fixture.state.value.copy(isPlaying = true)
        val port = fixture.server.start("127.0.0.1", 0)
        val hub = fixture.server.eventHub!!
        delay(350)
        assertEquals(0L, hub.positionTickCount)
        fixture.state.value = fixture.state.value.copy(isPlaying = false)
        val client = Probe(port, fixture.base.token)
        try {
            client.await(RemoteEventTypes.CONNECTION_READY)
            delay(350)
            assertEquals(0L, hub.positionTickCount)
            fixture.state.value = fixture.state.value.copy(isPlaying = true)
            val position = client.await(RemoteEventTypes.PLAYBACK_POSITION)
            assertEquals(setOf("positionMs", "durationMs", "bufferedPositionMs", "playing", "buffering", "revision"), position.payload.jsonObject.keys)
            val line = client.await(RemoteEventTypes.LYRICS_CURRENT_LINE)
            assertEquals(0, line.payload.jsonObject.getValue("lineIndex").jsonPrimitive.int)
            delay(350)
            assertEquals(1, client.messages.count { it.type == RemoteEventTypes.LYRICS_CURRENT_LINE })
            fixture.position.value = PlaybackPositionState(positionMs = 1_500)
            withTimeout(2_000) { while (client.messages.count { it.type == RemoteEventTypes.LYRICS_CURRENT_LINE } < 2) delay(10) }
            assertFalse(client.messages.any { it.payload.toString().contains("secret") })
            fixture.state.value = fixture.state.value.copy(isPlaying = false)
            delay(100)
            val ticks = hub.positionTickCount
            delay(350)
            assertEquals(ticks, hub.positionTickCount)
            fixture.server.stop()
            client.await(RemoteEventTypes.SERVER_SHUTDOWN)
        } finally { client.close(); fixture.server.stop() }
    }

    @Test fun boundedOutboxConflatesPositionPreservesOrderAndPrioritizesRevocation() {
        val outbox = HostEventOutbox(4)
        outbox.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYLIST_CHANGED, 1))
        repeat(10_000) { outbox.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_POSITION, it.toLong())) }
        assertEquals(2, outbox.size())
        assertEquals(RemoteEventTypes.PLAYLIST_CHANGED, outbox.take()!!.type)
        assertEquals(9999L, outbox.take()!!.revision)
        repeat(10_000) {
            outbox.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYLIST_CHANGED, it.toLong()))
            assertTrue(outbox.size() <= 4)
        }
        val retained = generateSequence { outbox.take() }.toList()
        assertTrue(retained.any { it.type == RemoteEventTypes.RESYNC_REQUIRED })
        outbox.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYLIST_CHANGED))
        outbox.offer(RemoteEventEnvelope(RemoteEventTypes.AUTH_REVOKED))
        outbox.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_POSITION))
        assertEquals(RemoteEventTypes.AUTH_REVOKED, outbox.take()!!.type)
        assertNull(outbox.take())
    }

    @Test fun invalidHostIdentifiersAre500AndNeverLeak() = testApplication {
        val fixture = RemoteServerFixture()
        fixture.songs = listOf(RemoteSongDto("/private/song.mp3"))
        application { installRemoteHost(fixture.server) }
        val response = client.get("/api/v1/songs") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertTrue(response.bodyAsText().contains("INTERNAL_ERROR"))
        assertFalse(response.bodyAsText().contains("/private/"))
    }
}
