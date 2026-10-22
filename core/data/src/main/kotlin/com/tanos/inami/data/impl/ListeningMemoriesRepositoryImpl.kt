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
import com.tanos.inami.data.RediscoverSelection
import com.tanos.inami.data.RediscoveryPick
import com.tanos.inami.data.HistoryTrack
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamedPlaysRepository
import com.tanos.inami.data.internal.HistoryTrackStreams
import com.tanos.inami.data.history.LastFmHistoryImportEngine
import com.tanos.inami.data.history.LastFmLibraryMatcher
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.history.ListeningTaste
import com.tanos.inami.data.history.MercyEvaluation
import com.tanos.inami.data.history.MusicMercyScorer
import com.tanos.inami.data.history.RediscoverCurator
import com.tanos.inami.data.history.SongFacets
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.database.DormantSongRow
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmTrackAggregateEntity
import com.tanos.inami.database.LastFmTrackIdentityRow
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.MusicMercyFeedbackEntity
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.onlineTrackKey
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val streamedPlays: StreamedPlaysRepository,
    private val historyStreams: HistoryTrackStreams,
    @param:ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ListeningMemoriesRepository {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val hidden = MutableStateFlow<Set<Long>?>(null)
    private val hiddenMutex = Mutex()
    private val lastFmMutex = Mutex()
    private var lastFmCache: Pair<String, LastFmCandidates>? = null
    private val selectionMutex = Mutex()
    private var homeSelection: CachedSelection? = null
    private var shown: Map<Long, Long>? = null
    private val generation = MutableStateFlow(0L)
    override val rediscoverGeneration: StateFlow<Long> = generation.asStateFlow()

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

    override suspend fun streamable(tracks: List<HistoryTrack>): List<HistoryTrack> = withContext(ioDispatcher) {
        historyStreams.playable(tracks, maxLookups = tracks.size)
    }

    override suspend fun rediscoveries(
        nowEpochSec: Long,
        lastFmSurface: LastFmSurface,
        limit: Int,
    ): List<RediscoveryPick> = withContext(ioDispatcher) {
        // Stable through the day, new with every redraw, and spread across artists like the Home row.
        val seed = Math.floorDiv(nowEpochSec, SECONDS_PER_DAY) * GENERATION_SEED_STRIDE + generation.value
        val pool = candidatePool(nowEpochSec, lastFmSurface, limit * SELECTION_POOL_FACTOR)
        withStreams(RediscoverCurator.select(pool, emptyMap(), nowEpochSec, Random(seed), limit + spareFor(limit))).take(limit)
    }

    override suspend fun reshuffleRediscoveries(): Long = withContext(ioDispatcher) {
        selectionMutex.withLock {
            homeSelection = null
            (generation.value + 1).also { generation.value = it }
        }
    }

    override suspend fun rediscoverSelection(
        nowEpochSec: Long,
        reshuffle: Boolean,
        limit: Int,
    ): RediscoverSelection = withContext(ioDispatcher) {
        selectionMutex.withLock {
            val epochDay = Math.floorDiv(nowEpochSec, SECONDS_PER_DAY)
            val account = lastFmAccount(LastFmSurface.MEMORIES)
            homeSelection
                ?.takeIf {
                    !reshuffle && it.epochDay == epochDay && it.lastFmAccount == account && it.limit == limit &&
                        it.generation == generation.value
                }
                ?.let { return@withLock it.selection }
            val drawGeneration = if (reshuffle) generation.value + 1 else generation.value
            val pool = candidatePool(nowEpochSec, LastFmSurface.MEMORIES, limit * SELECTION_POOL_FACTOR)
            val shown = loadShownLocked(nowEpochSec)
            val drawn = RediscoverCurator.select(pool, shown, nowEpochSec, Random(System.nanoTime() xor nowEpochSec), limit + spareFor(limit))
            val picks = withStreams(drawn).take(limit)
            if (picks.isNotEmpty()) recordShownLocked(picks.map(RediscoveryPick::songId), nowEpochSec)
            RediscoverSelection(picks, nowEpochSec).also { selection ->
                // An empty row usually means the library or history is still loading; try again next time.
                homeSelection = if (picks.isEmpty()) null else CachedSelection(epochDay, account, limit, drawGeneration, selection)
                // Published last, once the new row is cached, so whoever follows the generation finds it.
                generation.value = drawGeneration
            }
        }
    }

    override suspend fun playedSince(songIds: List<Long>, sinceEpochSec: Long): Set<Long> = withContext(ioDispatcher) {
        songIds.chunked(MAX_SQL_ARGS).flatMapTo(HashSet()) { playStatsDao.songsPlayedSince(it, sinceEpochSec) }
    }

    /** Forgotten favourites scored against the current taste, not hidden and not heard lately, best first. */
    private suspend fun candidatePool(
        nowEpochSec: Long,
        surface: LastFmSurface,
        wanted: Int,
    ): List<RediscoverCurator.Scored> {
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
        val account = lastFmAccount(surface)
        val lastFm = account?.let { lastFmCandidates(it, nowEpochSec) }
        // Forgotten favourites are rarely still in the library: removed, streamed and scrobbled songs count too.
        val offLibrary = if (historyStreams.canStream()) {
            val libraryKeys = habitsDao.songIdentities().mapTo(HashSet()) { onlineTrackKey(it.title, it.artist) }
            (offLibraryPicks(nowEpochSec, dormantBefore) + lastFm?.offLibrary.orEmpty())
                .filter { it.track != null && it.track.key !in libraryKeys }
        } else {
            emptyList()
        }
        (lastFm?.picks.orEmpty() + offLibrary).forEach { pick ->
            val existing = picks[pick.songId]
            if (existing == null || pick.score > existing.score) picks[pick.songId] = pick
        }
        picks.keys.removeAll(loadHidden())
        if (picks.isEmpty()) return emptyList()

        val recent = recentPlays(nowEpochSec, account, lastFm)
        val offLibraryFacets = picks.values.mapNotNull { pick ->
            pick.track?.let { pick.songId to SongFacets(LastFmTrackIdentity.primaryArtistKey(it.artist), emptySet()) }
        }.toMap()
        val facets = facetsFor((picks.keys - offLibraryFacets.keys) + recent.songPlays.keys) + offLibraryFacets
        val taste = ListeningTaste.from(recent.songPlays, facets, recent.otherArtistPlays)
        val scored = RediscoverCurator.score(picks.values, taste, facets)
        val kept = ArrayList<RediscoverCurator.Scored>(wanted)
        // Last.fm only knows when it last saw a scrobble; a local play since then means it is not forgotten.
        for (batch in scored.chunked(MAX_SQL_ARGS)) {
            val heardRecently = playStatsDao.songsPlayedSince(batch.map { it.pick.songId }, dormantBefore).toHashSet()
            batch.filterTo(kept) { it.pick.songId !in heardRecently }
            if (kept.size >= wanted) break
        }
        return kept.take(wanted)
    }

    private suspend fun offLibraryPicks(nowEpochSec: Long, dormantBefore: Long): List<RediscoveryPick> {
        val streamed = streamedPlays.observeTopStreamed(STREAMED_CANDIDATES).first()
            .filter { it.playCount >= MIN_LOCAL_PLAYS && it.lastPlayedSec in 1 until dormantBefore }
            .map { play ->
                HistoryTrack(play.title, play.artist, play.durationMs, play.sourceUrl, play.artworkUri) to
                    DormantSongRow(0L, play.playCount, play.lastPlayedSec, MIN_ACTIVE_DAYS)
            }
        val removed = playStatsDao.dormantOffLibrarySongs(MIN_LOCAL_PLAYS, MIN_ACTIVE_DAYS, dormantBefore, LOCAL_CANDIDATES)
            .map { row ->
                HistoryTrack(row.title, row.artist.orEmpty(), row.durationMs ?: 0L, row.sourceUrl) to
                    DormantSongRow(0L, row.playCount, row.lastPlayedSec, row.activeDays)
            }
        val candidates = (streamed + removed).filter { it.first.title.isNotBlank() }.distinctBy { it.first.key }
        val maxPlays = candidates.maxOfOrNull { it.second.playCount } ?: 0
        return candidates.map { (track, row) ->
            RediscoveryPick(
                songId = track.songId,
                plays = row.playCount.toLong(),
                lastPlayedEpochSec = row.lastPlayedSec,
                score = localScore(row, maxPlays, nowEpochSec),
                fromLastFm = false,
                track = track,
            )
        }
    }

    /** Off-library picks need something to stream; ones that can't be found are left out of the row. */
    private suspend fun withStreams(picks: List<RediscoveryPick>): List<RediscoveryPick> {
        val tracks = picks.mapNotNull(RediscoveryPick::track)
        if (tracks.isEmpty()) return picks
        val playable = historyStreams.playable(tracks).associateBy(HistoryTrack::key)
        return picks.mapNotNull { pick ->
            val track = pick.track ?: return@mapNotNull pick
            playable[track.key]?.let { pick.copy(track = it) }
        }
    }

    private fun spareFor(limit: Int): Int = (limit / 2).coerceAtLeast(1)

    private class RecentPlays(val songPlays: Map<Long, Int>, val otherArtistPlays: Map<String, Int>)

    /**
     * Plays from the last few months, local and scrobbled, so the row follows the current taste rather than an old
     * one. A quiet stretch widens the window to the last year.
     */
    private suspend fun recentPlays(nowEpochSec: Long, account: String?, lastFm: LastFmCandidates?): RecentPlays {
        var result = RecentPlays(emptyMap(), emptyMap())
        for (days in TASTE_WINDOWS_DAYS) {
            val sinceSec = nowEpochSec - days * SECONDS_PER_DAY
            val songPlays = HashMap<Long, Int>()
            playStatsDao.songPlaysSince(sinceSec).forEach { songPlays[it.songId] = it.playCount }
            val otherArtists = HashMap<String, Int>()
            if (account != null && lastFm != null) {
                val byTrack = HashMap<String, Int>()
                historyDao.dayBucketsSince(account, Math.floorDiv(sinceSec, SECONDS_PER_DAY))
                    .forEach { byTrack.merge(it.trackKey, it.playCount, Int::plus) }
                val unmatched = ArrayList<String>()
                byTrack.forEach { (trackKey, plays) ->
                    // The same play is often both local and scrobbled, so the larger count wins instead of a sum.
                    lastFm.songsByTrack[trackKey]?.forEach { songPlays.merge(it, plays, ::maxOf) } ?: unmatched.add(trackKey)
                }
                unmatched.chunked(MAX_SQL_ARGS).flatMap { historyDao.aggregatesByKeys(account, it) }.forEach { aggregate ->
                    val artist = LastFmTrackIdentity.primaryArtistKey(aggregate.displayArtist) ?: return@forEach
                    otherArtists.merge(artist, byTrack[aggregate.trackKey] ?: 0, Int::plus)
                }
            }
            result = RecentPlays(songPlays, otherArtists)
            if (songPlays.values.sum() + otherArtists.values.sum() >= MIN_TASTE_PLAYS) break
        }
        return result
    }

    private suspend fun facetsFor(songIds: Collection<Long>): Map<Long, SongFacets> {
        val artists = HashMap<Long, String?>(songIds.size)
        val genres = HashMap<Long, MutableSet<String>>()
        songIds.toList().chunked(MAX_SQL_ARGS).forEach { batch ->
            playStatsDao.songFacets(batch).forEach { row ->
                if (row.songId !in artists) artists[row.songId] = LastFmTrackIdentity.primaryArtistKey(row.artist)
                row.genre?.let(LastFmTrackIdentity::normalize)?.takeIf(String::isNotEmpty)?.let { genre ->
                    genres.getOrPut(row.songId) { HashSet(2) } += genre
                }
            }
        }
        return artists.mapValues { (songId, artist) -> SongFacets(artist, genres[songId].orEmpty()) }
    }

    private fun loadShownLocked(nowEpochSec: Long): Map<Long, Long> = shown ?: run {
        val cutoff = nowEpochSec - SHOWN_MEMORY_DAYS * SECONDS_PER_DAY
        prefs.getString(KEY_SHOWN, null).orEmpty()
            .split(',')
            .mapNotNull { entry ->
                val songId = entry.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
                val shownAt = entry.substringAfter(':', "").toLongOrNull()?.takeIf { it >= cutoff } ?: return@mapNotNull null
                songId to shownAt
            }
            .toMap(LinkedHashMap())
            .also { shown = it }
    }

    private fun recordShownLocked(songIds: List<Long>, nowEpochSec: Long) {
        val updated = LinkedHashMap(loadShownLocked(nowEpochSec))
        songIds.forEach { songId ->
            updated.remove(songId)
            updated[songId] = nowEpochSec
        }
        while (updated.size > MAX_SHOWN) updated.remove(updated.keys.first())
        prefs.edit { putString(KEY_SHOWN, updated.entries.joinToString(",") { "${it.key}:${it.value}" }) }
        shown = updated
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

    private class LastFmCandidates(
        val picks: List<RediscoveryPick>,
        val songsByTrack: Map<String, List<Long>>,
        val offLibrary: List<RediscoveryPick> = emptyList(),
    )

    private suspend fun lastFmCandidates(account: String, nowEpochSec: Long): LastFmCandidates? = try {
        if (!historyReady(account)) {
            null
        } else {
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
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    /**
     * Music Mercy's picks only count once the history is complete, or nearly so: a history that is still
     * downloading knows the recent months but not the favourites from years ago.
     */
    private suspend fun historyReady(account: String): Boolean {
        val import = historyDao.importFor(account) ?: return false
        if (import.state == LastFmHistoryImportEngine.STATE_COMPLETED || import.completedAtEpochMs != null) return true
        val expected = import.expectedTotal ?: return false
        return expected > 0 && import.downloadedCount >= expected * HISTORY_READY_SHARE
    }

    /**
     * Every scrobbled track that matches a library song, scored as a forgotten favourite. Tracks Last.fm split
     * across several keys (with and without a MusicBrainz ID) are combined per song first.
     */
    private suspend fun scoreLastFmHistory(account: String, nowEpochSec: Long): LastFmCandidates {
        val aggregates = historyDao.aggregates(account)
        if (aggregates.isEmpty()) return LastFmCandidates(emptyList(), emptyMap())
        val matches = LastFmLibraryMatcher.match(
            habitsDao.songIdentities(),
            aggregates.map { LastFmTrackIdentityRow(it.trackKey, it.displayTitle, it.displayArtist) },
        )
        val feedback = historyDao.mercyFeedback(account).associateBy(MusicMercyFeedbackEntity::trackKey)
        val offLibrary = scoreOffLibrary(aggregates.filter { it.trackKey !in matches }, feedback, nowEpochSec)
        if (matches.isEmpty()) return LastFmCandidates(emptyList(), emptyMap(), offLibrary)
        val bySong = HashMap<Long, MutableList<LastFmTrackAggregateEntity>>()
        aggregates.forEach { aggregate ->
            matches[aggregate.trackKey]?.forEach { songId -> bySong.getOrPut(songId) { ArrayList(1) } += aggregate }
        }
        val picks = bySong.mapNotNull { (songId, group) ->
            if (group.any { feedback[it.trackKey]?.blocked == true }) return@mapNotNull null
            val combined = group.combined()
            // Rediscover has its own rotation; Music Mercy's "recently shown" penalty does not apply here.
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
        return LastFmCandidates(picks, matches, offLibrary)
    }

    private fun scoreOffLibrary(
        aggregates: List<LastFmTrackAggregateEntity>,
        feedback: Map<String, MusicMercyFeedbackEntity>,
        nowEpochSec: Long,
    ): List<RediscoveryPick> = aggregates
        .filter { it.displayTitle.isNotBlank() && it.displayArtist.isNotBlank() }
        .groupBy { onlineTrackKey(it.displayTitle, it.displayArtist) }
        .values
        .mapNotNull { group ->
            if (group.any { feedback[it.trackKey]?.blocked == true }) return@mapNotNull null
            val combined = group.combined()
            val result = (
                MusicMercyScorer.evaluate(
                    combined,
                    null,
                    feedback[combined.trackKey]?.copy(lastShownEpochSec = null),
                    nowEpochSec,
                ) as? MercyEvaluation.Eligible
                )?.result ?: return@mapNotNull null
            val track = HistoryTrack(combined.displayTitle, combined.displayArtist)
            RediscoveryPick(
                songId = track.songId,
                plays = result.totalScrobbles,
                lastPlayedEpochSec = result.lastPlayedEpochSec,
                score = (result.confidence / 100.0).coerceIn(0.0, 1.0),
                fromLastFm = true,
                track = track,
            )
        }
        .sortedByDescending(RediscoveryPick::score)
        .take(LAST_FM_OFF_LIBRARY_CANDIDATES)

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

    private data class CachedSelection(
        val epochDay: Long,
        val lastFmAccount: String?,
        val limit: Int,
        val generation: Long,
        val selection: RediscoverSelection,
    )

    private companion object {
        const val PREFS_NAME = "listening_memories"
        const val KEY_HIDDEN = "hidden_rediscoveries"
        const val KEY_SHOWN = "shown_rediscoveries"
        const val MAX_SHOWN = 600
        const val SHOWN_MEMORY_DAYS = 30L
        const val SELECTION_POOL_FACTOR = 6
        const val MIN_TASTE_PLAYS = 25
        val TASTE_WINDOWS_DAYS = longArrayOf(90L, 365L)
        const val HISTORY_READY_SHARE = 0.6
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
        const val STREAMED_CANDIDATES = 300
        const val LAST_FM_OFF_LIBRARY_CANDIDATES = 300
        const val GENERATION_SEED_STRIDE = 1_000_003L
    }
}
