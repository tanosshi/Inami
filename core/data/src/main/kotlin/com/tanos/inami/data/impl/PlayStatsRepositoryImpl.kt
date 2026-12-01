package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.internal.toEntity
import com.tanos.inami.data.internal.toModel
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.RecapDao
import com.tanos.inami.database.RecapSongStatEntity
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.HistorySongPlayCount
import com.tanos.inami.model.PlayEvent
import com.tanos.inami.model.RecentPlay
import com.tanos.inami.model.SongPlayCount
import com.tanos.inami.model.YearRecap
import com.tanos.inami.model.YearRecapAlbum
import com.tanos.inami.model.YearRecapArtist
import com.tanos.inami.model.YearRecapSong
import com.tanos.inami.model.YearRecapTotals
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlayStatsRepositoryImpl @Inject constructor(
    private val dao: PlayStatsDao,
    private val recapDao: RecapDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : PlayStatsRepository {

    override suspend fun record(event: PlayEvent) {
        withContext(ioDispatcher) {
            // History row and recap row are written by one DAO transaction.
            dao.recordPlay(event.toEntity())
        }
    }

    override fun observeTopSongs(limit: Int): Flow<List<SongPlayCount>> =
        dao.topSongs(limit).map { rows -> rows.map { it.toModel() } }

    override fun observePlayedSongIds(): Flow<List<Long>> = dao.playedSongIds()

    override fun observeRecentPlays(
        startSec: Long?,
        endSec: Long?,
        limit: Int,
    ): Flow<List<RecentPlay>> = dao.recentPlays(startSec, endSec, limit).map { rows ->
        rows.map { row ->
            RecentPlay(
                eventId = row.eventId,
                songId = row.songId,
                title = row.title,
                artist = row.artist,
                album = row.album,
                artworkUri = row.artworkUri,
                playedAtSec = row.playedAtSec,
            )
        }
    }

    override fun observeTopSongsInRange(
        startSec: Long?,
        endSec: Long?,
        limit: Int,
    ): Flow<List<HistorySongPlayCount>> = dao.topSongsInRange(startSec, endSec, limit).map { rows ->
        rows.map { row ->
            HistorySongPlayCount(
                songId = row.songId,
                title = row.title,
                artist = row.artist,
                album = row.album,
                artworkUri = row.artworkUri,
                playCount = row.playCount,
                lastPlayedSec = row.lastPlayedSec,
            )
        }
    }

    override fun observeTopArtists(limit: Int): Flow<List<ArtistPlayCount>> =
        dao.topArtists(limit).map { rows -> rows.map { it.toModel() } }

    override fun observeTotalListeningMs(): Flow<Long> = dao.totalListeningMs()

    override fun observeTotalPlayCount(): Flow<Long> = dao.totalPlayCount()

    override fun observePlayedArtistCount(): Flow<Int> = dao.playedArtistCount()

    override fun observeGenreHistogram(): Flow<List<GenrePlayCount>> =
        dao.genreHistogram().map { rows -> rows.map { it.toModel() } }

    override fun observeTopArtistsSince(sinceSec: Long, limit: Int): Flow<List<ArtistPlayCount>> =
        dao.topArtistsSince(sinceSec, limit).map { rows -> rows.map { it.toModel() } }

    override fun observeGenreHistogramSince(sinceSec: Long): Flow<List<GenrePlayCount>> =
        dao.genreHistogramSince(sinceSec).map { rows -> rows.map { it.toModel() } }

    override suspend fun playCount(songId: Long): Int =
        withContext(ioDispatcher) { dao.playCount(songId) }

    override suspend fun recapYears(): List<Int> = withContext(ioDispatcher) { recapDao.years() }

    override suspend fun recap(year: Int, limit: Int): YearRecap = withContext(ioDispatcher) {
        val totals = recapDao.totals(year)
        YearRecap(
            year = year,
            totals = YearRecapTotals(
                songs = totals.songCount.toInt(),
                artists = totals.artistCount.toInt(),
                plays = totals.plays.toInt(),
                starts = totals.starts.toInt(),
                skips = totals.skips.toInt(),
                earlySkips = totals.earlySkips.toInt(),
                msPlayed = totals.msPlayed,
                firstPlayedSec = totals.firstPlayedSec,
                lastPlayedSec = totals.lastPlayedSec,
            ),
            topSongs = recapDao.topSongs(year, limit).map { it.toRecapSong() },
            mostSkippedSongs = recapDao.mostSkipped(year, limit).map { it.toRecapSong() },
            topArtists = recapDao.topArtists(year, limit).map {
                YearRecapArtist(it.name, it.playCount, it.msPlayed, it.songCount)
            },
            topAlbums = recapDao.topAlbums(year, limit).map {
                YearRecapAlbum(it.name, it.artist, it.playCount, it.msPlayed)
            },
            topGenres = recapDao.topGenres(year, limit).map { GenrePlayCount(it.tag, it.playCount) },
        )
    }
}

private fun RecapSongStatEntity.toRecapSong(): YearRecapSong = YearRecapSong(
    songId = songId,
    title = title,
    artist = artist,
    album = album,
    plays = plays,
    starts = starts,
    skips = skips,
    earlySkips = earlySkips,
    msPlayed = msPlayed,
    lastPlayedSec = lastPlayedSec,
    sourceUrl = sourceUrl,
)
