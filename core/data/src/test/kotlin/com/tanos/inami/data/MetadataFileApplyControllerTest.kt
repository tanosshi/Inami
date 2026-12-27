package com.tanos.inami.data

import android.content.Context
import com.tanos.inami.data.impl.LocalFolderIndex
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.work.FileWriteQueue
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import com.tanos.inami.model.EditedField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class MetadataFileApplyControllerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val songs = (1L..5L).associateWith(::song)
    private val written = mutableListOf<Long>()
    private val repository = mockk<MetadataRepository> {
        every { observeFileSongIds() } returns flowOf(songs.keys.toList())
        coEvery { songsForFiles(any()) } answers { firstArg<List<Long>>().mapNotNull(songs::get) }
        every { observe(any()) } returns flowOf(null)
        coEvery { cachedArtworkUri(any()) } returns null
    }
    private val tags = mockk<TagEditRepository> {
        coEvery { finishInterrupted() } returns Unit
        coEvery { write(any()) } answers {
            written += firstArg<TagEditRequest>().songId
            TagWriteResult.Success
        }
    }
    private val oldInfo = mockk<OldFileInfoRepository>(relaxed = true) { every { summary } returns MutableStateFlow(OldFileInfo()) }
    private val folders = mockk<LocalFolderIndex>()
    private val queue = mockk<FileWriteQueue>(relaxed = true)

    @Test
    fun `only the chosen fields are written and stand-in names never`() {
        val request = enrichedTagEditRequest(
            song = song(7).copy(title = "Library title", artist = "Unknown Artist", trackNumber = 3),
            metadata = metadata(title = "Found title", lyrics = "Words", genres = listOf("Alternative", "Rock")),
            artworkPath = "/cache/artwork.jpg",
            fields = setOf(FileInfoField.NAMES, FileInfoField.GENRES),
        )

        assertEquals("Found title", request.newTitle)
        assertNull(request.newArtist)
        assertEquals("Alternative, Rock", request.newGenre)
        assertNull(request.newLyrics)
        assertNull(request.newArtworkPath)
        assertNull(request.newTrackNumber)
    }

    @Test
    fun `every song is written once and a failure doesn't hold up the rest`() = runTest {
        coEvery { tags.write(match { it.songId == 2L }) } throws IllegalStateException("bad file")
        val controller = controller()
        controller.start(FileWriteRequest())
        advanceUntilIdle()

        val end = controller.run { _, _ -> }

        assertEquals(FileWriteEnd.Finished(applied = 4, failed = 1, restoring = false), end)
        assertEquals(listOf(1L, 3L, 4L, 5L), written)
        advanceUntilIdle()
        assertEquals(5, (controller.state.value.phase as MetadataFileApplyPhase.Completed).total)
        assertNull(store().load())
    }

    @Test
    fun `info typed for several songs is written into those songs only`() = runTest {
        val requests = mutableListOf<TagEditRequest>()
        coEvery { tags.write(capture(requests)) } answers {
            if (firstArg<TagEditRequest>().songId == 2L) TagWriteResult.Failed("read-only") else TagWriteResult.Success
        }
        val controller = controller()
        controller.start(
            FileWriteRequest(keepOldInfo = false, change = SharedTagChange(artist = "Aimer", year = 2016), songIds = listOf(4L, 2L)),
        )
        advanceUntilIdle()

        controller.run { _, _ -> }
        advanceUntilIdle()

        assertEquals(listOf(2L, 4L), requests.map { it.songId })
        assertEquals(setOf(EditedField.ARTIST, EditedField.YEAR), requests.first().typedFields)
        assertTrue(requests.all { it.userEdit && it.newArtist == "Aimer" && it.newAlbum == null && it.newTitle == null })
        val done = controller.state.value.phase as MetadataFileApplyPhase.Completed
        assertEquals(1 to 1, done.applied to done.failed)
        assertEquals(listOf(songs.getValue(2L).title), done.failedTitles)
    }

    @Test
    fun `a run goes on after the app was ended`() = runTest {
        store().save(FileWriteRun(id = "a", request = FileWriteRequest(), total = 5, applied = 2, last = "2"))
        val controller = controller()
        advanceUntilIdle()
        verify(exactly = 1) { queue.resume() }

        controller.run { _, _ -> }

        assertEquals(listOf(3L, 4L, 5L), written)
        advanceUntilIdle()
        assertEquals(MetadataFileApplyPhase.Completed(applied = 5, failed = 0, total = 5), controller.state.value.phase)
    }

    @Test
    fun `a file that needs an OK waits, and one that stays closed is counted instead of asked again`() = runTest {
        coEvery { tags.write(match { it.songId == 3L }) } returns TagWriteResult.NeedsSafGrant(null)
        val controller = controller()
        controller.start(FileWriteRequest())
        advanceUntilIdle()

        assertEquals(FileWriteEnd.NeedsAccess, controller.run { _, _ -> })
        advanceUntilIdle()
        val waiting = controller.state.value.phase as MetadataFileApplyPhase.PermissionDenied
        assertEquals(FileWriteAccess.Folder, waiting.access)
        assertEquals(2, waiting.completed)

        controller.resumeAfterPermissionGrant()
        advanceUntilIdle()
        assertEquals(FileWriteEnd.Finished(applied = 4, failed = 1, restoring = false), controller.run { _, _ -> })
        assertEquals(listOf(1L, 2L, 4L, 5L), written)
    }

    @Test
    fun `stopping keeps what is written and a new run isn't disturbed by the old one`() = runTest {
        val release = CompletableDeferred<Unit>()
        coEvery { tags.write(match { it.songId == 2L }) } coAnswers {
            release.await()
            TagWriteResult.Success
        }
        val controller = controller()
        controller.start(FileWriteRequest())
        advanceUntilIdle()
        val first = async { controller.run { _, _ -> } }
        advanceUntilIdle()

        controller.stop()
        advanceUntilIdle()
        assertEquals(1, (controller.state.value.phase as MetadataFileApplyPhase.Completed).applied)
        controller.start(FileWriteRequest(fields = setOf(FileInfoField.YEAR)))
        advanceUntilIdle()
        release.complete(Unit)

        assertEquals(FileWriteEnd.NothingToDo, first.await())
        assertEquals(setOf(FileInfoField.YEAR), store().load()?.request?.fields)
        assertTrue(controller.state.value.phase is MetadataFileApplyPhase.Applying)
    }

    @Test
    fun `only songs in the chosen folders are written`() = runTest {
        val snapshot = LocalFolderSnapshot.build(mapOf(1L to "a/x/", 2L to "a/y/", 3L to "a/y/z/", 4L to "b/", 5L to "b/"))
        every { folders.snapshots } returns flowOf(snapshot)
        val controller = controller()
        controller.start(FileWriteRequest(folderIds = setOf(LocalFolderTree.idOf("a/y/"))))
        advanceUntilIdle()

        controller.run { _, _ -> }

        assertEquals(listOf(2L, 3L), written)
    }

    @Test
    fun `putting back goes through the old info`() = runTest {
        coEvery { oldInfo.keys() } returns listOf("x", "y")
        coEvery { oldInfo.find(any()) } answers { OldSongTags(sourceUri = "content://docs/${firstArg<String>()}", title = "Old") }
        coEvery { oldInfo.putBack(any()) } returns TagWriteResult.Success
        val controller = controller()
        controller.putOldInfoBack()
        advanceUntilIdle()

        assertEquals(FileWriteEnd.Finished(applied = 2, failed = 0, restoring = true), controller.run { _, _ -> })
        coVerify(exactly = 1) { oldInfo.deleteUnusedCovers() }
        assertTrue(written.isEmpty())
    }

    private fun TestScope.store() = FileWriteRunStore(
        context = mockk<Context> { every { noBackupFilesDir } returns folder.root },
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun TestScope.controller() = MetadataFileApplyController(
        metadataRepository = repository,
        tagEditRepository = tags,
        oldFileInfo = oldInfo,
        folders = folders,
        runs = store(),
        queue = { queue },
        applicationScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()),
    )

    private fun song(id: Long) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000,
        sourceUri = "content://com.android.externalstorage.documents/tree/a/document/$id.mp3",
    )

    private fun metadata(title: String?, lyrics: String?, genres: List<String>) = MetadataResult(
        title = title,
        artist = null,
        album = null,
        artworkUrl = null,
        lyrics = lyrics,
        releaseDate = null,
        genres = genres,
        artistMbid = null,
        artistCountry = null,
        sources = emptyList(),
        notes = emptyList(),
    )
}
