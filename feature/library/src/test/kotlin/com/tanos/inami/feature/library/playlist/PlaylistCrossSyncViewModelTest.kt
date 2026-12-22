package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.SpotifyRepository
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.data.PlaylistOnlineRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.CrossSyncStatus
import com.tanos.inami.data.PlaylistChange
import com.tanos.inami.data.PlaylistChangeKind
import com.tanos.inami.data.PlaylistOfflineController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.feature.library.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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

    private val links = MutableStateFlow<List<CrossSyncPlaylistLink>>(emptyList())
    private val playlists = mockk<PlaylistRepository>(relaxed = true) {
        every { observePlaylist(7) } returns flowOf(Playlist(7, "Local", 1))
        every { observeCrossSyncLinks() } returns links
        every { observePendingCrossSyncDownloads(7) } returns flowOf(emptyList())
        every { observeOnlineRows(7) } returns flowOf(emptyList())
        every { observeUnavailableSongIds(7) } returns flowOf(emptySet())
        every { observePlaylistChanges() } returns flowOf(emptyList())
        every { observePlaylistTracks(7) } returns flowOf(emptyList())
    }
    private val sync = mockk<CrossSyncRepository>(relaxed = true) {
        every { status } returns MutableStateFlow(CrossSyncStatus())
    }
    private val youtube = mockk<YouTubeMusicRepository>(relaxed = true) {
        every { connection } returns MutableStateFlow(
            YouTubeMusicConnection.Connected(
                YouTubeMusicLibrary(listOf(YouTubeMusicPlaylist("free", "Free"), YouTubeMusicPlaylist("taken", "Taken"))),
            ),
        )
    }
    private val spotify = mockk<SpotifyRepository>(relaxed = true) {
        every { connection } returns MutableStateFlow(
            YouTubeMusicConnection.Connected(YouTubeMusicLibrary(listOf(YouTubeMusicPlaylist("spotify:playlist:1", "There")))),
        )
    }
    private val settings = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns flowOf(AppSettings(crossSyncEnabled = true))
    }
    private val offline = mockk<PlaylistOfflineController>(relaxed = true) {
        every { preparing } returns MutableStateFlow(emptySet())
    }

    private suspend fun TestScope.viewModel() = PlaylistCrossSyncViewModel(playlists, sync, OnlineAccounts(youtube, spotify), settings, offline).also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.load(7)
        withContext(Dispatchers.Default) { withTimeout(5_000) { vm.uiState.first { it.loaded } } }
        advanceUntilIdle()
    }

    @Test
    fun `an unlinked playlist offers online playlists nobody uses`() = runTest {
        links.value = listOf(CrossSyncPlaylistLink(8, "VLtaken", 1))
        assertEquals(listOf("free"), viewModel().uiState.value.partners.map { it.id })
    }

    @Test
    fun `a chosen service offers its own playlists and gets the new one`() = runTest {
        coEvery { spotify.createPlaylist("Local") } returns Result.success(YouTubeMusicPlaylist("spotify:playlist:2", "Local"))
        val viewModel = viewModel()
        viewModel.chooseService(OnlineService.SPOTIFY)
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { viewModel.uiState.first { state -> state.partners.map { it.id } == listOf("spotify:playlist:1") } }
        }
        advanceUntilIdle()
        viewModel.syncWithNewPlaylist()
        advanceUntilIdle()
        coVerify(exactly = 1) { spotify.createPlaylist("Local") }
        coVerify(exactly = 0) { youtube.createPlaylist(any()) }
    }

    @Test
    fun `the cover shows online songs too, like the playlist's own page`() = runTest {
        every { playlists.observeOnlineRows(7) } returns flowOf(
            List(4) { index ->
                PlaylistOnlineRow(
                    RemoteTrack("id$index", "https://x/$index", "Song $index", "A", thumbnailUrl = "https://x/$index.jpg", backend = StreamSource.NEWPIPE),
                    localSongId = null,
                    linked = true,
                )
            },
        )
        assertEquals(List(4) { "https://x/$it.jpg" }, viewModel().uiState.value.playlist?.artworkUris)
    }

    @Test
    fun `a new partner is made once, linked, then synced`() = runTest {
        coEvery { youtube.createPlaylist("Local") } returns Result.success(YouTubeMusicPlaylist("made", "Local"))
        val viewModel = viewModel()

        viewModel.syncWithNewPlaylist()
        viewModel.syncWithNewPlaylist()
        advanceUntilIdle()

        coVerify(exactly = 1) { youtube.createPlaylist("Local") }
        coVerifyOrder {
            playlists.linkYouTubeMusicPlaylist(7, "made", any(), any(), any(), any())
            sync.syncInBackground(7)
        }
    }

    @Test
    fun `a failed creation links nothing and can be tried again`() = runTest {
        coEvery { youtube.createPlaylist(any()) } returns Result.failure(IllegalStateException("no"))
        val viewModel = viewModel()
        viewModel.syncWithNewPlaylist()
        advanceUntilIdle()

        coVerify(exactly = 0) { playlists.linkYouTubeMusicPlaylist(any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { sync.syncInBackground(any()) }
        assertFalse(viewModel.uiState.value.linking)
    }

    @Test
    fun `the state that keeps playlists apart leads`() {
        val link = CrossSyncPlaylistLink(7, "remote", 1, lastSyncedAtSec = 1)
        val ok = PlaylistSyncUiState(loaded = true, link = link, connection = PlaylistSyncConnection.CONNECTED)
        val removed = PlaylistChange(7, "k", 1, PlaylistChangeKind.REMOVED_ONLINE, "Song", null)
        assertEquals(PlaylistSyncPhase.UP_TO_DATE, ok.phase())
        assertEquals(PlaylistSyncPhase.OFF, ok.copy(enabled = false, syncing = true).phase())
        assertEquals(PlaylistSyncPhase.DISCONNECTED, ok.copy(connection = PlaylistSyncConnection.DISCONNECTED).phase())
        assertEquals(PlaylistSyncPhase.FAILED, ok.copy(failure = "x", changes = listOf(removed)).phase())
        assertEquals(PlaylistSyncPhase.NEEDS_ANSWER, ok.copy(changes = listOf(removed)).phase())
        assertEquals(PlaylistSyncPhase.SENDING, ok.copy(changes = listOf(removed.copy(kind = PlaylistChangeKind.UPLOADING))).phase())
        assertEquals(PlaylistSyncPhase.NEVER_SYNCED, ok.copy(link = link.copy(lastSyncedAtSec = null)).phase())
    }

    @Test
    fun `sync is offered for every own playlist`() {
        assertTrue(playlistSyncAvailable(null, streamingEnabled = true))
        assertFalse(playlistSyncAvailable(null, streamingEnabled = false))
        assertTrue(playlistSyncAvailable(CrossSyncPlaylistLink(7, "remote", 1), streamingEnabled = false))
        assertFalse(playlistSyncAvailable(CrossSyncPlaylistLink(7, "remote", 1, autoLinked = true), streamingEnabled = true))
    }
}
