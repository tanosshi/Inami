package com.tanos.inami.remote.server

import androidx.paging.PagingSource
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.backend.*
import com.tanos.inami.remote.cache.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.sync.RemoteSyncCoordinator
import com.tanos.inami.remote.transport.*
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteFolderSyncTest {
    @Test fun realWireSyncsTreePagesDeltasPruningAndMetadataRedaction() = runBlocking<Unit> {
        val fixture = RemoteServerFixture()
        val tree = RemoteFolderTree(ByteArray(32) { 42 })
        val location = RemoteFolderLocations.mediaStore("external_primary", "Music/Albums/Live/")
        val leafId = tree.folderId(location)
        var folders = tree.builder().apply { repeat(2201) { add(location) } }.build(1)
        fixture.songs = (1..2201).map {
            RemoteSongDto(it.toString(), title = it.toString().padStart(5, '0'), folderId = leafId)
        }
        val library = object : RemoteHostLibrarySource by fixture.library {
            override suspend fun folders(cursor: String?, limit: Int): RemoteHostPage<RemoteFolderDto> {
                val offset = cursor?.toInt() ?: 0
                val rows = folders.drop(offset).take(limit)
                return RemoteHostPage(rows, (offset + rows.size).takeIf { it < folders.size }?.toString())
            }
            override suspend fun foldersByIds(ids: List<String>) = folders.filter { it.id in ids }
        }
        val backend = object : RemoteHostBackend by fixture.backend { override val library = library }
        val tracker = RemoteChangeTracker(10, 2048)
        val server = RemoteHostServer(backend, fixture.registry, fixture.pairing, tracker)
        val directory = Files.createTempDirectory("inami-folder-wire-")
        val database = createTestRemoteCacheDatabase(directory)
        val cache = RoomRemoteCacheStore(database.remoteDao())
        val transport = OkHttpRemoteTransport(timeoutMs = 10000)
        try {
            val port = server.start("127.0.0.1", 0)
            val bootstrap = transport.connect(RemoteTarget("127.0.0.1", port), RemoteCredential("phone", fixture.token)).getOrNull()!!
            val sync = RemoteSyncCoordinator("phone", transport, cache, { 1L })
            assertTrue(sync.synchronize(bootstrap) is RemoteResult.Success)
            val dao = database.remoteDao()
            val leaf = dao.folder("phone", leafId)!!
            assertEquals(2201, leaf.songCount); assertNotNull(leaf.parentId)
            val parent = dao.folder("phone", leaf.parentId!!)!!
            assertEquals(0, parent.songCount)
            assertEquals(1, dao.observeFolder("phone", parent.cacheId).first()!!.childCount)
            val repo = RemoteMusicRepository(RemoteBackendContext("phone", transport, cache, MutableStateFlow(bootstrap.capabilities)))
            val source = cache.pagedSongs("phone", repo.resolveQuery(SongPagingRequest(folderId = leaf.cacheId)))
            try {
                val page = source.load(PagingSource.LoadParams.Refresh(2100, 60, false)) as PagingSource.LoadResult.Page
                assertEquals(60, page.data.size); assertEquals("2101", page.data.first().remoteId)
            } finally { source.invalidate() }

            // An ordinary delta moves/renames the folder and removes the old parent.
            folders = folders.filter { it.id != parent.remoteId }.map {
                if (it.id == leafId) it.copy(name = "Renamed", parentId = null, songCount = 2201, revision = 2) else it
            }
            server.record(RemoteHostChange.Upserted(RemoteEntityType.FOLDER, setOf(leafId)))
            tracker.record(RemoteEntityType.FOLDER, RemoteChangeOperation.DELETE, parent.remoteId)
            assertTrue(sync.synchronize(transport.bootstrap().getOrNull()!!) is RemoteResult.Success)
            assertNull(dao.folder("phone", parent.remoteId))
            assertNull(dao.folder("phone", leafId)!!.parentId)
            assertEquals("Renamed", repo.observeFolder(leaf.cacheId).first()!!.name)

            // A collection marker performs a complete folder refresh and prunes stale root nodes.
            folders = folders.filter { it.id == leafId }
            tracker.record(RemoteEntityType.FOLDER, RemoteChangeOperation.UPSERT, "*")
            assertTrue(sync.synchronize(transport.bootstrap().getOrNull()!!) is RemoteResult.Success)
            assertEquals(1, cache.observeCollection("phone", RemoteEntityType.FOLDER).first().size)

            fixture.sharing.value = RemoteSharingSettings(sendMetadata = false, allowLookupIdentity = false)
            tracker.invalidate()
            assertTrue(sync.synchronize(transport.bootstrap().getOrNull()!!) is RemoteResult.Success)
            val payloads = cache.observeCollection("phone", RemoteEntityType.FOLDER).first().map { it.payload } +
                cache.observeSongs("phone", limit = 3000).first().map { it.payload }
            // A privacy refresh may replace cache IDs. Inspect the refreshed row by its stable host ID.
            val redactedFolder = dao.folder("phone", leafId)!!
            assertNull(RemoteProtocol.json.decodeFromString<RemoteFolderDto>(redactedFolder.payload).name)
            for (payload in payloads) listOf("content://", "/storage/", "external_primary", "Renamed", "Music/Albums").forEach {
                assertFalse(it, payload.contains(it))
            }
        } finally {
            transport.disconnect(); server.stop(); database.close(); directory.toFile().deleteRecursively()
        }
    }
}
