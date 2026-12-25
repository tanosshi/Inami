package com.tanos.inami.feature.profile.viewmodel

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.CommentsRepository
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmVerification
import com.tanos.inami.network.lastfm.LastFmApiException
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ProfileUiState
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class LastFmAndCommentsViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val access = mockk<LastFmAccessRepository> { every { changes } returns flowOf(LastFmAccessState()) }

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
        coEvery { repository.pendingAccountPicture() } returns "https://pictures/listener.png"
        coEvery { repository.confirmAuth() } returns InamiResult.Success(Unit)
        val viewModel = LastFmConnectViewModel(repository, access)

        viewModel.requestAuth()
        advanceUntilIdle()
        assertEquals(LastFmAuthState.AwaitingApproval(request), viewModel.authState.value)

        viewModel.completeAuth()
        advanceUntilIdle()
        assertEquals(
            LastFmAuthState.Verification(
                LastFmVerification(verification.profile.copy(avatarUrl = "https://pictures/listener.png")),
            ),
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
        val viewModel = LastFmConnectViewModel(repository, access)

        viewModel.requestAuth()
        advanceUntilIdle()
        viewModel.completeAuth()
        completionStarted.await()

        assertEquals(LastFmAuthState.AwaitingApproval(request, isChecking = true), viewModel.authState.value)
        viewModel.cancelConnection()
        advanceUntilIdle()

        assertEquals(LastFmAuthState.Idle, viewModel.authState.value)
        verify(exactly = 1) { repository.cancelAuth() }
    }

    @Test
    fun `unapproved token keeps waiting and only manual checks explain why`() = runTest {
        val repository = mockk<LastFmRepository>(relaxed = true) {
            every { observeProfile() } returns flowOf(ProfileUiState())
        }
        val request = AuthRequest("token", "https://authorize")
        coEvery { repository.requestAuthToken() } returns InamiResult.Success(request)
        coEvery { repository.completeAuth("token") } returns
            InamiResult.Error(LastFmApiException(14, "auth.getSession", "Unauthorized Token"))
        val viewModel = LastFmConnectViewModel(repository, access)

        viewModel.requestAuth()
        advanceUntilIdle()
        viewModel.completeAuth(automatic = true)
        advanceUntilIdle()
        assertEquals(LastFmAuthState.AwaitingApproval(request), viewModel.authState.value)

        viewModel.completeAuth()
        advanceUntilIdle()
        assertEquals(LastFmAuthState.AwaitingApproval(request, notApprovedYet = true), viewModel.authState.value)
    }

    @Test
    fun `expired token ends the attempt with an error`() = runTest {
        val repository = mockk<LastFmRepository>(relaxed = true) {
            every { observeProfile() } returns flowOf(ProfileUiState())
        }
        coEvery { repository.requestAuthToken() } returns InamiResult.Success(AuthRequest("token", "https://authorize"))
        coEvery { repository.completeAuth("token") } returns
            InamiResult.Error(LastFmApiException(15, "auth.getSession", "Token expired"))
        val viewModel = LastFmConnectViewModel(repository, access)

        viewModel.requestAuth()
        advanceUntilIdle()
        viewModel.completeAuth(automatic = true)
        advanceUntilIdle()

        assertTrue(viewModel.authState.value is LastFmAuthState.Error)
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
        coEvery { repository.pendingAccountPicture() } returns null
        val viewModel = LastFmConnectViewModel(repository, access)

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
    fun `comments reject blanks trim bodies and delegate all actions`() = runTest {
        val comments = mockk<CommentsRepository>(relaxed = true) {
            every { observeComments(any()) } returns flowOf(emptyList())
        }
        val playback = MutableStateFlow(PlaybackState(positionMs = 123, durationMs = 456))
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns playback
            every { structuralState } returns playback
            every { positionState } returns MutableStateFlow(com.tanos.inami.model.PlaybackPositionState(positionMs = 123))
        }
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


}


@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
