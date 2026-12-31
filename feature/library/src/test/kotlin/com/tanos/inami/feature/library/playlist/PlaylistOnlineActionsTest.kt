package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.PlaylistOfflineController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.PlaylistSortStore
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoundPlaylistRepository
import com.tanos.inami.data.SoundPlaylistsStatus
import com.tanos.inami.data.SpotifyRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.feature.library.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.YouTubeMusicPlaylist
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistOnlineActionsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val playlist = YouTubeMusicPlaylist(id = "PL1", title = "Mix", trackCount = 0, thumbnailUrl = null)
    private val youtube = mockk<YouTubeMusicRepository>(relaxed = true) {
        every { connection } returns MutableStateFlow(YouTubeMusicConnection.Disconnected)
    }

    @Test
    fun `repeated taps delete once and a failure is told`() = runTest(mainDispatcherRule.dispatcher) {
        val answer = CompletableDeferred<Result<Unit>>()
        coEvery { youtube.deletePlaylist("PL1") } coAnswers { answer.await() }
        val viewModel = viewModel()
        val notice = async { viewModel.notices.first() }
        var deleted = false

        viewModel.deleteYouTubeMusicPlaylist(playlist, onDeleted = { deleted = true })
        viewModel.deleteYouTubeMusicPlaylist(playlist, onDeleted = { deleted = true })
        advanceUntilIdle()
        assertEquals("PL1", viewModel.deletingOnline.value)
        coVerify(exactly = 1) { youtube.deletePlaylist("PL1") }

        answer.complete(Result.failure(IllegalStateException("offline")))
        advanceUntilIdle()
        assertNull(viewModel.deletingOnline.value)
        assertEquals(false, deleted)
        assertEquals("Couldn't delete this playlist.", notice.await())
    }

    @Test
    fun `playing an empty online playlist says that it is empty`() = runTest(mainDispatcherRule.dispatcher) {
        coEvery { youtube.playlistTracks("PL1") } returns Result.success(emptyList())
        val viewModel = viewModel()
        val notice = async { viewModel.notices.first() }
        advanceUntilIdle()

        viewModel.playYouTubeMusicPlaylist(playlist)

        assertEquals("This playlist is empty.", notice.await())
    }

    private fun viewModel(): PlaylistViewModel {
        val spotify = mockk<SpotifyRepository>(relaxed = true) {
            every { connection } returns MutableStateFlow(YouTubeMusicConnection.Disconnected)
        }
        return PlaylistViewModel(
            playlistRepository = mockk<PlaylistRepository>(relaxed = true) {
                every { observePlaylists() } returns flowOf(emptyList())
                every { observeCrossSyncLinks() } returns flowOf(emptyList())
                every { observePlaylistChanges() } returns flowOf(emptyList())
                every { observeOnlineCopies() } returns flowOf(emptyMap())
                coEvery { crossSyncLinks() } returns emptyList()
            },
            playerController = mockk(relaxed = true),
            settingsRepository = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(AppSettings()) },
            youtubeMusicRepository = youtube,
            accounts = OnlineAccounts(youtube, spotify),
            spotifyPlaylistSource = mockk(relaxed = true),
            streamingRepository = mockk<StreamingRepository>(relaxed = true) {
                coEvery { cleanOnlineRows(any(), any()) } returns emptyList()
            },
            musicRepository = mockk(relaxed = true),
            downloadRepository = mockk(relaxed = true) { every { observeAllDownloads() } returns flowOf(emptyList()) },
            crossSyncTrackDownloader = mockk(relaxed = true),
            crossSyncRepository = mockk(relaxed = true),
            offlineController = mockk<PlaylistOfflineController>(relaxed = true) {
                every { preparing } returns MutableStateFlow(emptySet())
            },
            defaultDispatcher = mainDispatcherRule.dispatcher,
            resolveController = mockk(relaxed = true),
            libraryRepository = mockk(relaxed = true),
            missingSongRecovery = mockk(relaxed = true) { every { states } returns MutableStateFlow(emptyMap()) },
            musicServers = mockk { every { servers } returns MutableStateFlow(emptyList()) },
            autoPlaylistRepository = mockk(relaxed = true) { every { observeStatus() } returns flowOf(emptyMap()) },
            soundPlaylistRepository = mockk<SoundPlaylistRepository> {
                every { observePlaylists() } returns flowOf(SoundPlaylistsStatus())
            },
            recommendationRepository = mockk(relaxed = true),
            applicationScope = CoroutineScope(mainDispatcherRule.dispatcher),
            playlistSorts = mockk<PlaylistSortStore> { every { sorts } returns flowOf(emptyMap()) },
        )
    }
}
