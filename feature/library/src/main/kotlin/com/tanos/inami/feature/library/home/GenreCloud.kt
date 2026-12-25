package com.tanos.inami.feature.library.home

import com.tanos.inami.model.Genre
import com.tanos.inami.model.GenrePlayCount
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round

data class GenreCloudTag(
    val stableId: String,
    val genreId: Long,
    val name: String,
    val visualScore: Float,
    val playCount: Int,
    val trackCount: Int,
)

/** Genres sized by plays alone. Genres nobody played stay out, however many songs the library has in them. */
fun buildHomeGenreCloudTags(
    genres: List<Genre>,
    histogram: List<GenrePlayCount>,
    externalGenres: List<GenrePlayCount> = emptyList(),
): List<GenreCloudTag> {
    val libraryKeys = genres.mapNotNullTo(HashSet()) { it.usableName()?.genreKey() }
    val external = externalGenres
        .filter { it.genre.usableName()?.genreKey()?.let { key -> key !in libraryKeys } == true }
        .map { Genre(id = externalGenreId(it.genre), name = it.genre, trackCount = 0) }
    val genresByName = (genres + external)
        .asSequence()
        .mapNotNull { genre -> genre.usableName()?.let { name -> genre to name } }
        .groupBy { (_, name) -> name.genreKey() }
        .mapValues { (_, matches) ->
            matches.maxWith(compareBy<Pair<Genre, String>> { it.first.trackCount }.thenBy { -it.first.id })
        }

    val playsByName = histogram
        .asSequence()
        .mapNotNull { count -> count.genre.usableName()?.let { it.genreKey() to count.playCount.coerceAtLeast(0) } }
        .groupingBy(Pair<String, Int>::first)
        .fold(0) { total, entry -> total + entry.second }

    val weighted = genresByName.values
        .map { (genre, name) ->
            WeightedGenre(
                genre = genre,
                name = name,
                playCount = playsByName[name.genreKey()] ?: 0,
            )
        }
        .filter { it.playCount > 0 }
        .sortedWith(
            compareByDescending<WeightedGenre> { it.playCount }
                .thenBy { it.name.lowercase() }
                .thenBy { it.genre.id },
        )

    if (weighted.isEmpty()) return emptyList()

    val compressed = weighted.map { ln(1.0 + it.playCount) }
    val minCompressed = compressed.min()
    val maxCompressed = compressed.max()
    val lastRank = (weighted.lastIndex).coerceAtLeast(1)

    return weighted.mapIndexed { rank, item ->
        val normalized = if (maxCompressed == minCompressed) {
            0.5
        } else {
            ((compressed[rank] - minCompressed) / (maxCompressed - minCompressed)).coerceIn(0.0, 1.0)
        }
        val rankScore = 1.0 - rank.toDouble() / lastRank
        val visualScore = quantize(normalized * 0.75 + rankScore * 0.25)
        GenreCloudTag(
            stableId = if (item.genre.id < 0) "lastfm:${item.name.genreKey()}" else item.genre.id.toString(),
            genreId = item.genre.id,
            name = item.name,
            visualScore = visualScore.toFloat(),
            playCount = item.playCount,
            trackCount = item.genre.trackCount,
        )
    }
}

/** Negative, stable ids mark genres that only exist on Last.fm; their detail page lists Last.fm's top tracks. */
fun externalGenreId(name: String): Long = -(name.trim().lowercase().hashCode().toLong() and 0x7fffffffL) - 1L

fun isExternalGenre(genreId: Long): Boolean = genreId < 0

fun visibleHomeGenreCount(totalGenres: Int, fontScale: Float = 1f): Int {
    if (totalGenres < MIN_TASTE_GENRES) return 0
    val base = when {
        totalGenres <= 18 -> totalGenres
        totalGenres <= 30 -> minOf(totalGenres, 22)
        totalGenres <= 50 -> minOf(totalGenres, 28)
        else -> 32
    }
    val accessibilityCap = when {
        fontScale >= 2f -> 14
        fontScale >= 1.6f -> 18
        fontScale >= 1.3f -> 24
        else -> 32
    }
    return minOf(base, accessibilityCap)
}

fun genreCloudFontRange(tagCount: Int, availableWidthDp: Int): ClosedFloatingPointRange<Float> {
    val base = when (tagCount) {
        in 0..10 -> 15f..42f
        in 11..18 -> 13f..38f
        in 19..26 -> 12f..34f
        in 27..36 -> 11f..30f
        else -> 11f..26f
    }
    val widthFactor = when {
        availableWidthDp < 340 -> 0.88f
        availableWidthDp >= 600 -> 1.15f
        else -> 1f
    }
    return max(11f, base.start * widthFactor)..(base.endInclusive * widthFactor)
}

fun genreCloudFontSizeSp(
    visualScore: Float,
    nameLength: Int,
    range: ClosedFloatingPointRange<Float>,
): Float {
    val score = visualScore.coerceIn(0f, 1f)
    val eased = score.pow(HIERARCHY_EXPONENT)
    val raw = range.start + (range.endInclusive - range.start) * eased
    val lengthFactor = when {
        nameLength <= 10 -> 1f
        nameLength <= 18 -> 0.92f
        nameLength <= 26 -> 0.82f
        else -> 0.72f
    }
    return (raw * lengthFactor).coerceIn(range.start, range.endInclusive)
}

fun genreCloudHeightDp(
    tagCount: Int,
    availableWidthDp: Int,
    landscape: Boolean,
    fontScale: Float,
): Int {
    val base = when (tagCount) {
        in 0..10 -> 160
        in 11..18 -> 200
        in 19..26 -> 240
        in 27..36 -> 280
        else -> 320
    }
    val widthAdjustment = when {
        availableWidthDp < 340 -> 20
        availableWidthDp >= 840 -> -40
        availableWidthDp >= 600 -> -20
        else -> 0
    }
    val orientationFactor = if (landscape) 0.78f else 1f
    val accessibilityFactor = when {
        fontScale >= 2f -> 1.3f
        fontScale >= 1.6f -> 1.22f
        fontScale >= 1.3f -> 1.12f
        else -> 1f
    }
    return ((base + widthAdjustment) * orientationFactor * accessibilityFactor).toInt().coerceIn(140, 420)
}

private data class WeightedGenre(
    val genre: Genre,
    val name: String,
    val playCount: Int,
)

private fun Genre.usableName(): String? = name.usableName()

private fun String.usableName(): String? {
    val normalized = trim().replace(WHITESPACE, " ")
    if (normalized.isEmpty() || normalized.genreKey() in INVALID_GENRES) return null
    return normalized
}

private fun String.genreKey(): String = lowercase()

private fun quantize(value: Double): Double = round(value.coerceIn(0.0, 1.0) / WEIGHT_QUANTUM) * WEIGHT_QUANTUM

internal const val MIN_TASTE_GENRES = 3
private val WHITESPACE = Regex("\\s+")
private val INVALID_GENRES = setOf("<unknown>", "unknown", "none", "n/a")
private const val WEIGHT_QUANTUM = 0.02
private const val HIERARCHY_EXPONENT = 1.8f
