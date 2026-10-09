package com.tanos.inami.data.impl

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.data.ListeningMemoriesRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.data.work.AutoPlaylistWorker
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.model.AutoPlaylistKind
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln1p
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class AutoPlaylistRepositoryImpl @Inject constructor(
    private val habitsDao: ListeningHabitsDao,
    private val playStatsDao: PlayStatsDao,
    private val historyDao: LastFmHistoryDao,
    private val playlistDao: PlaylistDao,
    private val memories: ListeningMemoriesRepository,
    private val linker: LastFmSongLinker,
    private val settingsRepository: SettingsRepository,
    private val workManager: Lazy<WorkManager>,
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : AutoPlaylistRepository {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val status = MutableStateFlow<Map<AutoPlaylistKind, AutoPlaylistStatus>?>(null)
    private val writeMutex = Mutex()

    override fun observeStatus(): Flow<Map<AutoPlaylistKind, AutoPlaylistStatus>> =
        status.onStart { withContext(ioDispatcher) { loadedStatus() } }.filterNotNull()

    override suspend fun setEnabled(kind: AutoPlaylistKind, enabled: Boolean) {
        settingsRepository.updateListeningHabits { habits ->
            habits.copy(autoPlaylists = if (enabled) habits.autoPlaylists + kind else habits.autoPlaylists - kind)
        }
        syncSchedule()
        if (enabled) {
            refreshInBackground(setOf(kind))
        } else {
            // Finish removing the playlist even if the screen that asked goes away.
            withContext(ioDispatcher + NonCancellable) {
                writeMutex.withLock {
                    playlistIdFor(kind)?.let { id ->
                        playlistDao.observePlaylist(id).firstOrNull()?.let { playlistDao.deletePlaylist(it) }
                    }
                    prefs.edit { remove(keyId(kind)).remove(keyUpdated(kind)).remove(keyCount(kind)) }
                    publish(kind, AutoPlaylistStatus())
                }
            }
        }
    }

    override fun refreshInBackground(kinds: Set<AutoPlaylistKind>?) {
        appScope.launch { refresh(kinds) }
    }

    override suspend fun refresh(kinds: Set<AutoPlaylistKind>?) = withContext(ioDispatcher) {
        val settings = settingsRepository.observeSettings().first().listeningHabits
        val targets = (kinds ?: settings.autoPlaylists).intersect(settings.autoPlaylists)
        if (targets.isEmpty()) return@withContext
        targets.forEach { publish(it, current(it).copy(refreshing = true, failure = null)) }
        runCatching { linker.refresh() }
        targets.forEach { kind ->
            try {
                val songIds = generate(kind, settings.skipAwareRanking)
                writeMutex.withLock { write(kind, songIds) }
            } catch (cancelled: CancellationException) {
                publish(kind, current(kind).copy(refreshing = false))
                throw cancelled
            } catch (error: Exception) {
                publish(kind, current(kind).copy(refreshing = false, failure = error.message ?: "Could not update"))
            }
        }
    }

    override suspend fun syncSchedule() {
        val enabled = settingsRepository.observeSettings().first().listeningHabits.autoPlaylists
        if (enabled.isEmpty()) {
            workManager.get().cancelUniqueWork(AutoPlaylistWorker.UNIQUE_PERIODIC)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoPlaylistWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManager.get().enqueueUniquePeriodicWork(
            AutoPlaylistWorker.UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private suspend fun generate(kind: AutoPlaylistKind, skipAware: Boolean): List<Long> {
        val nowSec = System.currentTimeMillis() / 1_000L
        val ranked = when (kind) {
            AutoPlaylistKind.ON_REPEAT -> onRepeat(nowSec, skipAware)
            AutoPlaylistKind.FORGOTTEN_FAVOURITES -> memories.rediscoveries(nowSec).map { it.songId }
            AutoPlaylistKind.THIS_WEEK_PAST_YEARS -> thisWeekInPastYears(nowSec)
        }.distinct()
        return if (skipAware) withoutUsuallySkipped(ranked) else ranked.take(PLAYLIST_SIZE)
    }

    private suspend fun onRepeat(nowSec: Long, skipAware: Boolean): List<Long> {
        val recentSince = nowSec - RECENT_DAYS * SECONDS_PER_DAY
        val baselineSince = nowSec - BASELINE_DAYS * SECONDS_PER_DAY
        val baselineDays = (BASELINE_DAYS - RECENT_DAYS).toDouble()
        return habitsDao.repeatCandidates(recentSince, baselineSince, MIN_REPEAT_PLAYS)
            .filterNot { skipAware && it.recentSkips * 2 > it.recentPlays }
            .sortedByDescending { row ->
                val recentRate = row.recentPlays / RECENT_DAYS.toDouble()
                val baselineRate = row.baselinePlays / baselineDays
                row.recentPlays * ln1p(recentRate / (baselineRate + BASELINE_FLOOR_RATE))
            }
            .map { it.songId }
    }

    private suspend fun thisWeekInPastYears(nowSec: Long): List<Long> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.ofEpochDay(Math.floorDiv(nowSec, SECONDS_PER_DAY))
        val beforeSec = today.minusDays(RECENT_EXCLUSION_DAYS).atStartOfDay(zone).toEpochSecond()
        val monthDays = (-WEEK_HALF_WINDOW..WEEK_HALF_WINDOW).map { offset ->
            today.plusDays(offset).let { String.format(Locale.ROOT, "%02d-%02d", it.monthValue, it.dayOfMonth) }
        }.distinct()
        val scores = HashMap<Long, Double>()
        playStatsDao.playsOnDates(monthDays, beforeSec).forEach { row ->
            scores.merge(row.songId, row.playCount.toDouble(), Double::plus)
        }
        linker.activeAccount()?.let { username ->
            val days = (1L..MAX_YEARS_BACK).flatMap { back ->
                val anchor = today.minusYears(back)
                (-WEEK_HALF_WINDOW..WEEK_HALF_WINDOW).map { anchor.plusDays(it).toEpochDay() }
            }
            val playsByTrack = HashMap<String, Int>()
            days.chunked(MAX_SQL_ARGS).forEach { batch ->
                historyDao.dayBucketsOn(username, batch).forEach { playsByTrack.merge(it.trackKey, it.playCount, Int::plus) }
            }
            playsByTrack.entries.sortedByDescending { it.value }.take(MAX_LAST_FM_TRACKS).forEach { (trackKey, plays) ->
                habitsDao.songIdsForTracks(listOf(trackKey)).forEach { songId ->
                    scores.merge(songId, plays * LAST_FM_PLAY_WEIGHT, Double::plus)
                }
            }
        }
        return scores.entries.sortedByDescending { it.value }.map { it.key }
    }

    private suspend fun withoutUsuallySkipped(ranked: List<Long>): List<Long> {
        val pool = ranked.take(PLAYLIST_SIZE * 2)
        val stats = pool.chunked(MAX_SQL_ARGS).flatMap { habitsDao.skipStats(it) }.associateBy { it.songId }
        return pool.filterNot { songId ->
            val row = stats[songId] ?: return@filterNot false
            val total = row.plays + row.earlySkips
            total >= MIN_PLAYS_FOR_SKIP_RATE && row.earlySkips * 2 > total
        }.take(PLAYLIST_SIZE)
    }

    private suspend fun write(kind: AutoPlaylistKind, songIds: List<Long>) {
        val existing = playlistIdFor(kind)?.let { playlistDao.observePlaylist(it).firstOrNull() }
        val playlistId = existing?.id ?: if (songIds.isEmpty()) {
            null
        } else {
            playlistDao.insertPlaylist(
                PlaylistEntity(name = kind.playlistName, createdAtSec = System.currentTimeMillis() / 1_000L),
            )
        }
        playlistId?.let { playlistDao.reorder(it, songIds) }
        val updatedAt = System.currentTimeMillis()
        prefs.edit {
            if (playlistId != null) putLong(keyId(kind), playlistId) else remove(keyId(kind))
            putLong(keyUpdated(kind), updatedAt)
            putInt(keyCount(kind), songIds.size)
        }
        publish(kind, AutoPlaylistStatus(playlistId, songIds.size, updatedAt, refreshing = false))
    }

    private fun playlistIdFor(kind: AutoPlaylistKind): Long? = prefs.getLong(keyId(kind), -1L).takeIf { it > 0 }

    private fun storedStatus(kind: AutoPlaylistKind) = AutoPlaylistStatus(
        playlistId = playlistIdFor(kind),
        songCount = prefs.getInt(keyCount(kind), 0),
        updatedAtMs = prefs.getLong(keyUpdated(kind), -1L).takeIf { it > 0 },
    )

    private fun loadedStatus(): Map<AutoPlaylistKind, AutoPlaylistStatus> {
        status.compareAndSet(null, AutoPlaylistKind.entries.associateWith(::storedStatus))
        return checkNotNull(status.value)
    }

    private fun current(kind: AutoPlaylistKind): AutoPlaylistStatus = loadedStatus().getValue(kind)

    private fun publish(kind: AutoPlaylistKind, value: AutoPlaylistStatus) {
        loadedStatus()
        status.update { previous -> previous.orEmpty() + (kind to value) }
    }

    private fun keyId(kind: AutoPlaylistKind) = "${kind.name}_id"
    private fun keyUpdated(kind: AutoPlaylistKind) = "${kind.name}_updated"
    private fun keyCount(kind: AutoPlaylistKind) = "${kind.name}_count"

    private companion object {
        const val PREFS_NAME = "auto_playlists"
        const val PLAYLIST_SIZE = 40
        const val SECONDS_PER_DAY = 86_400L
        const val RECENT_DAYS = 14L
        const val BASELINE_DAYS = 90L
        const val BASELINE_FLOOR_RATE = 0.05
        const val MIN_REPEAT_PLAYS = 3
        const val RECENT_EXCLUSION_DAYS = 300L
        const val WEEK_HALF_WINDOW = 3L
        const val MAX_YEARS_BACK = 20L
        const val MAX_LAST_FM_TRACKS = 120
        const val LAST_FM_PLAY_WEIGHT = 0.6
        const val MAX_SQL_ARGS = 900
        const val MIN_PLAYS_FOR_SKIP_RATE = 3
    }
}
