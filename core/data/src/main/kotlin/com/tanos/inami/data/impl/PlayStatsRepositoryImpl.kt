package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.internal.toEntity
import com.tanos.inami.data.internal.toModel
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.PlayEvent
import com.tanos.inami.model.SongPlayCount
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class PlayStatsRepositoryImpl @Inject constructor(
    private val dao: PlayStatsDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : PlayStatsRepository {

    override suspend fun record(event: PlayEvent) {
        withContext(ioDispatcher) { dao.record(event.toEntity()) }
    }

    override fun observeTopSongs(limit: Int): Flow<List<SongPlayCount>> =
        dao.topSongs(limit).map { rows -> rows.map { it.toModel() } }

    override fun observePlayedSongIds(): Flow<List<Long>> = dao.playedSongIds()

    override fun observeTopArtists(limit: Int): Flow<List<ArtistPlayCount>> =
        dao.topArtists(limit).map { rows -> rows.map { it.toModel() } }

    override fun observeTotalListeningMs(): Flow<Long> = dao.totalListeningMs()

    override fun observeTotalPlayCount(): Flow<Long> = dao.totalPlayCount()

    override fun observePlayedArtistCount(): Flow<Int> = dao.playedArtistCount()

    override fun observeGenreHistogram(): Flow<List<GenrePlayCount>> =
        dao.genreHistogram().map { rows -> rows.map { it.toModel() } }

    override suspend fun playCount(songId: Long): Int =
        withContext(ioDispatcher) { dao.playCount(songId) }
}
