package com.tanos.inami.feature.library

import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
class LibraryViewModelPagingTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `track window grows by page and resets when sorting changes`() = runTest {
        val songs = (1L..250L).map(::songListItem)
        val musicRepository = mockk<MusicRepository>(relaxed = true) {
            every { observeVisibleSongIds() } returns flowOf(songs.map(SongListItem::id))
            every { observeSongWindow(any(), any()) } answers {
                flowOf(songs.take(secondArg()))
            }
            every { observeSongs(any()) } returns flowOf(emptyList())
            every { observeGenres() } returns flowOf(emptyList())
        }
        val libraryRepository = mockk<LibraryRepository>(relaxed = true) {
            every { observeScanState() } returns flowOf(ScanState.Idle)
            every { observeSafTrees() } returns flowOf(emptyList())
            every { observeIgnoredSafTrees() } returns flowOf(emptyList())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns flowOf(AppSettings())
        }
        val viewModel = LibraryViewModel(
            musicRepository = musicRepository,
            libraryRepository = libraryRepository,
            settingsRepository = settingsRepository,
            favoritesRepository = mockk<FavoritesRepository> {
                every { observeFavorites() } returns flowOf(emptySet())
            },
            playStatsRepository = mockk<PlayStatsRepository> {
                every { observeTopSongs(any()) } returns flowOf(emptyList())
            },
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.trackWindow.collect()
        }
        val hasMoreJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.trackWindowHasMore.collect()
        }

        advanceUntilIdle()
        assertEquals(100, viewModel.trackWindow.content().size)
        assertTrue(viewModel.trackWindowHasMore.value)

        viewModel.loadNextTrackWindow()
        advanceUntilIdle()
        assertEquals(200, viewModel.trackWindow.content().size)

        viewModel.loadNextTrackWindow()
        advanceUntilIdle()
        assertEquals(250, viewModel.trackWindow.content().size)
        assertFalse(viewModel.trackWindowHasMore.value)

        viewModel.setSortOrder(SortOrder.TITLE_DESC)
        advanceUntilIdle()
        assertEquals(100, viewModel.trackWindow.content().size)
        verify { musicRepository.observeSongWindow(SortOrder.TITLE_DESC, 100) }

        collectJob.cancel()
        hasMoreJob.cancel()
        viewModel.viewModelScope.cancel()
    }


    private fun kotlinx.coroutines.flow.StateFlow<UiState<List<SongListItem>>>.content(): List<SongListItem> =
        (value as UiState.Content<List<SongListItem>>).data

    private fun songListItem(id: Long) = SongListItem(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000,
        artworkUri = null,
    )
}
