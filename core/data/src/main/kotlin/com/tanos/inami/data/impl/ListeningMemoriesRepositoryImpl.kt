package com.tanos.inami.data.impl

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.ListeningMemoriesRepository
import com.tanos.inami.data.OnThisDayLocalPlay
import com.tanos.inami.data.OnThisDayMemories
import com.tanos.inami.data.OnThisDayScrobble
import com.tanos.inami.data.RediscoveryPick
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.history.LastFmLibraryMatcher
import com.tanos.inami.data.history.MercyEvaluation
import com.tanos.inami.data.history.MusicMercyScorer
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.database.DormantSongRow
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmTrackAggregateEntity
import com.tanos.inami.database.LastFmTrackIdentityRow
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.MusicMercyFeedbackEntity
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.model.LastFmSurface
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln1p
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class ListeningMemoriesRepositoryImpl @Inject constructor(
    private val playStatsDao: PlayStatsDao,
    private val historyDao: LastFmHistoryDao,
    private val habitsDao: ListeningHabitsDao,
    private val sessionStore: LastFmSessionStore,
    private val settingsRepository: SettingsRepository,
    @param:ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ListeningMemoriesRepository {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val hidden = MutableStateFlow<Set<Long>?>(null)
    private val hiddenMutex = Mutex()
    private val lastFmMutex = Mutex()
    private var lastFmCache: Pair<String, List<RediscoveryPick>>? = null

    override fun observeHistoryChanges(): Flow<Long> = playStatsDao.observeLatestEventId().distinctUntilChanged()

    override fun observeHiddenRediscoveries(): Flow<Set<Long>> =
        hidden.onStart { loadHidden() }.filterNotNull().distinctUntilChanged()

    override suspend fun onThisDay(date: LocalDate, zone: ZoneId): OnThisDayMemories = withContext(ioDispatcher) {
        // Plays from the last few days share today's month-day window but are not memories yet.
        val beforeSec = date.minusDays(RECENT_EXCLUSION_DAYS).atStartOfDay(zone).toEpochSecond()
        val account = lastFmAccount(LastFmSurface.MEMORIES)
        val exactLocal = playStatsDao.playsOnDates(listOf(date.monthDay()), beforeSec).toLocal()
        val exactLastFm = account?.let { scrobblesAround(it, date, window = 0) }.orEmpty()
        val exactSongs = exactLocal.size + exactLastFm.size
        if (exactSongs >= MIN_EXACT_SONGS) return@withContext OnThisDayMemories(date, false, exactLocal, exactLastFm)

        val monthDays = (-WIDE_WINDOW_DAYS..WIDE_WINDOW_DAYS).map { date.plusDays(it).monthDay() }.distinct()
        val wideLocal = playStatsDao.playsOnDates(monthDays, beforeSec).toLocal()
        val wideLastFm = account?.let { scrobblesAround(it, date, window = WIDE_WINDOW_DAYS) }.orEmpty()
        if (wideLocal.size + wideLastFm.size <= exactSongs) {
            OnThisDayMemories(date, false, exactLocal, exactLastFm)
        } else {
            OnThisDayMemories(date, true, wideLocal, wideLastFm)
        }
    }

    override suspend fun rediscoveries(
        nowEpochSec: Long,
        lastFmSurface: LastFmSurface,
        limit: Int,
    ): List<RediscoveryPick> = withContext(ioDispatcher) {
        val dormantBefore = nowEpochSec - DORMANCY_DAYS * SECONDS_PER_DAY
        val local = playStatsDao.dormantFavourites(MIN_LOCAL_PLAYS, MIN_ACTIVE_DAYS, dormantBefore, LOCAL_CANDIDATES)
        val maxPlays = local.maxOfOrNull(DormantSongRow::playCount) ?: 0
        val picks = HashMap<Long, RediscoveryPick>()
        local.forEach { row ->
            picks[row.songId] = RediscoveryPick(
                songId = row.songId,
                plays = row.playCount.toLong(),
                lastPlayedEpochSec = row.lastPlayedSec,
                score = localScore(row, maxPlays, nowEpochSec),
                fromLastFm = false,
            )
        }
        lastFmPicks(nowEpochSec, lastFmSurface).forEach { pick ->
            val existing = picks[pick.songId]
            if (existing == null || pick.score > existing.score) picks[pick.songId] = pick
        }
        if (picks.isEmpty()) return@withContext emptyList()

        val hiddenIds = loadHidden()
        val ranked = picks.values.filter { it.songId !in hiddenIds }.sortedByDescending(RediscoveryPick::score)
        val kept = ArrayList<RediscoveryPick>(limit)
        // Last.fm only knows when it last saw a scrobble; a local play since then means it is not forgotten.
        for (batch in ranked.chunked(MAX_SQL_ARGS)) {
            val heardRecently = playStatsDao.songsPlayedSince(batch.map(RediscoveryPick::songId), dormantBefore).toHashSet()
            batch.filterTo(kept) { it.songId !in heardRecently }
            if (kept.size >= limit) break
        }
        val random = Random(Math.floorDiv(nowEpochSec, SECONDS_PER_DAY))
        kept
            .take(limit)
            .map { it to it.score + random.nextDouble(0.0, DAILY_JITTER) }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    override suspend fun hideRediscovery(songId: Long) = updateHidden { it + songId }

    override suspend fun unhideRediscovery(songId: Long) = updateHidden { it - songId }

    private suspend fun updateHidden(change: (Set<Long>) -> Set<Long>) = withContext(ioDispatcher) {
        hiddenMutex.withLock {
            val updated = change(loadHiddenLocked()).let { if (it.size > MAX_HIDDEN) it.toList().takeLast(MAX_HIDDEN).toSet() else it }
            prefs.edit { putString(KEY_HIDDEN, updated.joinToString(",")) }
            hidden.value = updated
        }
    }

    private suspend fun loadHidden(): Set<Long> = withContext(ioDispatcher) { hiddenMutex.withLock { loadHiddenLocked() } }

    private fun loadHiddenLocked(): Set<Long> = hidden.value ?: prefs.getString(KEY_HIDDEN, null)
        .orEmpty()
        .split(',')
        .mapNotNullTo(LinkedHashSet()) { it.trim().toLongOrNull() }
        .also { hidden.value = it }

    private suspend fun lastFmAccount(surface: LastFmSurface): String? {
        val settings = settingsRepository.observeSettings().first()
        if (!settings.networking.lastFmTrackingEnabled || !settings.lastFm.shows(surface)) return null
        return sessionStore.profile.value?.username?.takeIf(String::isNotBlank)
    }

    private suspend fun lastFmPicks(nowEpochSec: Long, surface: LastFmSurface): List<RediscoveryPick> {
        val account = lastFmAccount(surface) ?: return emptyList()
        return try {
            lastFmMutex.withLock {
                val signature = listOf(
                    account.lowercase(Locale.ROOT),
                    historyDao.aggregatedScrobbleCount(account),
                    habitsDao.aggregateCount(account),
                    habitsDao.songCount(),
                    habitsDao.maxSongId(),
                    Math.floorDiv(nowEpochSec, SECONDS_PER_DAY),
                ).joinToString("|")
                lastFmCache?.takeIf { it.first == signature }?.second
                    ?: scoreLastFmHistory(account, nowEpochSec).also { lastFmCache = signature to it }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Every scrobbled track that matches a library song, scored as a forgotten favourite. Tracks Last.fm split
     * across several keys (with and without a MusicBrainz ID) are combined per song first.
     */
    private suspend fun scoreLastFmHistory(account: String, nowEpochSec: Long): List<RediscoveryPick> {
        val aggregates = historyDao.aggregates(account)
        if (aggregates.isEmpty()) return emptyList()
        val matches = LastFmLibraryMatcher.match(
            habitsDao.songIdentities(),
            aggregates.map { LastFmTrackIdentityRow(it.trackKey, it.displayTitle, it.displayArtist) },
        )
        if (matches.isEmpty()) return emptyList()
        val feedback = historyDao.mercyFeedback(account).associateBy(MusicMercyFeedbackEntity::trackKey)
        val bySong = HashMap<Long, MutableList<LastFmTrackAggregateEntity>>()
        aggregates.forEach { aggregate ->
            matches[aggregate.trackKey]?.forEach { songId -> bySong.getOrPut(songId) { ArrayList(1) } += aggregate }
        }
        return bySong.mapNotNull { (songId, group) ->
            if (group.any { feedback[it.trackKey]?.blocked == true }) return@mapNotNull null
            val combined = group.combined()
            // Rediscover has its own daily rotation; Music Mercy's "recently shown" penalty does not apply here.
            val songFeedback = feedback[combined.trackKey]?.copy(lastShownEpochSec = null)
            val result = (MusicMercyScorer.evaluate(combined, null, songFeedback, nowEpochSec) as? MercyEvaluation.Eligible)
                ?.result
                ?: return@mapNotNull null
            RediscoveryPick(
                songId = songId,
                plays = result.totalScrobbles,
                lastPlayedEpochSec = result.lastPlayedEpochSec,
                score = (result.confidence / 100.0).coerceIn(0.0, 1.0),
                fromLastFm = true,
            )
        }
    }

    private fun List<LastFmTrackAggregateEntity>.combined(): LastFmTrackAggregateEntity {
        if (size == 1) return first()
        val strongest = maxBy { it.totalScrobbles }
        return strongest.copy(
            totalScrobbles = sumOf { it.totalScrobbles },
            firstScrobbleEpochSec = minOf { it.firstScrobbleEpochSec },
            lastScrobbleEpochSec = maxOf { it.lastScrobbleEpochSec },
            lovedEver = any { it.lovedEver },
            activeDayCount = sumOf { it.activeDayCount },
            activeWeekCount = sumOf { it.activeWeekCount },
            activeMonthCount = maxOf { it.activeMonthCount },
            peak30DayPlays = maxOf { it.peak30DayPlays },
            peak90DayPlays = maxOf { it.peak90DayPlays },
            medianActiveGapDays = minOf { it.medianActiveGapDays },
            recent90DayPlays = sumOf { it.recent90DayPlays },
            recent180DayPlays = sumOf { it.recent180DayPlays },
        )
    }

    /** Scrobbles on this date (± [window] days) in each of the earlier years the history can reach. */
    private suspend fun scrobblesAround(username: String, date: LocalDate, window: Long): List<OnThisDayScrobble> {
        val days = (1L..MAX_YEARS_BACK).flatMap { back ->
            val anchor = date.minusYears(back)
            (-window..window).map { anchor.plusDays(it).toEpochDay() }
        }
        val buckets = days.chunked(MAX_SQL_ARGS).flatMap { historyDao.dayBucketsOn(username, it) }
        if (buckets.isEmpty()) return emptyList()
        val playsByTrackYear = HashMap<Pair<String, Int>, Int>()
        buckets.forEach { bucket ->
            val year = LocalDate.ofEpochDay(bucket.bucketStart).year
            playsByTrackYear.merge(bucket.trackKey to year, bucket.playCount, Int::plus)
        }
        val ranked = playsByTrackYear.entries
            .groupBy { it.key.second }
            .flatMap { (_, entries) -> entries.sortedByDescending { it.value }.take(MAX_SCROBBLES_PER_YEAR) }
        val aggregates = ranked.map { it.key.first }.distinct().chunked(MAX_SQL_ARGS)
            .flatMap { historyDao.aggregatesByKeys(username, it) }
            .associateBy { it.trackKey }
        return ranked.mapNotNull { (key, plays) ->
            val aggregate = aggregates[key.first] ?: return@mapNotNull null
            if (aggregate.displayTitle.isBlank() || aggregate.displayArtist.isBlank()) return@mapNotNull null
            OnThisDayScrobble(aggregate.displayTitle, aggregate.displayArtist, key.second, plays)
        }.sortedWith(compareByDescending<OnThisDayScrobble> { it.year }.thenByDescending { it.plays })
    }

    private fun localScore(row: DormantSongRow, maxPlays: Int, nowEpochSec: Long): Double {
        val strength = if (maxPlays <= 0) 0.0 else ln1p(row.playCount.toDouble()) / ln1p(maxPlays.toDouble())
        val dormantDays = (nowEpochSec - row.lastPlayedSec) / SECONDS_PER_DAY
        val dormancy = (0.3 + (dormantDays - DORMANCY_DAYS) / 270.0 * 0.7).coerceIn(0.0, 1.0)
        val regularity = (row.activeDays / 10.0).coerceIn(0.0, 1.0)
        return strength * 0.55 + dormancy * 0.25 + regularity * 0.20
    }

    private fun List<com.tanos.inami.database.OnThisDayPlayRow>.toLocal(): List<OnThisDayLocalPlay> =
        map { OnThisDayLocalPlay(it.songId, it.year, it.playCount) }

    private fun LocalDate.monthDay(): String = String.format(Locale.ROOT, "%02d-%02d", monthValue, dayOfMonth)

    private companion object {
        const val PREFS_NAME = "listening_memories"
        const val KEY_HIDDEN = "hidden_rediscoveries"
        const val MAX_HIDDEN = 2_000
        const val SECONDS_PER_DAY = 86_400L
        const val RECENT_EXCLUSION_DAYS = 300L
        const val MIN_EXACT_SONGS = 6
        const val WIDE_WINDOW_DAYS = 3L
        const val MAX_YEARS_BACK = 20L
        const val MAX_SCROBBLES_PER_YEAR = 15
        const val MAX_SQL_ARGS = 900
        const val DORMANCY_DAYS = 90L
        const val MIN_LOCAL_PLAYS = 3
        const val MIN_ACTIVE_DAYS = 2
        const val LOCAL_CANDIDATES = 200
        const val DAILY_JITTER = 0.15
    }
}
