package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.internal.BoredDetector
import com.tanos.inami.data.internal.DailyScoreCalculator
import com.tanos.inami.data.internal.GenreRecommender
import com.tanos.inami.data.internal.TagCloudBuilder
import com.tanos.inami.data.internal.genreList
import com.tanos.inami.data.internal.toModel
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.TagWeight
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RecommendationRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val playStatsDao: PlayStatsDao,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : RecommendationRepository {

    override fun observeRecommendations(limit: Int): Flow<List<RecCandidate>> =
        combine(
            songDao.observeAll(),
            playStatsDao.genreHistogram(),
            playStatsDao.topArtists(limit = 30),
        ) { songRows, histogram, topArtists ->
            val topGenres = histogram.sortedByDescending { it.playCount }.map { it.tag }
            val coPlayedArtists = topArtists.map { it.name }.toSet()

            val candidates = songRows.map { row ->
                val genres = metadataCacheDao.get(row.id)?.genreList().orEmpty()
                row.toSong(genres = genres)
            }
            val playCountByTrack = candidates.associate { it.id to playStatsDao.playCount(it.id) }

            GenreRecommender.rank(
                candidates = candidates,
                topGenres = topGenres,
                coPlayedArtists = coPlayedArtists,
                playCountByTrack = playCountByTrack,
                limit = limit,
            )
        }.flowOn(defaultDispatcher)

    override fun observeTagCloud(): Flow<List<TagWeight>> =
        playStatsDao.genreHistogram().map { rows -> TagCloudBuilder.build(rows.map { it.toModel() }) }

    override fun observeEnergyScore(): Flow<EnergyScore> =
        playStatsDao.genreHistogram().map { rows ->
            DailyScoreCalculator.calculate(histogram = rows.map { it.toModel() }, skipRate = 0f)
        }

    override fun evaluateBored(
        skipsInRow: Int,
        idleMs: Long,
        sameTrackRepeats: Int,
        pausedMs: Long,
    ): BoredSignal = BoredDetector.evaluate(skipsInRow, idleMs, sameTrackRepeats, pausedMs)
}
