package com.tanos.inami.data

import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.platform.FilePicker
import com.tanos.inami.platform.PathRef
import com.tanos.inami.platform.PlatformPaths
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.prefs.Preferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class DesktopLibraryManagerTest {
    @Test
    fun `scan indexes supported files into shared room database`() {
        val directory = Files.createTempDirectory("inami-library-")
        val musicDirectory = Files.createDirectories(directory.resolve("Music"))
        val audioFile = Files.createFile(musicDirectory.resolve("Artist - Track.mp3"))
        Files.writeString(musicDirectory.resolve("Artist - Track.lrc"), "[00:00.50]Inami on Windows")
        Files.createFile(musicDirectory.resolve("ignore.txt"))
        val database = createDesktopInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
        val preferences = Preferences.userRoot().node("com/tanos/inami/tests/${UUID.randomUUID()}")
        preferences.put("libraryRoots", musicDirectory.toString())

        try {
            val manager = DesktopLibraryManager(
                scanner = DesktopLibraryScanner(),
                filePicker = NoOpFilePicker,
                paths = TestPaths(directory),
                preferences = preferences,
                songDao = database.songDao(),
                artistDao = database.artistDao(),
                albumDao = database.albumDao(),
                genreDao = database.genreDao(),
                metadataCacheDao = database.metadataCacheDao(),
            )

            runBlocking { manager.scan() }

            val indexed = runBlocking { database.songDao().getByUri(audioFile.toUri().toString()) }
            assertNotNull(indexed)
            assertEquals("Track", indexed?.title)
            assertEquals("Artist", indexed?.artist)
            assertEquals(1, manager.state.value.discoveredFileCount)
            assertEquals(1, manager.state.value.indexedFileCount)
            assertEquals("[00:00.50]Inami on Windows", runBlocking { database.metadataCacheDao().get(indexed!!.id) }?.lyrics)
        } finally {
            database.close()
            preferences.removeNode()
            directory.toFile().deleteRecursively()
        }
    }
}

private object NoOpFilePicker : FilePicker {
    override suspend fun pickDirectory(initialDirectory: PathRef?): PathRef? = null
    override suspend fun pickFile(extensions: Set<String>): PathRef? = null
}

private class TestPaths(root: Path) : PlatformPaths {
    private val cache = Files.createDirectories(root.resolve("cache"))
    override val appDataDirectory = PathRef(root.toString())
    override val cacheDirectory = PathRef(cache.toString())
    override val databasePath = PathRef(root.resolve(InamiDatabase.NAME).toString())
    override val artworkCacheDirectory = PathRef(Files.createDirectories(cache.resolve("artwork")).toString())
    override val waveformCacheDirectory = PathRef(Files.createDirectories(cache.resolve("waveforms")).toString())
}
