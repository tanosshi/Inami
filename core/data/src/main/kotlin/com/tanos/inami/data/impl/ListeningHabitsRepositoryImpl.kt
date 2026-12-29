package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.HabitCollectionScores
import com.tanos.inami.data.HabitDataReadiness
import com.tanos.inami.data.LastFmHabitSource
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.ListeningMoment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongSkipStats
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.ListeningHabitsSql
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.roomRawQuery
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
internal class ListeningHabitsRepositoryImpl @Inject constructor(
    private val dao: ListeningHabitsDao,
    private val playStatsDao: PlayStatsDao,
    private val linker: LastFmSongLinker,
    private val settingsRepository: SettingsRepository,
    private val sessionStore: LastFmSessionStore,
    private val historyRepository: LastFmHistoryRepository,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ListeningHabitsRepository {

    override fun observeChanges(): Flow<Long> =
        combine(playStatsDao.observeLatestEventId(), dao.observeLinkCount()) { eventId, links ->
            eventId * 31L + links
        }.distinctUntilChanged()

    override suspend fun collectionScores(moment: ListeningMoment, skipAware: Boolean): HabitCollectionScores =
        withContext(ioDispatcher) {
            val songs = dao.songScores(scoreQuery(moment, skipAware, songIds = null)).filter { it.score > 0.0 }
            if (songs.isEmpty()) return@withContext HabitCollectionScores()
            val albums = HashMap<Long, Double>()
            val artists = HashMap<Long, Double>()
            val bySong = HashMap<Long, Double>(songs.size)
            songs.forEach { row ->
                bySong[row.id] = row.score
                row.albumId?.let { albums.merge(it, row.score, Double::plus) }
                row.artistId?.let { artists.merge(it, row.score, Double::plus) }
            }
            HabitCollectionScores(albums, artists, playlistScores(bySong))
        }

    override suspend fun songAffinity(
        songIds: Collection<Long>,
        moment: ListeningMoment,
        skipAware: Boolean,
    ): Map<Long, Double> = withContext(ioDispatcher) {
        if (songIds.isEmpty()) return@withContext emptyMap()
        songIds.distinct().chunked(MAX_INLINE_IDS).flatMap { batch ->
            dao.songScores(scoreQuery(moment, skipAware, batch))
        }.filter { it.score > 0.0 }.associate { it.id to it.score }
    }

    override suspend fun skipStats(songIds: Collection<Long>): Map<Long, SongSkipStats> = withContext(ioDispatcher) {
        songIds.distinct().chunked(MAX_INLINE_IDS).flatMap { dao.skipStats(it) }
            .associate { it.songId to SongSkipStats(it.plays, it.earlySkips) }
    }

    override suspend fun refreshLastFmLinks(force: Boolean) = linker.refresh(force)

    override fun observeReadiness(): Flow<HabitDataReadiness> = channelFlow {
        // Links only exist after a refresh; run one alongside so freshly downloaded history counts.
        launch(ioDispatcher) {
            try {
                linker.refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
        }
        combine(
            dao.observeQualifyingPlayCount(),
            dao.observeLinkedSongCount(),
            observeLastFmGate(),
            dao.observeHasLastFmHistory(),
            historyRepository.importState.map(LastFmHistoryImportState::isInProgress).distinctUntilChanged(),
        ) { plays, linked, gate, hasHistory, downloading ->
            val lastFm = when {
                gate != LastFmHabitSource.READY -> gate
                linked > 0 -> LastFmHabitSource.READY
                downloading -> LastFmHabitSource.HISTORY_DOWNLOADING
                !hasHistory -> LastFmHabitSource.HISTORY_MISSING
                else -> LastFmHabitSource.NO_MATCHES
            }
            HabitDataReadiness(
                localPlays = plays,
                lastFmLinkedSongs = if (gate == LastFmHabitSource.READY) linked else 0,
                lastFm = lastFm,
            )
        }.distinctUntilChanged().collect { send(it) }
    }

    private fun observeLastFmGate(): Flow<LastFmHabitSource> =
        combine(settingsRepository.observeSettings(), flow { emitAll(sessionStore.profile) }.flowOn(ioDispatcher)) { settings, profile ->
            when {
                profile?.username.isNullOrBlank() -> LastFmHabitSource.NOT_CONNECTED
                !settings.networking.lastFmTrackingEnabled -> LastFmHabitSource.TRACKING_OFF
                !settings.lastFm.shows(LastFmSurface.LISTENING_HABITS) -> LastFmHabitSource.HABITS_HIDDEN
                else -> LastFmHabitSource.READY
            }
        }.distinctUntilChanged()

    private suspend fun playlistScores(bySong: Map<Long, Double>): Map<Long, Double> {
        val totals = HashMap<Long, Double>()
        val sizes = HashMap<Long, Int>()
        dao.playlistMembers().forEach { member ->
            sizes.merge(member.playlistId, 1, Int::plus)
            bySong[member.songId]?.let { totals.merge(member.playlistId, it, Double::plus) }
        }
        // Dividing by the square root keeps long playlists from winning on size alone.
        return totals.mapValues { (playlistId, total) -> total / sqrt(sizes.getValue(playlistId).toDouble()) }
    }

    private fun scoreQuery(moment: ListeningMoment, skipAware: Boolean, songIds: List<Long>?) = roomRawQuery(
        buildString {
            val affinity = ListeningHabitsSql.timeAffinity(
                songId = "songs.id",
                moment = ListeningHabitsSql.Moment.fixed(moment.epochSec, moment.utcOffsetSec),
                skipAware = skipAware,
            )
            append("SELECT songs.id AS id, songs.albumId AS albumId, songs.artistId AS artistId, ")
            append(affinity).append(" AS score FROM songs WHERE songs.isDeleted = 0 AND songs.isUnavailable = 0")
            if (songIds != null) {
                append(songIds.joinToString(prefix = " AND songs.id IN (", postfix = ")"))
            } else {
                append(" AND (EXISTS (SELECT 1 FROM play_events any_play WHERE any_play.songId = songs.id)")
                append(" OR EXISTS (SELECT 1 FROM lastfm_song_links any_link WHERE any_link.songId = songs.id))")
            }
        },
    )

    private companion object {
        const val MAX_INLINE_IDS = 900
    }
}

private fun LastFmHistoryImportState.isInProgress(): Boolean = when (this) {
    is LastFmHistoryImportState.Preparing,
    is LastFmHistoryImportState.WaitingForNetwork,
    is LastFmHistoryImportState.Downloading,
    is LastFmHistoryImportState.Building,
    is LastFmHistoryImportState.Paused,
    is LastFmHistoryImportState.Retrying,
    -> true
    else -> false
}
