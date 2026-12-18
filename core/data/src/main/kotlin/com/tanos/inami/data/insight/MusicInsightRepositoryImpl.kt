package com.tanos.inami.data.insight

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.MusicInsightRepository
import com.tanos.inami.database.InsightBucketRow
import com.tanos.inami.database.InsightTotalsRow
import com.tanos.inami.database.MusicInsightDao
import com.tanos.inami.model.INSIGHT_SESSION_GAP_SEC
import com.tanos.inami.model.InsightAlbum
import com.tanos.inami.model.InsightArtist
import com.tanos.inami.model.InsightDay
import com.tanos.inami.model.InsightDiscovery
import com.tanos.inami.model.InsightGenre
import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.InsightSong
import com.tanos.inami.model.InsightTotals
import com.tanos.inami.model.ListeningInsight
import com.tanos.inami.model.currentStreak
import com.tanos.inami.model.longestStreak
import com.tanos.inami.model.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class MusicInsightRepositoryImpl @Inject constructor(
    private val dao: MusicInsightDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : MusicInsightRepository {

    override fun observeChanges(): Flow<Long> = dao.observeLatestEventId().distinctUntilChanged()

    override suspend fun insight(range: InsightRange): ListeningInsight = withContext(ioDispatcher) {
        build(range, Instant.now(), ZoneId.systemDefault(), WeekFields.of(Locale.getDefault()).firstDayOfWeek)
    }

    override suspend fun topLibrarySongIds(range: InsightRange, limit: Int): List<Long> = withContext(ioDispatcher) {
        val window = range.window(Instant.now(), ZoneId.systemDefault(), WeekFields.of(Locale.getDefault()).firstDayOfWeek)
        dao.topSongs(window.startSec, window.endSec, limit).mapNotNull { it.libraryId }.distinct()
    }

    internal suspend fun build(
        range: InsightRange,
        now: Instant,
        zone: ZoneId,
        firstDayOfWeek: java.time.DayOfWeek,
    ): ListeningInsight = coroutineScope {
        val window = range.window(now, zone, firstDayOfWeek)
        val from = window.startSec
        val to = window.endSec
        val streakFrom = now.epochSecond - STREAK_LOOKBACK_SEC
        val totals = async { dao.totals(from, to) }
        val previous = async {
            val start = window.previousStartSec ?: return@async null
            val end = window.previousEndSec ?: return@async null
            dao.totals(start, end)
        }
        val discovery = async { if (range == InsightRange.ALL_TIME) null else dao.discovery(from, to) }
        val days = async { dao.days(from, to) }
        val streakDays = async { if (from <= streakFrom) null else dao.days(streakFrom, to) }
        val hours = async { dao.hours(from, to) }
        val weekdays = async { dao.weekdays(from, to) }
        val sessions = async { dao.sessions(from, to, INSIGHT_SESSION_GAP_SEC) }
        val songs = async { dao.topSongs(from, to, TOP_SONGS) }
        val artists = async { dao.topArtists(from, to, TOP_ARTISTS) }
        val albums = async { dao.topAlbums(from, to, TOP_ALBUMS) }
        val genres = async { dao.topGenres(from, to, TOP_GENRES) }
        val firstPlay = async { dao.firstPlaySec() }

        val dayList = days.await().mapNotNull { row ->
            runCatching { LocalDate.parse(row.day) }.getOrNull()?.let { InsightDay(it, row.msPlayed, row.plays) }
        }
        val streakSet = (streakDays.await()?.mapNotNull { runCatching { LocalDate.parse(it.day) }.getOrNull() }
            ?: dayList.map { it.date }).toHashSet()

        ListeningInsight(
            range = range,
            window = window,
            totals = totals.await().toModel(),
            previous = previous.await()?.toModel(),
            discovery = discovery.await()?.let { InsightDiscovery(it.songs, it.msPlayed) },
            days = dayList,
            hourMs = hours.await().toBuckets(24) { it },
            weekdayMs = weekdays.await().toBuckets(7) { sundayFirst -> (sundayFirst + 6) % 7 },
            sessions = sessions.await(),
            longestStreak = longestStreak(dayList.map { it.date }),
            currentStreak = currentStreak(streakSet, window.today),
            firstPlayDay = firstPlay.await()?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate() },
            songs = songs.await().map { row ->
                InsightSong(
                    key = "${row.artist.trim().lowercase()}|${row.title.trim().lowercase()}",
                    libraryId = row.libraryId,
                    title = row.title.trim(),
                    artist = row.artist.trim(),
                    album = row.album?.takeIf { it.isNotBlank() },
                    artworkUri = row.artworkUri?.takeIf { it.isNotBlank() },
                    plays = row.plays,
                    listenedMs = row.msPlayed,
                )
            },
            artists = artists.await().map { row ->
                InsightArtist(
                    name = row.name.trim(),
                    artistId = row.artistId,
                    imageUri = row.imageUri?.takeIf { it.isNotBlank() } ?: row.artworkUri?.takeIf { it.isNotBlank() },
                    plays = row.plays,
                    listenedMs = row.msPlayed,
                )
            },
            albums = albums.await().map { row ->
                InsightAlbum(row.albumId, row.title.trim(), row.artist.trim(), row.artworkUri, row.plays, row.msPlayed)
            },
            genres = genres.await().map { InsightGenre(it.name.trim(), it.plays, it.msPlayed) },
        )
    }

    private fun InsightTotalsRow.toModel() = InsightTotals(msPlayed, plays, starts, songs, artists)

    private inline fun List<InsightBucketRow>.toBuckets(size: Int, index: (Int) -> Int): List<Long> {
        val buckets = LongArray(size)
        forEach { row -> index(row.bucket).takeIf { it in 0 until size }?.let { buckets[it] += row.msPlayed } }
        return buckets.asList()
    }

    private companion object {
        const val TOP_SONGS = 5
        const val TOP_ARTISTS = 5
        const val TOP_ALBUMS = 8
        const val TOP_GENRES = 8
        const val STREAK_LOOKBACK_SEC = 400L * 24L * 60L * 60L
    }
}
