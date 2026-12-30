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
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.AutoPlaylistReport
import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.data.HistoryTrack
import com.tanos.inami.data.ListeningMemoriesRepository
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.history.LastFmHistoryCatchUp
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.internal.AutoPlaylistWriter
import com.tanos.inami.data.internal.HistoryTrackStreams
import com.tanos.inami.data.internal.spreadByArtist
import com.tanos.inami.data.work.AutoPlaylistWorker
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmSongLinkEntity
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.AutoPlaylistKind
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.ListeningHabitsSettings
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.isOnlineSongId
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.math.ln1p
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
internal class AutoPlaylistRepositoryImpl @Inject constructor(
    private val habitsDao: ListeningHabitsDao,
    private val playStatsDao: PlayStatsDao,
    private val historyDao: LastFmHistoryDao,
    private val playlistDao: PlaylistDao,
    private val memories: ListeningMemoriesRepository,
    private val mercy: MusicMercyRepository,
    private val linker: LastFmSongLinker,
    private val settingsRepository: SettingsRepository,
    private val historyStreams: HistoryTrackStreams,
    private val historyCatchUp: Provider<LastFmHistoryCatchUp>,
    @param:LocalBackend private val playlists: Lazy<PlaylistRepository>,
    private val workManager: Lazy<WorkManager>,
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : AutoPlaylistRepository {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val writer by lazy { AutoPlaylistWriter(prefs, playlistDao) }
    private val status = MutableStateFlow<Map<AutoPlaylistKind, AutoPlaylistStatus>?>(null)
    private val writeMutex = Mutex()
    @Volatile private var ownGeneration = -1L

    init {
        appScope.launch {
            memories.rediscoverGeneration.drop(1).collect { generation ->
                if (generation == ownGeneration) return@collect
                val habits = settingsRepository.observeSettings().first().listeningHabits
                if (AutoPlaylistKind.FORGOTTEN_FAVOURITES in habits.autoPlaylists) {
                    withContext(ioDispatcher) {
                        refreshTargets(setOf(AutoPlaylistKind.FORGOTTEN_FAVOURITES), habits, redraw = false)
                    }
                }
            }
        }
    }

    override fun observeStatus(): Flow<Map<AutoPlaylistKind, AutoPlaylistStatus>> =
        status.onStart { withContext(ioDispatcher) { loadedStatus() } }.filterNotNull()

    override suspend fun setEnabled(kind: AutoPlaylistKind, enabled: Boolean) {
        if (enabled) publish(kind, current(kind).copy(refreshing = true, failure = null))
        var updated = ListeningHabitsSettings()
        settingsRepository.updateListeningHabits { habits ->
            habits.copy(autoPlaylists = if (enabled) habits.autoPlaylists + kind else habits.autoPlaylists - kind)
                .also { updated = it }
        }
        if (enabled) {
            appScope.launch { withContext(ioDispatcher) { refreshTargets(setOf(kind), updated, redraw = false) } }
        }
        syncSchedule()
        if (!enabled) {
            withContext(ioDispatcher + NonCancellable) {
                writeMutex.withLock {
                    playlistIdFor(kind)?.let { id ->
                        runCatching { playlists.get().clearResolvedOnlineTracks(id) }
                        playlistDao.observePlaylist(id).firstOrNull()?.let { playlistDao.deletePlaylist(it) }
                    }
                    prefs.edit {
                        remove(keyId(kind))
                        remove(keyUpdated(kind))
                        remove(keyCount(kind))
                        remove(keyPlays(kind))
                        remove(keyFound(kind))
                        remove(keySkipped(kind))
                        remove(keyExcluded(kind))
                        remove(keyUsable(kind))
                        remove(keyLastFm(kind))
                    }
                    writer.forget(kind.name)
                    publish(kind, AutoPlaylistStatus())
                }
            }
        }
    }

    override suspend fun kindFor(playlistId: Long): AutoPlaylistKind? = withContext(ioDispatcher) {
        AutoPlaylistKind.entries.firstOrNull { playlistIdFor(it) == playlistId }
    }

    override fun refreshInBackground(kinds: Set<AutoPlaylistKind>?, redraw: Boolean) {
        appScope.launch { refresh(kinds, redraw) }
    }

    override suspend fun refresh(kinds: Set<AutoPlaylistKind>?, redraw: Boolean) = withContext(ioDispatcher) {
        val settings = settingsRepository.observeSettings().first().listeningHabits
        val targets = (kinds ?: settings.autoPlaylists).intersect(settings.autoPlaylists)
        refreshTargets(targets, settings, redraw)
    }

    private suspend fun refreshTargets(targets: Set<AutoPlaylistKind>, habits: ListeningHabitsSettings, redraw: Boolean) {
        if (targets.isEmpty()) return
        targets.forEach { publish(it, current(it).copy(refreshing = true, failure = null)) }
        if (redraw) catchUpScrobbles()
        if (redraw && AutoPlaylistKind.FORGOTTEN_FAVOURITES in targets) {
            // Claimed before the redraw publishes it, so the follower above never redraws this playlist twice.
            ownGeneration = memories.rediscoverGeneration.value + 1
            ownGeneration = memories.reshuffleRediscoveries()
        }
        runCatching { linker.refresh() }
        targets.forEach { kind ->
            try {
                val ranked = generate(kind, habits.skipAwareRanking)
                writeMutex.withLock { write(kind, ranked, habits) }
            } catch (cancelled: CancellationException) {
                publish(kind, current(kind).copy(refreshing = false))
                throw cancelled
            } catch (error: Exception) {
                publish(kind, current(kind).copy(refreshing = false, failure = error.message ?: "Couldn't update"))
            }
        }
    }

    override suspend fun enableAfterLastFmImport(username: String) = withContext(ioDispatcher) {
        if (prefs.getBoolean(KEY_LAST_FM_AUTO_ENABLED, false)) return@withContext
        if (historyDao.aggregatedScrobbleCount(username) < MIN_LAST_FM_SCROBBLES) return@withContext
        prefs.edit { putBoolean(KEY_LAST_FM_AUTO_ENABLED, true) }
        if (settingsRepository.observeSettings().first().listeningHabits.autoPlaylists.isNotEmpty()) return@withContext
        var updated = ListeningHabitsSettings()
        settingsRepository.updateListeningHabits { habits ->
            habits.copy(autoPlaylists = habits.autoPlaylists + AutoPlaylistKind.entries.filterNot { it.isNegative }).also { updated = it }
        }
        syncSchedule()
        appScope.launch { withContext(ioDispatcher) { refreshTargets(updated.autoPlaylists, updated, redraw = false) } }
        Unit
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

    private class Ranked(
        val ids: List<Long>,
        val tracks: Map<Long, HistoryTrack>,
        val found: Int,
        val skipped: Int,
    )

    private suspend fun generate(kind: AutoPlaylistKind, skipAware: Boolean): Ranked {
        val nowSec = System.currentTimeMillis() / 1_000L
        val offLibrary: MutableMap<Long, HistoryTrack>? = null
        val ranked = when (kind) {
            AutoPlaylistKind.ON_REPEAT -> onRepeat(nowSec, skipAware, offLibrary)
            AutoPlaylistKind.FORGOTTEN_FAVOURITES -> forgottenFavourites(nowSec)
            AutoPlaylistKind.THIS_WEEK_PAST_YEARS -> thisWeekInPastYears(nowSec, offLibrary)
            AutoPlaylistKind.DISLIKED -> disliked(nowSec)
        }.distinct().filterNot(::isOnlineSongId)
        val filterSkips = skipAware && !kind.isNegative
        val kept = if (filterSkips) withoutUsuallySkipped(ranked) else ranked.take(PLAYLIST_SIZE * 2)
        return Ranked(kept, emptyMap(), found = ranked.size, skipped = if (filterSkips) ranked.size - kept.size else 0)
    }

    private suspend fun forgottenFavourites(nowSec: Long): List<Long> {
        val mercyPicks = try {
            mercy.libraryRevivals(nowSec)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            emptyList()
        }
        val rediscovered = memories.rediscoveries(nowSec, LastFmSurface.LISTENING_HABITS, PLAYLIST_SIZE * 2).map { it.songId }
        return mercyPicks + rediscovered
    }

    private suspend fun onRepeat(nowSec: Long, skipAware: Boolean, offLibrary: MutableMap<Long, HistoryTrack>?): List<Long> {
        val recentSince = nowSec - RECENT_DAYS * SECONDS_PER_DAY
        val baselineSince = nowSec - BASELINE_DAYS * SECONDS_PER_DAY
        val baselineDays = (BASELINE_DAYS - RECENT_DAYS).toDouble()
        val local = habitsDao.repeatCandidates(recentSince, baselineSince, 0).associateBy { it.songId }
        val offLocal = offLibrary?.let { into ->
            playStatsDao.offLibraryRepeatCandidates(recentSince, baselineSince, MIN_REPEAT_PLAYS).associate { row ->
                val track = HistoryTrack(row.title, row.artist.orEmpty(), row.durationMs ?: 0L, row.sourceUrl)
                into.putIfAbsent(track.songId, track)
                track.songId to ScrobbledPlays(row.recentPlays, row.baselinePlays)
            }
        }.orEmpty()
        val lastFm = lastFmPlaysBySong(
            sinceDay = Math.floorDiv(baselineSince, SECONDS_PER_DAY),
            recentFromDay = Math.floorDiv(recentSince, SECONDS_PER_DAY),
            offLibrary = offLibrary,
        )
        // Plays here are scrobbled too, so each source is a full count on its own: take the larger, never the sum.
        return (local.keys + offLocal.keys + lastFm.keys).mapNotNull { songId ->
            val row = local[songId]
            val scrobbled = lastFm[songId]
            val streamed = offLocal[songId]
            val recentPlays = maxOf(row?.recentPlays ?: 0, scrobbled?.recent ?: 0, streamed?.recent ?: 0)
            val baselinePlays = maxOf(row?.baselinePlays ?: 0, scrobbled?.baseline ?: 0, streamed?.baseline ?: 0)
            if (recentPlays < MIN_REPEAT_PLAYS) return@mapNotNull null
            if (skipAware && row != null && row.recentSkips * 2 > row.recentPlays) return@mapNotNull null
            val recentRate = recentPlays / RECENT_DAYS.toDouble()
            val baselineRate = baselinePlays / baselineDays
            songId to recentPlays * ln1p(recentRate / (baselineRate + BASELINE_FLOOR_RATE))
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private suspend fun lastFmPlaysBySong(
        sinceDay: Long,
        recentFromDay: Long,
        offLibrary: MutableMap<Long, HistoryTrack>?,
    ): Map<Long, ScrobbledPlays> {
        val username = linker.activeAccount() ?: return emptyMap()
        val byTrack = HashMap<String, ScrobbledPlays>()
        historyDao.dayBucketsSince(username, sinceDay).forEach { bucket ->
            val plays = byTrack.getOrPut(bucket.trackKey) { ScrobbledPlays() }
            if (bucket.bucketStart >= recentFromDay) plays.recent += bucket.playCount else plays.baseline += bucket.playCount
        }
        if (byTrack.isEmpty()) return emptyMap()
        val bySong = HashMap<Long, ScrobbledPlays>()
        val links = linksFor(byTrack.keys)
        links.forEach { link ->
            val track = byTrack[link.trackKey] ?: return@forEach
            val song = bySong.getOrPut(link.songId) { ScrobbledPlays() }
            song.recent += track.recent
            song.baseline += track.baseline
        }
        if (offLibrary != null) {
            val linked = links.mapTo(HashSet(), LastFmSongLinkEntity::trackKey)
            offLibraryTracks(username, byTrack.keys - linked, offLibrary).forEach { (trackKey, songId) ->
                val track = byTrack[trackKey] ?: return@forEach
                val song = bySong.getOrPut(songId) { ScrobbledPlays() }
                song.recent += track.recent
                song.baseline += track.baseline
            }
        }
        return bySong
    }

    private suspend fun offLibraryTracks(
        username: String,
        trackKeys: Collection<String>,
        into: MutableMap<Long, HistoryTrack>,
    ): Map<String, Long> {
        val byKey = HashMap<String, Long>()
        trackKeys.toList().chunked(MAX_SQL_ARGS).flatMap { historyDao.aggregatesByKeys(username, it) }.forEach { aggregate ->
            if (aggregate.displayTitle.isBlank() || aggregate.displayArtist.isBlank()) return@forEach
            val track = HistoryTrack(aggregate.displayTitle, aggregate.displayArtist)
            into.putIfAbsent(track.songId, track)
            byKey[aggregate.trackKey] = track.songId
        }
        return byKey
    }

    private suspend fun linksFor(trackKeys: Collection<String>): List<LastFmSongLinkEntity> =
        trackKeys.chunked(MAX_SQL_ARGS).flatMap { habitsDao.linksForTracks(it) }

    private class ScrobbledPlays(var recent: Int = 0, var baseline: Int = 0)

    private suspend fun thisWeekInPastYears(nowSec: Long, offLibrary: MutableMap<Long, HistoryTrack>?): List<Long> {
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
        offLibrary?.let { into ->
            playStatsDao.offLibraryPlaysOnDates(monthDays, beforeSec, PLAYLIST_SIZE * 2).forEach { row ->
                val track = HistoryTrack(row.title, row.artist.orEmpty(), row.durationMs ?: 0L, row.sourceUrl)
                into.putIfAbsent(track.songId, track)
                scores.merge(track.songId, row.playCount.toDouble(), Double::plus)
            }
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
            val links = linksFor(playsByTrack.keys)
            links.forEach { link ->
                val plays = playsByTrack[link.trackKey] ?: return@forEach
                scores.merge(link.songId, plays * LAST_FM_PLAY_WEIGHT, Double::plus)
            }
            offLibrary?.let { into ->
                val linked = links.mapTo(HashSet(), LastFmSongLinkEntity::trackKey)
                offLibraryTracks(username, playsByTrack.keys - linked, into).forEach { (trackKey, songId) ->
                    val plays = playsByTrack[trackKey] ?: return@forEach
                    scores.merge(songId, plays * LAST_FM_PLAY_WEIGHT, Double::plus)
                }
            }
        }
        return scores.entries.sortedByDescending { it.value }.map { it.key }
    }

    private suspend fun disliked(nowSec: Long): List<Long> =
        habitsDao.dislikedCandidates(nowSec - DISLIKED_DAYS * SECONDS_PER_DAY, MIN_DISLIKED_SKIPS, PLAYLIST_SIZE * 2)
            .map { it.songId }

    private suspend fun withoutUsuallySkipped(ranked: List<Long>): List<Long> {
        val pool = ranked.take(PLAYLIST_SIZE * 2)
        val stats = pool.chunked(MAX_SQL_ARGS).flatMap { habitsDao.skipStats(it) }.associateBy { it.songId }
        return pool.filterNot { songId ->
            val row = stats[songId] ?: return@filterNot false
            val total = row.plays + row.earlySkips
            total >= MIN_PLAYS_FOR_SKIP_RATE && row.earlySkips * 2 > total
        }
    }

    private suspend fun write(kind: AutoPlaylistKind, ranked: Ranked, habits: ListeningHabitsSettings) {
        val streams = historyStreams.playable(ranked.ids.mapNotNull(ranked.tracks::get)).associateBy(HistoryTrack::songId)
        val facets = (ranked.ids.filterNot(::isOnlineSongId) + writer.writtenSongs(kind.name)).distinct().chunked(MAX_SQL_ARGS)
            .flatMap { playStatsDao.songFacets(it) }
            .associateBy { it.songId }
        val libraryArtists = facets.mapValues { it.value.artist }
        val excludedArtists = habits.autoPlaylistExcludedArtists.mapNotNullTo(HashSet(), LastFmTrackIdentity::primaryArtistKey)
        val excludedGenres = habits.autoPlaylistExcludedGenres.mapTo(HashSet(), ::genreKey)
        fun isLeftOut(id: Long): Boolean {
            val artist = libraryArtists[id] ?: streams[id]?.artist
            val artistExcluded = excludedArtists.isNotEmpty() && artist != null &&
                ArtistCredit.split(artist).any { credit -> LastFmTrackIdentity.primaryArtistKey(credit)?.let(excludedArtists::contains) == true }
            val genreExcluded = excludedGenres.isNotEmpty() &&
                facets[id]?.genre?.split(GENRE_SEPARATORS)?.any { genreKey(it) in excludedGenres } == true
            return artistExcluded || genreExcluded
        }
        val available = ranked.ids.filter { id -> (id in facets || id in streams) && !isLeftOut(id) }
        val removedByExclusions = ranked.ids.size - available.size
        fun pick(removed: Set<Long>): List<Long> = if (kind.isNegative) {
            available.filter { it !in removed }.take(PLAYLIST_SIZE)
        } else {
            spreadByArtist(
                ranked = available.filter { it !in removed },
                artistOf = { id -> (libraryArtists[id] ?: streams[id]?.artist)?.let(LastFmTrackIdentity::primaryArtistKey) },
                maxPerArtist = MAX_PER_ARTIST,
                limit = PLAYLIST_SIZE,
            )
        }
        val synced = writer.sync(
            key = kind.name,
            playlistId = playlistIdFor(kind),
            name = kind.playlistName,
            limit = PLAYLIST_SIZE,
            stored = AutoPlaylistWriter.Stored(
                songCount = prefs.getInt(keyCount(kind), 0),
                updatedAtMs = prefs.getLong(keyUpdated(kind), -1L).takeIf { it > 0 },
            ),
            isLeftOut = ::isLeftOut,
        ) { removed -> pick(removed).filter { it in facets } }
        val playlistId = synced.playlistId
        val songIds = synced.songIds
        val onlineBySong = if (synced.edited) {
            emptyList()
        } else {
            pick(emptySet()).mapNotNull { id -> streams[id]?.toRemoteTrack()?.let { id to it } }
        }
        val online = onlineBySong.map { it.second }
        val playCounts = if (kind == AutoPlaylistKind.ON_REPEAT) {
            allTimePlays(songIds, onlineBySong.map { (id, track) -> Triple(id, track, streams.getValue(id)) })
        } else {
            emptyMap()
        }
        playlistId?.takeUnless { synced.edited }?.let { id ->
            playlists.get().clearResolvedOnlineTracks(id)
            if (online.isNotEmpty()) playlists.get().addResolvedOnlineTracks(id, online)
        }
        val updatedAt = System.currentTimeMillis()
        val report = AutoPlaylistReport(
            found = ranked.found,
            skipped = ranked.skipped,
            excluded = removedByExclusions,
            usable = synced.offered,
            counted = true,
            lastFmMissing = kind.usesLastFmHistory && linker.activeAccount() == null,
        )
        prefs.edit {
            if (playlistId != null) putLong(keyId(kind), playlistId) else remove(keyId(kind))
            putLong(keyUpdated(kind), updatedAt)
            putInt(keyCount(kind), songIds.size)
            putString(keyPlays(kind), encodePlayCounts(playCounts))
            putInt(keyFound(kind), report.found)
            putInt(keySkipped(kind), report.skipped)
            putInt(keyExcluded(kind), report.excluded)
            putInt(keyUsable(kind), report.usable)
            putBoolean(keyLastFm(kind), report.lastFmMissing)
        }
        publish(
            kind,
            AutoPlaylistStatus(
                playlistId = playlistId,
                songCount = songIds.size,
                updatedAtMs = updatedAt,
                playCounts = playCounts,
                report = report,
            ),
        )
    }

    /** Plays here are scrobbled too, so the larger of the local and Last.fm totals, never the sum. */
    private suspend fun allTimePlays(
        songIds: List<Long>,
        online: List<Triple<Long, RemoteTrack, HistoryTrack>>,
    ): Map<String, Int> {
        val username = linker.activeAccount()
        val result = HashMap<String, Int>()
        val local = songIds.chunked(MAX_SQL_ARGS).flatMap { playStatsDao.completedPlayCounts(it) }
            .associate { it.songId to it.playCount }
        val scrobbled = HashMap<Long, Long>()
        if (username != null && songIds.isNotEmpty()) {
            val links = songIds.chunked(MAX_SQL_ARGS).flatMap { habitsDao.linksForSongs(it) }
            val totals = links.map { it.trackKey }.distinct().chunked(MAX_SQL_ARGS)
                .flatMap { historyDao.aggregatesByKeys(username, it) }
                .associate { it.trackKey to it.totalScrobbles }
            links.forEach { link -> totals[link.trackKey]?.let { scrobbled.merge(link.songId, it, Long::plus) } }
        }
        songIds.forEach { id ->
            val plays = maxOf(local[id] ?: 0, (scrobbled[id] ?: 0L).toInt())
            if (plays > 0) result[AutoPlaylistStatus.playCountKey(id)] = plays
        }
        online.forEach { (_, track, history) ->
            val here = playStatsDao.completedPlaysOf(history.title, history.artist)
            val lastFm = username?.let { user ->
                historyDao.aggregatesByKeys(user, listOf(LastFmTrackIdentity.trackKey(null, history.artist, history.title)))
                    .sumOf { it.totalScrobbles }.toInt()
            } ?: 0
            val plays = maxOf(here, lastFm)
            if (plays > 0) result[AutoPlaylistStatus.onlinePlayCountKey(track.sourceId)] = plays
        }
        return result
    }

    private suspend fun catchUpScrobbles() {
        val username = linker.activeAccount() ?: return
        try {
            withTimeoutOrNull(CATCH_UP_TIMEOUT_MS) { historyCatchUp.get().run(username) }
            linker.refresh()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private fun genreKey(genre: String): String = genre.trim().lowercase(Locale.ROOT)

    private fun encodePlayCounts(counts: Map<String, Int>): String =
        counts.entries.joinToString(ENTRY_SEPARATOR) { "${it.key}$VALUE_SEPARATOR${it.value}" }

    private fun decodePlayCounts(encoded: String?): Map<String, Int> =
        encoded?.split(ENTRY_SEPARATOR)?.mapNotNull { entry ->
            val key = entry.substringBeforeLast(VALUE_SEPARATOR, missingDelimiterValue = "")
            entry.substringAfterLast(VALUE_SEPARATOR).toIntOrNull()?.takeIf { key.isNotEmpty() }?.let { key to it }
        }?.toMap().orEmpty()

    private fun playlistIdFor(kind: AutoPlaylistKind): Long? = prefs.getLong(keyId(kind), -1L).takeIf { it > 0 }

    private fun storedStatus(kind: AutoPlaylistKind) = AutoPlaylistStatus(
        playlistId = playlistIdFor(kind),
        songCount = prefs.getInt(keyCount(kind), 0),
        updatedAtMs = prefs.getLong(keyUpdated(kind), -1L).takeIf { it > 0 },
        playCounts = decodePlayCounts(prefs.getString(keyPlays(kind), null)),
        report = storedReport(kind),
    )

    private fun storedReport(kind: AutoPlaylistKind): AutoPlaylistReport {
        if (!prefs.contains(keyFound(kind))) return AutoPlaylistReport()
        return AutoPlaylistReport(
            found = prefs.getInt(keyFound(kind), 0),
            skipped = prefs.getInt(keySkipped(kind), 0),
            excluded = prefs.getInt(keyExcluded(kind), 0),
            usable = prefs.getInt(keyUsable(kind), 0),
            counted = true,
            lastFmMissing = prefs.getBoolean(keyLastFm(kind), false),
        )
    }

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
    private fun keyPlays(kind: AutoPlaylistKind) = "${kind.name}_plays"
    private fun keyFound(kind: AutoPlaylistKind) = "${kind.name}_found"
    private fun keySkipped(kind: AutoPlaylistKind) = "${kind.name}_skipped"
    private fun keyExcluded(kind: AutoPlaylistKind) = "${kind.name}_excluded"
    private fun keyUsable(kind: AutoPlaylistKind) = "${kind.name}_usable"
    private fun keyLastFm(kind: AutoPlaylistKind) = "${kind.name}_lastfm_missing"

    private fun HistoryTrack.toRemoteTrack(): RemoteTrack? {
        val url = sourceUrl?.takeIf(String::isNotBlank) ?: return null
        return RemoteTrack(
            sourceId = YOUTUBE_VIDEO_PARAM.find(url)?.groupValues?.get(1) ?: url,
            sourceUrl = url,
            title = title,
            artist = artist,
            durationMs = durationMs,
            thumbnailUrl = artworkUrl,
            backend = StreamSource.NEWPIPE,
        )
    }

    private companion object {
        val YOUTUBE_VIDEO_PARAM = Regex("[?&]v=([A-Za-z0-9_-]{11})")
        const val PREFS_NAME = "auto_playlists"
        const val KEY_LAST_FM_AUTO_ENABLED = "last_fm_auto_enabled"
        const val MIN_LAST_FM_SCROBBLES = 300L
        const val PLAYLIST_SIZE = 40
        /** A playlist of [PLAYLIST_SIZE] songs keeps room for at least a dozen artists. */
        const val MAX_PER_ARTIST = 3
        const val SECONDS_PER_DAY = 86_400L
        const val RECENT_DAYS = 14L
        const val BASELINE_DAYS = 90L
        const val BASELINE_FLOOR_RATE = 0.05
        const val MIN_REPEAT_PLAYS = 3
        const val RECENT_EXCLUSION_DAYS = 300L
        const val WEEK_HALF_WINDOW = 3L
        const val MAX_YEARS_BACK = 20L
        const val LAST_FM_PLAY_WEIGHT = 0.6
        const val MAX_SQL_ARGS = 900
        const val MIN_PLAYS_FOR_SKIP_RATE = 3
        const val DISLIKED_DAYS = 60L
        const val MIN_DISLIKED_SKIPS = 3
        const val CATCH_UP_TIMEOUT_MS = 20_000L
        const val ENTRY_SEPARATOR = "\u0001"
        const val VALUE_SEPARATOR = "\u0002"
        val GENRE_SEPARATORS = Regex("[;,/]")
    }
}
