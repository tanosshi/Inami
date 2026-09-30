package com.tanos.inami.remote.cache

import androidx.paging.PagingSource
import androidx.room.useReaderConnection
import com.tanos.inami.model.SortOrder
import com.tanos.inami.remote.protocol.*
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteCacheTest {
    private val directory = Files.createTempDirectory("inami-remote-cache-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val dao = database.remoteDao()
    private val store: RemoteCacheStore = RoomRemoteCacheStore(dao)
    private fun song(id: String, title: String = id, revision: Long = 1) =
        RemoteSongDto(id, title = title, artists = listOf(RemoteArtistRef("artist", "Artist")),
            album = RemoteAlbumRef("album", "Album"), genres = listOf(RemoteGenreRef("genre", "Genre")),
            folderId = "folder", durationMs = 1000, revision = revision)

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test fun duplicateRemoteIdsAreIsolatedAndUpsertsPreserveDomainIds() = runBlocking<Unit> {
        store.putSongs("a", listOf(song("42", "First")))
        store.putSongs("b", listOf(song("42", "Other")))
        val first = dao.song("a", "42")!!
        val second = dao.song("b", "42")!!
        assertNotEquals(first.cacheId, second.cacheId)
        store.putSongs("a", listOf(song("42", "Edited", 2)))
        assertEquals(first.cacheId, dao.song("a", "42")!!.cacheId)
        assertEquals("edited", dao.song("a", "42")!!.title)
        assertEquals("other", dao.song("b", "42")!!.title)
        assertEquals(1, dao.songCount("a"))
        assertEquals("42", store.observeCollection("a", RemoteEntityType.SONG).first().single().remoteId)
        assertTrue(dao.songsByCacheIds("b", listOf(first.cacheId)).isEmpty())
        store.putAlbums("a", listOf(RemoteAlbumDto("1", title = "Album")))
        val album = store.row("a", RemoteEntityType.ALBUM, "1")!!
        store.putAlbums("a", listOf(RemoteAlbumDto("1", title = "Rename", revision = 2)))
        assertEquals(album.cacheId, store.row("a", RemoteEntityType.ALBUM, "1")!!.cacheId)
    }

    @Test fun separateDatabaseHasNoLocalLibraryTables() = runBlocking<Unit> {
        dao.songCount("a")
        assertTrue(Files.exists(directory.resolve(InamiRemoteCacheDatabase.NAME)))
        assertFalse(Files.exists(directory.resolve("inami.db")))
        val names = database.useReaderConnection { connection ->
            connection.usePrepared("SELECT name FROM sqlite_master WHERE type='table'") { statement ->
                buildList { while (statement.step()) add(statement.getText(0)) }
            }
        }
        assertTrue("remote_songs" in names)
        assertFalse("songs" in names)
        assertFalse("albums" in names)
    }

    @Test fun clearingDeviceRemovesEveryCacheFamilyAndLeavesOtherDevice() = runBlocking<Unit> {
        for (device in listOf("a", "b")) {
            dao.putDevice(RemoteDeviceCacheEntity(device, device, "ANDROID"))
            store.putSongs(device, listOf(song("1")))
            store.putAlbums(device, listOf(RemoteAlbumDto("1")))
            store.putArtists(device, listOf(RemoteArtistDto("1")))
            store.putGenres(device, listOf(RemoteGenreDto("1")))
            store.putFolders(device, listOf(RemoteFolderDto("1")))
            store.putPlaylists(device, listOf(RemotePlaylistDto("1")))
            store.putPlaylistItems(device, "1", listOf(RemotePlaylistItemDto("i", "1", 0)))
            store.putFavorites(device, listOf(RemoteFavoriteDto("song", "1", true)))
            store.putHistory(device, listOf(RemoteHistoryEntryDto("1", "1", 10)))
            store.putStats(device, RemoteStatsDto(topSongIds = listOf("1")))
            store.putLyrics(device, RemoteLyricsDto("1", RemoteLyricsKind.PLAIN, text = "words"))
            dao.putArtwork(RemoteArtworkCacheEntity(device, "song", "1", 160, "r1", "etag", "$device.jpg"))
            dao.beginSnapshot(device, "songs", 1)
            dao.recordSnapshotPage(device, "songs", listOf("1"), null)
        }
        assertEquals(listOf("a.jpg"), store.clearDevice("a"))
        assertEquals(0, dao.songCount("a"))
        assertEquals(1, dao.songCount("b"))
        assertTrue(dao.artwork("a").isEmpty())
        assertEquals(1, dao.artwork("b").size)
        assertNull(dao.syncState("a", "songs"))
        assertNotNull(dao.syncState("b", "songs"))
        assertTrue(dao.playlistItems("a", "1").first().isEmpty())
        assertTrue(dao.favorites("a").first().isEmpty())
        assertTrue(dao.history("a", 10).first().isEmpty())
        assertNull(dao.stats("a").first())
        assertNull(dao.lyrics("a", "1").first())
        for (entity in listOf(RemoteEntityType.ALBUM, RemoteEntityType.ARTIST, RemoteEntityType.GENRE,
            RemoteEntityType.FOLDER, RemoteEntityType.PLAYLIST)) {
            assertNull(store.row("a", entity, "1"))
            assertNotNull(store.row("b", entity, "1"))
        }
        assertEquals(listOf("b"), dao.devices().first().map { it.remoteDeviceId })
    }

    @Test fun tenThousandRowsAreSortedAndPagedLocally() = runBlocking<Unit> {
        repeat(20) { page ->
            store.putSongs("large", List(500) { offset ->
                val index = page * 500 + offset
                song(index.toString(), "Song " + (9999 - index).toString().padStart(5, '0'))
                    .copy(durationMs = index.toLong(), year = 2000 + index % 25, playCount = index.toLong())
            })
        }
        assertEquals(10_000, dao.songCount("large"))
        for (sort in SortOrder.entries) {
            val source = store.pagedSongs("large", RemoteSongQuery(sort = sort))
            val loaded = source.load(PagingSource.LoadParams.Refresh(key = null, loadSize = 50, placeholdersEnabled = true))
            assertTrue("$sort returned $loaded", loaded is PagingSource.LoadResult.Page)
            val page = loaded as PagingSource.LoadResult.Page
            assertEquals(50, page.data.size)
            if (sort == SortOrder.TITLE_ASC) assertEquals("song 00000", page.data.first().title)
            if (sort == SortOrder.DURATION_DESC) assertEquals(9999L, page.data.first().durationMs)
            source.invalidate()
        }
    }

    @Test fun cacheSearchRelationsAndFavoritesUseDeviceScopedQueries() = runBlocking<Unit> {
        store.putSongs("a", listOf(song("1", "100%_ Song"), song("2", "Ordinary")))
        store.putSongs("b", listOf(song("1", "Private")))
        assertEquals(listOf("1"), store.search("a", "100%_").map { it.remoteId })
        assertEquals(2, store.search("a", "artist").size)
        assertEquals(2, store.search("a", "album").size)
        assertTrue(store.search("a", "Private").isEmpty())
        assertTrue(store.search("a", "%' OR 1=1 --").isEmpty())
        assertEquals(2, store.observeSongs("a", RemoteSongQuery(artistId = "artist")).first().size)
        assertEquals(2, store.observeSongs("a", RemoteSongQuery(genreId = "genre", folderId = "folder")).first().size)
        store.putFavorites("a", listOf(RemoteFavoriteDto("song", "2", true)))
        assertEquals(listOf("2"), store.observeSongs("a", RemoteSongQuery(favoritesOnly = true)).first().map { it.remoteId })
        store.putFavorites("a", listOf(RemoteFavoriteDto("song", "2", false)))
        assertTrue(store.observeSongs("a", RemoteSongQuery(favoritesOnly = true)).first().isEmpty())
    }

    @Test fun completedSnapshotPrunesMissingRowsWhileKeepingExistingIds() = runBlocking<Unit> {
        store.putSongs("a", listOf(song("1"), song("2")))
        val id = dao.song("a", "1")!!.cacheId
        dao.beginSnapshot("a", "songs", 8)
        store.putSongs("a", listOf(song("1", "Updated", 8)))
        dao.recordSnapshotPage("a", "songs", listOf("1"), null)
        assertEquals(2, dao.songCount("a"))
        dao.finishSnapshot("a", "songs", 123)
        assertEquals(1, dao.songCount("a"))
        assertEquals(id, dao.song("a", "1")!!.cacheId)
        assertNull(dao.song("a", "2"))
        assertTrue(dao.syncState("a", "songs")!!.complete)
        assertEquals(8L, dao.syncState("a", "songs")!!.revision)
        assertEquals(123L, dao.syncState("a", "songs")!!.lastSyncMs)
    }

    @Test fun playlistItemIdentityPreservesDuplicatesAndOrder() = runBlocking<Unit> {
        store.putPlaylistItems("a", "p", listOf(RemotePlaylistItemDto("i1", "same", 0), RemotePlaylistItemDto("i2", "same", 1)))
        store.putPlaylistItems("a", "p", listOf(RemotePlaylistItemDto("i1", "same", 1), RemotePlaylistItemDto("i2", "same", 0)))
        assertEquals(listOf("i2", "i1"), dao.playlistItems("a", "p").first().map { it.itemId })
    }
}
