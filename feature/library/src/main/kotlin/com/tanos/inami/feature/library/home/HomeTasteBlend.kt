package com.tanos.inami.feature.library.home

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.LastFmTasteArtist
import com.tanos.inami.model.LastFmTasteProfile
import com.tanos.inami.model.LastFmTasteTag
import com.tanos.inami.model.Song
import java.util.Locale
import java.util.SplittableRandom
import kotlin.math.ln
import kotlin.math.roundToInt

/** Last.fm listening mapped onto this library: only what can be opened or played here survives. */
internal data class LastFmLibraryMatch(
    val songWeights: Map<Long, Float> = emptyMap(),
    val artists: Map<Long, LastFmTasteArtist> = emptyMap(),
    val tags: List<LastFmTasteTag> = emptyList(),
    /** Still loading: nothing is known yet, which is not the same as Last.fm having nothing to add. */
    val pending: Boolean = false,
) {
    val isEmpty: Boolean get() = songWeights.isEmpty() && artists.isEmpty() && tags.isEmpty()
}

internal fun libraryArtistIndex(artists: List<Artist>): Map<String, Long> {
    val index = HashMap<String, Artist>(artists.size * 2)
    artists.forEach { artist ->
        listOf(artist.name, TrackMatching.scrobbleArtist(artist.name)).forEach { name ->
            val key = name.matchKey()
            if (key.isNotEmpty()) index.merge(key, artist) { old, new -> if (new.trackCount > old.trackCount) new else old }
        }
    }
    return index.mapValues { it.value.id }
}

internal suspend fun matchTasteToLibrary(
    taste: LastFmTasteProfile,
    artistIndex: Map<String, Long>,
    tracksOf: suspend (Long) -> List<Song>,
): LastFmLibraryMatch {
    fun artistId(name: String): Long? =
        artistIndex[name.matchKey()] ?: artistIndex[TrackMatching.scrobbleArtist(name).matchKey()]

    val artists = LinkedHashMap<Long, LastFmTasteArtist>()
    taste.artists.forEach { artist -> artistId(artist.name)?.let { id -> artists.putIfAbsent(id, artist) } }

    val songWeights = HashMap<Long, Float>()
    taste.tracks.take(MAX_MATCHED_TRACKS)
        .groupBy { artistId(it.artist) }
        .forEach { (id, tracks) ->
            if (id == null) return@forEach
            val candidates = tracksOf(id)
            if (candidates.isEmpty()) return@forEach
            tracks.forEach { track ->
                TrackMatching.best(
                    targetTitle = track.title,
                    targetArtist = track.artist,
                    targetDurationMs = 0L,
                    candidates = candidates,
                    title = Song::title,
                    artist = Song::artist,
                    durationMs = Song::durationMs,
                    minimum = TRACK_MATCH_MINIMUM,
                )?.let { song -> songWeights.merge(song.id, track.weight, ::maxOf) }
            }
        }
    return LastFmLibraryMatch(songWeights = songWeights, artists = artists, tags = taste.tags)
}

/** Local ranks and Last.fm weights share the score evenly; an item both agree on rises to the top. */
internal fun blendRankedSongs(localRanked: List<Long>, lastFmWeights: Map<Long, Float>): List<Long> {
    if (lastFmWeights.isEmpty()) return localRanked
    val scores = LinkedHashMap<Long, Float>()
    val size = localRanked.size.coerceAtLeast(1)
    localRanked.forEachIndexed { rank, id -> scores[id] = LOCAL_SHARE * (1f - rank.toFloat() / size) }
    lastFmWeights.entries.sortedByDescending { it.value }.forEach { (id, weight) ->
        scores.merge(id, LAST_FM_SHARE * weight, Float::plus)
    }
    return scores.entries.sortedByDescending { it.value }.map { it.key }
}

/**
 * Ranking weights for favourite songs. A favourite already in [ranked] is always lifted; the rest only count as
 * far as the range looks past recent listening ([recency] below 1), and at most [limit] of them, picked in a
 * daily rotation from [daySeed] so a long favourites list doesn't show the same handful every time.
 */
internal fun favouriteWeights(favourites: Set<Long>, ranked: List<Long>, recency: Float, daySeed: Long, limit: Int): Map<Long, Float> {
    if (favourites.isEmpty()) return emptyMap()
    val longTerm = 1f - recency
    val rankedIds = ranked.toHashSet()
    val weights = HashMap<Long, Float>()
    favourites.forEach { id -> if (id in rankedIds) weights[id] = FAVOURITE_RANKED_BONUS + FAVOURITE_LIFT * longTerm }
    if (longTerm <= 0f || limit <= 0) return weights
    favourites.asSequence()
        .filter { it !in rankedIds }
        .sortedBy { dailyOrder(it, daySeed) }
        .take(limit)
        .forEachIndexed { index, id -> weights[id] = FAVOURITE_LIFT * longTerm * (1f - FAVOURITE_ROTATION_FALLOFF * index / limit) }
    return weights
}

private fun dailyOrder(id: Long, daySeed: Long): Long {
    val mixed = (id xor daySeed) * -7046029254386353131L
    return mixed xor (mixed ushr 32)
}

/**
 * Draws a new order instead of repeating a fixed ranking: each song's chance follows its place in [ids], its taste
 * weight and how often it is usually played at this hour ([affinity], 0..1). A different [seed] reshuffles, so two
 * sections built from the same plays never list the same songs in the same order.
 */
internal fun weightedRandomOrder(
    ids: List<Long>,
    tasteWeights: Map<Long, Float>,
    affinity: Map<Long, Float>,
    seed: Long,
    limit: Int,
): List<Long> {
    if (ids.size <= 1) return ids.take(limit)
    val random = SplittableRandom(seed)
    val size = ids.size.toFloat()
    return ids.withIndex()
        .map { (rank, id) ->
            val base = RANK_FLOOR + (1f - rank / size)
            val taste = (tasteWeights[id] ?: 0f).coerceIn(0f, 1f)
            val habit = (affinity[id] ?: 0f).coerceIn(0f, 1f)
            val weight = base * (1f + TASTE_LIFT * taste) * (1f + AFFINITY_LIFT * habit)
            // Exponential race: -ln(u)/weight draws songs in proportion to their weight, which keeps favourites and
            // "usually played now" near the front without freezing their order.
            id to -ln(random.nextDouble(MIN_DRAW, 1.0)) / weight
        }
        .sortedBy { it.second }
        .take(limit)
        .map { it.first }
}

private const val RANK_FLOOR = 0.25f
private const val TASTE_LIFT = 1f
private const val AFFINITY_LIFT = 4f
private const val MIN_DRAW = 1e-6
private const val MIN_HABIT_COVERAGE = 0.15f
private const val FULL_HABIT_COVERAGE = 0.5f

/**
 * Habit weights for a candidate pool, scaled so the strongest song is 1 and faded by how much of the pool the current
 * hour actually covers. A few plays are not a habit: below [MIN_HABIT_COVERAGE] the feature steps aside and Home
 * ranks exactly as it does without it.
 */
internal fun habitAffinityWeights(scores: Map<Long, Double>, poolSize: Int): Map<Long, Float> {
    if (poolSize <= 0 || scores.isEmpty()) return emptyMap()
    val strongest = scores.values.maxOrNull()?.takeIf { it > 0.0 } ?: return emptyMap()
    val coverage = scores.size / poolSize.toFloat()
    val confidence = ((coverage - MIN_HABIT_COVERAGE) / (FULL_HABIT_COVERAGE - MIN_HABIT_COVERAGE)).coerceIn(0f, 1f)
    if (confidence <= 0f) return emptyMap()
    return scores.mapValues { (_, score) -> (score / strongest).toFloat().coerceIn(0f, 1f) * confidence }
}

/**
 * Artists ranked by plays. Scrobbles usually include this device's plays, so the larger of the two counts is the
 * artist's real total; the biggest listener count always comes first, whichever source it came from.
 */
internal fun blendArtistPlays(
    localPlays: Map<Long, Int>,
    lastFm: Map<Long, LastFmTasteArtist>,
    limit: Int,
): List<Pair<Long, Int>> = (localPlays.keys + lastFm.keys)
    .map { id ->
        val plays = maxOf((localPlays[id] ?: 0).toLong(), lastFm[id]?.plays ?: 0L)
        id to plays.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
    .sortedWith(compareByDescending<Pair<Long, Int>> { it.second }.thenByDescending { lastFm[it.first]?.weight ?: 0f })
    .take(limit)

internal data class LastFmGenreWeights(
    /** Plays credited to genres already in the library, by their library name. */
    val library: List<GenrePlayCount> = emptyList(),
    /** Last.fm genres with no library match; shown in the cloud and opened as Last.fm genres. */
    val external: List<GenrePlayCount> = emptyList(),
)

/** Last.fm tags scaled so the strongest weighs as much as the strongest local signal. */
internal fun lastFmGenrePlays(
    tags: List<LastFmTasteTag>,
    genres: List<Genre>,
    localPlays: List<GenrePlayCount>,
): LastFmGenreWeights {
    if (tags.isEmpty()) return LastFmGenreWeights()
    val genreByKey = HashMap<String, Genre>(genres.size)
    genres.forEach { genre ->
        val key = genre.name.matchKey()
        if (key.isNotEmpty()) genreByKey.merge(key, genre) { old, new -> if (new.trackCount > old.trackCount) new else old }
    }
    val scale = maxOf(
        localPlays.maxOfOrNull { it.playCount } ?: 0,
        genres.maxOfOrNull { it.trackCount } ?: 0,
        MIN_EXTERNAL_SCALE,
    )
    val library = ArrayList<GenrePlayCount>()
    val external = ArrayList<GenrePlayCount>()
    tags.forEach { tag ->
        val plays = (tag.weight * scale).roundToInt()
        if (plays <= 0) return@forEach
        // Tags that are not genres ("Music", "yyyy") never reach the cloud; spellings merge like library genres.
        val canonical = com.tanos.inami.model.GenreRules.canonical(tag.name) ?: return@forEach
        val genre = genreByKey[canonical.matchKey()]
        if (genre != null) {
            library += GenrePlayCount(genre.name, plays)
        } else if (external.size < MAX_EXTERNAL_GENRES) {
            external += GenrePlayCount(if (canonical == tag.name.trim()) canonical.toGenreTitle() else canonical, plays)
        }
    }
    return LastFmGenreWeights(library, external)
}

private fun String.toGenreTitle(): String = trim().split(' ').joinToString(" ") { word ->
    word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
}

private fun String.matchKey(): String = lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

private const val LOCAL_SHARE = 0.5f
private const val LAST_FM_SHARE = 0.5f
private const val FAVOURITE_LIFT = 0.8f
private const val FAVOURITE_RANKED_BONUS = 0.2f
private const val FAVOURITE_ROTATION_FALLOFF = 0.5f
private const val MAX_MATCHED_TRACKS = 50
private const val TRACK_MATCH_MINIMUM = 0.7f
private const val MAX_EXTERNAL_GENRES = 16
private const val MIN_EXTERNAL_SCALE = 20
