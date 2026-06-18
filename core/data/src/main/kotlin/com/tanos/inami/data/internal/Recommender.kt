package com.tanos.inami.data.internal

import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.RecCandidate
import com.tanos.inami.model.TagWeight
import com.tanos.inami.model.Song
import java.time.LocalDate


internal object BoredDetector {
    fun evaluate(skipsInRow: Int, idleMs: Long, sameTrackRepeats: Int, pausedMs: Long): BoredSignal =
        when {
            skipsInRow >= 3 -> BoredSignal.CONSECUTIVE_SKIPS
            idleMs > 5 * 60_000 -> BoredSignal.LONG_IDLE
            sameTrackRepeats >= 4 -> BoredSignal.REPEAT_LOOP
            pausedMs > 3 * 60_000 -> BoredSignal.LONG_PAUSE
            else -> BoredSignal.NONE
        }
}

internal object TagCloudBuilder {
    fun build(histogram: List<GenrePlayCount>): List<TagWeight> {
        if (histogram.isEmpty()) return emptyList()
        val max = histogram.maxOf { it.playCount }.coerceAtLeast(1)
        return histogram.map {
            TagWeight(
                tag = it.genre,
                playCount = it.playCount,
                weight = (it.playCount.toFloat() / max).coerceIn(0f, 1f),
            )
        }
    }
}

internal object GenreRecommender {
    fun rank(
        candidates: List<Song>,
        topGenres: List<String>,
        coPlayedArtists: Set<String>,
        playCountByTrack: Map<Long, Int>,
        limit: Int,
    ): List<RecCandidate> {
        if (candidates.isEmpty() || topGenres.isEmpty()) return emptyList()
        val topGenreSet = topGenres.map { it.lowercase() }.toSet()
        val coPlayedArtistSet = coPlayedArtists.mapTo(hashSetOf()) { it.lowercase() }
        val maxPlayCount = (playCountByTrack.values.maxOrNull() ?: 0).coerceAtLeast(1)

        return candidates
            .asSequence()
            .map { song ->
                val songGenres = song.genres.map { it.lowercase() }.toSet()
                val overlap = songGenres.intersect(topGenreSet).size
                val isCoPlayedArtist = song.artist.lowercase() in coPlayedArtistSet
                if (overlap == 0 && !isCoPlayedArtist) {
                    return@map null
                }
                val genreScore = if (topGenreSet.isEmpty()) 0f else overlap.toFloat() / topGenreSet.size
                val coPlayScore = if (isCoPlayedArtist) 0.3f else 0f
                val recencyScore = (playCountByTrack[song.id] ?: 0).toFloat() / maxPlayCount * 0.2f
                val score = (genreScore * 0.5f + coPlayScore + recencyScore).coerceIn(0f, 1f)
                RecCandidate(
                    trackId = song.id,
                    title = song.title,
                    artist = song.artist,
                    artworkUri = song.artworkUri,
                    genres = song.genres,
                    score = score,
                    reason = buildReason(overlap, topGenres, coPlayScore > 0f),
                )
            }
            .filterNotNull()
            .sortedByDescending { it.score }
            .take(limit)
            .toList()
    }

    private fun buildReason(overlap: Int, topGenres: List<String>, coPlayed: Boolean): String = when {
        overlap > 0 -> "Because you play a lot of ${topGenres.first()}"
        coPlayed -> "Because you play this artist a lot"
        else -> "Picked from your library"
    }
}

internal object DailyScoreCalculator {
    private val ENERGY_WEIGHTS = mapOf(
        "metal" to 95, "punk" to 92, "rock" to 80, "electronic" to 85, "dance" to 88,
        "hip hop" to 78, "rap" to 78, "pop" to 65, "indie" to 55, "jazz" to 45,
        "classical" to 25, "ambient" to 15, "acoustic" to 35, "folk" to 40, "r&b" to 60,
    )

    fun calculate(
        histogram: List<GenrePlayCount>,
        skipRate: Float,
        localDate: String = LocalDate.now().toString(),
    ): EnergyScore {
        if (histogram.isEmpty()) {
            return EnergyScore(localDate = localDate, energy = 0, mainstream = 0, topGenres = emptyList())
        }
        val totalPlays = histogram.sumOf { it.playCount }.coerceAtLeast(1)
        val weightedEnergy = histogram.sumOf { bucket ->
            val w = ENERGY_WEIGHTS[bucket.genre.lowercase()] ?: 50
            w.toLong() * bucket.playCount
        }.toDouble() / totalPlays
        val energy = (weightedEnergy * (1.0 - skipRate.coerceIn(0f, 1f) * 0.4)).toInt().coerceIn(0, 100)

        val sorted = histogram.sortedByDescending { it.playCount }
        val topShare = sorted.take(3).sumOf { it.playCount }.toDouble() / totalPlays
        val mainstream = (topShare * 100).toInt().coerceIn(0, 100)

        return EnergyScore(
            localDate = localDate,
            energy = energy,
            mainstream = mainstream,
            topGenres = sorted.take(5).map { it.genre },
        )
    }
}
