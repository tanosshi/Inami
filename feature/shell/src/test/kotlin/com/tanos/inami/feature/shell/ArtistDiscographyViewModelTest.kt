package com.tanos.inami.feature.shell

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtistDiscography
import com.tanos.inami.model.ArtistRelease
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ReleaseType
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.util.Optional

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistDiscographyViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val player = mockk<PlayerController>(relaxed = true) {
        every { structuralState } returns MutableStateFlow(PlaybackState())
    }
    private val catalog = mockk<YouTubeMusicRepository>()
    private val old = release("old", "Old album", ReleaseType.ALBUM, 2010)
    private val new = release("new", "New album", ReleaseType.ALBUM, 2024)
    private val ep = release("ep", "The EP", ReleaseType.EP, 2020)
    private val single = release("single", "Hit", ReleaseType.SINGLE, 2025)

    @Test
    fun `lists every release by type newest first and keeps songs of no release`() = runTest {
        stubCatalog()
        coEvery { catalog.artistSongs(any()) } returns Result.success(listOf(track("new-1"), track("feature")))
        val model = model(found = listOf(track("old-1"), track("upload")))

        model.open("Artist")
        advanceUntilIdle()

        val state = model.discography.value
        assertEquals(
            listOf(
                "section:Albums", "release:new", "song:new:new-1", "song:new:new-2",
                "release:old", "song:old:old-1", "song:old:old-2",
                "section:EPs", "release:ep", "song:ep:ep-1", "song:ep:ep-2",
                "section:Singles", "release:single",
                "section:More songs", "song:NEWPIPE:feature", "song:NEWPIPE:upload",
            ),
            state.rows.map(ArtistMusicRow::key),
        )
        assertFalse(state.isLoadingSongs)
        assertEquals(9, state.songCount)
    }

    @Test
    fun `filter and sort reorder the list and playing follows what is shown`() = runTest {
        stubCatalog()
        val model = model()
        model.open("Artist")
        model.setFilter(ArtistReleaseFilter.ALBUMS)
        model.setSort(ArtistMusicSort.OLDEST)
        advanceUntilIdle()

        model.playSong("old:old-2")
        advanceUntilIdle()

        verify {
            player.setPendingStreamQueue(match { queue -> queue.map { it.id } == listOf("old-1", "old-2", "new-1", "new-2") }, 1)
        }
    }

    @Test
    fun `a release that fails can load again`() = runTest {
        stubCatalog()
        coEvery { catalog.releaseTracks(ep) } returnsMany
            listOf(Result.failure(IOException("offline")), Result.success(listOf(track("ep-1"), track("ep-2"))))
        val model = model()
        model.open("Artist")
        advanceUntilIdle()
        assertEquals(1, model.discography.value.failedReleases)

        model.retryRelease("ep")
        advanceUntilIdle()

        assertEquals(0, model.discography.value.failedReleases)
        assertTrue(model.discography.value.rows.any { it.key == "song:ep:ep-2" })
    }

    @Test
    fun `a failed catalog still shows what the search finds and retry loads it`() = runTest {
        stubCatalog()
        coEvery { catalog.artistDiscography("Artist") } returnsMany
            listOf(Result.failure(IOException("offline")), Result.success(discography()))
        val model = model(found = listOf(track("upload")))
        model.open("Artist")
        advanceUntilIdle()
        assertTrue(model.discography.value.failed)
        assertEquals(listOf("section:YouTube", "song:NEWPIPE:upload"), model.discography.value.rows.map(ArtistMusicRow::key))

        model.retry()
        advanceUntilIdle()

        assertFalse(model.discography.value.failed)
        assertEquals(4, model.discography.value.releaseCount)
    }

    private fun stubCatalog() {
        coEvery { catalog.artistDiscography("Artist") } returns Result.success(discography())
        coEvery { catalog.artistSongs(any()) } returns Result.success(emptyList())
        listOf(old, new, ep).forEach { release ->
            coEvery { catalog.releaseTracks(release) } returns
                Result.success(listOf(track("${release.id}-1"), track("${release.id}-2")))
        }
        coEvery { catalog.releaseTracks(single) } returns Result.success(listOf(track("single-1")))
    }

    private fun discography() = ArtistDiscography("Artist", releases = listOf(old, new, single, ep))

    private fun TestScope.model(found: List<RemoteTrack> = emptyList()): ArtistDiscographyViewModel {
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns flowOf(InamiResult.Success(found))
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
            every { normalizeTrackMetadata(any()) } answers { firstArg() }
            coEvery { cleanTrackMetadata(any()) } answers { firstArg() }
            coEvery { resolveToSpec(any()) } returns InamiResult.Error(IOException("offline"))
        }
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings(streamingEnabled = true))
        }
        val model = ArtistDiscographyViewModel(
            streaming, settings, player, Optional.empty(), catalog, StandardTestDispatcher(testScheduler),
        )
        backgroundScope.launch { model.discography.collect {} }
        return model
    }

    private fun release(id: String, title: String, type: ReleaseType, year: Int) =
        ArtistRelease(id = id, title = title, artist = "Artist", type = type, year = year)

    private fun track(id: String) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://test/$id",
        title = "Song ${id.replace('-', ' ')}",
        artist = "Artist",
        durationMs = 200_000L,
        backend = StreamSource.NEWPIPE,
    )
}
