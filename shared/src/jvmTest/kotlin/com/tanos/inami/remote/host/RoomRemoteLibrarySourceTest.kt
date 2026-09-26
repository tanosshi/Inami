package com.tanos.inami.remote.host

import com.tanos.inami.data.DesktopFavoritesRepository
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.remote.host.desktop.DesktopRemoteFolderResolver
import com.tanos.inami.remote.protocol.RemoteEntityType
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RoomRemoteLibrarySourceTest {
    private val directory = Files.createTempDirectory("inami-host-library-")
    private val database = createDesktopInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
    private val favorites = DesktopFavoritesRepository(directory.resolve("favorites.json"))
    private val folders = DesktopRemoteFolderResolver(directory.resolve("remote-folder.key"))
    private val source = RoomRemoteLibrarySource(database, database.songDao(), database.albumDao(), database.artistDao(),
        database.genreDao(), database.playlistDao(), database.playStatsDao(), database.metadataCacheDao(), favorites,
        RemotePlaylistRevisions(database.playlistDao()), RemoteHostSmartPlaylists.NONE, folders)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun cleanup() {
        scope.cancel()
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun song(uri: String, title: String) =
        SongEntity(mediaUri = uri, displayName = title, title = title, artist = "Air", album = "Moon Safari", durationMs = 200_000)

    @Test fun songsSayWhetherTheHostStoresThemOrOnlyLinksToThem() = runBlocking<Unit> {
        val stored = database.songDao().insert(song("file:///C:/Music/01.flac", "Stored"))
        val online = database.songDao().insert(song("https://music.youtube.com/watch?v=abc", "Online"))
        val downloaded = source.songsByIds(listOf(stored, online).map(Long::toString)).associate { it.id to it.downloaded }
        assertEquals(mapOf(stored.toString() to true, online.toString() to false), downloaded)
    }

    @Test fun windowsSongsArePagedWithDriveFoldersAndNoPaths() = runBlocking<Unit> {
        val dao = database.songDao()
        val first = dao.insert(song("file:///C:/Music/Air/Moon%20Safari/01.flac", "La femme d'argent"))
        val second = dao.insert(song("file:///D:/Other/02.mp3", "Sexy Boy"))
        val third = dao.insert(song("file://nas/share/03.mp3", "Kelly Watch the Stars"))

        val page = source.songs(null, 2)
        assertEquals(listOf(first, second).map(Long::toString), page.items.map { it.id })
        assertEquals(second.toString(), page.nextCursor)
        assertEquals(listOf(third.toString()), source.songs(page.nextCursor, 2).items.map { it.id })

        val folderOf = source.songsByIds(listOf(first, second, third).map(Long::toString)).associate { it.id to it.folderId }
        assertEquals(3, folderOf.values.toSet().size)
        val catalog = source.folders(null, 500).items
        val names = catalog.mapNotNull { it.name }.toSet()
        assertTrue(names.toString(), names.containsAll(listOf("Drive C:", "Drive D:", "Music", "Air", "Moon Safari", "Other", "Other music")))
        // IDs are opaque; no path or drive letter reaches a client.
        assertTrue(catalog.all { it.id.length == 64 && it.id.all { c -> c in '0'..'9' || c in 'a'..'f' } })
        // The same key file gives the same IDs next time.
        assertEquals(folders.tree.folderId(RemoteFolderLocations.windowsFile("C:\\Music\\Air\\Moon Safari\\01.flac")),
            DesktopRemoteFolderResolver(directory.resolve("remote-folder.key")).tree
                .folderId(RemoteFolderLocations.windowsFile("file:///C:/Music/Air/Moon%20Safari/01.flac")))
    }

    @Test fun changesFollowTheDatabaseAndFavourites() = runBlocking<Unit> {
        val dao = database.songDao()
        val first = dao.insert(song("file:///C:/Music/01.flac", "One"))
        val received = CopyOnWriteArrayList<RemoteHostChange>()
        scope.launch { source.changes.collect { received += it } }
        delay(300)

        favorites.setFavorite(first, true)
        withTimeout(5_000) { while (RemoteHostChange.Upserted(RemoteEntityType.SONG, setOf(first.toString())) !in received) delay(10) }
        assertTrue(RemoteHostChange.Invalidated(RemoteEntityType.FAVORITE) in received)
        assertEquals(true, source.songsByIds(listOf(first.toString())).single().favourite)

        dao.insert(song("file:///C:/Music/02.flac", "Two"))
        withTimeout(5_000) { while (RemoteHostChange.Invalidated(RemoteEntityType.SONG) !in received) delay(10) }
        assertTrue(RemoteHostChange.Invalidated(RemoteEntityType.FOLDER) in received)
    }

    @Test fun windowsLocationsKeepDrivesAndSendSharesToOtherMusic() {
        fun where(file: String) = RemoteFolderLocations.windowsFile(file).let { it.storage to it.segments }
        assertEquals("drive:C" to listOf("Music", "Air"), where("c:\\Music\\Air\\song.flac"))
        assertEquals("drive:D" to listOf("Music"), where("file:///D:/Music/song.flac"))
        assertEquals("drive:E" to listOf(""), where("E:\\song.flac"))
        assertEquals("unknown:windows" to listOf("Other music"), where("\\\\nas\\share\\song.flac"))
        assertEquals("unknown:windows" to listOf("Other music"), where("file://nas/share/song.flac"))
        assertEquals("unknown:windows" to listOf("Other music"), where("song.flac"))
        assertEquals("unknown:windows" to listOf("Other music"), where("relative\\song.flac"))
        assertEquals("unknown:windows", RemoteFolderLocations.windowsFile(null).storage)
    }
}
