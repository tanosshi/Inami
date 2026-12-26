package com.tanos.inami.data.impl

import androidx.room.Room
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PaceLibrary
import com.tanos.inami.data.SongMilestone
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongPlayCountTotal
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HomeHighlightsRepositoryImplTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), InamiDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val lyrics = mockk<LyricsRepository> {
        every { observeLyrics(any()) } answers {
            flowOf(Lyrics.Synced(listOf(LyricLine(4_000L, "a made up line ${firstArg<Long>()}"))))
        }
    }
    private val repository = HomeHighlightsRepositoryImpl(
        db.homeHighlightsDao(), db.musicInsightDao(), lyrics, RuntimeEnvironment.getApplication(), Dispatchers.Default,
    )
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 26)

    @After
    fun close() = db.close()

    private suspend fun song(title: String): Long = db.songDao().insert(
        SongEntity(mediaUri = "file:///$title", displayName = title, title = title, artist = "Artist", album = "Album", durationMs = 200_000),
    )

    private suspend fun play(songId: Long, daysAgo: Long, times: Int = 1, hour: Int = 12) = repeat(times) {
        db.playStatsDao().record(PlayEventEntity(songId = songId, playedAtSec = today.minusDays(daysAgo).atTime(hour, it % 60).atZone(zone).toEpochSecond(), msPlayed = 200_000, completed = true))
    }

    @Test
    fun `the week keeps days apart and compares with the one before`() = runBlocking {
        val first = song("first")
        val second = song("second")
        play(second, daysAgo = 0, hour = 9)
        play(first, daysAgo = 0, hour = 10)
        play(first, daysAgo = 6)
        play(first, daysAgo = 7, times = 2)

        val week = repository.week(today, zone)

        assertEquals(today, week.days.last().date)
        assertEquals(listOf(second, first), week.days.last().songIds)
        assertEquals(200_000L, week.days.first().listenedMs)
        assertEquals(600_000L, week.listenedMs)
        assertEquals(400_000L, week.previousMs)
    }

    @Test
    fun `a song leaves the unheard ones with its first real play`() = runBlocking {
        val heard = song("heard")
        val tapped = song("tapped")
        play(heard, daysAgo = 1)
        db.playStatsDao().record(PlayEventEntity(songId = tapped, playedAtSec = 1, msPlayed = 900, completed = false))

        val unheard = repository.observeUnheard(3).first()

        assertEquals(1, unheard.count)
        assertEquals(listOf(tapped), unheard.newestIds)
    }

    @Test
    fun `the line comes from what is on repeat now, not from a song loved all year`() = runBlocking {
        val loved = song("loved all year")
        val fresh = song("on repeat now")
        play(loved, daysAgo = 200, times = 30)
        play(loved, daysAgo = 1, times = 40)
        assertNull(repository.lineFor(today, zone))

        play(fresh, daysAgo = 2, times = 4)
        assertNull(repository.lineFor(today, zone))

        play(fresh, daysAgo = 1, times = 2)
        val line = repository.lineFor(today, zone)
        assertEquals(fresh, line?.songId)
        assertEquals(4_000L, line?.startMs)
    }

    @Test
    fun `the line stays for the whole day`() = runBlocking {
        val songs = List(3) { song("song $it") }
        play(songs[0], daysAgo = 1, times = 6)
        val morning = repository.lineFor(today, zone)

        play(songs[1], daysAgo = 0, times = 9)
        play(songs[2], daysAgo = 0, times = 8)

        assertEquals(morning, repository.lineFor(today, zone))
    }

    @Test
    fun `milestones only count when they are close`() {
        val rows = listOf(SongPlayCountTotal(1, 97, 0), SongPlayCountTotal(2, 60, 0), SongPlayCountTotal(3, 24, 0), SongPlayCountTotal(4, 95, 0), SongPlayCountTotal(5, 100, 0))

        assertEquals(
            listOf(SongMilestone(1, 97, 100), SongMilestone(4, 95, 100), SongMilestone(3, 24, 25)),
            nearMilestones(rows, limit = 5),
        )
    }

    @Test
    fun `a repeated line wins over one that is sung once`() {
        val lines = listOf("only sung a single time", "this one comes back", "la", "this one comes back").mapIndexed { index, text -> LyricLine(index * 1_000L, text) }

        repeat(5) { assertEquals(1_000L, memorableLine(lines, Random(it))?.startMs) }
        assertNull(memorableLine(listOf(LyricLine(0L, "[chorus of voices]"), LyricLine(1L, "oh")), Random(1)))
    }

    @Test
    fun `a pace also takes songs at half and double the beat`() {
        val library = PaceLibrary(listOf(1L to 80.0, 2L to 160.0, 3L to 161.5, 4L to 120.0, 5L to 162.0))

        assertEquals(setOf(1L, 2L, 3L, 5L), library.songIds(160).toSet())
        assertEquals(4, library.count(160))
        assertEquals(4, library.count(80))
        assertEquals(0, library.count(100))
    }
}
