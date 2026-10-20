package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncReport
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.feature.library.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistCrossSyncViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `playlist actions update primary and sync only the current link`() = runTest {
        val linkFlow = MutableStateFlow(
            listOf(
                CrossSyncPlaylistLink(
                    localPlaylistId = 7,
                    remotePlaylistId = "VLremote",
                    createdAtSec = 1,
                    lastSyncedAtSec = 2,
                ),
            ),
        )
        val playlists = mockk<PlaylistRepository>(relaxed = true)
        every { playlists.observePlaylist(7) } returns flowOf(Playlist(7, "Local", 1))
        every { playlists.observeCrossSyncLinks() } returns linkFlow
        every { playlists.observePendingCrossSyncDownloads(7) } returns flowOf(emptyList())
        coEvery { playlists.updateCrossSyncPrimary(7, CrossSyncPrimary.LOCAL) } just runs

        val youtube = mockk<YouTubeMusicRepository>(relaxed = true)
        every { youtube.connection } returns MutableStateFlow(
            YouTubeMusicConnection.Connected(
                YouTubeMusicLibrary(listOf(YouTubeMusicPlaylist("remote", "Remote"))),
            ),
        )
        val settings = mockk<SettingsRepository>(relaxed = true)
        every { settings.observeSettings() } returns flowOf(
            AppSettings(crossSyncMethod = CrossSyncMethod.METHOD_B),
        )
        val crossSync = mockk<CrossSyncRepository>()
        coEvery {
            crossSync.syncYouTubeMusicPlaylist(7, any(), CrossSyncMethod.METHOD_B)
        } returns Result.success(CrossSyncReport(1, 2, 0, 0))

        val viewModel = PlaylistCrossSyncViewModel(playlists, crossSync, youtube, settings)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
        viewModel.load(7)
        advanceUntilIdle()

        assertEquals("Remote", viewModel.uiState.value.remotePlaylistName)
        viewModel.setPrimary(CrossSyncPrimary.LOCAL)
        advanceUntilIdle()
        coVerify(exactly = 1) { playlists.updateCrossSyncPrimary(7, CrossSyncPrimary.LOCAL) }

        viewModel.syncNow()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            crossSync.syncYouTubeMusicPlaylist(7, CrossSyncStrategy.MAIN_SOURCE, CrossSyncMethod.METHOD_B)
        }

        viewModel.syncBasedOnDateModified()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            crossSync.syncYouTubeMusicPlaylist(7, CrossSyncStrategy.ADDED_DATE, CrossSyncMethod.METHOD_B)
        }
        assertTrue(viewModel.uiState.value.runState is PlaylistCrossSyncRunState.Complete)
    }

    @Test
    fun `presentation covers unavailable disconnected running and complete states`() {
        val link = CrossSyncPlaylistLink(7, "remote", 1)
        assertEquals("unavailable", playlistCrossSyncPresentation(PlaylistCrossSyncUiState()).key)
        assertEquals(
            "disconnected",
            playlistCrossSyncPresentation(PlaylistCrossSyncUiState(link = link)).key,
        )
        assertEquals(
            "running",
            playlistCrossSyncPresentation(
                PlaylistCrossSyncUiState(
                    link = link,
                    connected = true,
                    runState = PlaylistCrossSyncRunState.Running(CrossSyncStrategy.ADDED_DATE),
                ),
            ).key,
        )
        assertEquals(
            "complete",
            playlistCrossSyncPresentation(
                PlaylistCrossSyncUiState(
                    link = link,
                    connected = true,
                    runState = PlaylistCrossSyncRunState.Complete(
                        CrossSyncStrategy.MAIN_SOURCE,
                        CrossSyncReport(1, 1, 0, 0),
                    ),
                ),
            ).key,
        )
    }

    @Test
    fun `overflow action only appears for user managed cross sync links`() {
        assertFalse(shouldShowPlaylistCrossSync(null))
        assertFalse(shouldShowPlaylistCrossSync(CrossSyncPlaylistLink(7, "remote", 1, autoLinked = true)))
        assertTrue(shouldShowPlaylistCrossSync(CrossSyncPlaylistLink(7, "remote", 1)))
    }
}
