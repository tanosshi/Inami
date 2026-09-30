package com.tanos.inami.remote.backend

import com.tanos.inami.model.LibraryFolder
import androidx.paging.*
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.remote.cache.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.*
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteFolderRepositoryTest {
    private val directory = Files.createTempDirectory("inami-folder-test-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val dao = database.remoteDao()
    private val cache = RoomRemoteCacheStore(dao)
    private val target = RemoteTarget("192.168.1.8", 3001)
    private val connection = MutableStateFlow<RemoteConnectionState>(RemoteConnectionState.Connected(target))
    private val caps = MutableStateFlow(RemoteCapabilities(libraryBrowsing = true, playback = true, queueEditing = true))
    private val fake = FakeRemoteTransport(FakeRemoteHost(RemoteFixtureLibrary.generate(songCount = 3)))
    private val transport = object : RemoteTransport by fake { override val connectionState = connection }
    private val context = RemoteBackendContext("a", transport, cache, caps)
    private val repo = RemoteMusicRepository(context)

    @After fun cleanup() { database.close(); directory.toFile().deleteRecursively() }
    private suspend fun id(remoteId: String, device: String = "a") = dao.folder(device, remoteId)!!.cacheId
    private suspend fun rows(parent: String?) : List<RemoteFolderCacheRow> {
        val source = dao.pagedFolders("a", parent)
        try { return (source.load(PagingSource.LoadParams.Refresh(null, 60, false)) as PagingSource.LoadResult.Page).data }
        finally { source.invalidate() }
    }

    @Test fun treeQueriesCountsOrphansAndSnapshotPruningStayDeviceScoped() = runBlocking<Unit> {
        cache.putFolders("a", listOf(RemoteFolderDto("root", "Music"),
            RemoteFolderDto("child", "Album", "root", 12),
            RemoteFolderDto("empty", "Nested", "child"),
            RemoteFolderDto("orphan", null, "missing"),
            RemoteFolderDto("self", "Self", "self")))
        cache.putFolders("b", listOf(RemoteFolderDto("missing", "Other device"), RemoteFolderDto("root", "Other root")))
        assertEquals(setOf("root", "orphan", "self"), rows(null).map { it.folder.remoteId }.toSet())
        val root = repo.observeFolder(id("root")).first()!!
        assertEquals(1, root.childCount); assertEquals(0, root.songCount)
        val child = rows("root").single()
        assertEquals(12, child.folder.songCount); assertEquals(root.id, child.parentCacheId)
        assertEquals(1, child.childCount)
        assertEquals(0, repo.observeFolder(id("empty")).first()!!.songCount)
        assertNull(repo.observeFolder(id("root", "b")).first())
        assertTrue(repo.collectionSongs(SongPagingRequest(folderId = id("root", "b"))).isEmpty())

        // Delta upsert retains its cache ID and moves the child to another parent.
        val childId = id("child")
        cache.putFolders("a", listOf(RemoteFolderDto("child", "Album renamed", "orphan", 13, 2)))
        assertEquals(childId, id("child")); assertTrue(rows("root").isEmpty())
        assertEquals(13, rows("orphan").single().folder.songCount)
        dao.deleteFolders("a", listOf("empty"))
        assertEquals(0, repo.observeFolder(childId).first()!!.childCount)
        dao.beginSnapshot("a", "folders", 3)
        dao.recordSnapshotPage("a", "folders", listOf("root"), null)
        dao.finishSnapshot("a", "folders", 10)
        assertEquals(listOf("root"), rows(null).map { it.folder.remoteId })
        assertNotNull(dao.folder("b", "root"))
    }

    @Test fun largeFoldersUseIndexedPagesAndRefuseOversizedQueues() = runBlocking<Unit> {
        cache.putFolders("a", listOf(RemoteFolderDto("bulk", "Bulk", songCount = 10001), RemoteFolderDto("other", "Other")))
        cache.putFolders("b", listOf(RemoteFolderDto("bulk", "Other device")))
        (1..10001).chunked(500).forEach { page ->
            cache.putSongs("a", page.map { RemoteSongDto(it.toString(), title = it.toString().padStart(5, '0'), folderId = "bulk") })
        }
        cache.putSongs("a", listOf(RemoteSongDto("not-in-folder", folderId = "other")))
        cache.putSongs("b", listOf(RemoteSongDto("1", title = "Wrong device", folderId = "bulk")))
        val request = SongPagingRequest(folderId = id("bulk"))
        val source = cache.pagedSongs("a", repo.resolveQuery(request))
        try {
            val page = source.load(PagingSource.LoadParams.Refresh(2100, 60, false)) as PagingSource.LoadResult.Page
            assertEquals(60, page.data.size); assertEquals("2101", page.data.first().remoteId)
        } finally { source.invalidate() }
        try { repo.queueSongs(request); fail("Must refuse 10001 songs") } catch (_: IllegalArgumentException) {}
        assertTrue(repo.collectionSongs(request.copy(folderId = -5)).isEmpty())
        assertTrue(repo.collectionSongs(request.copy(folderId = id("bulk", "b"))).isEmpty())
        assertEquals(1, repo.queueSongs(SongPagingRequest(folderId = id("other"))).size)
        assertTrue(fake.calls.isEmpty())
    }

    @Test fun livePagingHidesDeniedDataButKeepsOfflineFoldersBrowsable() = runBlocking<Unit> {
        cache.putFolders("a", listOf(RemoteFolderDto("root", "Music", songCount = 1)))
        cache.putSongs("a", listOf(RemoteSongDto("song", title = "Song", folderId = "root")))
        val folders = object : PagingDataPresenter<LibraryFolder>(Dispatchers.Unconfined) {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<LibraryFolder>) {}
        }
        val songs = object : PagingDataPresenter<com.tanos.inami.model.SongListItem>(Dispatchers.Unconfined) {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<com.tanos.inami.model.SongListItem>) {}
        }
        val folderId = id("root")
        val folderJob = launch { repo.pagedFolders(null).collectLatest(folders::collectFrom) }
        val songJob = launch { repo.pagedSongs(SongPagingRequest(folderId = folderId)).collectLatest(songs::collectFrom) }
        suspend fun awaitCounts(count: Int) = withTimeout(5000) {
            while (folders.snapshot().items.size != count || songs.snapshot().items.size != count) delay(10)
        }
        try {
            awaitCounts(1)
            connection.value = RemoteConnectionState.Lost(target, RemoteErrorCode.HOST_OFFLINE)
            assertNotNull(repo.observeFolder(folderId).first())
            try { repo.queueSongs(SongPagingRequest(folderId = folderId)); fail("Offline commands prohibited") }
            catch (failure: RemoteBackendException) { assertEquals(RemoteErrorCode.HOST_OFFLINE, failure.code) }
            connection.value = RemoteConnectionState.Lost(target, RemoteErrorCode.AUTH_REVOKED)
            awaitCounts(0)
            assertNull(repo.observeFolder(folderId).first())
            connection.value = RemoteConnectionState.Connected(target)
            awaitCounts(1)
            caps.value = caps.value.copy(libraryBrowsing = false)
            awaitCounts(0)
        } finally { folderJob.cancelAndJoin(); songJob.cancelAndJoin() }
    }
}
