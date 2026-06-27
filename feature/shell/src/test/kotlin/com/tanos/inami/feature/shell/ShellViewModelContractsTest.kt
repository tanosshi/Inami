package com.tanos.inami.feature.shell

import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.metadata.SongComment
import com.tanos.inami.feature.shell.settings.SleepTimerViewModel
import com.tanos.inami.feature.shell.uipresets.YtmCommentsViewModel
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
class ShellViewModelContractsTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `sleep timer exposes state and delegates every command`() {
        val states = MutableStateFlow<SleepTimerState>(SleepTimerState.Inactive)
        val controller = mockk<SleepTimerController>(relaxed = true) { every { state } returns states }
        val viewModel = SleepTimerViewModel(controller)

        viewModel.start(60_000)
        viewModel.startEndOfTrack()
        viewModel.extend(30_000)
        viewModel.cancel()

        assertEquals(states, viewModel.state)
        verify { controller.start(60_000, fadeOut = true) }
        verify { controller.startEndOfTrack() }
        verify { controller.extend(30_000) }
        verify { controller.cancel() }
    }

    @Test
    fun `player bar toggles both states and delegates skips`() {
        val state = MutableStateFlow(PlaybackState())
        val player = mockk<PlayerController>(relaxed = true)
        every { player.state } returns state
        val viewModel = PlayerBarViewModel(player)

        viewModel.playPause()
        state.value = PlaybackState(isPlaying = true)
        viewModel.playPause()
        viewModel.skipNext()
        viewModel.skipPrevious()

        verify { player.play() }
        verify { player.pause() }
        verify { player.skipToNext() }
        verify { player.skipToPrevious() }
    }

    @Test
    fun `library handoff builds queues for song album artist genre and shuffle paths`() = runTest {
        val songs = listOf(song(1), song(2))
        val music = mockk<MusicRepository> {
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(songs)
            every { observeAlbumTracks(any()) } returns flowOf(songs)
            every { observeArtistTracks(any()) } returns flowOf(songs)
            every { observeGenreTracks(any()) } returns flowOf(songs)
        }
        val player = mockk<PlayerController>(relaxed = true)
        val viewModel = LibraryHandoffViewModel(music, player)

        viewModel.playSong(2)
        viewModel.playAlbum(3)
        viewModel.playArtist(4)
        viewModel.playGenre(5)
        viewModel.shuffleAlbum(3)
        viewModel.shuffleGenre(5)
        viewModel.shuffleAll()
        advanceUntilIdle()

        verify { player.setQueue(match { it.map { spec -> spec.id }.toSet() == setOf("1", "2") }, any()) }
        verify(atLeast = 7) { player.play() }
        verify(exactly = 3) { player.setShuffleEnabled(true) }
    }

    @Test
    fun `comments normalize inputs cache successful loads and surface failures`() = runTest {
        val comment = SongComment("user", "text", "profile", "today")
        val repository = mockk<MetadataRepository>()
        coEvery { repository.fetchComments(1, "Artist", "Title", null) } returns listOf(comment)
        val viewModel = YtmCommentsViewModel(repository)

        viewModel.load(1, " ", "Title")
        assertFalse(viewModel.state.value.loading)
        viewModel.load(1, " Artist ", " Title ")
        advanceUntilIdle()
        assertEquals(listOf(comment), viewModel.state.value.comments)
        viewModel.load(1, "Artist", "Title")
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.fetchComments(1, "Artist", "Title", null) }

        coEvery { repository.fetchComments(2, "Artist", "Broken", null) } throws IllegalStateException("offline")
        viewModel.load(2, "Artist", "Broken")
        advanceUntilIdle()
        assertEquals("offline", viewModel.state.value.error)
        assertTrue(viewModel.state.value.comments.isEmpty())
    }

    private fun song(id: Long) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 1,
        sourceUri = "content://song/$id",
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
private class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
