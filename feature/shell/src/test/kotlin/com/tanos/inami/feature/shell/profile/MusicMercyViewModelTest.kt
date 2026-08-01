package com.tanos.inami.feature.shell.profile

import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmHistorySummary
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.MusicMercyResult
import com.tanos.inami.data.MusicMercySelection
import com.tanos.inami.feature.shell.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicMercyViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun disconnectedAccountDoesNotReadHistory() = runTest {
        val history = historyRepository()
        val viewModel = MusicMercyViewModel(history, mockk(relaxed = true))

        viewModel.load(USERNAME, connected = false)
        advanceUntilIdle()

        assertEquals(MusicMercyStatus.LastFmNotConnected, viewModel.uiState.value.status)
        coVerify(exactly = 0) { history.getSummary(any()) }
    }

    @Test
    fun completedImportLoadsSixDailyResults() = runTest {
        val history = historyRepository()
        val mercy = mockk<MusicMercyRepository>()
        coEvery { history.getSummary(USERNAME) } returns completedSummary()
        coEvery { mercy.dailySelection(USERNAME, any()) } returns selection(6)
        val viewModel = MusicMercyViewModel(history, mercy)

        viewModel.load(USERNAME, connected = true)
        advanceUntilIdle()

        assertEquals(MusicMercyStatus.Ready, viewModel.uiState.value.status)
        assertEquals(6, viewModel.uiState.value.selection?.results?.size)
    }

    @Test
    fun gambleUsesNonPersistentPipelineResult() = runTest {
        val history = historyRepository()
        val mercy = mockk<MusicMercyRepository>()
        coEvery { history.getSummary(USERNAME) } returns completedSummary()
        coEvery { mercy.dailySelection(USERNAME, any()) } returns selection(6)
        coEvery { mercy.gamble(USERNAME, any()) } returns selection(3).copy(seed = 99)
        val viewModel = MusicMercyViewModel(history, mercy)
        viewModel.load(USERNAME, connected = true)
        advanceUntilIdle()

        viewModel.gamble()
        advanceUntilIdle()

        assertEquals(99L, viewModel.uiState.value.selection?.seed)
        assertEquals(3, viewModel.uiState.value.selection?.results?.size)
        coVerify(exactly = 1) { mercy.gamble(USERNAME, any()) }
    }

    private fun historyRepository() = mockk<LastFmHistoryRepository>(relaxed = true) {
        every { importState } returns MutableStateFlow(LastFmHistoryImportState.NotDownloaded)
    }

    private fun completedSummary() = LastFmHistorySummary(
        username = USERNAME,
        state = LastFmHistoryImportState.Completed(USERNAME, 12_000, 2, 400_000, 1, 2),
        downloaded = 12_000,
        expectedTotal = 12_000,
        chunks = 2,
        storedBytes = 400_000,
        oldestScrobbleEpochSec = 1,
        newestScrobbleEpochSec = 2,
    )

    private fun selection(count: Int) = MusicMercySelection(
        username = USERNAME,
        aggregateVersion = 1,
        candidateCount = count,
        seed = 42,
        calculationTimeMs = 7,
        results = List(count) { index ->
            MusicMercyResult(
                trackKey = "artist|track-$index",
                title = "Track $index",
                artist = "Artist $index",
                album = null,
                confidence = 0.8,
                lastPlayedEpochSec = 1,
                totalScrobbles = 20,
                historicalStrength = 0.8,
                regularity = 0.7,
                dormancy = 0.9,
                listeningDrop = 0.6,
                lovedSignal = 0.0,
                penalties = 0.0,
                localSongId = index.toLong(),
                localUnavailable = false,
            )
        },
        filteringReasons = emptyMap(),
    )

    private companion object {
        const val USERNAME = "tanosshi"
    }
}
