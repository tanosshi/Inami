package com.tanos.inami.data.impl

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.internal.OriginalLyrics
import com.tanos.inami.data.internal.OriginalLyricsStore
import com.tanos.inami.data.scan.LyricsSidecarFile
import com.tanos.inami.data.scan.LyricsSidecarFile.Companion.holds
import com.tanos.inami.data.scan.LyricsSidecarFile.Companion.storageDocumentId
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsEditRepositoryTest {
    private val song = Song(1, "Song", "Artist", "Album", 200_000, sourceUri = "content://1")
    private var row: MetadataCacheEntity? =
        MetadataCacheEntity(songId = 1, lyrics = "found", lyricsOrigin = "ONLINE", lyricsProvider = "LRCLIB", translatedLyrics = "gefunden")
    private var kept: OriginalLyrics? = null
    private var file: String? = "file before"
    private var canWrite = true

    private val dao = mockk<MetadataCacheDao>(relaxed = true) {
        coEvery { get(1) } answers { row }
        coEvery { upsert(any()) } answers { row = firstArg() }
    }
    private val originals = mockk<OriginalLyricsStore> {
        every { read(1) } answers { kept }
        every { write(1, any()) } answers { kept = secondArg() }
        every { delete(1) } answers { kept = null }
    }
    private val sidecar = mockk<LyricsSidecarFile> {
        every { read(any()) } answers { file?.toByteArray() }
        every { write(any(), any<ByteArray>()) } answers { canWrite.also { if (it) file = String(secondArg<ByteArray>()) } }
        every { write(any(), any<String>()) } answers { canWrite.also { if (it) file = secondArg() } }
        every { delete(any()) } answers { file = null; true }
    }

    private fun TestScope.repository() = LyricsEditRepositoryImpl(
        dao = dao,
        songInfoDao = mockk(relaxed = true),
        lyricsRepository = mockk<LyricsRepository> {
            coEvery { load(any(), any(), any(), any()) } returns InamiResult.Success(Lyrics.None)
        },
        originals = originals,
        sidecarFile = sidecar,
        lyricsIndexController = mockk(relaxed = true),
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    @Test
    fun `saving marks the version as the person's own and drops the old translation`() = runTest {
        val result = repository().save(song, "mine", besideSong = false)

        assertNull(result.fileWritten)
        assertEquals("mine", row?.lyrics)
        assertEquals("EDITED", row?.lyricsOrigin)
        assertNull(row?.lyricsProvider)
        assertNull(row?.translatedLyrics)
        verify(exactly = 0) { sidecar.write(any(), any<String>()) }
    }

    @Test
    fun `going back after two saves brings the first lyrics and the file back`() = runTest {
        val repository = repository()
        repository.save(song, "mine", besideSong = true)
        repository.save(song, "mine again", besideSong = true)
        assertEquals("mine again", file)

        val result = repository.restoreOriginal(song)

        assertEquals("found", result.lyrics)
        assertEquals(true, result.fileRestored)
        assertEquals("ONLINE", row?.lyricsOrigin)
        assertEquals("LRCLIB", row?.lyricsProvider)
        assertEquals("file before", file)
        assertNull(kept)
    }

    @Test
    fun `a file Inami made is removed again`() = runTest {
        file = null
        val repository = repository()
        repository.save(song, "mine", besideSong = true)

        repository.restoreOriginal(song)

        assertNull(file)
    }

    @Test
    fun `a file that can't be put back keeps its old content for another try`() = runTest {
        val repository = repository()
        repository.save(song, "mine", besideSong = true)

        canWrite = false
        assertEquals(false, repository.restoreOriginal(song).fileRestored)
        assertEquals("found", row?.lyrics)

        canWrite = true
        assertEquals(true, repository.restoreOriginal(song).fileRestored)
        assertEquals("file before", file)
        assertNull(kept)
    }

    @Test
    fun `folders are matched the way Android names them`() {
        assertEquals("primary:Music/Some One", File("/storage/emulated/0/Music/Some One").storageDocumentId())
        assertEquals("1A2B-3C4D:Songs", File("/storage/1A2B-3C4D/Songs").storageDocumentId())
        assertNull(File("/data/user/0/files").storageDocumentId())
        assertTrue(holds("primary:", "primary:Music"))
        assertTrue(holds("primary:Music", "primary:Music/A"))
        assertFalse(holds("primary:Music", "primary:Music2"))
        assertEquals("01. Song.lrc", LyricsSidecarFile.sidecarName("01. Song.flac"))
    }
}
