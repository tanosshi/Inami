package com.tanos.inami.remote.sync

import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.cache.RemoteArtworkCacheEntity
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteChange
import com.tanos.inami.remote.protocol.RemoteChangeOperation
import com.tanos.inami.remote.protocol.RemoteChanges
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemoteFavoriteDto
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemotePage
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.protocol.RemoteStatsDto
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFavoriteEntity
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import com.tanos.inami.remote.transport.RemotePageRequest
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.transport.RemoteTransport
import com.tanos.inami.remote.transport.failureCode
import com.tanos.inami.remote.transport.map
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteSyncCoordinatorTest {
    private val directory = Files.createTempDirectory("inami-remote-sync-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val dao = database.remoteDao()
    private val cache = RoomRemoteCacheStore(dao)
    private val library = RemoteFixtureLibrary.generate(seed = 5, songCount = 600)
    private val host = FakeRemoteHost(library)
    private val transport = FakeRemoteTransport(host)
    private val target = RemoteTarget("192.168.1.82", 3001)
    private val progress = mutableListOf<RemoteSyncProgress>()
    private val deviceId: String get() = host.device.id
    private val collectionCalls = setOf(
        "songs", "albums", "artists", "genres", "folders", "playlists", "playlistItems",
        "favorites", "history", "stats", "changes",
    )

    @After
    fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun coordinator(using: RemoteTransport = transport) = RemoteSyncCoordinator(
        deviceId = host.device.id,
        transport = using,
        cache = cache,
        clock = { 5_000L },
        pageSize = 250,
        onProgress = { progress += it },
    )

    private fun <T> RemoteResult<T>.value(): T =
        (this as? RemoteResult.Success)?.value ?: throw AssertionError("Expected success but was $this")

    private suspend fun connect(): RemoteBootstrap = transport.connect(target, host.issueCredential()).value()

    private suspend fun cachedSong(id: String): RemoteSongDto? =
        dao.song(deviceId, id)?.let { RemoteProtocol.json.decodeFromString(RemoteSongDto.serializer(), it.payload) }

    @Test
    fun firstConnectionSnapshotsEveryCollectionAndReportsProgress() = runBlocking<Unit> {
        val sync = coordinator()
        val summary = sync.synchronize(connect()).value()

        assertEquals(RemoteSyncAction.SNAPSHOT, summary.actions[RemoteSyncCoordinator.LIBRARY])
        assertEquals(600, dao.songCount(deviceId))
        assertEquals(library.albums.size, cache.observeCollection(deviceId, RemoteEntityType.ALBUM).first().size)
        assertEquals(library.artists.size, cache.observeCollection(deviceId, RemoteEntityType.ARTIST).first().size)
        assertEquals(library.genres.size, cache.observeCollection(deviceId, RemoteEntityType.GENRE).first().size)
        assertEquals(library.folders.size, cache.observeCollection(deviceId, RemoteEntityType.FOLDER).first().size)
        assertEquals(library.playlists.size, cache.observeCollection(deviceId, RemoteEntityType.PLAYLIST).first().size)
        assertEquals(600, dao.playlistItems(deviceId, RemoteFixtureLibrary.HUGE_PLAYLIST_ID).first().size)
        assertEquals(3, dao.playlistItems(deviceId, RemoteFixtureLibrary.DUPLICATE_PLAYLIST_ID).first().size)
        assertEquals(library.songs.count { it.favourite == true }, dao.favorites(deviceId).first().size)
        assertEquals(library.history.size, dao.history(deviceId, 1_000).first().size)
        assertNotNull(dao.stats(deviceId).first())

        val songs = dao.syncState(deviceId, "songs")!!
        assertTrue(songs.complete)
        assertEquals(host.libraryRevision, songs.revision)
        assertEquals(5_000L, songs.lastSyncMs)

        val songProgress = progress.filterIsInstance<RemoteSyncProgress.Snapshot>()
            .filter { it.collection == RemoteSyncCollection.SONGS }
        assertEquals(listOf(250, 500, 600), songProgress.map { it.loaded })
        assertTrue(songProgress.all { it.initial && it.total == 600L })
        assertEquals(RemoteSyncProgress.Idle, sync.progress.value)
    }

    @Test
    fun sameRevisionReconnectTransfersNoCollections() = runBlocking<Unit> {
        coordinator().synchronize(connect()).value()
        transport.calls.clear()

        // A fresh coordinator models an app restart reusing the persisted mirror.
        val summary = coordinator().synchronize(transport.bootstrap().value()).value()

        assertEquals(listOf("bootstrap"), transport.calls)
        assertTrue(summary.actions.toString(), summary.actions.values.all { it == RemoteSyncAction.NONE })
    }

    @Test
    fun newerRevisionAppliesDeltaWithoutRefetchingCollections() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        host.upsertSong(host.song(songId(5))!!.copy(title = "Edited"))
        host.deleteSong(songId(6))
        transport.calls.clear()

        val summary = sync.synchronize(transport.bootstrap().value()).value()

        assertEquals(RemoteSyncAction.DELTA, summary.actions[RemoteSyncCoordinator.LIBRARY])
        assertTrue("changes" in transport.calls)
        assertFalse("songs" in transport.calls)
        assertEquals("Edited", cachedSong(songId(5))!!.title)
        assertNull(dao.song(deviceId, songId(6)))
        assertEquals(599, dao.songCount(deviceId))
        assertEquals(host.libraryRevision, dao.syncState(deviceId, "songs")!!.revision)
        assertEquals(host.libraryRevision, dao.syncState(deviceId, "albums")!!.revision)
    }

    @Test
    fun trimmedJournalFallsBackToFullSnapshot() = runBlocking<Unit> {
        val smallHost = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 5, songCount = 600), journalCapacity = 2)
        val smallTransport = FakeRemoteTransport(smallHost)
        val sync = RemoteSyncCoordinator(smallHost.device.id, smallTransport, cache, clock = { 1L }, pageSize = 250)
        sync.synchronize(smallTransport.connect(target, smallHost.issueCredential()).value()).value()
        repeat(3) { index -> smallHost.upsertSong(smallHost.song(songId(10 + index))!!.copy(title = "Edit $index")) }
        smallTransport.calls.clear()

        val summary = sync.synchronize(smallTransport.bootstrap().value()).value()

        assertEquals(RemoteSyncAction.SNAPSHOT, summary.actions[RemoteSyncCoordinator.LIBRARY])
        val firstChanges = smallTransport.calls.indexOf("changes")
        assertTrue(firstChanges >= 0 && firstChanges < smallTransport.calls.indexOf("songs"))
        assertEquals("Edit 2", cachedSong(songId(12))!!.title)
        assertEquals(600, dao.songCount(deviceId))
        assertEquals(smallHost.libraryRevision, dao.syncState(deviceId, "songs")!!.revision)
    }

    @Test
    fun libraryChangingMidSnapshotEndsConsistentViaDelta() = runBlocking<Unit> {
        val intercepting = InterceptingTransport(transport) {
            host.upsertSong(host.song(songId(5))!!.copy(title = "Edited mid-sync"))
            host.deleteSong(songId(6))
        }

        coordinator(intercepting).synchronize(connect()).value()

        assertEquals("Edited mid-sync", cachedSong(songId(5))!!.title)
        assertNull(dao.song(deviceId, songId(6)))
        assertEquals(599, dao.songCount(deviceId))
        assertEquals(host.libraryRevision, dao.syncState(deviceId, "songs")!!.revision)
        assertTrue("changes" in transport.calls)
    }

    @Test
    fun duplicateAndStaleEventsAreIdempotent() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        host.upsertSong(host.song(songId(7))!!.copy(title = "Once"))
        val event = transport.receivedEvents.last { it.type == RemoteEventTypes.LIBRARY_REVISION }
        transport.calls.clear()

        assertEquals(RemoteSyncAction.DELTA, sync.onEvent(event).value().actions[RemoteSyncCoordinator.LIBRARY])
        assertEquals(RemoteSyncAction.NONE, sync.onEvent(event).value().actions[RemoteSyncCoordinator.LIBRARY])
        val stale = event.copy(revision = event.revision!! - 1)
        assertEquals(RemoteSyncAction.NONE, sync.onEvent(stale).value().actions[RemoteSyncCoordinator.LIBRARY])

        assertEquals(1, transport.calls.count { it == "changes" })
        assertEquals(600, dao.songCount(deviceId))
        assertEquals("Once", cachedSong(songId(7))!!.title)
    }

    @Test
    fun playlistChangeResyncsOnlyThatPlaylistsItemsAndEchoesAreIgnored() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        val playlistId = RemoteFixtureLibrary.DUPLICATE_PLAYLIST_ID
        val items = dao.playlistItems(deviceId, playlistId).first()
        transport.movePlaylistItem(playlistId, items.last().itemId, 0, expectedRevision = 1).value()
        val event = transport.receivedEvents.last { it.type == RemoteEventTypes.PLAYLIST_CHANGED }
        transport.calls.clear()

        sync.onEvent(event).value()
        assertEquals(listOf("playlists", "playlistItems"), transport.calls)
        assertEquals(
            listOf("$playlistId-i2", "$playlistId-i0", "$playlistId-i1"),
            dao.playlistItems(deviceId, playlistId).first().map { it.itemId },
        )

        sync.onEvent(event).value()
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun favouriteEventRefreshesFavourites() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        val songIdToFavour = library.songs.first { it.favourite != true }.id
        transport.setFavorite(RemoteFavoriteEntity.SONG, songIdToFavour, favorite = true).value()
        val event = transport.receivedEvents.last { it.type == RemoteEventTypes.FAVOURITES_CHANGED }
        transport.calls.clear()

        assertEquals(RemoteSyncAction.SNAPSHOT, sync.onEvent(event).value().actions[RemoteSyncCoordinator.FAVORITES])
        assertEquals(listOf("favorites"), transport.calls)
        assertTrue(dao.favorites(deviceId).first().any { it.remoteId == songIdToFavour })
    }

    @Test
    fun collectionsTheHostDoesNotShareAreSkipped() = runBlocking<Unit> {
        host.capabilities = RemoteCapabilities(playback = true, queueEditing = true)
        val summary = coordinator().synchronize(connect()).value()

        assertTrue(summary.actions.values.all { it == RemoteSyncAction.SKIPPED })
        assertTrue(transport.calls.none { it in collectionCalls })
        assertEquals(0, dao.songCount(deviceId))
    }

    @Test
    fun permissionDeniedCollectionsAreSkippedWithoutFailingTheSession() = runBlocking<Unit> {
        host.permissions = setOf(RemotePermission.PLAYBACK_CONTROL)
        val summary = coordinator().synchronize(connect()).value()

        assertEquals(RemoteSyncAction.SKIPPED, summary.actions[RemoteSyncCoordinator.LIBRARY])
        assertEquals(RemoteSyncAction.SKIPPED, summary.actions[RemoteSyncCoordinator.HISTORY])
        assertEquals(0, dao.songCount(deviceId))
    }

    @Test
    fun interruptedSnapshotKeepsPartialMirrorAndIsRedoneAfterReconnect() = runBlocking<Unit> {
        val intercepting = InterceptingTransport(transport) { host.online = false }
        val sync = coordinator(intercepting)

        assertEquals(RemoteErrorCode.HOST_OFFLINE, sync.synchronize(connect()).failureCode())
        assertEquals(RemoteSyncProgress.Failed(RemoteErrorCode.HOST_OFFLINE), sync.progress.value)
        assertEquals(250, dao.songCount(deviceId))
        assertFalse(dao.syncState(deviceId, "songs")!!.complete)

        host.online = true
        coordinator().synchronize(connect()).value()
        assertEquals(600, dao.songCount(deviceId))
        assertTrue(dao.syncState(deviceId, "songs")!!.complete)
    }

    @Test
    fun resyncRequiredEventRebootstrapsAndComparesRevisions() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        transport.calls.clear()

        sync.onEvent(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED)).value()
        assertEquals(listOf("bootstrap"), transport.calls)
    }

    @Test
    fun wildcardLyricsWithdrawsPreviousSongsForPlaybackOnlyClients() = runBlocking<Unit> {
        host.capabilities = host.capabilities.copy(libraryBrowsing = false, playlistBrowsing = false, history = false)
        val sync = coordinator()
        sync.synchronize(connect()).value()
        cache.putLyrics(deviceId, transport.lyrics(songId(1)).value())
        cache.putLyrics(deviceId, transport.lyrics(songId(2)).value())
        sync.onEvent(RemoteEventEnvelope(RemoteEventTypes.LYRICS_CHANGED,
            payload = JsonObject(mapOf("songId" to JsonPrimitive("*"))))).value()
        assertNull(dao.lyrics(deviceId, songId(1)).first())
        assertNull(dao.lyrics(deviceId, songId(2)).first())
    }

    @Test
    fun failedLyricsRefreshCannotLeaveInvalidatedContentVisible() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        cache.putLyrics(deviceId, transport.lyrics(songId(1)).value())
        host.online = false
        assertEquals(RemoteErrorCode.HOST_OFFLINE, sync.onEvent(RemoteEventEnvelope(RemoteEventTypes.LYRICS_CHANGED,
            payload = JsonObject(mapOf("songId" to JsonPrimitive(songId(1)))))).failureCode())
        assertNull(dao.lyrics(deviceId, songId(1)).first())
    }

    @Test
    fun catalogWildcardRefreshesOnlyItsOwnCollection() = runBlocking<Unit> {
        val scripted = ScriptedTransport(transport)
        val sync = coordinator(scripted)
        sync.synchronize(connect()).value()
        host.upsertSong(host.song(songId(5))!!.copy(title = "Edited"))
        scripted.extraChanges += RemoteChange(host.libraryRevision, RemoteEntityType.SONG, RemoteChangeOperation.UPSERT, "*")
        transport.calls.clear()
        sync.synchronize(transport.bootstrap().value()).value()
        assertEquals(3, transport.calls.count { it == "songs" })
        assertFalse("albums" in transport.calls)
        assertFalse("artists" in transport.calls)
        assertEquals("Edited", cachedSong(songId(5))!!.title)
        assertTrue(dao.syncState(deviceId, "songs")!!.complete)
    }

    @Test
    fun lyricsChangeRefreshesOnlyCachedLyrics() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        val event = RemoteEventEnvelope(RemoteEventTypes.LYRICS_CHANGED, payload = JsonObject(mapOf("songId" to JsonPrimitive(songId(1)))))
        transport.calls.clear()

        assertEquals(RemoteSyncAction.NONE, sync.onEvent(event).value().actions[RemoteSyncCoordinator.LYRICS])
        assertTrue(transport.calls.isEmpty())

        cache.putLyrics(deviceId, transport.lyrics(songId(1)).value())
        transport.calls.clear()
        assertEquals(RemoteSyncAction.DELTA, sync.onEvent(event).value().actions[RemoteSyncCoordinator.LYRICS])
        assertEquals(listOf("lyrics"), transport.calls)
    }

    @Test
    fun bootstrapForAnotherDeviceIsRejected() = runBlocking<Unit> {
        val bootstrap = connect().copy(deviceId = "other-device")
        assertEquals(RemoteErrorCode.INVALID_REQUEST, coordinator().synchronize(bootstrap).failureCode())
        assertEquals(0, dao.songCount(deviceId))
        assertEquals(0, dao.songCount("other-device"))
    }

    @Test
    fun permissionChangeClearsTheCacheAndResnapshotsPermittedData() = runBlocking<Unit> {
        val removedFiles = mutableListOf<String>()
        val sync = RemoteSyncCoordinator(deviceId, transport, cache, clock = { 5_000L }, pageSize = 250,
            onArtworkFilesRemoved = { removedFiles += it })
        sync.synchronize(connect()).value()
        dao.putArtwork(RemoteArtworkCacheEntity(deviceId, "song", songId(1), 256, "r1", "e1", "one.bin"))
        assertEquals(library.history.size, dao.history(deviceId, 1_000).first().size)

        host.permissions = host.permissions - RemotePermission.LISTENING_HISTORY
        val summary = sync.onEvent(RemoteEventEnvelope(RemoteEventTypes.PERMISSIONS_CHANGED)).value()

        assertEquals(RemoteSyncAction.SNAPSHOT, summary.actions[RemoteSyncCoordinator.LIBRARY])
        assertEquals(RemoteSyncAction.SKIPPED, summary.actions[RemoteSyncCoordinator.HISTORY])
        assertEquals(0, dao.history(deviceId, 1_000).first().size)
        assertNull(dao.stats(deviceId).first())
        assertEquals(600, dao.songCount(deviceId))
        assertTrue(dao.artwork(deviceId).isEmpty())
        assertEquals(listOf("one.bin"), removedFiles)
    }

    @Test
    fun commandOnlyAccessChangesKeepTheCache() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        host.capabilities = host.capabilities.copy(volume = !host.capabilities.volume)
        host.permissions = host.permissions - RemotePermission.QUEUE_EDIT
        transport.calls.clear()

        sync.onEvent(RemoteEventEnvelope(RemoteEventTypes.PERMISSIONS_CHANGED)).value()

        assertEquals(listOf("bootstrap"), transport.calls)
        assertEquals(600, dao.songCount(deviceId))
    }

    @Test
    fun historySnapshotIsStrictlyBoundedByTheLimit() = runBlocking<Unit> {
        val limits = mutableListOf<Int>()
        val recording = object : RemoteTransport by transport {
            override suspend fun history(request: RemotePageRequest): RemoteResult<RemotePage<RemoteHistoryEntryDto>> {
                limits += request.limit
                return transport.history(request)
            }
        }
        val sync = RemoteSyncCoordinator(deviceId, recording, cache, clock = { 1L }, pageSize = 20, historyLimit = 30)

        sync.synchronize(connect()).value()

        assertEquals(listOf(20, 10), limits)
        assertEquals(30, dao.history(deviceId, 1_000).first().size)
        assertTrue(dao.syncState(deviceId, "history")!!.complete)
    }

    @Test
    fun failedDirtyRefreshIsRetriedAfterTheLibraryCheckpointAdvances() = runBlocking<Unit> {
        val scripted = ScriptedTransport(transport)
        val sync = coordinator(scripted)
        sync.synchronize(connect()).value()
        host.upsertSong(host.song(songId(5))!!.copy(title = "Edited"))
        scripted.extraChanges += RemoteChange(host.libraryRevision, RemoteEntityType.FAVORITE, RemoteChangeOperation.UPSERT, "song:${songId(5)}")
        scripted.failFavorites = true

        assertEquals(RemoteErrorCode.HOST_OFFLINE, sync.synchronize(transport.bootstrap().value()).failureCode())
        assertEquals(host.libraryRevision, dao.syncState(deviceId, "songs")!!.revision)
        assertFalse(dao.syncState(deviceId, "favorites")!!.complete)

        scripted.failFavorites = false
        transport.calls.clear()
        sync.synchronize(transport.bootstrap().value()).value()

        assertFalse("changes" in transport.calls)
        assertTrue("favorites" in transport.calls)
        assertTrue(dao.syncState(deviceId, "favorites")!!.complete)
    }

    @Test
    fun payloadlessHistoryMarkerRefreshesOnlyHistoryAndStats() = runBlocking<Unit> {
        val scripted = ScriptedTransport(transport)
        val sync = coordinator(scripted)
        sync.synchronize(connect()).value()
        host.upsertSong(host.song(songId(5))!!.copy(title = "Edited"))
        scripted.extraChanges += RemoteChange(host.libraryRevision, RemoteEntityType.HISTORY, RemoteChangeOperation.UPSERT, "h-new")
        val event = transport.receivedEvents.last { it.type == RemoteEventTypes.LIBRARY_REVISION }
        transport.calls.clear()

        sync.onEvent(event).value()

        assertEquals(listOf("changes", "history", "stats"), transport.calls)
        assertEquals("Edited", cachedSong(songId(5))!!.title)
        assertTrue(dao.syncState(deviceId, "history")!!.complete)
    }

    @Test
    fun payloadlessPlaylistMarkerRefreshesThatPlaylistInsteadOfTheLibrary() = runBlocking<Unit> {
        val scripted = ScriptedTransport(transport)
        val sync = coordinator(scripted)
        sync.synchronize(connect()).value()
        host.upsertSong(host.song(songId(5))!!.copy(title = "Edited"))
        scripted.extraChanges += RemoteChange(
            host.libraryRevision, RemoteEntityType.PLAYLIST, RemoteChangeOperation.UPSERT, RemoteFixtureLibrary.DUPLICATE_PLAYLIST_ID,
        )
        transport.calls.clear()

        sync.synchronize(transport.bootstrap().value()).value()

        assertEquals(listOf("bootstrap", "changes", "playlists", "playlistItems"), transport.calls)
        assertTrue(dao.syncState(deviceId, RemoteSyncCoordinator.playlistItemsName(RemoteFixtureLibrary.DUPLICATE_PLAYLIST_ID))!!.complete)
    }

    @Test
    fun artworkChangeInvalidatesOnlyMatchingCachedArtwork() = runBlocking<Unit> {
        val sync = coordinator()
        sync.synchronize(connect()).value()
        dao.putArtwork(RemoteArtworkCacheEntity(deviceId, "song", songId(1), 256, "r1", "e1", "one.bin"))
        dao.putArtwork(RemoteArtworkCacheEntity(deviceId, "song", songId(2), 256, "r2", "e2", "two.bin"))
        val event = RemoteEventEnvelope(
            RemoteEventTypes.ARTWORK_CHANGED,
            payload = JsonObject(mapOf("entity" to JsonPrimitive("song"), "id" to JsonPrimitive(songId(1)))),
        )
        transport.calls.clear()

        assertEquals(RemoteSyncAction.DELTA, sync.onEvent(event).value().actions[RemoteSyncCoordinator.ARTWORK])
        val rows = dao.artwork(deviceId).associateBy { it.remoteId }
        assertEquals(RemoteSyncCoordinator.STALE_ARTWORK_REVISION, rows.getValue(songId(1)).revision)
        assertNull(rows.getValue(songId(1)).etag)
        assertEquals("one.bin", rows.getValue(songId(1)).file)
        assertEquals("r2", rows.getValue(songId(2)).revision)
        assertEquals("e2", rows.getValue(songId(2)).etag)
        assertTrue(transport.calls.isEmpty())
        assertEquals(RemoteSyncAction.NONE, sync.onEvent(event).value().actions[RemoteSyncCoordinator.ARTWORK])
    }

    @Test
    fun playlistItemFreshnessFollowsPlaylistRevisionNotGlobalPagePins() = runBlocking<Unit> {
        val scripted = ScriptedTransport(transport).apply { itemPinOffset = 500 }
        coordinator(scripted).synchronize(connect()).value()
        transport.calls.clear()

        val summary = coordinator(scripted).synchronize(transport.bootstrap().value()).value()

        assertFalse("playlistItems" in transport.calls)
        assertEquals(RemoteSyncAction.NONE, summary.actions[RemoteSyncCoordinator.PLAYLISTS])
        assertEquals(600, dao.playlistItems(deviceId, RemoteFixtureLibrary.HUGE_PLAYLIST_ID).first().size)
    }

    @Test
    fun failedStatsRefreshIsRetriedOnSameRevisionReconnect() = runBlocking<Unit> {
        val scripted = ScriptedTransport(transport).apply { statsFailure = RemoteErrorCode.HOST_OFFLINE }

        assertEquals(RemoteErrorCode.HOST_OFFLINE, coordinator(scripted).synchronize(connect()).failureCode())
        assertFalse(dao.syncState(deviceId, "history")!!.complete)
        assertNull(dao.stats(deviceId).first())

        scripted.statsFailure = null
        transport.calls.clear()
        coordinator(scripted).synchronize(transport.bootstrap().value()).value()

        assertTrue("history" in transport.calls)
        assertTrue("stats" in transport.calls)
        assertTrue(dao.syncState(deviceId, "history")!!.complete)
        assertNotNull(dao.stats(deviceId).first())
    }

    @Test
    fun deniedStatsClearPreviouslyCachedStatistics() = runBlocking<Unit> {
        val scripted = ScriptedTransport(transport)
        val sync = coordinator(scripted)
        sync.synchronize(connect()).value()
        assertNotNull(dao.stats(deviceId).first())

        scripted.statsFailure = RemoteErrorCode.PERMISSION_DENIED
        val summary = sync.onEvent(RemoteEventEnvelope(RemoteEventTypes.STATS_CHANGED)).value()

        assertEquals(RemoteSyncAction.SNAPSHOT, summary.actions[RemoteSyncCoordinator.HISTORY])
        assertNull(dao.stats(deviceId).first())
        assertEquals(library.history.size, dao.history(deviceId, 1_000).first().size)
        assertTrue(dao.syncState(deviceId, "history")!!.complete)
    }

    /**
     * Models production hosts: appends one-shot journal markers to the next non-empty delta, can fail
     * favourites or stats, and shifts playlist-item page pins to a global revision unrelated to playlist DTOs.
     */
    private class ScriptedTransport(private val delegate: RemoteTransport) : RemoteTransport by delegate {
        val extraChanges = mutableListOf<RemoteChange>()
        var failFavorites = false
        var statsFailure: RemoteErrorCode? = null
        var itemPinOffset = 0L

        override suspend fun stats(): RemoteResult<RemoteStatsDto> =
            statsFailure?.let { RemoteResult.Failure(it) } ?: delegate.stats()

        override suspend fun changes(afterRevision: Long, limit: Int): RemoteResult<RemoteChanges> =
            delegate.changes(afterRevision, limit).map { page ->
                if (extraChanges.isEmpty() || page.changes.isEmpty()) {
                    page
                } else {
                    page.copy(changes = page.changes + extraChanges).also { extraChanges.clear() }
                }
            }

        override suspend fun favorites(request: RemotePageRequest): RemoteResult<RemotePage<RemoteFavoriteDto>> =
            if (failFavorites) RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE, retryable = true) else delegate.favorites(request)

        override suspend fun playlistItems(
            playlistId: String,
            request: RemotePageRequest,
        ): RemoteResult<RemotePage<RemotePlaylistItemDto>> {
            val hostRequest = request.snapshotRevision?.let { request.copy(snapshotRevision = it - itemPinOffset) } ?: request
            return delegate.playlistItems(playlistId, hostRequest).map { it.copy(snapshotRevision = it.snapshotRevision + itemPinOffset) }
        }
    }

    /** Runs [afterFirstSongsPage] once, right after the first song page is served. */
    private class InterceptingTransport(
        private val delegate: RemoteTransport,
        private val afterFirstSongsPage: suspend () -> Unit,
    ) : RemoteTransport by delegate {
        private var songPages = 0

        override suspend fun songs(request: RemotePageRequest): RemoteResult<RemotePage<RemoteSongDto>> {
            val result = delegate.songs(request)
            if (++songPages == 1) afterFirstSongsPage()
            return result
        }
    }
}
