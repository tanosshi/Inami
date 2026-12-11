package com.tanos.inami.data.impl

import com.tanos.inami.data.history.LastFmHistoryAggregator
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmTrackAggregateEntity
import com.tanos.inami.database.MusicMercyStateEntity
import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicMercyRepositoryImplTest {

    @Test
    fun dailySelectionReturnsSixStableArtistDiverseResults() = runTest {
        val dao = mockk<LastFmHistoryDao>()
        val aggregator = mockk<LastFmHistoryAggregator>()
        val aggregates = List(10) { index -> aggregate(index) }
        coEvery { dao.aggregates(USERNAME) } returns aggregates
        coEvery { dao.localTrackActivity() } returns emptyList()
        coEvery { dao.mercyFeedback(USERNAME) } returns emptyList()
        coEvery { dao.mercyState(USERNAME, any()) } returns null
        coJustRun { dao.upsertMercyState(any()) }
        coJustRun { dao.upsertMercyFeedback(any()) }
        val repository = MusicMercyRepositoryImpl(dao, aggregator, mockk())

        val first = repository.dailySelection(USERNAME, NOW)
        val second = repository.dailySelection(USERNAME, NOW)

        assertEquals(6, first.results.size)
        assertEquals(first.results.map { it.trackKey }, second.results.map { it.trackKey })
        assertEquals(6, first.results.map { it.artist }.distinct().size)
        coVerify(atLeast = 1) { dao.upsertMercyState(any<MusicMercyStateEntity>()) }
    }

    @Test
    fun gambleDoesNotPersistDailySelection() = runTest {
        val dao = mockk<LastFmHistoryDao>()
        coEvery { dao.aggregates(USERNAME) } returns List(8) { aggregate(it) }
        coEvery { dao.localTrackActivity() } returns emptyList()
        coEvery { dao.mercyFeedback(USERNAME) } returns emptyList()
        val repository = MusicMercyRepositoryImpl(dao, mockk(), mockk())

        val result = repository.gamble(USERNAME, NOW)

        assertEquals(6, result.results.size)
        coVerify(exactly = 0) { dao.upsertMercyState(any()) }
        coVerify(exactly = 0) { dao.upsertMercyFeedback(any()) }
        assertTrue(result.calculationTimeMs >= 0)
    }

    private fun aggregate(index: Int) = LastFmTrackAggregateEntity(
        username = USERNAME,
        trackKey = "track-$index",
        artistKey = "artist-$index",
        displayTitle = "Track $index",
        displayArtist = "Artist $index",
        displayAlbum = null,
        trackMbid = null,
        artistMbid = null,
        totalScrobbles = 30L - index,
        firstScrobbleEpochSec = NOW - 500L * DAY,
        lastScrobbleEpochSec = NOW - (120L + index) * DAY,
        lovedEver = index % 2 == 0,
        activeDayCount = 10,
        activeWeekCount = 8,
        activeMonthCount = 5,
        peak30DayPlays = 12,
        peak90DayPlays = 20,
        medianActiveGapDays = 8.0,
        recent90DayPlays = 0,
        recent180DayPlays = 0,
        aggregateVersion = 1,
    )

    private companion object {
        const val USERNAME = "tanosshi"
        const val DAY = 86_400L
        const val NOW = 2_000_000_000L
    }
}
