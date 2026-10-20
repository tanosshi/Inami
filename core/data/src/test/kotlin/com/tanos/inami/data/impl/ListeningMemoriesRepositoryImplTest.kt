package com.tanos.inami.data.impl

import android.content.Context
import android.content.SharedPreferences
import com.tanos.inami.data.HistoryTrack
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamedPlay
import com.tanos.inami.data.StreamedPlaysRepository
import com.tanos.inami.data.internal.HistoryTrackStreams
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.database.DormantSongRow
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmHistoryImportEntity
import com.tanos.inami.database.LastFmTrackAggregateEntity
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.OnThisDayPlayRow
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.OffLibraryPlaysRow
import com.tanos.inami.database.SongIdentityRow
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LastFmPreferences
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.NetworkingSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningMemoriesRepositoryImplTest {

    @Test
    fun `a full day stays on the exact date`() = runTest {
        val fixture = Fixture(this.testScheduler)
        val days = slot<List<String>>()
        coEvery { fixture.playStats.playsOnDates(capture(days), any()) } returns List(6) { play(songId = it.toLong(), year = 2024) }

        val memory = fixture.repository.onThisDay(DATE, ZoneOffset.UTC)

        assertFalse(memory.widened)
        assertEquals(listOf("10-09"), days.captured)
        assertEquals(6, memory.local.size)
    }

    @Test
    fun `a sparse day widens to the days around it`() = runTest {
        val fixture = Fixture(this.testScheduler)
        coEvery { fixture.playStats.playsOnDates(listOf("10-09"), any()) } returns listOf(play(1, 2024))
        coEvery { fixture.playStats.playsOnDates(match { it.size == 7 }, any()) } returns
            List(4) { play(it.toLong(), 2023) }

        val memory = fixture.repository.onThisDay(DATE, ZoneOffset.UTC)

        assertTrue(memory.widened)
        assertEquals(4, memory.local.size)
        coVerify { fixture.playStats.playsOnDates(listOf("10-06", "10-07", "10-08", "10-09", "10-10", "10-11", "10-12"), any()) }
    }

    @Test
    fun `plays from the last months never count as memories`() = runTest {
        val fixture = Fixture(this.testScheduler)
        val before = slot<Long>()
        coEvery { fixture.playStats.playsOnDates(any(), capture(before)) } returns emptyList()

        fixture.repository.onThisDay(DATE, ZoneOffset.UTC)

        assertTrue(before.captured <= DATE.minusDays(300).atStartOfDay(ZoneOffset.UTC).toEpochSecond())
    }

    @Test
    fun `rediscover drops hidden and recently heard songs and prefers the stronger source`() = runTest {
        val fixture = Fixture(this.testScheduler, hidden = "2")
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns listOf(
            dormant(1, plays = 40),
            dormant(2, plays = 30),
            dormant(3, plays = 3),
        )
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns listOf(1L)
        fixture.library(SongIdentityRow(3, "Song 3", "Artist 3"))
        fixture.scrobbled(aggregate("text:3", "Song 3", "Artist 3", total = 200))

        val picks = fixture.repository.rediscoveries(NOW)

        assertEquals(listOf(3L), picks.map { it.songId })
        assertTrue(picks.single().fromLastFm)
    }

    @Test
    fun `scrobbled favourites count even when never played on this device`() = runTest {
        val fixture = Fixture(this.testScheduler)
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns emptyList()
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns emptyList()
        fixture.library(
            SongIdentityRow(1, "Get Lucky - Radio Edit", "Daft Punk"),
            SongIdentityRow(2, "Fresh Hit", "Someone"),
            SongIdentityRow(3, "One Play", "Nobody"),
        )
        fixture.scrobbled(
            aggregate("mbid:lucky", "Get Lucky", "Daft Punk feat. Pharrell Williams", total = 80),
            aggregate("text:fresh", "Fresh Hit", "Someone", total = 80, lastPlayed = NOW - 10L * DAY),
            aggregate("text:once", "One Play", "Nobody", total = 1),
        )

        val picks = fixture.repository.rediscoveries(NOW, LastFmSurface.LISTENING_HABITS)

        assertEquals(listOf(1L), picks.map { it.songId })
    }

    @Test
    fun `forgotten favourites outside the library stream when streaming is on`() = runTest {
        val fixture = Fixture(this.testScheduler)
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns emptyList()
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns emptyList()
        coEvery { fixture.playStats.dormantOffLibrarySongs(any(), any(), any(), any()) } returns listOf(
            OffLibraryPlaysRow("Deleted Tune", "Old Band", 200_000L, sourceUrl = null, playCount = 9, lastPlayedSec = NOW - 200L * DAY, activeDays = 7),
        )
        fixture.library(SongIdentityRow(1, "Kept", "Someone"))
        fixture.scrobbled(aggregate("text:gone", "Never Owned", "Far Away", total = 80))
        fixture.streaming(
            StreamedPlay("Streamed Gem", "Online Act", sourceUrl = "https://youtu.be/gem", playCount = 6, lastPlayedSec = NOW - 150L * DAY),
            StreamedPlay("Kept", "Someone", sourceUrl = "https://youtu.be/kept", playCount = 9, lastPlayedSec = NOW - 150L * DAY),
        )

        val picks = fixture.repository.rediscoveries(NOW, LastFmSurface.LISTENING_HABITS)

        val titles = picks.mapNotNull { it.track?.title }.toSet()
        assertEquals(setOf("Deleted Tune", "Never Owned", "Streamed Gem"), titles)
        assertTrue(picks.all { it.songId < 0L && it.track?.sourceUrl != null })
    }

    @Test
    fun `a song scrobbled lately under another key is not forgotten`() = runTest {
        val fixture = Fixture(this.testScheduler)
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns emptyList()
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns emptyList()
        fixture.library(SongIdentityRow(1, "Song", "Artist"))
        fixture.scrobbled(
            aggregate("mbid:song", "Song", "Artist", total = 100),
            aggregate("text:song", "Song", "Artist", total = 5, lastPlayed = NOW - 5L * DAY),
        )

        assertTrue(fixture.repository.rediscoveries(NOW).isEmpty())
    }

    @Test
    fun `last fm history stays out when its surface is hidden`() = runTest {
        val fixture = Fixture(this.testScheduler, hiddenSurfaces = setOf(LastFmSurface.MEMORIES))
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns listOf(dormant(1, plays = 10))
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns emptyList()

        val picks = fixture.repository.rediscoveries(NOW)

        assertEquals(listOf(1L), picks.map { it.songId })
        coVerify(exactly = 0) { fixture.historyDao.aggregates(any()) }
    }

    @Test
    fun `music mercy picks wait until most of the history is downloaded`() = runTest {
        val fixture = Fixture(this.testScheduler)
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns emptyList()
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns emptyList()
        coEvery { fixture.historyDao.importFor(USER) } returns importState("DOWNLOADING", downloaded = 1_000, expected = 10_000)
        fixture.library(SongIdentityRow(1, "Song", "Artist"))
        fixture.scrobbled(aggregate("text:song", "Song", "Artist", total = 100))

        assertTrue(fixture.repository.rediscoveries(NOW).isEmpty())

        coEvery { fixture.historyDao.importFor(USER) } returns importState("DOWNLOADING", downloaded = 9_000, expected = 10_000)
        assertEquals(listOf(1L), fixture.repository.rediscoveries(NOW).map { it.songId })
    }

    @Test
    fun `home row stays the same until the user reshuffles it`() = runTest {
        val fixture = Fixture(this.testScheduler)
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns List(40) { dormant(it.toLong(), plays = 10) }
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns emptyList()

        val first = fixture.repository.rediscoverSelection(NOW, reshuffle = false, limit = 6).picks.map { it.songId }
        val again = fixture.repository.rediscoverSelection(NOW + 60, reshuffle = false, limit = 6).picks.map { it.songId }
        val reshuffled = fixture.repository.rediscoverSelection(NOW + 120, reshuffle = true, limit = 6).picks.map { it.songId }

        assertEquals(first, again)
        assertTrue("Reshuffle repeated ${first.intersect(reshuffled.toSet())}", first.intersect(reshuffled.toSet()).size <= 2)
    }

    @Test
    fun `redrawing the playlist redraws the home row and refreshing the row moves the generation`() = runTest {
        val fixture = Fixture(this.testScheduler)
        coEvery { fixture.playStats.dormantFavourites(any(), any(), any(), any()) } returns List(40) { dormant(it.toLong(), plays = 10) }
        coEvery { fixture.playStats.songsPlayedSince(any(), any()) } returns emptyList()
        val repository = fixture.repository

        val first = repository.rediscoverSelection(NOW, reshuffle = false, limit = 6).picks.map { it.songId }
        val generation = repository.reshuffleRediscoveries()
        val afterPlaylist = repository.rediscoverSelection(NOW + 60, reshuffle = false, limit = 6).picks.map { it.songId }

        assertEquals(generation, repository.rediscoverGeneration.value)
        assertTrue(first.intersect(afterPlaylist.toSet()).size <= 2)

        repository.rediscoverSelection(NOW + 120, reshuffle = true, limit = 6)
        assertEquals(generation + 1, repository.rediscoverGeneration.value)
    }

    private class Fixture(
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        hidden: String? = null,
        hiddenSurfaces: Set<LastFmSurface> = emptySet(),
    ) {
        val playStats = mockk<PlayStatsDao>()
        val historyDao = mockk<LastFmHistoryDao>()
        private val streamedPlays = mockk<StreamedPlaysRepository>()
        private val historyStreams = mockk<HistoryTrackStreams> {
            coEvery { canStream() } returns false
        }
        private val habitsDao = mockk<ListeningHabitsDao>()
        private val preferences = mockk<SharedPreferences>(relaxed = true) {
            every { getString("hidden_rediscoveries", null) } returns hidden
        }
        private val context = mockk<Context> {
            every { getSharedPreferences(any(), any()) } returns preferences
        }
        private val sessionStore = mockk<LastFmSessionStore> {
            every { profile } returns MutableStateFlow(LastFmProfile(username = USER, sessionKey = "key"))
        }
        private val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns MutableStateFlow(
                AppSettings(
                    networking = NetworkingSettings(lastFmTrackingEnabled = true),
                    lastFm = LastFmPreferences(hiddenSurfaces = hiddenSurfaces),
                ),
            )
        }

        init {
            coEvery { playStats.songPlaysSince(any()) } returns emptyList()
            coEvery { playStats.songFacets(any()) } returns emptyList()
            coEvery { historyDao.importFor(any()) } returns importState("COMPLETED", completedAt = 1L)
            coEvery { historyDao.dayBucketsSince(any(), any()) } returns emptyList()
            coEvery { historyDao.aggregatesByKeys(any(), any()) } returns emptyList()
            coEvery { historyDao.dayBucketsOn(any(), any()) } returns emptyList()
            coEvery { historyDao.aggregatedScrobbleCount(any()) } returns 0L
            coEvery { historyDao.aggregates(any()) } returns emptyList()
            coEvery { historyDao.mercyFeedback(any()) } returns emptyList()
            coEvery { habitsDao.aggregateCount(any()) } returns 0
            coEvery { habitsDao.songCount() } returns 0
            coEvery { habitsDao.maxSongId() } returns 0L
            coEvery { habitsDao.songIdentities() } returns emptyList()
            coEvery { playStats.dormantOffLibrarySongs(any(), any(), any(), any()) } returns emptyList()
        }

        fun library(vararg songs: SongIdentityRow) {
            coEvery { habitsDao.songIdentities() } returns songs.toList()
        }

        fun scrobbled(vararg aggregates: LastFmTrackAggregateEntity) {
            coEvery { historyDao.aggregates(USER) } returns aggregates.toList()
        }

        val repository = ListeningMemoriesRepositoryImpl(
            playStatsDao = playStats,
            historyDao = historyDao,
            habitsDao = habitsDao,
            sessionStore = sessionStore,
            settingsRepository = settings,
            streamedPlays = streamedPlays,
            historyStreams = historyStreams,
            context = context,
            ioDispatcher = StandardTestDispatcher(scheduler),
        )

        /** Lets off-library songs in: everything streams, Last.fm-only songs found under a made-up link. */
        fun streaming(vararg plays: StreamedPlay) {
            coEvery { historyStreams.canStream() } returns true
            every { streamedPlays.observeTopStreamed(any()) } returns flowOf(plays.toList())
            coEvery { historyStreams.playable(any(), any()) } answers {
                firstArg<List<HistoryTrack>>().map { it.copy(sourceUrl = it.sourceUrl ?: "https://youtu.be/${it.key}") }
            }
        }
    }

    private fun play(songId: Long, year: Int) = OnThisDayPlayRow(songId, year, playCount = 2, lastPlayedSec = 0L)

    private fun dormant(songId: Long, plays: Int) =
        DormantSongRow(songId, plays, lastPlayedSec = NOW - 200L * DAY, activeDays = 6)

    private fun aggregate(
        trackKey: String,
        title: String,
        artist: String,
        total: Long,
        lastPlayed: Long = NOW - 300L * DAY,
    ) = LastFmTrackAggregateEntity(
        username = USER,
        trackKey = trackKey,
        artistKey = "text:$artist",
        displayTitle = title,
        displayArtist = artist,
        displayAlbum = null,
        trackMbid = null,
        artistMbid = null,
        totalScrobbles = total,
        firstScrobbleEpochSec = NOW - 900L * DAY,
        lastScrobbleEpochSec = lastPlayed,
        lovedEver = false,
        activeDayCount = 12,
        activeWeekCount = 10,
        activeMonthCount = 6,
        peak30DayPlays = 12,
        peak90DayPlays = 20,
        medianActiveGapDays = 7.0,
        recent90DayPlays = 0,
        recent180DayPlays = 0,
        aggregateVersion = 2,
    )

    private companion object {
        const val USER = "listener"
        const val DAY = 86_400L
        const val NOW = 1_760_000_000L
        val DATE: LocalDate = LocalDate.of(2025, 10, 9)

        fun importState(state: String, completedAt: Long? = null, downloaded: Long = 0, expected: Long? = null) =
            mockk<LastFmHistoryImportEntity> {
                every { this@mockk.state } returns state
                every { completedAtEpochMs } returns completedAt
                every { downloadedCount } returns downloaded
                every { expectedTotal } returns expected
            }
    }
}
