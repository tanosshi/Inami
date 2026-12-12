package com.tanos.inami.feature.shell

import java.util.Optional
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.NetworkingSettings
import io.mockk.coVerify
import io.mockk.coEvery
import io.mockk.verify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `shared artist controller filters pages and queues pending songs without resolving on the caller`() = runTest {
        val streaming = mockk<StreamingRepository>(relaxed = true)
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings(streamingEnabled = true))
        }
        fun tracks(count: Int) = (1..count).map {
            com.tanos.inami.model.RemoteTrack(sourceId = it.toString(), sourceUrl = "https://test/$it",
                title = "Track $it", artist = "Artist", backend = com.tanos.inami.model.StreamSource.NEWPIPE)
        }
        every { streaming.search("Artist", 10) } returns flowOf(com.tanos.inami.common.InamiResult.Success(tracks(10)))
        every { streaming.search("Artist", 20) } returns flowOf(com.tanos.inami.common.InamiResult.Success(tracks(20)))
        every { streaming.searchArtists(any(), any()) } returns flowOf(com.tanos.inami.common.InamiResult.Success(emptyList()))
        every { streaming.normalizeTrackMetadata(any()) } answers { firstArg() }
        coEvery { streaming.cleanTrackMetadata(any()) } answers { firstArg() }
        val player = mockk<PlayerController>(relaxed = true)
        val model = ArtistDetailStateModel(streaming, settings, player, { _, _ -> }, playerResolvesPending = true)
        advanceUntilIdle()
        model.load("Artist")
        advanceUntilIdle()
        assertEquals(10, model.state.value.songs.size)
        assertTrue(model.state.value.hasMoreSongs)
        model.loadMoreOnlineSongs()
        advanceUntilIdle()
        assertEquals(20, model.state.value.songs.size)
        model.play(model.state.value.songs[2])
        verify { player.setPendingStreamQueue(match { it.size == 20 && it[2].sourceUrl == "https://test/3" }, 2) }
        coVerify(exactly = 0) { streaming.resolveToSpec(any(), any()) }
    }

    @Test
    fun `offline mode disables online artist content and lookups`() = runTest {
        val streaming = mockk<StreamingRepository>(relaxed = true)
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(
                AppSettings(
                    streamingEnabled = true,
                    soulseekSearchEnabled = true,
                    deezerArtistSearchEnabled = true,
                    networking = NetworkingSettings(offlineMode = true),
                ),
            )
        }
        val viewModel = ArtistDetailViewModel(
            streamingRepository = streaming,
            settingsRepository = settings,
            playerController = mockk<PlayerController>(relaxed = true),
            soulseekController = Optional.of(mockk<SoulseekDownloadController>(relaxed = true)),
        )
        advanceUntilIdle()

        viewModel.load("Artist")
        advanceUntilIdle()

        assertTrue(viewModel.state.value.offlineMode)
        assertFalse(viewModel.state.value.artistScreensEnabled)
        assertFalse(viewModel.state.value.onlineSongsEnabled)
        assertTrue(viewModel.state.value.songs.isEmpty())
        coVerify(exactly = 0) { streaming.canonicalizeArtistName(any()) }
    }

    @Test
    fun `deezer alone does not enable artist screens and does not crash on init`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val streaming = mockk<StreamingRepository>(relaxed = true)
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings(deezerArtistSearchEnabled = true))
        }
        val model = ArtistDetailStateModel(streaming, settings, mockk(relaxed = true), { _, _ -> })
        advanceUntilIdle()

        model.load("Artist")
        advanceUntilIdle()

        assertTrue(model.state.value.settingsLoaded)
        assertFalse(model.state.value.artistScreensEnabled)
        assertFalse(model.state.value.onlineSongsEnabled)
        coVerify(exactly = 0) { streaming.canonicalizeArtistName(any()) }
        verify(exactly = 0) { streaming.searchArtists(any(), any()) }
    }
}
