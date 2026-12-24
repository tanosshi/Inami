package com.tanos.inami.data

import android.content.Context
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MetadataFileApplyControllerTest {

    @Test
    fun `request contains enriched fields and cached artwork`() {
        val request = enrichedTagEditRequest(
            song = song(7, title = "Library title"),
            metadata = metadata(
                title = "Enriched title",
                artist = "Enriched artist",
                album = "Enriched album",
                lyrics = "Enriched lyrics",
                genres = listOf("Alternative", "Rock"),
            ),
            artworkPath = "/cache/artwork.jpg",
        )

        assertEquals("Enriched title", request.newTitle)
        assertEquals("Enriched artist", request.newArtist)
        assertEquals("Enriched album", request.newAlbum)
        assertEquals("Alternative, Rock", request.newGenre)
        assertEquals("Enriched lyrics", request.newLyrics)
        assertEquals("/cache/artwork.jpg", request.newArtworkPath)
    }

    @Test
    fun `applies enriched songs sequentially and completes`() = runTest {
        val songs = listOf(song(1), song(2))
        val metadataRepository = mockk<MetadataRepository>()
        val tagEditRepository = mockk<TagEditRepository>()
        every { metadataRepository.observeEnrichedSongs() } returns MutableStateFlow(songs)
        songs.forEach { item ->
            every { metadataRepository.observe(item.id) } returns flowOf(metadata())
        }
        coEvery { metadataRepository.cachedArtworkUri(any()) } returns null
        coEvery { tagEditRepository.write(any()) } returns TagWriteResult.Success
        val controller = controller(metadataRepository, tagEditRepository)

        controller.start()
        advanceUntilIdle()

        val completed = controller.state.value.phase
        assertTrue(completed is MetadataFileApplyPhase.Completed)
        completed as MetadataFileApplyPhase.Completed
        assertEquals(2, completed.applied)
        assertEquals(0, completed.failed)
        coVerifyOrder {
            tagEditRepository.write(match { it.songId == 1L })
            tagEditRepository.write(match { it.songId == 2L })
        }
    }

    @Test
    fun `not now ends the queue and leaves the rest alone`() = runTest {
        val songs = listOf(song(1), song(2), song(3))
        val metadataRepository = mockk<MetadataRepository>()
        val tagEditRepository = mockk<TagEditRepository>()
        every { metadataRepository.observeEnrichedSongs() } returns MutableStateFlow(songs)
        songs.forEach { item -> every { metadataRepository.observe(item.id) } returns flowOf(metadata()) }
        coEvery { metadataRepository.cachedArtworkUri(any()) } returns null
        coEvery { tagEditRepository.write(match { it.songId == 1L }) } returns TagWriteResult.Success
        coEvery { tagEditRepository.write(match { it.songId == 2L }) } returns TagWriteResult.NeedsSafGrant("Music")
        val controller = controller(metadataRepository, tagEditRepository)

        controller.start()
        advanceUntilIdle()
        assertTrue(controller.state.value.phase is MetadataFileApplyPhase.PermissionDenied)
        controller.stop()
        advanceUntilIdle()

        assertEquals(MetadataFileApplyPhase.Completed(applied = 1, failed = 0, total = 3), controller.state.value.phase)
        coVerify(exactly = 0) { tagEditRepository.write(match { it.songId == 3L }) }
    }

    @Test
    fun `write failure is counted and remaining songs continue`() = runTest {
        val songs = listOf(song(10), song(11))
        val metadataRepository = mockk<MetadataRepository>()
        val tagEditRepository = mockk<TagEditRepository>()
        every { metadataRepository.observeEnrichedSongs() } returns MutableStateFlow(songs)
        songs.forEach { item ->
            every { metadataRepository.observe(item.id) } returns flowOf(metadata())
        }
        coEvery { metadataRepository.cachedArtworkUri(any()) } returns null
        coEvery { tagEditRepository.write(match { it.songId == 10L }) } throws IllegalStateException("bad file")
        coEvery { tagEditRepository.write(match { it.songId == 11L }) } returns TagWriteResult.Success
        val controller = controller(metadataRepository, tagEditRepository)

        controller.start()
        advanceUntilIdle()

        val completed = controller.state.value.phase as MetadataFileApplyPhase.Completed
        assertEquals(1, completed.applied)
        assertEquals(1, completed.failed)
    }

    @Test
    fun `permission denial pauses current song and grant retries it`() = runTest {
        val songs = listOf(song(3))
        val metadataRepository = mockk<MetadataRepository>()
        val tagEditRepository = mockk<TagEditRepository>()
        every { metadataRepository.observeEnrichedSongs() } returns MutableStateFlow(songs)
        every { metadataRepository.observe(3) } returns flowOf(metadata())
        coEvery { metadataRepository.cachedArtworkUri(any()) } returns null
        coEvery { tagEditRepository.write(any()) } returnsMany listOf(
            TagWriteResult.NeedsSafGrant("Music"),
            TagWriteResult.Success,
        )
        val controller = controller(metadataRepository, tagEditRepository)

        controller.start()
        advanceUntilIdle()
        assertTrue(controller.state.value.phase is MetadataFileApplyPhase.PermissionDenied)

        controller.resumeAfterPermissionGrant()
        advanceUntilIdle()

        val completed = controller.state.value.phase
        assertTrue(completed is MetadataFileApplyPhase.Completed)
        assertEquals(1, (completed as MetadataFileApplyPhase.Completed).applied)
    }

    private fun kotlinx.coroutines.test.TestScope.controller(
        metadataRepository: MetadataRepository,
        tagEditRepository: TagEditRepository,
    ) = MetadataFileApplyController(
        metadataRepository = metadataRepository,
        tagEditRepository = tagEditRepository,
        applicationScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()),
        context = mockk<Context>(relaxed = true),
    )

    private fun song(id: Long, title: String = "Song $id") = Song(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 180_000,
        trackNumber = 4,
        year = 2024,
        genres = listOf("Rock"),
        artworkUri = "https://example.com/art.jpg",
        sourceUri = "file:///music/$id.mp3",
    )

    private fun metadata(
        title: String? = "Song",
        artist: String? = "Artist",
        album: String? = "Album",
        lyrics: String? = null,
        genres: List<String> = emptyList(),
    ) = MetadataResult(
        title = title,
        artist = artist,
        album = album,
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
