package com.tanos.inami.feature.shell

import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.NetworkingSettings
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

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
            soulseekController = mockk<SoulseekDownloadController>(relaxed = true),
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
}
