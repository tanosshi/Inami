package com.tanos.inami.remote.server

import com.tanos.inami.remote.cache.*
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.sync.RemoteSyncCoordinator
import com.tanos.inami.remote.transport.*
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteAreaRevisionTest {
    @Test fun eachSyncAreaReportsItsOwnRevision() {
        val fixture = RemoteServerFixture()
        val start = fixture.server.revisions()
        fixture.tracker.record(RemoteEntityType.SONG, RemoteChangeOperation.DELETE, "1")
        val afterSong = fixture.server.revisions()
        assertTrue(afterSong.library > start.library)
        assertEquals(start.copy(library = afterSong.library, queue = afterSong.queue), afterSong)
        val playlists = fixture.tracker.record(RemoteEntityType.PLAYLIST_ITEM, RemoteChangeOperation.DELETE, "p:1")
        val history = fixture.tracker.record(RemoteEntityType.STATS, RemoteChangeOperation.UPSERT, "*")
        val later = fixture.server.revisions()
        assertEquals(playlists, later.playlists)
        assertEquals(history, later.history)
        assertEquals(start.favorites, later.favorites)
        assertEquals(history, later.library)
        fixture.tracker.invalidate()
        val restarted = fixture.server.revisions()
        assertTrue(restarted.playlists > later.playlists)
        assertEquals(restarted.playlists, restarted.favorites)
    }

    @Test fun reconnectingAfterALibraryChangeDownloadsOnlyWhatChanged() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        val directory = Files.createTempDirectory("inami-area-wire-")
        val database = createTestRemoteCacheDatabase(directory)
        val transport = OkHttpRemoteTransport(timeoutMs = 10000)
        val fetched = mutableListOf<String>()
        val counting = object : RemoteTransport by transport {
            override suspend fun playlists(request: RemotePageRequest) = transport.playlists(request).also { fetched += "playlists" }
            override suspend fun favorites(request: RemotePageRequest) = transport.favorites(request).also { fetched += "favorites" }
            override suspend fun history(request: RemotePageRequest) = transport.history(request).also { fetched += "history" }
        }
        try {
            val port = fixture.server.start("127.0.0.1", 0)
            val bootstrap = transport.connect(RemoteTarget("127.0.0.1", port), RemoteCredential("phone", fixture.token)).getOrNull()!!
            val sync = RemoteSyncCoordinator("phone", counting, RoomRemoteCacheStore(database.remoteDao()), { 1L })
            assertTrue(sync.synchronize(bootstrap) is RemoteResult.Success)
            assertTrue(fetched.containsAll(listOf("playlists", "favorites")))

            fetched.clear()
            fixture.tracker.record(RemoteEntityType.SONG, RemoteChangeOperation.DELETE, "404")
            assertTrue(sync.synchronize(transport.bootstrap().getOrNull()!!) is RemoteResult.Success)
            assertEquals(emptyList<String>(), fetched)

            fixture.tracker.record(RemoteEntityType.FAVORITE, RemoteChangeOperation.UPSERT, "*")
            assertTrue(sync.synchronize(transport.bootstrap().getOrNull()!!) is RemoteResult.Success)
            assertEquals(listOf("favorites"), fetched)
        } finally {
            transport.disconnect()
            fixture.server.stop()
            database.close()
            directory.toFile().deleteRecursively()
        }
    }
}
