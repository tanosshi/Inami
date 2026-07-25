package com.tanos.inami.feature.profile.viewmodel

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.CommentsRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.SongPlayCount
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `profile combines last fm profile and enabled setting`() = runTest {
        val profile = MutableStateFlow(
            ProfileUiState(
                username = "listener",
                realName = "Listener Name",
                totalScrobbles = 42,
                isLoggedIn = true,
            ),
        )
        val settings = MutableStateFlow(AppSettings(scrobblingEnabled = true))
        val lastFm = mockk<LastFmRepository> {
            every { observeProfile() } returns profile
        }
        val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns settings
        }
        val viewModel = ProfileViewModel(lastFm, settingsRepository, emptyPlayStats(), emptyMusic())
        viewModel.uiState.launchIn(backgroundScope)

        advanceUntilIdle()

        assertEquals(profile.value, viewModel.uiState.value.profile)
        assertTrue(viewModel.uiState.value.lastFmEnabled)

        settings.value = settings.value.copy(scrobblingEnabled = false)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.lastFmEnabled)
    }

    @Test
    fun `profile refresh delegates and exposes a safe failure`() = runTest {
        val lastFm = mockk<LastFmRepository> {
            every { observeProfile() } returns flowOf(ProfileUiState(isLoggedIn = true))
            coEvery { refreshProfile() } returns InamiResult.Success(Unit)
        }
        val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings(scrobblingEnabled = true))
        }
        val viewModel = ProfileViewModel(lastFm, settingsRepository, emptyPlayStats(), emptyMusic())
        viewModel.uiState.launchIn(backgroundScope)
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        coVerify(exactly = 1) { lastFm.refreshProfile() }
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertEquals(null, viewModel.uiState.value.refreshError)

        coEvery { lastFm.refreshProfile() } returns InamiResult.Error(IllegalStateException("offline"))
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("Could not refresh Last.fm", viewModel.uiState.value.refreshError)
    }

    @Test
    fun `last fm auth verifies account before confirmation`() = runTest {
        val repository = mockk<LastFmRepository>(relaxed = true) {
            every { observeProfile() } returns flowOf(ProfileUiState())
        }
        val request = AuthRequest("token", "https://authorize")
        val verification = LastFmVerification(
            ProfileUiState(
                username = "listener",
                totalScrobbles = 42,
                isLoggedIn = true,
            ),
        )
        coEvery { repository.requestAuthToken() } returns InamiResult.Success(request)
        coEvery { repository.completeAuth("token") } returns InamiResult.Success(verification)
        coEvery { repository.confirmAuth() } returns InamiResult.Success(Unit)
        val viewModel = LastFmConnectViewModel(repository)

        viewModel.requestAuth()
        advanceUntilIdle()
        assertEquals(LastFmAuthState.AwaitingApproval(request), viewModel.authState.value)

        viewModel.completeAuth()
        advanceUntilIdle()
        assertEquals(
            LastFmAuthState.Verification(verification),
            viewModel.authState.value,
        )

        viewModel.confirmConnection()
        advanceUntilIdle()

        assertEquals(LastFmAuthState.Connected, viewModel.authState.value)
        viewModel.consumeConnected()
        assertEquals(LastFmAuthState.Idle, viewModel.authState.value)
        coVerify(exactly = 1) { repository.completeAuth("token") }
        coVerify(exactly = 1) { repository.confirmAuth() }
    }

    @Test
    fun `cancelling during account verification stops pending auth`() = runTest {
        val repository = mockk<LastFmRepository>(relaxed = true) {
            every { observeProfile() } returns flowOf(ProfileUiState())
        }
        val request = AuthRequest("token", "https://authorize")
        val completionStarted = CompletableDeferred<Unit>()
        coEvery { repository.requestAuthToken() } returns InamiResult.Success(request)
        coEvery { repository.completeAuth("token") } coAnswers {
            completionStarted.complete(Unit)
            awaitCancellation()
        }
        val viewModel = LastFmConnectViewModel(repository)

        viewModel.requestAuth()
        advanceUntilIdle()
        viewModel.completeAuth()
        completionStarted.await()

        assertEquals(LastFmAuthState.Completing, viewModel.authState.value)
        viewModel.cancelConnection()
        advanceUntilIdle()

        assertEquals(LastFmAuthState.Idle, viewModel.authState.value)
        verify(exactly = 1) { repository.cancelAuth() }
    }

    @Test
    fun `last fm verification can be cancelled`() = runTest {
        val repository = mockk<LastFmRepository>(relaxed = true) {
            every { observeProfile() } returns flowOf(ProfileUiState())
        }
        val request = AuthRequest("token", "https://authorize")
        val verification = LastFmVerification(
            ProfileUiState(username = "not-me", isLoggedIn = true),
        )
        coEvery { repository.requestAuthToken() } returns InamiResult.Success(request)
        coEvery { repository.completeAuth("token") } returns InamiResult.Success(verification)
        val viewModel = LastFmConnectViewModel(repository)

        viewModel.requestAuth()
        advanceUntilIdle()
        viewModel.completeAuth()
        advanceUntilIdle()
        viewModel.cancelConnection()
        advanceUntilIdle()

        assertEquals(LastFmAuthState.Idle, viewModel.authState.value)
        verify(exactly = 1) { repository.cancelAuth() }
    }

    @Test
    fun `recommendations play queue toggle playback and bored signal`() = runTest {
        val candidates = listOf(
            RecCandidate(1, "One", "A", score = .9f, reason = "why"),
            RecCandidate(2, "Two", "B", score = .8f, reason = "why"),
        )
        val recommendations = mockk<RecommendationRepository> {
            every { observeRecommendations(any()) } returns flowOf(candidates)
            every { evaluateBored(any(), any(), any(), any()) } returns BoredSignal.LONG_IDLE
        }
        val playback = MutableStateFlow(PlaybackState())
        val player = mockk<PlayerController>(relaxed = true) { every { state } returns playback }
        val viewModel = GenreRecsViewModel(recommendations, player)
        viewModel.uiState.launchIn(backgroundScope)
        advanceUntilIdle()

        viewModel.play(candidates[1])
        advanceUntilIdle()
        verify { player.setQueue(match { it.map { item -> item.id } == listOf("1", "2") }, 1) }
        verify { player.play() }
        playback.value = PlaybackState(isPlaying = true)
        viewModel.togglePlayPause()
        advanceUntilIdle()
        verify { player.pause() }

        viewModel.onPlayerSignals(0, 1, 0, 0)
        advanceUntilIdle()
        assertEquals(BoredSignal.LONG_IDLE, viewModel.uiState.value.boredSignal)
        viewModel.dismissBored()
        advanceUntilIdle()
        assertEquals(BoredSignal.NONE, viewModel.uiState.value.boredSignal)
    }

    @Test
    fun `comments reject blanks trim bodies and delegate all actions`() = runTest {
        val comments = mockk<CommentsRepository>(relaxed = true) {
            every { observeComments(any()) } returns flowOf(emptyList())
        }
        val playback = MutableStateFlow(PlaybackState(positionMs = 123, durationMs = 456))
        val player = mockk<PlayerController>(relaxed = true) { every { state } returns playback }
        val viewModel = CommentsViewModel(comments, player)
        viewModel.uiState.launchIn(backgroundScope)
        viewModel.bindTrack(7)
        advanceUntilIdle()

        viewModel.addCommentAtCurrentPosition("  hello  ")
        viewModel.addCommentAt(99, "world", "Me")
        viewModel.addCommentAt(1, "   ")
        viewModel.deleteComment(8)
        viewModel.seekTo(321)
        viewModel.syncNow()
        advanceUntilIdle()

        coVerify { comments.addComment(7, 123, "You", "hello") }
        coVerify { comments.addComment(7, 99, "Me", "world") }
        coVerify(exactly = 2) { comments.addComment(any(), any(), any(), any()) }
        coVerify { comments.deleteComment(8) }
        verify { player.seekTo(321) }
        coVerify { comments.syncNow() }
        assertTrue(viewModel.uiState.value.durationMs > 0)
    }

    @Test
    fun `profile exposes local telemetry without last fm`() = runTest {
        val lastFm = mockk<LastFmRepository> {
            every { observeProfile() } returns flowOf(ProfileUiState())
        }
        val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings(scrobblingEnabled = false))
        }
        val stats = mockk<PlayStatsRepository> {
            every { observeTopSongs(any()) } returns flowOf(listOf(SongPlayCount(7L, "Local song", 4, 10L)))
            every { observeTopArtists(any()) } returns flowOf(listOf(ArtistPlayCount(9L, "Local artist", 6)))
            every { observeTotalListeningMs() } returns flowOf(3_600_000L)
            every { observeTotalPlayCount() } returns flowOf(12L)
            every { observePlayedArtistCount() } returns flowOf(3)
        }
        val viewModel = ProfileViewModel(lastFm, settingsRepository, stats, emptyMusic())
        viewModel.uiState.launchIn(backgroundScope)

        advanceUntilIdle()

        assertEquals(12L, viewModel.uiState.value.localPlayCount)
        assertEquals("Local artist", viewModel.uiState.value.topArtists.single().name)
        assertEquals("Local song", viewModel.uiState.value.topTracks.single().title)
        assertEquals(3_600_000L, viewModel.uiState.value.totalListeningMs)
    }

}

private fun emptyPlayStats() = mockk<PlayStatsRepository> {
    every { observeTopSongs(any()) } returns flowOf(emptyList())
    every { observeTopArtists(any()) } returns flowOf(emptyList())
    every { observeTotalListeningMs() } returns flowOf(0L)
    every { observeTotalPlayCount() } returns flowOf(0L)
    every { observePlayedArtistCount() } returns flowOf(0)
}

private fun emptyMusic() = mockk<MusicRepository> {
    every { observeSongs(any()) } returns flowOf(emptyList())
    every { observeAlbums(any()) } returns flowOf(emptyList())
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
