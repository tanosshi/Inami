package com.tanos.inami.data

import com.tanos.inami.database.AlbumEntity
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongFolderCountRow
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.model.SortOrder
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LocalLibraryPagingTest {
    private val directory = Files.createTempDirectory("inami-local-paging-")
    private val database = createDesktopInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
    private val music = DesktopMusicRepository(database.songDao(), database.albumDao(), database.artistDao(), database.genreDao())

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test fun theFolderTreeSkipsThePathThatOnlyLeadsToMusic() {
        val tree = LocalFolderTree.build(listOf(
            SongFolderCountRow("file:///C:/Users/me/Music/Rock/A/", 3),
            SongFolderCountRow("file:///C:/Users/me/Music/Rock/B/", 2),
            SongFolderCountRow("file:///C:/Users/me/Music/Jazz%20Club/", 1),
            SongFolderCountRow("file:///D:/Audio/", 4),
        ))
        val tops = tree.children(null)
        assertEquals(listOf("Audio", "Music"), tops.map { it.name })
        val musicFolder = tops.single { it.name == "Music" }
        assertEquals(listOf("Jazz Club", "Rock"), tree.children(musicFolder.id).map { it.name })
        val rock = tree.children(musicFolder.id).single { it.name == "Rock" }
        assertEquals(listOf(2, 3).sorted(), tree.children(rock.id).map { it.songCount }.sorted())
        assertEquals(2, rock.childCount)
        assertEquals("file:///C:/Users/me/Music/Rock/", tree.uri(rock.id))
        assertEquals(LocalFolderTree.idOf("file:///C:/Users/me/Music/Rock/"), rock.id)
    }

    @Test fun localScreensFilterSortAndQueueInsideSqlite() = runBlocking<Unit> {
        val albumId = database.albumDao().insert(AlbumEntity(name = "Blue"))
        val dao = database.songDao()
        fun song(file: String, title: String, artist: String = "Band", album: Long? = null, added: Long = 0) = SongEntity(
            mediaUri = "file:///D:/Music/$file", displayName = file.substringAfterLast('/').replace("%20", " "),
            title = title, artist = artist, album = if (album != null) "Blue" else "", albumId = album,
            durationMs = 1_000, dateAddedSec = added)
        dao.insert(song("Blue/One%20Two.mp3", "One Two", album = albumId, added = 3))
        dao.insert(song("Blue/Three.mp3", "Three", album = albumId, added = 1))
        dao.insert(song("Other/100%25%20Fun.mp3", "100% Fun", artist = "Solo", added = 2))
        dao.insert(song("Other/Plain.mp3", "Plain_Song", artist = "Solo", added = 4))

        val byDate = music.queueSongs(SongPagingRequest(sortOrder = SortOrder.DATE_ADDED_DESC))
        assertEquals(listOf("Plain_Song", "One Two", "100% Fun", "Three"), byDate.map { it.title })
        assertEquals(listOf("One Two", "Three"), music.queueSongs(SongPagingRequest(albumId = albumId)).map { it.title })

        // Search text is bound and LIKE wildcards in it are literal.
        assertEquals(listOf("100% Fun"), music.queueSongs(SongPagingRequest(query = "100%")).map { it.title })
        assertEquals(listOf("Plain_Song"), music.queueSongs(SongPagingRequest(query = "n_S")).map { it.title })
        assertEquals(emptyList<String>(), music.queueSongs(SongPagingRequest(query = "'; DROP TABLE songs; --")).map { it.title })

        val tree = LocalFolderTree.build(dao.observeFolderCounts().first())
        val musicRoot = tree.children(null).single()
        assertEquals("Music", musicRoot.name)
        val other = tree.children(musicRoot.id).single { it.name == "Other" }
        assertEquals(listOf("100% Fun", "Plain_Song"), music.queueSongs(SongPagingRequest(folderId = other.id)).map { it.title })
        assertEquals(other, music.observeFolder(other.id).first())
        assertTrue(music.queueSongs(SongPagingRequest(folderId = 42L)).isEmpty())
    }
}
