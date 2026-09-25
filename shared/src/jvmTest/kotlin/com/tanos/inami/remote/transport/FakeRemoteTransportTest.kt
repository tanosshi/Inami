package com.tanos.inami.remote.transport

import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.protocol.INAMI_REMOTE_PROTOCOL_VERSION
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteChangeOperation
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemoteLyricsKind
import com.tanos.inami.remote.protocol.RemotePairingRequest
import com.tanos.inami.remote.protocol.RemotePairingStatus
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeRemoteTransportTest {
    private val target = RemoteTarget("192.168.1.82", 3001)
    private val host = FakeRemoteHost()
    private val transport = FakeRemoteTransport(host)

    private fun <T> RemoteResult<T>.value(): T =
        (this as? RemoteResult.Success)?.value ?: throw AssertionError("Expected success but was $this")

    private suspend fun connect(credential: RemoteCredential = host.issueCredential()): RemoteBootstrap =
        transport.connect(target, credential).value()

    private fun pairingRequest(secret: String) = RemotePairingRequest(
        client = RemoteClientInfo("desktop-1", "Inami — Windows PC", platform = RemotePlatform.WINDOWS),
        clientSecret = secret,
    )

    @Test
    fun pairingIssuesATokenOnlyOnceAfterHostApproval() = runBlocking<Unit> {
        val secret = "a".repeat(43)
        val challenge = transport.startPairing(target, pairingRequest(secret)).value()
        assertEquals(6, challenge.code.length)
        assertEquals(RemotePairingStatus.PENDING, transport.pollPairing(target, challenge.requestId, secret).value().status)
        assertEquals(RemoteErrorCode.AUTH_DENIED, transport.pollPairing(target, challenge.requestId, "wrong").failureCode())

        host.approvePairing(challenge.requestId)
        val approved = transport.pollPairing(target, challenge.requestId, secret).value()
        assertEquals(RemotePairingStatus.APPROVED, approved.status)
        assertEquals(RemoteErrorCode.NOT_FOUND, transport.pollPairing(target, challenge.requestId, secret).failureCode())

        connect(RemoteCredential(approved.device!!.id, approved.token!!))
        assertEquals(RemoteConnectionState.Connected(target), transport.connectionState.value)
    }

    @Test
    fun deniedPairingIssuesNoToken() = runBlocking<Unit> {
        val secret = "b".repeat(43)
        val challenge = transport.startPairing(target, pairingRequest(secret)).value()
        host.denyPairing(challenge.requestId)
        val result = transport.pollPairing(target, challenge.requestId, secret).value()
        assertEquals(RemotePairingStatus.DENIED, result.status)
        assertNull(result.token)
    }

    @Test
    fun callsBeforeConnectingNeverReachTheHost() = runBlocking<Unit> {
        assertEquals(RemoteErrorCode.AUTH_REQUIRED, transport.songs(RemotePageRequest()).failureCode())
        assertEquals(RemoteErrorCode.AUTH_REQUIRED, transport.play().failureCode())
        assertTrue(host.requestLog.isEmpty())
        assertEquals(RemoteConnectionState.Disconnected, transport.connectionState.value)
    }

    @Test
    fun bootstrapIsLightweightAndOpensLiveEvents() = runBlocking<Unit> {
        val bootstrap = connect()
        assertEquals(host.device.id, bootstrap.deviceId)
        assertEquals(host.libraryRevision, bootstrap.revisions.library)
        val keys = RemoteProtocol.json.parseToJsonElement(
            RemoteProtocol.json.encodeToString(RemoteBootstrap.serializer(), bootstrap),
        ).jsonObject.keys
        assertFalse(keys.any { it in setOf("songs", "albums", "artists", "playlists", "history", "queue") })
        assertEquals(RemoteConnectionState.Connected(target), transport.connectionState.value)
        assertEquals(RemoteEventTypes.CONNECTION_READY, transport.receivedEvents.first().type)
    }

    @Test
    fun pagedSnapshotStaysPinnedWhileTheLibraryChangesThenDeltaCatchesUp() = runBlocking<Unit> {
        val pinned = connect().revisions.library
        val collected = mutableListOf<RemoteSongDto>()
        var request = RemotePageRequest(limit = 250)
        var mutated = false
        while (true) {
            val page = transport.songs(request).value()
            assertEquals(pinned, page.snapshotRevision)
            collected += page.items
            if (!mutated) {
                host.upsertSong(host.song(songId(5))!!.copy(title = "Edited"))
                host.deleteSong(songId(6))
                mutated = true
            }
            val cursor = page.nextCursor ?: break
            request = RemotePageRequest(cursor = cursor, limit = 250, snapshotRevision = page.snapshotRevision)
        }

        assertEquals((0 until 1_000).map { songId(it) }, collected.map { it.id })
        assertEquals("Song 5", collected[5].title)
        assertTrue(transport.receivedEvents.any { it.type == RemoteEventTypes.LIBRARY_REVISION })

        val changes = transport.changes(pinned).value()
        assertEquals(pinned + 2, changes.toRevision)
        assertEquals(listOf(RemoteChangeOperation.UPSERT, RemoteChangeOperation.DELETE), changes.changes.map { it.operation })
        assertEquals(songId(6), changes.changes[1].id)

        val fresh = transport.songs(RemotePageRequest(limit = 10)).value()
        assertEquals(pinned + 2, fresh.snapshotRevision)
        assertEquals(999L, fresh.total)
    }

    @Test
    fun unavailableSnapshotsAndStaleCursorsRequireAFullResync() = runBlocking<Unit> {
        val pinned = connect().revisions.library
        transport.songs(RemotePageRequest(limit = 10)).value()
        host.upsertSong(host.song(songId(1))!!.copy(title = "Changed"))
        host.dropPinnedSnapshots()

        assertEquals(
            RemoteErrorCode.FULL_RESYNC_REQUIRED,
            transport.songs(RemotePageRequest(cursor = "10", limit = 10, snapshotRevision = pinned)).failureCode(),
        )
        assertEquals(RemoteErrorCode.FULL_RESYNC_REQUIRED, transport.changes(afterRevision = 999).failureCode())
    }

    @Test
    fun trimmedJournalForcesFullResyncAndLargeDeltasArePaged() = runBlocking<Unit> {
        val smallJournalHost = FakeRemoteHost(journalCapacity = 2)
        val smallTransport = FakeRemoteTransport(smallJournalHost)
        val initial = smallTransport.connect(target, smallJournalHost.issueCredential()).value().revisions.library
        repeat(3) { index ->
            smallJournalHost.upsertSong(smallJournalHost.song(songId(index))!!.copy(title = "Edit $index"))
        }

        assertEquals(RemoteErrorCode.FULL_RESYNC_REQUIRED, smallTransport.changes(initial).failureCode())
        val partial = smallTransport.changes(initial + 1, limit = 1).value()
        assertEquals(initial + 2, partial.toRevision)
        assertEquals("${initial + 2}", partial.nextCursor)
        val rest = smallTransport.changes(partial.toRevision).value()
        assertEquals(initial + 3, rest.toRevision)
        assertNull(rest.nextCursor)
    }

    @Test
    fun staleQueueRevisionConflictsInsteadOfApplyingBlindly() = runBlocking<Unit> {
        connect()
        val queue = transport.queue().value()
        val moving = queue.items[3].itemId

        val stale = transport.moveQueueItem(moving, 0, queue.revision - 1)
        assertEquals(RemoteResult.Failure(RemoteErrorCode.CONFLICT, httpStatus = 409), stale)

        val moved = transport.moveQueueItem(moving, 0, queue.revision).value()
        assertEquals(queue.revision + 1, moved.revision)
        assertEquals(moving, moved.items.first().itemId)
        assertEquals(RemoteErrorCode.CONFLICT, transport.moveQueueItem(moving, 2, queue.revision).failureCode())
        assertTrue(transport.receivedEvents.any { it.type == RemoteEventTypes.QUEUE_CHANGED })
    }

    @Test
    fun playlistMutationsUseStableItemIdsAndRevisions() = runBlocking<Unit> {
        connect()
        val playlistId = RemoteFixtureLibrary.DUPLICATE_PLAYLIST_ID
        val items = transport.playlistItems(playlistId, RemotePageRequest()).value().items
        assertEquals(3, items.map { it.itemId }.toSet().size)

        val moved = transport.movePlaylistItem(playlistId, items[2].itemId, 0, expectedRevision = 1).value()
        assertEquals(2L, moved.playlist.revision)
        assertEquals(RemoteErrorCode.CONFLICT, transport.movePlaylistItem(playlistId, items[2].itemId, 1, 1).failureCode())

        val added = transport.addPlaylistItems(playlistId, listOf(songId(0)), expectedRevision = 2).value()
        assertEquals(1, added.addedItems.size)
        assertEquals(4, added.playlist.songCount)
        assertTrue(added.addedItems.single().itemId !in items.map { it.itemId })

        val reordered = transport.playlistItems(playlistId, RemotePageRequest()).value().items
        assertEquals(listOf(items[2].itemId, items[0].itemId, items[1].itemId), reordered.take(3).map { it.itemId })
        assertEquals(listOf(0, 1, 2, 3), reordered.map { it.position })
    }

    @Test
    fun playbackCommandsRunOnTheHost() = runBlocking<Unit> {
        connect()
        assertTrue(transport.play().value().playing)
        assertEquals(30_000L, transport.seek(30_000).value().positionMs)
        val before = transport.playback().value().currentQueueItemId
        assertNotEquals(before, transport.next().value().currentQueueItemId)

        val replaced = transport.playItem(RemotePlayItemRequest(songIds = listOf(songId(20), songId(21)), startIndex = 1)).value()
        assertEquals(songId(21), replaced.currentMediaId)
        assertEquals(2, transport.queue().value().items.size)
        assertTrue(host.requestLog.containsAll(listOf("play", "seek", "next", "playItem")))
        assertTrue(transport.receivedEvents.any { it.type == RemoteEventTypes.PLAYBACK_STATE })
    }

    @Test
    fun revocationDropsTheConnectionAndRejectsTheCredential() = runBlocking<Unit> {
        val credential = host.issueCredential()
        connect(credential)
        host.revoke(credential)

        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.AUTH_REVOKED), transport.connectionState.value)
        assertTrue(transport.receivedEvents.any { it.type == RemoteEventTypes.AUTH_REVOKED })
        assertEquals(RemoteErrorCode.AUTH_REVOKED, transport.songs(RemotePageRequest()).failureCode())
        assertEquals(RemoteErrorCode.AUTH_REVOKED, transport.connect(target, credential).failureCode())
        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.AUTH_REVOKED), transport.connectionState.value)
    }

    @Test
    fun offlineHostDropsTheConnectionUntilReconnect() = runBlocking<Unit> {
        val credential = host.issueCredential()
        connect(credential)
        host.online = false

        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.HOST_OFFLINE), transport.connectionState.value)
        assertEquals(RemoteErrorCode.HOST_OFFLINE, transport.songs(RemotePageRequest()).failureCode())
        assertEquals(RemoteErrorCode.HOST_OFFLINE, transport.startPairing(target, pairingRequest("c".repeat(43))).failureCode())
        assertEquals(RemoteErrorCode.HOST_OFFLINE, transport.connect(target, credential).failureCode())

        host.online = true
        connect(credential)
        assertEquals(RemoteConnectionState.Connected(target), transport.connectionState.value)
    }

    @Test
    fun hostEnforcesPermissionsRegardlessOfClientButtons() = runBlocking<Unit> {
        host.permissions = setOf(RemotePermission.PLAYBACK_CONTROL)
        connect()
        assertEquals(RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, httpStatus = 403), transport.songs(RemotePageRequest()))
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, transport.history(RemotePageRequest()).failureCode())
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, transport.addToQueue(listOf(songId(1)), 1).failureCode())
        assertTrue(transport.play().value().playing)
        assertEquals(RemoteConnectionState.Connected(target), transport.connectionState.value)
    }

    @Test
    fun incompatibleProtocolIsRejectedBeforeUse() = runBlocking<Unit> {
        host.protocolVersion = INAMI_REMOTE_PROTOCOL_VERSION + 1
        assertEquals(RemoteErrorCode.PROTOCOL_UNSUPPORTED, transport.connect(target, host.issueCredential()).failureCode())
        assertEquals(RemoteConnectionState.Lost(target, RemoteErrorCode.PROTOCOL_UNSUPPORTED), transport.connectionState.value)
        assertEquals(RemoteErrorCode.PROTOCOL_UNSUPPORTED, transport.songs(RemotePageRequest()).failureCode())
    }

    @Test
    fun artworkLyricsAndFavouritesFollowHostState() = runBlocking<Unit> {
        connect()
        val ref = host.song(songId(1))!!.artwork!!
        val image = transport.artwork(ref, maxDimensionPx = 160).value() as RemoteArtworkResponse.Image
        assertEquals(ref.revision, image.etag)
        assertEquals(RemoteArtworkResponse.NotModified, transport.artwork(ref, 160, ifNoneMatch = image.etag).value())
        assertEquals(
            RemoteErrorCode.NOT_FOUND,
            transport.artwork(RemoteArtworkRef("song", songId(0), "r1"), 160).failureCode(),
        )

        assertEquals(RemoteLyricsKind.SYNCED, transport.lyrics(songId(1)).value().kind)
        assertEquals(RemoteLyricsKind.NONE, transport.lyrics(songId(10)).value().kind)
        assertEquals(RemoteErrorCode.NOT_FOUND, transport.lyrics("missing").failureCode())

        assertTrue(transport.setFavorite(RemoteFavoriteEntity.SONG, songId(4), favorite = true).value().favorite)
        assertEquals(RemoteErrorCode.NOT_FOUND, transport.setFavorite(RemoteFavoriteEntity.SONG, "missing", true).failureCode())
        assertTrue(transport.receivedEvents.any { it.type == RemoteEventTypes.FAVOURITES_CHANGED })
    }

    @Test
    fun tenThousandSongLibraryPagesCompletely() = runBlocking<Unit> {
        val bigHost = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 11, songCount = 10_000))
        val bigTransport = FakeRemoteTransport(bigHost)
        bigTransport.connect(target, bigHost.issueCredential()).value()
        var request = RemotePageRequest(limit = RemoteRequestLimits.MAX_PAGE_SIZE)
        var count = 0
        var pages = 0
        while (true) {
            val page = bigTransport.songs(request).value()
            count += page.items.size
            pages++
            val cursor = page.nextCursor ?: break
            request = RemotePageRequest(cursor = cursor, limit = request.limit, snapshotRevision = page.snapshotRevision)
        }
        assertEquals(10_000, count)
        assertEquals(20, pages)
    }

    @Test
    fun credentialStoreKeepsOneCredentialPerDevice() = runBlocking<Unit> {
        val store = InMemoryRemoteCredentialStore()
        store.save(RemoteCredential("host-a", "t1"))
        store.save(RemoteCredential("host-a", "t2"))
        store.save(RemoteCredential("host-b", "t3"))
        assertEquals(2, store.size)
        assertEquals(RemoteCredential("host-a", "t2"), store.load("host-a"))
        store.delete("host-a")
        assertNull(store.load("host-a"))
    }
}
