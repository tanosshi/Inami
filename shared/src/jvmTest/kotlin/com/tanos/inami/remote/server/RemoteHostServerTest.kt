package com.tanos.inami.remote.server

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.transport.*
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.session.RemoteTarget
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.net.InetSocketAddress
import java.net.Socket
import com.tanos.inami.remote.host.RemoteHostChange
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.async

class RemoteHostServerTest {
    @Test fun revokedClientCannotReceiveASuspendedCollectionRead() = testApplication {
        val fixture = RemoteServerFixture()
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fixture.beforeSongs = { entered.complete(Unit); release.await() }
        application { installRemoteHost(fixture.server) }
        kotlinx.coroutines.coroutineScope {
            val response = async {
                client.get("/api/v1/songs") { bearerAuth(fixture.token) }
            }
            entered.await()
            fixture.registry.revoke("pc")
            release.complete(Unit)
            assertEquals(HttpStatusCode.Forbidden, response.await().status)
        }
    }

    @Test fun sharingDowngradeRedactsASuspendedCollectionRead() = testApplication {
        val fixture = RemoteServerFixture()
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fixture.beforeSongs = { entered.complete(Unit); release.await() }
        application { installRemoteHost(fixture.server) }
        kotlinx.coroutines.coroutineScope {
            val response = async {
                client.get("/api/v1/songs") { bearerAuth(fixture.token) }
            }
            entered.await()
            fixture.sharing.value = fixture.sharing.value.copy(sendMetadata = false, allowLookupIdentity = false)
            release.complete(Unit)
            val result = response.await()
            // Either the invalidated snapshot is retried, or its payload uses the narrowed grant.
            assertTrue(result.status == HttpStatusCode.Gone || result.status == HttpStatusCode.OK)
            assertFalse(result.bodyAsText().contains("Private title"))
        }
    }

    @Test fun authPermissionAndRevocationAreEnforced() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/bootstrap").status)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/bootstrap") { bearerAuth(fixture.token) }.status)
        fixture.registry.changeAccess("pc", RemoteAccessLevel.PLAYBACK_ONLY, RemoteClientPermissions())
        val denied = client.get("/api/v1/songs") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.Forbidden, denied.status)
        assertTrue(denied.bodyAsText().contains("PERMISSION_DENIED"))
        fixture.registry.revoke("pc")
        val revoked = client.get("/api/v1/bootstrap") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.Forbidden, revoked.status)
        assertTrue(revoked.bodyAsText().contains("AUTH_REVOKED"))
    }

    @Test fun bootstrapAndCollectionWireRespectPrivacy() = testApplication {
        val fixture = RemoteServerFixture()
        fixture.sharing.value = RemoteSharingSettings(sendMetadata = false, allowLookupIdentity = false,
            sendListeningHistory = false, sendPlayStatistics = false)
        application { installRemoteHost(fixture.server) }
        val response = client.get("/api/v1/bootstrap") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.OK, response.status)
        val wire = response.bodyAsText()
        val keys = RemoteProtocol.json.parseToJsonElement(wire).jsonObject.keys
        assertFalse(keys.any { it in setOf("songs", "albums", "artists", "playlists", "history") })
        assertFalse(wire.contains("Private title"))
        assertFalse(wire.contains("/storage/"))
        assertFalse(wire.contains("playCount"))
        val pageResponse = client.get("/api/v1/songs?limit=1") { bearerAuth(fixture.token) }
        val page = RemoteProtocol.json.decodeFromString<RemotePage<RemoteSongDto>>(pageResponse.bodyAsText())
        assertEquals(1, page.items.size)
        assertNull(page.items.single().title)
        assertNull(page.items.single().playCount)
        assertNull(page.items.single().lastPlayedMs)
        assertNull(page.items.single().lookupIdentity)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/history") { bearerAuth(fixture.token) }.status)
    }

    @Test fun staleSnapshotsAndJournalPositionsRequireFullResync() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        val response = client.get("/api/v1/songs?limit=1") { bearerAuth(fixture.token) }
        val first = RemoteProtocol.json.decodeFromString<RemotePage<RemoteSongDto>>(response.bodyAsText())
        fixture.tracker.invalidate()
        val stale = client.get("/api/v1/songs?limit=1&cursor=1&snapshotRevision=${first.snapshotRevision}") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.Gone, stale.status)
        assertTrue(stale.bodyAsText().contains("FULL_RESYNC_REQUIRED"))
        assertEquals(HttpStatusCode.Gone, client.get("/api/v1/sync/changes?after=0") { bearerAuth(fixture.token) }.status)
    }

    @Test fun invalidOversizeAndInternalErrorsNeverExposeDetails() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        val oversized = client.post("/api/v1/pairing") {
            contentType(ContentType.Application.Json)
            setBody("x".repeat(2048))
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, oversized.status)
        assertTrue(oversized.bodyAsText().contains("INVALID_REQUEST"))
        val malformed = client.post("/api/v1/pairing") { contentType(ContentType.Application.Json); setBody("{") }
        assertEquals(HttpStatusCode.BadRequest, malformed.status)
        fixture.throwSongs = true
        val failed = client.get("/api/v1/songs") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.InternalServerError, failed.status)
        val wire = failed.bodyAsText()
        assertFalse(wire.contains("/storage"))
        assertFalse(wire.contains("java.lang"))
        assertFalse(wire.contains("StackTrace"))
    }

    @Test fun pairingNeverApprovesWithoutLocalDecision() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        val request = RemotePairingRequest(RemoteClientInfo("new", "New PC"), clientSecret = "b".repeat(43))
        val response = client.post("/api/v1/pairing") {
            contentType(ContentType.Application.Json)
            setBody(RemoteProtocol.json.encodeToString(RemotePairingRequest.serializer(), request))
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val challenge = RemoteProtocol.json.decodeFromString<RemotePairingChallenge>(response.bodyAsText())
        val pending = client.post("/api/v1/pairing/${challenge.requestId}/status") {
            contentType(ContentType.Application.Json)
            setBody("""{"clientSecret":"${request.clientSecret}"}""")
        }
        val result = RemoteProtocol.json.decodeFromString<RemotePairingResult>(pending.bodyAsText())
        assertEquals(RemotePairingStatus.PENDING, result.status)
        assertNull(result.token)
    }

    @Test fun hostProvesItsPinnedIdentityBeforeAnyTokenIsSent() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        val transport = OkHttpRemoteTransport(timeoutMs = 3000)
        val port = fixture.server.start("127.0.0.1", 0)
        try {
            val target = RemoteTarget("127.0.0.1", port)
            val key = fixture.server.hostKey.publicKey
            assertEquals(key, transport.identify(target, "phone", null).getOrNull())
            assertEquals(key, transport.identify(target, "phone", key).getOrNull())
            val otherKey = com.tanos.inami.remote.auth.RemoteHostKey.generate().publicKey
            assertEquals(RemoteErrorCode.IDENTITY_MISMATCH, (transport.identify(target, "phone", otherKey) as RemoteResult.Failure).code)
            assertEquals(RemoteErrorCode.IDENTITY_MISMATCH, (transport.identify(target, "other-phone", null) as RemoteResult.Failure).code)
            // Identity is public and never needs, or accepts as proof, a client credential.
            assertEquals(RemoteConnectionState.Disconnected, transport.connectionState.value)
        } finally {
            transport.disconnect()
            fixture.server.stop()
        }
    }

    @Test fun identityRejectsMalformedChallengesAndApprovedPairingCarriesTheKey() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/identity").status)
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/identity?challenge=short").status)
        val request = RemotePairingRequest(RemoteClientInfo("new", "New PC"), clientSecret = "c".repeat(43))
        val challenge = RemoteProtocol.json.decodeFromString<RemotePairingChallenge>(client.post("/api/v1/pairing") {
            contentType(ContentType.Application.Json)
            setBody(RemoteProtocol.json.encodeToString(RemotePairingRequest.serializer(), request))
        }.bodyAsText())
        assertTrue(fixture.server.pairing.approve(challenge.requestId, challenge.code,
            com.tanos.inami.model.RemoteAccessLevel.PLAYBACK_ONLY, RemoteClientPermissions()))
        val approved = RemoteProtocol.json.decodeFromString<RemotePairingResult>(
            client.post("/api/v1/pairing/${challenge.requestId}/status") {
                contentType(ContentType.Application.Json)
                setBody("""{"clientSecret":"${request.clientSecret}"}""")
            }.bodyAsText())
        assertEquals(fixture.server.hostKey.publicKey, approved.device?.identityKey)
    }

    @Test fun realCioLifecycleAndOkHttpBootstrapWorkTogether() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        val transport = OkHttpRemoteTransport(timeoutMs = 3000)
        assertNull(fixture.server.boundPort)
        val port = fixture.server.start("127.0.0.1", 0)
        try {
            val result = transport.connect(RemoteTarget("127.0.0.1", port), RemoteCredential("phone", fixture.token))
            assertTrue("Expected connected bootstrap, got $result", result is RemoteResult.Success)
            assertEquals("phone", result.getOrNull()!!.deviceId)
        } finally {
            transport.disconnect()
            fixture.server.stop()
        }
        assertNull(fixture.server.boundPort)
        val connected = try {
            Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 500) }
            true
        } catch (_: Exception) { false }
        assertFalse("Stopped host must release its listener", connected)
        val beforeRestart = fixture.tracker.revision.value
        fixture.server.start("127.0.0.1", 0)
        try {
            assertTrue(fixture.tracker.revision.value > beforeRestart)
            try { fixture.tracker.changes(beforeRestart, 10); fail("Restart requires a fresh snapshot") }
            catch (failure: RemoteServerException) { assertEquals(RemoteErrorCode.FULL_RESYNC_REQUIRED, failure.code) }
        } finally { fixture.server.stop() }
    }

    @Test fun anOwnerRunJournalKeepsClientCursorsAcrossListenerRestarts() = runBlocking<Unit> {
        val fixture = RemoteServerFixture(continuousJournal = true)
        val journal = launch(Dispatchers.Default) { fixture.server.followChanges() }
        try {
            fixture.server.start("127.0.0.1", 0)
            fixture.server.stop()
            val cursor = fixture.tracker.revision.value
            withTimeout(2000) {
                while (fixture.changes.subscriptionCount.value == 0) yield()
                fixture.changes.emit(RemoteHostChange.Deleted(RemoteEntityType.SONG, setOf("7")))
                while (fixture.tracker.revision.value == cursor) yield()
            }
            fixture.server.start("127.0.0.1", 0)
            try {
                val missed = fixture.tracker.changes(cursor, 10).changes.single()
                assertEquals(RemoteChangeOperation.DELETE, missed.operation)
                assertEquals("7", missed.id)
            } finally { fixture.server.stop() }
        } finally { journal.cancelAndJoin() }
    }

    @Test fun hostLogsRefusedRoutesWithoutIdsOrTokens() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        val lines = java.util.Collections.synchronizedList(mutableListOf<String>())
        com.tanos.inami.remote.diagnostics.RemoteLog.install { lines += it }
        try {
            client.get("/api/v1/playlists/private-playlist/items") { bearerAuth("x".repeat(43)) }
        } finally { com.tanos.inami.remote.diagnostics.RemoteLog.install(null) }
        val text = lines.joinToString("\n")
        assertTrue(text, text.contains("remote host http GET /api/v1/playlists/{id}/items status=403 code=AUTH_DENIED"))
        assertFalse(text, text.contains("private-playlist"))
        assertFalse(text, text.contains("x".repeat(43)))
    }

    @Test fun changeJournalIsBoundedAndPagesNeverSkipEntries() {
        val tracker = RemoteChangeTracker(10, 2)
        repeat(3) { tracker.record(RemoteEntityType.SONG, RemoteChangeOperation.DELETE, it.toString()) }
        try { tracker.changes(10, 1); fail("Expected full resync") }
        catch (failure: RemoteServerException) { assertEquals(RemoteErrorCode.FULL_RESYNC_REQUIRED, failure.code) }
        val first = tracker.changes(11, 1)
        assertEquals(12L, first.toRevision)
        assertNotNull(first.nextCursor)
        val rest = tracker.changes(first.toRevision, 1)
        assertEquals(13L, rest.toRevision)
        assertEquals("2", rest.changes.single().id)
        assertNull(rest.nextCursor)
    }

    @Test fun smallCollectionChangesPreserveJournalAndQueueIsIndependent() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        val server = fixture.server
        val queue = server.queueRevision.value
        val playback = server.playbackRevision.value
        val markerEntities = listOf(RemoteEntityType.FAVORITE, RemoteEntityType.HISTORY,
            RemoteEntityType.STATS, RemoteEntityType.PLAYLIST_ITEM, RemoteEntityType.LYRICS,
            RemoteEntityType.ARTWORK, RemoteEntityType.PLAYLIST)
        for (entity in markerEntities) {
            val before = fixture.tracker.revision.value
            server.record(com.tanos.inami.remote.host.RemoteHostChange.Invalidated(entity))
            val marker = fixture.tracker.changes(before, 10).changes.single()
            assertEquals(entity, marker.entity)
            assertEquals("*", marker.id)
            assertNull(marker.payload)
        }
        assertEquals(queue, server.revisions().queue)
        assertEquals(playback, server.playbackSnapshot().revision)
        val library = fixture.tracker.revision.value
        server.advanceQueueRevision()
        assertEquals(queue + 1, server.playbackSnapshot().queueRevision)
        assertEquals(playback + 1, server.playbackSnapshot().revision)
        assertEquals(library, fixture.tracker.revision.value)
        server.advancePlaybackRevision()
        assertEquals(queue + 1, server.queueRevision.value)
        assertEquals(playback + 2, server.playbackRevision.value)
    }

    @Test fun payloadlessMarkersReachAuthorizedWireAndRemainScoped() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        client.get("/api/v1/bootstrap") { bearerAuth(fixture.token) }
        val before = fixture.tracker.revision.value
        fixture.server.record(com.tanos.inami.remote.host.RemoteHostChange.Upserted(
            RemoteEntityType.HISTORY, setOf("history-1")))
        val response = client.get("/api/v1/sync/changes?after=$before") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.OK, response.status)
        val delta = RemoteProtocol.json.decodeFromString<RemoteChanges>(response.bodyAsText())
        assertEquals(RemoteEntityType.HISTORY, delta.changes.single().entity)
        assertNull(delta.changes.single().payload)
        fixture.sharing.value = fixture.sharing.value.copy(sendListeningHistory = false)
        val access = fixture.server.access(fixture.registry.authenticate(fixture.token))
        assertNull(fixture.server.redactChange(delta.changes.single(), access))
    }

    @Test fun networkPolicyAllowsLanAndRejectsPublicAddresses() {
        assertTrue(RemoteHostServer.isLanAddress("127.0.0.1"))
        assertTrue(RemoteHostServer.isLanAddress("192.168.1.1"))
        assertTrue(RemoteHostServer.isLanAddress("fd00::1"))
        assertFalse(RemoteHostServer.isLanAddress("8.8.8.8"))
        assertFalse(RemoteHostServer.isLanAddress("0.0.0.0"))
    }
}
