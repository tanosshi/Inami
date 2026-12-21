package com.tanos.inami.data.scan

import android.app.Application
import androidx.room.Room
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.internal.ReplayGainReader
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.model.DuplicateRules
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LibraryIndexerTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), InamiDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val songs = db.songDao()
    private val mediaStore = mockk<MediaStoreScanner> { coEvery { fileKeys() } returns emptyMap() }
    private val indexer = LibraryIndexer(
        songDao = songs,
        artistDao = db.artistDao(),
        albumDao = db.albumDao(),
        genreCurator = mockk(relaxed = true),
        replayGainReader = mockk<ReplayGainReader> { every { read(any()) } returns ReplayGainReader.Gains(null, null) },
        embeddedTagReader = mockk(relaxed = true) {
            every { enrich(any()) } answers { firstArg() }
            every { isUsableArtwork(any()) } returns true
        },
        mediaStoreScanner = mediaStore,
        ioDispatcher = Dispatchers.IO,
    )

    @After
    fun tearDown() = db.close()

    private val everything = ScanCoverage(mediaStore = true, folders = true)
    private val foldersOnly = ScanCoverage(mediaStore = false, folders = true)
    private val mediaStoreOnly = ScanCoverage(mediaStore = true, folders = false)

    @Test
    fun `a scan of one source keeps the songs of the other`() = runBlocking {
        indexer.index(listOf(own, downloaded), everything)

        assertEquals(0, indexer.index(listOf(downloaded), foldersOnly).removed)
        assertEquals(0, indexer.index(listOf(own), mediaStoreOnly).removed)
        assertEquals(setOf(own.id, downloaded.id), shown())
    }

    @Test
    fun `a file missing from its own source goes and comes back as the same song`() = runBlocking {
        indexer.index(listOf(own, downloaded), everything)
        songs.update(songs.getById(downloaded.id)!!.copy(title = "Better title"))

        assertEquals(1, indexer.index(emptyList(), foldersOnly).removed)
        assertEquals(setOf(own.id), shown())
        assertEquals(1, indexer.index(listOf(downloaded), foldersOnly).added)
        assertEquals("Better title", songs.getById(downloaded.id)!!.title)
        assertEquals(setOf(own.id, downloaded.id), shown())
    }

    @Test
    fun `a folder that can't be opened keeps its songs`() = runBlocking {
        indexer.index(listOf(downloaded), everything)
        indexer.index(emptyList(), foldersOnly.copy(unreadableFolders = setOf(TREE)))
        assertEquals(setOf(downloaded.id), shown())
    }

    @Test
    fun `a scan leaves recycled songs in the bin`() = runBlocking {
        indexer.index(listOf(own, downloaded), everything)
        songs.recycle(listOf(own.id), deletedAtSec = 5)

        indexer.index(listOf(own, downloaded), everything)
        indexer.refreshOnLaunch(listOf(own))
        assertEquals(setOf(downloaded.id), shown())
        assertEquals(listOf(own.id), songs.recycledIds(listOf(own.id)))
    }

    @Test
    fun `two rows of one file are one song even when their tags differ`() = runBlocking {
        val listed = own.copy(id = 9, sourceUri = "content://media/external/audio/media/9", title = "Untagged")
        coEvery { mediaStore.fileKeys() } returns mapOf(9L to "primary:music/inami/song.flac")
        indexer.index(listOf(listed, downloaded), everything)

        assertEquals(1, indexer.hideDuplicates(DuplicateRules()))
        assertEquals("the downloaded row stays, so its audio isn't measured again", setOf(downloaded.id), shown())
        indexer.hideDuplicates(DuplicateRules())
        assertEquals(setOf(downloaded.id), shown())
        assertEquals("a hidden copy is not a new song", 0, indexer.index(listOf(listed, downloaded), everything).added)
        assertEquals(1, shown().size)
    }

    @Test
    fun `a quiet scan reports nothing`() = runBlocking {
        indexer.index(listOf(own), quiet = true)
        assertEquals(ScanState.Idle, indexer.scanState.value)
        assertEquals(setOf(own.id), shown())
    }

    private suspend fun shown() = songs.getAllActive().mapTo(HashSet()) { it.id }

    private val own = item(1, "content://media/external/audio/media/1", "Mine")
    private val downloaded = item(-7, "$TREE/document/primary%3AMusic%2Finami%2Fsong.flac", "Downloaded")

    private fun item(id: Long, uri: String, title: String) = RawScanItem(
        id = id,
        displayName = "$title.flac",
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 200_000,
        trackNumber = 1,
        year = 2020,
        sourceUri = uri,
        artworkUri = null,
        dateModifiedSec = 10,
        sizeBytes = 1_000_000,
    )

    private companion object {
        const val TREE = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2Finami"
    }
}
