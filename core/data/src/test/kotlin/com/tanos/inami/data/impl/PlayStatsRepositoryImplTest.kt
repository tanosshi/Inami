package com.tanos.inami.data.impl

import com.tanos.inami.database.GenreCountRow
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.RecapAlbumRow
import com.tanos.inami.database.RecapArtistRow
import com.tanos.inami.database.RecapDao
import com.tanos.inami.database.RecapSongStatEntity
import com.tanos.inami.database.RecapYearTotalsRow
import com.tanos.inami.model.PlayEvent
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayStatsRepositoryImplTest {

    @Test
    fun `played song ids include incomplete play events from dao`() = runTest {
        val dao = mockk<PlayStatsDao> {
            every { playedSongIds() } returns flowOf(listOf(7L, 3L))
        }
        val repository = PlayStatsRepositoryImpl(dao, mockk(relaxed = true), Dispatchers.Unconfined)

        assertEquals(listOf(7L, 3L), repository.observePlayedSongIds().first())
        verify(exactly = 1) { dao.playedSongIds() }
    }

    @Test
    fun `recording a play goes through the recap transaction`() = runTest {
        val dao = mockk<PlayStatsDao> {
            coEvery { recordPlay(any()) } just Runs
        }
        val repository = PlayStatsRepositoryImpl(dao, mockk(relaxed = true), Dispatchers.Unconfined)

        repository.record(PlayEvent(songId = 4L, playedAtSec = 10L, msPlayed = 2_000L, completed = false))

        coVerify(exactly = 1) {
            dao.recordPlay(match { it.songId == 4L && !it.completed && it.msPlayed == 2_000L })
        }
        coVerify(exactly = 0) { dao.record(any()) }
        coVerify(exactly = 0) { dao.recordWithDetails(any(), any(), any(), any()) }
    }

    @Test
    fun `recap reads totals, favourites and early skips for the year`() = runTest {
        val recapDao = mockk<RecapDao> {
            coEvery { totals(2025) } returns RecapYearTotalsRow(
                songCount = 2,
                artistCount = 1,
                plays = 9,
                starts = 12,
                skips = 3,
                earlySkips = 2,
                msPlayed = 1_800_000,
                firstPlayedSec = 100,
                lastPlayedSec = 900,
            )
            coEvery { topSongs(2025, 2) } returns listOf(song(plays = 6, skips = 1))
            coEvery { mostSkipped(2025, 2) } returns listOf(song(plays = 1, skips = 3))
            coEvery { topArtists(2025, 2) } returns listOf(RecapArtistRow("Muse", 9, 1_800_000, 2))
            coEvery { topAlbums(2025, 2) } returns listOf(RecapAlbumRow("Origin", "Muse", 9, 1_800_000))
            coEvery { topGenres(2025, 2) } returns listOf(GenreCountRow("Rock", 9))
        }
        val repository = PlayStatsRepositoryImpl(mockk(relaxed = true), recapDao, Dispatchers.Unconfined)

        val recap = repository.recap(2025, limit = 2)

        assertEquals(9, recap.totals.plays)
        assertEquals(2, recap.totals.earlySkips)
        assertEquals(1_800_000L, recap.totals.msPlayed)
        assertEquals(6, recap.topSongs.single().plays)
        assertEquals(3, recap.mostSkippedSongs.single().skips)
        assertEquals("Muse", recap.topArtists.single().name)
        assertEquals("Origin", recap.topAlbums.single().name)
        assertEquals("Rock", recap.topGenres.single().genre)
    }

    private fun song(plays: Int, skips: Int) = RecapSongStatEntity(
        year = 2025,
        trackKey = "muse\u001Fstarlight",
        songId = 8L,
        title = "Starlight",
        artist = "Muse",
        album = "Black Holes",
        durationMs = 240_000,
        starts = plays + skips,
        plays = plays,
        skips = skips,
        earlySkips = skips,
        msPlayed = 1_000_000,
        firstPlayedSec = 100,
        lastPlayedSec = 900,
        sourceUrl = null,
    )
}
