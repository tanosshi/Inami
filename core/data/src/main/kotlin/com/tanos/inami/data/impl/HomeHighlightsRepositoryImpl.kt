package com.tanos.inami.data.impl

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.HomeHighlightsRepository
import com.tanos.inami.data.ListeningDay
import com.tanos.inami.data.ListeningWeek
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PaceLibrary
import com.tanos.inami.data.SongMilestone
import com.tanos.inami.data.TodayLine
import com.tanos.inami.data.UnheardSongs
import com.tanos.inami.database.HeavyRotationRow
import com.tanos.inami.database.HomeHighlightsDao
import com.tanos.inami.database.MusicInsightDao
import com.tanos.inami.database.SongPlayCountTotal
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

@Singleton
internal class HomeHighlightsRepositoryImpl @Inject constructor(
    private val dao: HomeHighlightsDao,
    private val insightDao: MusicInsightDao,
    private val lyrics: LyricsRepository,
    @param:ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : HomeHighlightsRepository {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences("home_highlights", Context.MODE_PRIVATE) }

    override fun observeHistoryChanges(): Flow<Long> = insightDao.observeLatestEventId().distinctUntilChanged()

    override suspend fun week(today: LocalDate, zone: ZoneId): ListeningWeek = withContext(ioDispatcher) {
        val first = today.minusDays(6)
        val from = first.startSec(zone)
        val until = today.plusDays(1).startSec(zone)
        val times = insightDao.days(from, until).associate { it.day to it.msPlayed }
        val songs = dao.songsPerDay(from, until).groupBy({ it.day }, { it.songId })
        ListeningWeek(
            days = (0L until 7L).map { offset ->
                val date = first.plusDays(offset)
                ListeningDay(date, times[date.toString()] ?: 0L, songs[date.toString()].orEmpty())
            },
            previousMs = insightDao.days(first.minusDays(7).startSec(zone), from).sumOf { it.msPlayed },
        )
    }

    override fun observeUnheard(preview: Int): Flow<UnheardSongs> = dao.observeUnheardCount()
        .mapLatest { count -> UnheardSongs(count, if (count == 0) emptyList() else dao.unheardSongIds(preview)) }
        .distinctUntilChanged()
        .flowOn(ioDispatcher)

    override suspend fun unheardSongIds(limit: Int): List<Long> = withContext(ioDispatcher) { dao.unheardSongIds(limit) }

    override fun observePaceLibrary(): Flow<PaceLibrary> = dao.observeSteadyTempos(STEADY_BEAT)
        .distinctUntilChanged()
        .map { rows -> PaceLibrary(rows.map { it.songId to it.bpm }) }
        .flowOn(ioDispatcher)

    override suspend fun nearMilestones(limit: Int): List<SongMilestone> = withContext(ioDispatcher) {
        nearMilestones(dao.playCounts(MILESTONES.first() - closeTo(MILESTONES.first())), limit)
    }

    override suspend fun lineFor(today: LocalDate, zone: ZoneId): TodayLine? = withContext(ioDispatcher) {
        val songs = heavyRotationSongs(
            dao.heavyRotation(
                recentSec = today.minusDays(RECENT_DAYS - 1).startSec(zone),
                olderSec = today.minusDays(OLDER_DAYS).startSec(zone),
                yearSec = today.minusDays(YEAR_DAYS).startSec(zone),
                minRecent = MIN_RECENT_PLAYS,
            ),
        )
        savedLine(today)?.takeIf { it.songId in songs }?.let { return@withContext it }
        // Another of the songs every day, so one that stays on repeat doesn't fill the whole week.
        val start = if (songs.isEmpty()) 0 else Math.floorMod(today.toEpochDay(), songs.size.toLong()).toInt()
        val line = (songs.drop(start) + songs.take(start)).firstNotNullOfOrNull { songId ->
            memorableLine(sungLines(lyrics.observeLyrics(songId).first()), Random(today.toEpochDay()))
                ?.let { TodayLine(songId, it.text.trim(), it.startMs.takeIf { at -> at >= 0L }) }
        }
        line?.also { save(today, it) }
    }

    /** The day's pick, so plays recorded in the meantime don't swap the line under the reader. */
    private fun savedLine(today: LocalDate): TodayLine? {
        if (prefs.getLong(KEY_DAY, Long.MIN_VALUE) != today.toEpochDay()) return null
        val text = prefs.getString(KEY_TEXT, null) ?: return null
        return TodayLine(prefs.getLong(KEY_SONG, 0L), text, prefs.getLong(KEY_START, UNTIMED).takeIf { it >= 0L })
    }

    private fun save(today: LocalDate, line: TodayLine) = prefs.edit {
        putLong(KEY_DAY, today.toEpochDay())
        putLong(KEY_SONG, line.songId)
        putString(KEY_TEXT, line.text)
        putLong(KEY_START, line.startMs ?: UNTIMED)
    }

    private fun LocalDate.startSec(zone: ZoneId): Long = atStartOfDay(zone).toEpochSecond()

    private companion object {
        /** The same bar the queue uses before it trusts a measured tempo. */
        const val STEADY_BEAT = 0.2
        const val RECENT_DAYS = 5L
        const val OLDER_DAYS = 30L
        const val YEAR_DAYS = 365L
        const val MIN_RECENT_PLAYS = 5
        const val KEY_DAY = "line_day"
        const val KEY_SONG = "line_song"
        const val KEY_TEXT = "line_text"
        const val KEY_START = "line_start"
    }
}

private val MILESTONES = intArrayOf(25, 50, 100, 200, 300, 500, 750, 1_000, 1_500, 2_000, 3_000, 5_000, 10_000)
private const val UNTIMED = -1L
private const val MAX_ROTATION = 7
private const val LOVED_PLAYS = 10
private val LineLength = 14..80

/** How many plays before [target] a song counts as almost there. */
private fun closeTo(target: Int): Int = (target / 20).coerceIn(3, 25)

internal fun nearMilestones(rows: List<SongPlayCountTotal>, limit: Int): List<SongMilestone> = rows
    .mapNotNull { row ->
        val target = MILESTONES.firstOrNull { it > row.plays } ?: return@mapNotNull null
        SongMilestone(row.songId, row.plays, target).takeIf { it.remaining <= closeTo(target) }?.let { it to row.lastPlayedSec }
    }
    .sortedWith(
        compareByDescending<Pair<SongMilestone, Long>> { it.first.target }
            .thenBy { it.first.remaining }
            .thenByDescending { it.second },
    )
    .take(limit)
    .map { it.first }

/** A song played a lot earlier in the year is an old love, not what these days sound like. */
internal fun heavyRotationSongs(rows: List<HeavyRotationRow>): List<Long> =
    rows.filter { it.olderPlays < minOf(it.recentPlays, LOVED_PLAYS) }.take(MAX_ROTATION).map { it.songId }

internal fun sungLines(lyrics: Lyrics): List<LyricLine> = when (lyrics) {
    is Lyrics.Synced -> lyrics.lines
    is Lyrics.Plain -> lyrics.text.lines().map { LyricLine(UNTIMED, it) }
    else -> emptyList()
}

/** One of the lines the song comes back to, or any good one when nothing repeats. */
internal fun memorableLine(lines: List<LyricLine>, random: Random): LyricLine? {
    val fitting = lines.filter { line ->
        val text = line.text.trim()
        text.length in LineLength && text.any(Char::isLetter) && text.first() !in "([{♪" && !text.endsWith(':')
    }
    if (fitting.isEmpty()) return null
    val repeated = fitting.groupBy { it.text.trim().lowercase() }.values.filter { it.size > 1 }.map { it.first() }
    return repeated.ifEmpty { fitting }.random(random)
}
