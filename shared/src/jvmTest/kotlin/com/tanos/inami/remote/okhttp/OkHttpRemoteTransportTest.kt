package com.tanos.inami.remote.okhttp

import com.tanos.inami.remote.diagnostics.RemoteLog
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class OkHttpRemoteTransportTest {
    private val server = MockWebServer().apply { start() }
    private val transport = OkHttpRemoteTransport(maxJsonBytes = 1024, timeoutMs = 2000)
    private val target get() = RemoteTarget("127.0.0.1", server.port)
    private val credential = RemoteCredential("phone", "a".repeat(43))
    private val bootstrap = """{"protocolVersion":$INAMI_REMOTE_PROTOCOL_VERSION,"serverVersion":"test","deviceId":"phone","deviceName":"Phone"}"""
    private fun json(body: String, status: Int = 200) =
        MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    private suspend fun connect(listener: WebSocketListener = object : WebSocketListener() {}) {
        server.enqueue(json(bootstrap))
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))
        assertTrue(transport.connect(target, credential) is RemoteResult.Success)
    }

    @After fun cleanup() {
        runBlocking { transport.disconnect() }
        server.shutdown()
    }

    @Test fun bearerIsOnlyInHttpAndWebSocketHeaders() = runBlocking<Unit> {
        connect()
        repeat(2) { index ->
            val request = server.takeRequest(2, TimeUnit.SECONDS)!!
            assertEquals("Bearer ${credential.token}", request.getHeader("Authorization"))
            assertFalse(request.path!!.contains(credential.token))
            assertEquals(if (index == 0) "/api/v1/bootstrap" else "/api/v1/events", request.path)
        }
        server.enqueue(json("""{"playing":true}"""))
        assertTrue(transport.play() is RemoteResult.Success)
        val command = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", command.method)
        assertEquals("/api/v1/player/play", command.path)
        assertEquals("Bearer ${credential.token}", command.getHeader("Authorization"))
    }

    @Test fun conflictAndErrorTextBecomeSafeCodes() = runBlocking<Unit> {
        connect()
        server.enqueue(json("""{"error":{"code":"CONFLICT","message":"Bearer ${credential.token}"}}""", 409))
        val result = transport.moveQueueItem("item-1", 0, 4)
        assertEquals(RemoteErrorCode.CONFLICT, result.failureCode())
        assertEquals(409, (result as RemoteResult.Failure).httpStatus)
        assertFalse(result.toString().contains(credential.token))
        assertTrue(transport.connectionState.value is RemoteConnectionState.Connected)
    }

    @Test fun oneTimedOutRequestDoesNotEndTheConnection() = runBlocking<Unit> {
        connect()
        server.enqueue(json("""{"revision":1,"currentIndex":0,"items":[]}""").setHeadersDelay(3, TimeUnit.SECONDS))
        assertEquals(RemoteErrorCode.HOST_OFFLINE, transport.queue().failureCode())
        assertTrue(transport.connectionState.value is RemoteConnectionState.Connected)
        server.enqueue(json("""{"playing":true}"""))
        assertTrue(transport.play() is RemoteResult.Success)
    }

    @Test fun slowLyricsLookupsGetMoreTimeThanCommands() = runBlocking<Unit> {
        connect()
        server.enqueue(json("""{"songId":"1","kind":"PLAIN","text":"Hello"}""").setHeadersDelay(3, TimeUnit.SECONDS))
        assertTrue(transport.lyrics("1") is RemoteResult.Success)
    }

    @Test fun remoteLogsNameRoutesAndCodesButNeverSecrets() = runBlocking<Unit> {
        val lines = java.util.Collections.synchronizedList(mutableListOf<String>())
        RemoteLog.install { lines += it }
        try {
            connect()
            server.enqueue(json("""{"error":{"code":"NOT_FOUND","message":"Bearer ${credential.token}"}}""", 404))
            transport.lyrics("private-song-title")
            server.enqueue(json("""{"error":{"code":"AUTH_REVOKED","message":"revoked"}}""", 403))
            transport.queue()
        } finally { RemoteLog.install(null) }
        val text = lines.joinToString("\n")
        assertTrue(text, text.contains("remote transport-connected device=phone host=127.0.0.1 port=${server.port}"))
        assertTrue(text, text.contains("remote http GET /api/v1/lyrics/{id} status=404 code=NOT_FOUND"))
        assertTrue(text, text.contains("remote transport-lost device=phone host=127.0.0.1 port=${server.port} code=AUTH_REVOKED"))
        assertFalse(text, text.contains(credential.token))
        assertFalse(text, text.contains("private-song-title"))
    }

    @Test fun bareHttpFailuresKeepTheirProtocolMeaning() = runBlocking<Unit> {
        connect()
        for ((status, code) in listOf(400 to RemoteErrorCode.INVALID_REQUEST,
            413 to RemoteErrorCode.INVALID_REQUEST, 426 to RemoteErrorCode.PROTOCOL_UNSUPPORTED)) {
            server.enqueue(MockResponse().setResponseCode(status))
            assertEquals(code, transport.queue().failureCode())
            server.enqueue(json("""{"error":{"code":"FUTURE_UNKNOWN"}}""", status))
            assertEquals(code, transport.queue().failureCode())
        }
    }

    @Test fun revokedUpgradeIsReportedAsRevoked() = runBlocking<Unit> {
        server.enqueue(json(bootstrap))
        server.enqueue(json("""{"error":{"code":"AUTH_REVOKED","message":"revoked"}}""", 403))
        assertEquals(RemoteErrorCode.AUTH_REVOKED, transport.connect(target, credential).failureCode())
        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.AUTH_REVOKED), transport.connectionState.value)
        assertEquals(RemoteErrorCode.AUTH_REVOKED, transport.play().failureCode())
        assertEquals(2, server.requestCount)
    }

    @Test fun subsequentBootstrapRejectsAChangedDeviceIdentity() = runBlocking<Unit> {
        connect()
        server.enqueue(json(bootstrap.replace("phone", "other-device")))
        assertEquals(RemoteErrorCode.IDENTITY_MISMATCH, transport.bootstrap().failureCode())
        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.IDENTITY_MISMATCH), transport.connectionState.value)
        assertEquals(RemoteErrorCode.IDENTITY_MISMATCH, transport.play().failureCode())
        assertEquals(3, server.requestCount)
    }

    @Test fun malformedAndOversizedResponsesFailSafely() = runBlocking<Unit> {
        connect()
        server.enqueue(json("{not-json"))
        assertEquals(RemoteErrorCode.INVALID_REQUEST, transport.queue().failureCode())
        server.enqueue(json("x".repeat(2048)))
        assertEquals(RemoteErrorCode.INVALID_REQUEST, transport.queue().failureCode())
        server.enqueue(MockResponse().setChunkedBody("x".repeat(2048), 100))
        assertEquals(RemoteErrorCode.INVALID_REQUEST, transport.queue().failureCode())
        assertTrue(transport.connectionState.value is RemoteConnectionState.Connected)
    }

    @Test fun incompatibleAndWrongDeviceHostsAreRejected() = runBlocking<Unit> {
        server.enqueue(json("""{"protocolVersion":99}"""))
        val newer = transport.connect(target, credential) as RemoteResult.Failure
        assertEquals(RemoteErrorCode.PROTOCOL_UNSUPPORTED, newer.code)
        assertEquals(RemoteProtocolCompatibility.ClientTooOld, newer.compatibility)
        server.enqueue(json(bootstrap.replace("phone", "other-device")))
        assertEquals(RemoteErrorCode.IDENTITY_MISMATCH, transport.connect(target, credential).failureCode())
        assertEquals(2, server.requestCount)
    }

    @Test fun versionRefusalsSayWhichDeviceIsOlder() = runBlocking<Unit> {
        server.enqueue(json("""{"protocolVersion":1}"""))
        assertEquals(RemoteProtocolCompatibility.HostTooOld,
            (transport.connect(target, credential) as RemoteResult.Failure).compatibility)
        server.enqueue(MockResponse().setResponseCode(404))
        val beforeIdentity = transport.identify(target, "phone", null) as RemoteResult.Failure
        assertEquals(RemoteErrorCode.PROTOCOL_UNSUPPORTED, beforeIdentity.code)
        assertEquals(RemoteProtocolCompatibility.HostTooOld, beforeIdentity.compatibility)
        server.enqueue(MockResponse().setResponseCode(426))
        val refused = transport.pollPairing(target, "req", "b".repeat(43)) as RemoteResult.Failure
        assertEquals(RemoteProtocolCompatibility.ClientTooOld, refused.compatibility)
        server.enqueue(json("""{"error":{"code":"RATE_LIMITED"}}""", 429))
        assertEquals(RemoteErrorCode.RATE_LIMITED, transport.pollPairing(target, "req", "b".repeat(43)).failureCode())
        server.enqueue(MockResponse().setResponseCode(429))
        assertEquals(RemoteErrorCode.RATE_LIMITED, transport.pollPairing(target, "req", "b".repeat(43)).failureCode())
    }

    @Test fun unknownEventsAreForwardCompatibleAndRevocationStopsCommands() = runBlocking<Unit> {
        val firstListener = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(2000) { transport.events.first() } }
        val secondListener = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(2000) { transport.events.first() } }
        connect(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"type":"future.event","payload":{"new":true}}""")
            }
        })
        assertEquals("future.event", firstListener.await().type)
        assertEquals("future.event", secondListener.await().type)
        server.enqueue(json("""{"error":{"code":"AUTH_REVOKED","message":"revoked"}}""", 403))
        assertEquals(RemoteErrorCode.AUTH_REVOKED, transport.queue().failureCode())
        assertEquals(RemoteErrorCode.AUTH_REVOKED, transport.play().failureCode())
        assertEquals(3, server.requestCount)
        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.AUTH_REVOKED), transport.connectionState.value)
    }

    @Test fun aHostShutdownEventMeansTheHostStoppedSharing() = runBlocking<Unit> {
        connect(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"type":"server.shutdown"}""")
            }
        })
        withTimeout(2000) { while (transport.connectionState.value is RemoteConnectionState.Connected) delay(10) }
        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.HOST_STOPPED), transport.connectionState.value)
    }

    @Test fun refusedConnectionBecomesOffline() = runBlocking<Unit> {
        val stopped = MockWebServer()
        stopped.start()
        val deadTarget = RemoteTarget("127.0.0.1", stopped.port)
        stopped.shutdown()
        assertEquals(RemoteErrorCode.HOST_OFFLINE, transport.connect(deadTarget, credential).failureCode())
        assertEquals(RemoteErrorCode.HOST_OFFLINE, transport.play().failureCode())
    }

    @Test fun publicPairingCarriesSecretOnlyInBody() = runBlocking<Unit> {
        server.enqueue(json("""{"requestId":"req","code":"123456","expiresAtEpochMs":999}"""))
        val secret = "b".repeat(43)
        assertTrue(transport.startPairing(target, RemotePairingRequest(RemoteClientInfo("pc", "PC"), clientSecret = secret)) is RemoteResult.Success)
        val start = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertNull(start.getHeader("Authorization"))
        assertFalse(start.path!!.contains(secret))
        assertTrue(start.body.readUtf8().contains(secret))
        server.enqueue(json("""{"requestId":"req","status":"PENDING"}"""))
        transport.pollPairing(target, "req", secret)
        val poll = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/pairing/req/status", poll.path)
        assertTrue(poll.body.readUtf8().contains(secret))
    }

    @Test fun redirectsNeverForwardCredentials() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/leak")))
        assertEquals(RemoteErrorCode.INTERNAL_ERROR, transport.connect(target, credential).failureCode())
        assertEquals(1, server.requestCount)
    }

    @Test fun artworkUsesEtagAndNoLocalLocation() = runBlocking<Unit> {
        connect()
        repeat(2) { server.takeRequest(2, TimeUnit.SECONDS) }
        server.enqueue(MockResponse().setResponseCode(304))
        assertEquals(RemoteArtworkResponse.NotModified,
            transport.artwork(RemoteArtworkRef("song", "42", "r1"), 160, "r1").getOrNull())
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/artwork/song/42?size=small", request.path)
        assertEquals("r1", request.getHeader("If-None-Match"))
    }

    @Test fun hostInfoAndFileActionsUseTheirRoutes() = runBlocking<Unit> {
        connect()
        repeat(2) { server.takeRequest(2, TimeUnit.SECONDS) }
        server.enqueue(json("""{"protocolVersion":$INAMI_REMOTE_PROTOCOL_VERSION,"serverVersion":"9","libraryRevision":4,""" +
            """"connectedDevices":1,"activeTransfers":0,"audioSessions":0,"lastErrorCode":"INTERNAL_ERROR","lastErrorAtMs":5}"""))
        assertEquals(RemoteErrorCode.INTERNAL_ERROR, transport.diagnostics().getOrNull()!!.lastErrorCode)
        assertEquals("/api/v1/diagnostics", server.takeRequest(2, TimeUnit.SECONDS)!!.path)

        server.enqueue(json("""[{"name":"YouTube","kind":"STREAMING","enabled":true}]"""))
        assertEquals(listOf(RemoteProviderDto("YouTube", RemoteProviderKind.STREAMING, true)), transport.providers().getOrNull())
        assertEquals("/api/v1/providers", server.takeRequest(2, TimeUnit.SECONDS)!!.path)

        server.enqueue(json("""{"songIds":["1"]}"""))
        assertEquals(listOf("1"), transport.recycleSongs(listOf("1", "2")).getOrNull())
        val recycle = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST" to "/api/v1/songs/recycle", recycle.method to recycle.path)
        assertEquals("""{"songIds":["1","2"]}""", recycle.body.readUtf8())

        server.enqueue(json("""{"songIds":[]}"""))
        assertEquals(emptyList<String>(), transport.restoreSongs(listOf("1")).getOrNull())
        assertEquals("/api/v1/songs/restore", server.takeRequest(2, TimeUnit.SECONDS)!!.path)
    }

    @Test fun songInfoEditsAndHostDownloadsUseTheirRoutes() = runBlocking<Unit> {
        connect()
        repeat(2) { server.takeRequest(2, TimeUnit.SECONDS) }
        server.enqueue(json("""{"outcome":"SOMETHING_NEW"}"""))
        // A newer host's unknown outcome reads as a failure, never as saved.
        assertEquals(RemoteMetadataEditOutcome.FAILED,
            transport.editSongMetadata("a/b", RemoteMetadataEditRequest(title = "New")).getOrNull()!!.outcome)
        val edit = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("PATCH" to "/api/v1/songs/a%2Fb/metadata", edit.method to edit.path)
        assertEquals("""{"title":"New"}""", edit.body.readUtf8())

        server.enqueue(json("""{"items":[{"id":"d1","title":"Song","status":"RUNNING","progress":0.5}]}"""))
        assertEquals(0.5f, transport.downloads().getOrNull()!!.items.single().progress)
        assertEquals("/api/v1/downloads", server.takeRequest(2, TimeUnit.SECONDS)!!.path)

        server.enqueue(json("""{"songIds":[],"destinationMissing":true}"""))
        assertTrue(transport.startDownloads(listOf("1")).getOrNull()!!.destinationMissing)
        val start = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST" to "/api/v1/downloads", start.method to start.path)
    }

    @Test fun cancellationCancelsHttpWithoutClosingSession() = runBlocking<Unit> {
        connect()
        repeat(2) { server.takeRequest(2, TimeUnit.SECONDS) }
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val pending = async(Dispatchers.Default) { transport.bootstrap() }
        withContext(Dispatchers.IO) { assertNotNull(server.takeRequest(2, TimeUnit.SECONDS)) }
        pending.cancelAndJoin()
        assertTrue(pending.isCancelled)
        assertTrue(transport.connectionState.value is RemoteConnectionState.Connected)
    }

    @Test fun invalidCommandsAndDisconnectedMutationsDoNotHitNetwork() = runBlocking<Unit> {
        assertEquals(RemoteErrorCode.AUTH_REQUIRED, transport.play().failureCode())
        assertEquals(RemoteErrorCode.INVALID_REQUEST, transport.seek(-1).failureCode())
        assertEquals(RemoteErrorCode.INVALID_REQUEST, transport.addToQueue(emptyList(), 0).failureCode())
        assertEquals(0, server.requestCount)
    }
}
