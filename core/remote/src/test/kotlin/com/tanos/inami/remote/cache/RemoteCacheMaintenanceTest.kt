package com.tanos.inami.remote.cache

import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteCacheMaintenanceTest {
    private val directory = Files.createTempDirectory("inami-remote-cache-maintenance-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val dao = database.remoteDao()
    private val cache = RoomRemoteCacheStore(dao)

    @After
    fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test
    fun deletingSongsRemovesTheirRelations() = runBlocking<Unit> {
        val songs = RemoteFixtureLibrary.generate(seed = 3, songCount = 20).songs
        cache.putSongs("device", songs)
        assertEquals(songs.sumOf { it.artists.size + it.genres.size }, dao.relationCount("device"))

        dao.deleteSongs("device", songs.take(5).map { it.id })

        assertEquals(15, dao.songCount("device"))
        assertEquals(songs.drop(5).sumOf { it.artists.size + it.genres.size }, dao.relationCount("device"))
    }

    @Test
    fun restartingASnapshotKeepsTheLastSyncTime() = runBlocking<Unit> {
        dao.putSync(RemoteSyncStateEntity("device", "songs", revision = 4, complete = true, lastSyncMs = 1_234))

        dao.beginSnapshot("device", "songs", 9)

        val state = dao.syncState("device", "songs")!!
        assertEquals(1_234L, state.lastSyncMs)
        assertEquals(4L, state.revision)
        assertEquals(9L, state.snapshotRevision)
        assertFalse(state.complete)
    }

    @Test
    fun replacingPlaylistItemsDropsRowsTheHostNoLongerHas() = runBlocking<Unit> {
        dao.putPlaylistItems(listOf(
            RemotePlaylistItemCacheEntity("device", "p", "a", "s1", 0),
            RemotePlaylistItemCacheEntity("device", "p", "b", "s2", 1),
        ))
        dao.putPlaylistItems(listOf(RemotePlaylistItemCacheEntity("device", "other", "c", "s3", 0)))

        dao.replacePlaylistItems("device", "p", listOf(RemotePlaylistItemCacheEntity("device", "p", "b", "s2", 0)))

        assertEquals(listOf("b"), dao.playlistItems("device", "p").first().map { it.itemId })
        assertTrue(dao.playlistItems("device", "other").first().isNotEmpty())
    }
}
