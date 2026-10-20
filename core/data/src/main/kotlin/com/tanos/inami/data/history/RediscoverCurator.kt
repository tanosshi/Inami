package com.tanos.inami.data.history

import com.tanos.inami.data.RediscoveryPick
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

internal data class SongFacets(val artistKey: String?, val genres: Set<String>)

/** What the user plays lately, as each artist's and genre's share of their recent plays. */
internal class ListeningTaste private constructor(
    private val artistShares: Map<String, Double>,
    private val genreShares: Map<String, Double>,
) {
    val isEmpty: Boolean get() = artistShares.isEmpty() && genreShares.isEmpty()
    private val topArtist = artistShares.values.maxOrNull() ?: 0.0
    private val topGenre = genreShares.values.maxOrNull() ?: 0.0

    /**
     * 0 when nothing like this song is played lately, 1 for the current favourite artist or genre. The square root
     * keeps a genre at a tenth of the favourite's plays well above zero, while one-off detours stay near it.
     */
    fun fit(facets: SongFacets?): Double {
        if (isEmpty) return NEUTRAL_FIT
        if (facets == null) return 0.0
        val artist = facets.artistKey?.let(artistShares::get)?.let { sqrt(it / topArtist) } ?: 0.0
        val genre = if (facets.genres.isEmpty() || topGenre <= 0.0) {
            0.0
        } else {
            facets.genres.sumOf { genre -> genreShares[genre]?.let { sqrt(it / topGenre) } ?: 0.0 } / facets.genres.size
        }
        return maxOf(artist, genre * GENRE_WEIGHT)
    }

    fun isOnTaste(facets: SongFacets?): Boolean = isEmpty || fit(facets) >= ON_TASTE_FIT

    companion object {
        const val NEUTRAL_FIT = 0.5
        const val ON_TASTE_FIT = 0.2
        private const val GENRE_WEIGHT = 0.9

        val Empty = ListeningTaste(emptyMap(), emptyMap())

        /** [songPlays] are recent plays of library songs; [otherArtistPlays] are scrobbles of songs not in it. */
        fun from(
            songPlays: Map<Long, Int>,
            facets: Map<Long, SongFacets>,
            otherArtistPlays: Map<String, Int>,
        ): ListeningTaste {
            val artists = HashMap<String, Double>(otherArtistPlays.size + songPlays.size)
            val genres = HashMap<String, Double>()
            otherArtistPlays.forEach { (artist, plays) -> artists.merge(artist, plays.toDouble(), Double::plus) }
            songPlays.forEach { (songId, plays) ->
                val songFacets = facets[songId] ?: return@forEach
                songFacets.artistKey?.let { artists.merge(it, plays.toDouble(), Double::plus) }
                songFacets.genres.forEach { genres.merge(it, plays.toDouble() / songFacets.genres.size, Double::plus) }
            }
            return ListeningTaste(artists.shares(), genres.shares())
        }

        private fun Map<String, Double>.shares(): Map<String, Double> {
            val total = values.sum()
            return if (total <= 0.0) emptyMap() else mapValues { it.value / total }
        }
    }
}

/**
 * Turns forgotten favourites into a row that fits what the user plays now: candidates are weighed by how well they
 * match the current taste, songs shown lately step aside, and a weighted draw keeps the row from repeating itself.
 */
internal object RediscoverCurator {
    private const val SECONDS_PER_DAY = 86_400L
    private const val FAVOURITE_WEIGHT = 0.55
    private const val TASTE_WEIGHT = 0.45
    private const val EXPOSURE_PENALTY = 0.45
    private const val EXPOSURE_DECAY_DAYS = 4.0
    private const val MIN_DRAW_WEIGHT = 0.02
    private const val POOL_FACTOR = 5
    private const val FIRST_DETOUR_SLOT = 3
    private const val DETOUR_SPACING = 4
    private const val FILL_ARTIST_SHARE = 8

    data class Scored(val pick: RediscoveryPick, val score: Double, val onTaste: Boolean, val artistKey: String?)

    fun score(
        candidates: Collection<RediscoveryPick>,
        taste: ListeningTaste,
        facets: Map<Long, SongFacets>,
    ): List<Scored> = candidates.map { pick ->
        val songFacets = facets[pick.songId]
        Scored(
            pick = pick,
            score = pick.score * FAVOURITE_WEIGHT + taste.fit(songFacets) * TASTE_WEIGHT,
            onTaste = taste.isOnTaste(songFacets),
            artistKey = songFacets?.artistKey,
        )
    }.sortedByDescending(Scored::score)

    /** Songs off the current taste may fill at most [detourShare] of the row, and never its first slots. */
    fun select(
        scored: List<Scored>,
        lastShown: Map<Long, Long>,
        nowEpochSec: Long,
        random: Random,
        limit: Int,
        detourShare: Double = 1.0 / 6.0,
    ): List<RediscoveryPick> {
        if (scored.isEmpty() || limit <= 0) return emptyList()
        val drawn = scored
            .map { it to (it.score - exposurePenalty(lastShown[it.pick.songId], nowEpochSec)) }
            .sortedByDescending { it.second }
            .take(limit * POOL_FACTOR)
            .map { (item, weight) -> item to random.nextDouble().pow(1.0 / weight.coerceAtLeast(MIN_DRAW_WEIGHT).pow(2)) }
            .sortedByDescending { it.second }
            .map { it.first }

        val maxDetours = if (drawn.all(Scored::onTaste) || drawn.none(Scored::onTaste)) limit else (limit * detourShare).toInt().coerceAtLeast(1)
        val onTaste = ArrayList<Scored>(limit)
        val detours = ArrayList<Scored>(maxDetours)
        val chosen = HashSet<Long>()
        val perArtist = HashMap<String, Int>()
        fun take(item: Scored, artistCap: Int, respectDetours: Boolean): Boolean {
            if (onTaste.size + detours.size >= limit || item.pick.songId in chosen) return false
            if (item.artistKey != null && (perArtist[item.artistKey] ?: 0) >= artistCap) return false
            if (!item.onTaste && respectDetours && detours.size >= maxDetours) return false
            if (item.onTaste) onTaste += item else detours += item
            chosen += item.pick.songId
            item.artistKey?.let { perArtist.merge(it, 1, Int::plus) }
            return true
        }
        drawn.forEach { take(it, artistCap = 1, respectDetours = true) }
        drawn.forEach { take(it, artistCap = 2, respectDetours = true) }
        // Too few songs fit the current taste: a fuller row of detours beats a near-empty one, but one artist
        // never fills it.
        drawn.forEach { take(it, artistCap = (limit / FILL_ARTIST_SHARE).coerceAtLeast(2), respectDetours = false) }

        val row = onTaste.mapTo(ArrayList(limit)) { it.pick }
        detours.forEachIndexed { index, detour ->
            row.add((FIRST_DETOUR_SLOT + index * DETOUR_SPACING).coerceAtMost(row.size), detour.pick)
        }
        return row
    }

    private fun exposurePenalty(shownAtSec: Long?, nowEpochSec: Long): Double {
        if (shownAtSec == null) return 0.0
        val days = (nowEpochSec - shownAtSec).coerceAtLeast(0L).toDouble() / SECONDS_PER_DAY
        return EXPOSURE_PENALTY * exp(-days / EXPOSURE_DECAY_DAYS)
    }
}
