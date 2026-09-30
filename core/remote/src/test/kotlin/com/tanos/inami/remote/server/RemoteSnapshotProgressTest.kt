package com.tanos.inami.remote.server

import com.tanos.inami.remote.cache.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.sync.RemoteSyncCoordinator
import com.tanos.inami.remote.transport.*
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteSnapshotProgressTest {
    @Test fun metadataAndHistoryOffCannotLeakIntoTheClientCache() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        fixture.sharing.value = com.tanos.inami.model.RemoteSharingSettings(
            sendMetadata = false, allowLookupIdentity = false,
            sendListeningHistory = false, sendPlayStatistics = false, sendArtwork = false,
        )
        val directory = Files.createTempDirectory("inami-privacy-cache-")
        val database = createTestRemoteCacheDatabase(directory)
        val transport = OkHttpRemoteTransport(timeoutMs = 10000)
        try {
            val port = fixture.server.start("127.0.0.1", 0)
            val bootstrap = transport.connect(RemoteTarget("127.0.0.1", port), RemoteCredential("phone", fixture.token)).getOrNull()!!
            val sync = RemoteSyncCoordinator("phone", transport, RoomRemoteCacheStore(database.remoteDao()), { 1L })
            assertTrue(sync.synchronize(bootstrap) is RemoteResult.Success)
            val row = database.remoteDao().song("phone", "1")!!
            assertFalse(row.payload.contains("Private title"))
            assertFalse(row.payload.contains("Private artist"))
            val dto = RemoteProtocol.json.decodeFromString<RemoteSongDto>(row.payload)
            assertNull(dto.title); assertNull(dto.lookupIdentity)
            assertNull(dto.playCount); assertNull(dto.lastPlayedMs); assertNull(dto.artwork)
            assertTrue(database.remoteDao().history("phone", 100).first().isEmpty())
            assertTrue(database.remoteDao().artwork("phone").isEmpty())
        } finally {
            transport.disconnect(); fixture.server.stop(); database.close()
            directory.toFile().deleteRecursively()
        }
    }

    @Test fun tenThousandSongFirstSyncFinishesDuringHistoryAndStatisticsChanges() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        fixture.songs = List(10000) { RemoteSongDto((it + 1).toString(), title = "Song $it") }
        val tracker = RemoteChangeTracker(10, 2048)
        var pages = 0
        val library = object : RemoteHostLibrarySource by fixture.library {
            override suspend fun songs(cursor: String?, limit: Int): RemoteHostPage<RemoteSongDto> {
                val result = fixture.library.songs(cursor, limit)
                pages++
                tracker.record(RemoteEntityType.HISTORY, RemoteChangeOperation.UPSERT, "*")
                tracker.record(RemoteEntityType.STATS, RemoteChangeOperation.UPSERT, "*")
                return result
            }
        }
        val backend = object : RemoteHostBackend by fixture.backend { override val library = library }
        val server = RemoteHostServer(backend, fixture.registry, fixture.pairing, tracker)
        val directory = Files.createTempDirectory("inami-progress-")
        val database = createTestRemoteCacheDatabase(directory)
        val transport = OkHttpRemoteTransport(timeoutMs = 10000)
        try {
            val port = server.start("127.0.0.1", 0)
            val bootstrap = transport.connect(RemoteTarget("127.0.0.1", port), RemoteCredential("phone", fixture.token)).getOrNull()
            assertNotNull(bootstrap)
            val sync = RemoteSyncCoordinator("phone", transport, RoomRemoteCacheStore(database.remoteDao()), { 1L }, pageSize = 250)
            val result = withTimeout(60000) { sync.synchronize(bootstrap!!) }
            assertTrue(result.toString(), result is RemoteResult.Success)
            assertEquals(10000, database.remoteDao().songCount("phone"))
            assertEquals("Each song page should load only once", 40, pages)
            assertTrue(database.remoteDao().syncState("phone", "songs")!!.complete)
        } finally {
            transport.disconnect()
            server.stop()
            database.close()
            directory.toFile().deleteRecursively()
        }
    }

    @Test fun onlyRelevantCollectionChangesInvalidateItsPagePin() {
        val tracker = RemoteChangeTracker(10)
        tracker.record(RemoteEntityType.HISTORY, RemoteChangeOperation.UPSERT, "*")
        tracker.validateSnapshot(10, RemoteEntityType.SONG)
        tracker.record(RemoteEntityType.SONG, RemoteChangeOperation.UPSERT, "*")
        try { tracker.validateSnapshot(10, RemoteEntityType.SONG); fail("Song changed") }
        catch (failure: RemoteServerException) { assertEquals(RemoteErrorCode.FULL_RESYNC_REQUIRED, failure.code) }
        assertEquals(2, tracker.changes(10, 10).changes.size)
    }
}
