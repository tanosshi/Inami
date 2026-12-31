package com.tanos.inami.feature.shell

import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.feature.shell.settings.SleepTimerViewModel
import com.tanos.inami.feature.shell.uipresets.YtmCommentsViewModel
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PlaybackPositionState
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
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
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings())
        }
        val viewModel = PlayerBarViewModel(player, settings, mockk(relaxed = true), java.util.Optional.empty())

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
    fun `comments preload requires button and comments enricher`() = runTest {
        val playback = MutableStateFlow(
            PlaybackState(currentSong = song(1), isPlaying = true),
        )
        val player = mockk<PlayerController>(relaxUnitFun = true) {
            every { state } returns playback
            every { positionState } returns MutableStateFlow(PlaybackPositionState())
        }
        val settings = MutableStateFlow(AppSettings())
        val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns settings
        }
        val metadata = mockk<MetadataRepository>(relaxed = true)
        PlayerBarViewModel(player, settingsRepository, metadata, java.util.Optional.empty())
        runCurrent()

        settings.value = AppSettings(playerCommentButtonEnabled = true)
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
        coVerify(exactly = 0) { metadata.fetchComments(any(), any(), any(), any()) }

        settings.value = AppSettings(
            metadataEnricherOptions = setOf(MetadataEnricherOption.COMMENTS_LAST_FM),
        )
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
        coVerify(exactly = 0) { metadata.fetchComments(any(), any(), any(), any()) }

        settings.value = AppSettings(
            playerCommentButtonEnabled = true,
            metadataEnricherOptions = setOf(MetadataEnricherOption.COMMENTS_LAST_FM),
        )
        runCurrent()
        advanceTimeBy(4_999)
        runCurrent()
        coVerify(exactly = 0) { metadata.fetchComments(any(), any(), any(), any()) }

        advanceTimeBy(1)
        runCurrent()
        coVerify(exactly = 1) {
            metadata.fetchComments(1, "Artist", "Song 1", null)
        }
    }

    @Test
    fun `comments preload cancels active request when song is skipped`() = runTest {
        val playback = MutableStateFlow(
            PlaybackState(currentSong = song(1), currentIndex = 0, isPlaying = true),
        )
        val player = mockk<PlayerController>(relaxUnitFun = true) {
            every { state } returns playback
            every { positionState } returns MutableStateFlow(PlaybackPositionState())
        }
        val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(
                AppSettings(
                    playerCommentButtonEnabled = true,
                    metadataEnricherOptions = setOf(MetadataEnricherOption.COMMENTS_LAST_FM),
                ),
            )
        }
        val metadata = mockk<MetadataRepository>()
        val firstStarted = CompletableDeferred<Unit>()
        val firstCancelled = CompletableDeferred<Unit>()
        coEvery {
            metadata.fetchComments(1, "Artist", "Song 1", null)
        } coAnswers {
            firstStarted.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                firstCancelled.complete(Unit)
            }
        }
        coEvery {
            metadata.fetchComments(2, "Artist", "Song 2", null)
        } returns emptyList()

        PlayerBarViewModel(player, settingsRepository, metadata, java.util.Optional.empty())
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
        assertTrue(firstStarted.isCompleted)

        playback.value = PlaybackState(
            currentSong = song(2),
            currentIndex = 1,
            isPlaying = true,
        )
        runCurrent()
        assertTrue(firstCancelled.isCompleted)
        advanceTimeBy(4_999)
        runCurrent()
        coVerify(exactly = 0) {
            metadata.fetchComments(2, "Artist", "Song 2", null)
        }

        advanceTimeBy(1)
        runCurrent()
        coVerify(exactly = 1) {
            metadata.fetchComments(2, "Artist", "Song 2", null)
        }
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
        val viewModel = LibraryHandoffViewModel(music, player, mockk(relaxed = true))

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
        val comment = EnrichedComment("YouTube", "user", "text", "profile", "today")
        val repository = mockk<MetadataRepository>()
        every { repository.observe(any()) } returns kotlinx.coroutines.flow.emptyFlow()
        coEvery { repository.fetchComments(1, "Artist", "Title", null, any(), any()) } returns listOf(comment)
        val viewModel = YtmCommentsViewModel(repository, mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings())
        })

        viewModel.load(1, " ", "Title")
        assertFalse(viewModel.state.value.loading)
        viewModel.load(1, " Artist ", " Title ")
        advanceUntilIdle()
        assertEquals(listOf(comment), viewModel.state.value.comments)
        viewModel.load(1, "Artist", "Title")
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.fetchComments(1, "Artist", "Title", null, any(), any()) }

        every { repository.fetchCommentsIncremental("Artist", "Broken", null, any()) } returns
            kotlinx.coroutines.flow.flow { throw IllegalStateException("offline") }
        viewModel.load(null, "Artist", "Broken")
        advanceUntilIdle()
        assertEquals("Couldn't load comments", viewModel.state.value.error)
        assertTrue(viewModel.state.value.comments.isEmpty())

        coEvery { repository.fetchComments(2, "Artist", "Quiet", null, any(), any()) } throws
            com.tanos.inami.data.metadata.CommentsFetchException("none")
        viewModel.load(2, "Artist", "Quiet")
        advanceUntilIdle()
        assertFalse(viewModel.state.value.loading)
        assertEquals(null, viewModel.state.value.error)

        coEvery { repository.fetchComments(3, "Artist", "Down", null, any(), any()) } throws IllegalStateException("offline")
        viewModel.load(3, "Artist", "Down")
        advanceUntilIdle()
        assertFalse(viewModel.state.value.loading)
        assertEquals("Couldn't load comments", viewModel.state.value.error)
    }

    @Test
    fun `loadMore appends new pages and stops after exhaustion`() = runTest {
        val first = EnrichedComment("YouTube", "user", "text", "profile", "today")
        val more = EnrichedComment("YouTube", "user2", "more text", "profile", "today")
        val repository = mockk<MetadataRepository>()
        every { repository.observe(any()) } returns kotlinx.coroutines.flow.emptyFlow()
        coEvery { repository.fetchComments(1, "Artist", "Title", null, any(), any()) } returns listOf(first)
        coEvery { repository.fetchMoreComments(1, "Artist", "Title", null) } returnsMany
            listOf(listOf(more), emptyList())
        val viewModel = YtmCommentsViewModel(repository, mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings())
        })

        viewModel.load(1, "Artist", "Title")
        advanceUntilIdle()
        assertTrue(viewModel.state.value.hasMore)

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.comments.size)
        assertFalse(viewModel.state.value.loadingMore)
        assertTrue(viewModel.state.value.hasMore)

        viewModel.loadMore()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.hasMore)
        assertEquals(2, viewModel.state.value.comments.size)
        coVerify(exactly = 2) { repository.fetchMoreComments(1, "Artist", "Title", null) }
    }

    @Test
    fun `a failed page of comments says so and can be asked for again`() = runTest {
        val first = EnrichedComment("YouTube", "user", "text", "profile", "today")
        val more = EnrichedComment("YouTube", "user2", "more text", "profile", "today")
        val repository = mockk<MetadataRepository>()
        every { repository.observe(any()) } returns kotlinx.coroutines.flow.emptyFlow()
        coEvery { repository.fetchComments(1, "Artist", "Title", null, any(), any()) } returns listOf(first)
        coEvery { repository.fetchMoreComments(1, "Artist", "Title", null) } throws IllegalStateException("offline") andThen listOf(more)
        val viewModel = YtmCommentsViewModel(repository, mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings())
        })
        viewModel.load(1, "Artist", "Title")
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.moreFailed)
        assertTrue(viewModel.state.value.hasMore)
        assertFalse(viewModel.state.value.loadingMore)

        viewModel.loadMore()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.moreFailed)
        assertEquals(listOf(first, more), viewModel.state.value.comments)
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
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
