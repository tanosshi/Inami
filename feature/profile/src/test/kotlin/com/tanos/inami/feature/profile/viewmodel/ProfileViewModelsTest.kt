package com.tanos.inami.feature.profile.viewmodel

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.CommentsRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.SongPlayCount
import com.tanos.inami.model.TagWeight
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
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
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `profile aggregates all repository streams`() = runTest {
        val profile = MutableStateFlow(ProfileUiState(username = "listener", isLoggedIn = true))
        val tags = MutableStateFlow(listOf(TagWeight("rock", 4, 1f)))
        val energy = MutableStateFlow(EnergyScore("2026-01-01", 80, 50))
        val tracks = listOf(SongPlayCount(1, "Track", 7, 100))
        val artists = listOf(ArtistPlayCount(2, "Artist", 7))
        val lastFm = mockk<LastFmRepository> { every { observeProfile() } returns profile }
        val recommendations = mockk<RecommendationRepository> {
            every { observeTagCloud() } returns tags
            every { observeEnergyScore() } returns energy
        }
        val playStats = profileStatsRepository(
            tracks = tracks,
            artists = artists,
            listeningMs = 7_200_000,
            plays = 17,
            artistCount = 9,
        )
        val viewModel = ProfileViewModel(lastFm, recommendations, playStats)
        viewModel.uiState.launchIn(backgroundScope)
        advanceUntilIdle()

        assertEquals("listener", viewModel.uiState.value.profile.username)
        assertEquals("rock", viewModel.uiState.value.tagCloud.single().tag)
        assertEquals(80, viewModel.uiState.value.energyScore.energy)
        assertEquals(tracks, viewModel.uiState.value.topTracks)
        assertEquals(artists, viewModel.uiState.value.topArtists)
        assertEquals(7_200_000L, viewModel.uiState.value.totalListeningMs)
        assertEquals(17L, viewModel.uiState.value.localPlayCount)
        assertEquals(9, viewModel.uiState.value.localArtistCount)
    }

    @Test
    fun `profile refresh restarts last fm stream`() = runTest {
        var subscriptions = 0
        val refreshedProfiles = MutableSharedFlow<ProfileUiState>()
        val initialProfile = ProfileUiState(username = "before", isLoggedIn = true)
        val lastFm = mockk<LastFmRepository> {
            every { observeProfile() } answers {
                subscriptions += 1
                if (subscriptions == 1) flowOf(initialProfile) else refreshedProfiles
            }
        }
        val recommendations = mockk<RecommendationRepository> {
            every { observeTagCloud() } returns flowOf(emptyList())
            every { observeEnergyScore() } returns flowOf(EnergyScore("", 0, 0))
        }
        val viewModel = ProfileViewModel(lastFm, recommendations, profileStatsRepository())
        viewModel.uiState.launchIn(backgroundScope)
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isRefreshing)

        refreshedProfiles.emit(ProfileUiState(username = "after", isLoggedIn = true))
        advanceUntilIdle()

        assertEquals(2, subscriptions)
        assertEquals("after", viewModel.uiState.value.profile.username)
        assertFalse(viewModel.uiState.value.isRefreshing)
    }

    @Test
    fun `last fm auth covers success error completion dismissal and sign out`() = runTest {
        val repository = mockk<LastFmRepository>(relaxed = true) {
            every { observeProfile() } returns flowOf(ProfileUiState())
        }
        val request = AuthRequest("token", "https://authorize")
        coEvery { repository.requestAuthToken() } returns InamiResult.Success(request)
        coEvery { repository.completeAuth("token") } returns InamiResult.Success(Unit)
        val viewModel = LastFmConnectViewModel(repository)

        viewModel.requestAuth()
        advanceUntilIdle()
        assertEquals(LastFmAuthState.AwaitingApproval(request), viewModel.authState.value)
        viewModel.completeAuth()
        advanceUntilIdle()
        assertEquals(LastFmAuthState.Connected, viewModel.authState.value)

        coEvery { repository.requestAuthToken() } returns InamiResult.Error(IllegalStateException("offline"))
        viewModel.requestAuth()
        advanceUntilIdle()
        assertEquals(LastFmAuthState.Error("offline"), viewModel.authState.value)
        viewModel.dismissError()
        assertEquals(LastFmAuthState.Idle, viewModel.authState.value)
        viewModel.signOut()
        advanceUntilIdle()
        coVerify { repository.signOut() }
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

    private fun profileStatsRepository(
        tracks: List<SongPlayCount> = emptyList(),
        artists: List<ArtistPlayCount> = emptyList(),
        listeningMs: Long = 0,
        plays: Long = 0,
        artistCount: Int = 0,
    ): PlayStatsRepository =
        mockk {
            every { observeTopSongs(any()) } returns flowOf(tracks)
            every { observeTopArtists(any()) } returns flowOf(artists)
            every { observeTotalListeningMs() } returns flowOf(listeningMs)
            every { observeTotalPlayCount() } returns flowOf(plays)
            every { observePlayedArtistCount() } returns flowOf(artistCount)
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
private class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
