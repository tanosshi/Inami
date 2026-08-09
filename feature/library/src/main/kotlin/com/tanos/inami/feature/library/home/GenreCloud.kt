package com.tanos.inami.feature.library.home

import com.tanos.inami.model.Genre
import com.tanos.inami.model.GenrePlayCount
import java.util.Locale
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.round

data class GenreCloudTag(
    val stableId: String,
    val genreId: Long,
    val name: String,
    val visualScore: Float,
    val playCount: Int,
    val trackCount: Int,
)

internal fun buildHomeGenreCloudTags(
    genres: List<Genre>,
    histogram: List<GenrePlayCount>,
): List<GenreCloudTag> {
    val genresByName = genres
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
        .sortedWith(
            compareByDescending<WeightedGenre> { max(it.playCount, it.genre.trackCount) }
                .thenBy { it.name.lowercase(Locale.ROOT) }
                .thenBy { it.genre.id },
        )

    if (weighted.isEmpty()) return emptyList()

    val compressed = weighted.map { ln(1.0 + max(it.playCount, it.genre.trackCount).toDouble()) }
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
            stableId = item.genre.id.toString(),
            genreId = item.genre.id,
            name = item.name,
            visualScore = visualScore.toFloat(),
            playCount = item.playCount,
            trackCount = item.genre.trackCount,
        )
    }
}

internal fun visibleHomeGenreCount(totalGenres: Int, fontScale: Float = 1f): Int {
    if (totalGenres <= 6) return 0
    val base = when {
        totalGenres <= 18 -> totalGenres
        totalGenres <= 30 -> minOf(totalGenres, 26)
        totalGenres <= 50 -> minOf(totalGenres, 36)
        else -> 42
    }
    val accessibilityCap = when {
        fontScale >= 2f -> 14
        fontScale >= 1.6f -> 20
        fontScale >= 1.3f -> 30
        else -> 42
    }
    return minOf(base, accessibilityCap)
}

internal fun genreCloudFontRange(tagCount: Int, availableWidthDp: Int): ClosedFloatingPointRange<Float> {
    val base = when (tagCount) {
        in 7..10 -> 18f..44f
        in 11..18 -> 15f..38f
        in 19..26 -> 13f..32f
        in 27..36 -> 12f..28f
        else -> 11f..25f
    }
    val widthFactor = when {
        availableWidthDp < 340 -> 0.88f
        availableWidthDp >= 600 -> 1.08f
        else -> 1f
    }
    return max(11f, base.start * widthFactor)..(base.endInclusive * widthFactor)
}

internal fun genreCloudFontSizeSp(
    visualScore: Float,
    nameLength: Int,
    range: ClosedFloatingPointRange<Float>,
): Float {
    val score = visualScore.coerceIn(0f, 1f)
    val eased = score * score * (3f - 2f * score)
    val raw = range.start + (range.endInclusive - range.start) * eased
    val lengthFactor = when (nameLength) {
        in 0..10 -> 1f
        in 11..18 -> 0.92f
        in 19..26 -> 0.82f
        else -> 0.72f
    }
    return (raw * lengthFactor).coerceIn(range.start, range.endInclusive)
}

internal fun genreCloudHeightDp(
    tagCount: Int,
    availableWidthDp: Int,
    landscape: Boolean,
    fontScale: Float,
): Int {
    val base = when (tagCount) {
        in 7..10 -> 200
        in 11..18 -> 260
        in 19..26 -> 320
        in 27..36 -> 390
        else -> 440
    }
    val widthAdjustment = when {
        availableWidthDp < 340 -> 36
        availableWidthDp >= 840 -> -60
        availableWidthDp >= 600 -> -36
        else -> 0
    }
    val orientationFactor = if (landscape) 0.78f else 1f
    val accessibilityFactor = when {
        fontScale >= 2f -> 1.3f
        fontScale >= 1.6f -> 1.22f
        fontScale >= 1.3f -> 1.12f
        else -> 1f
    }
    return ((base + widthAdjustment) * orientationFactor * accessibilityFactor).toInt().coerceIn(170, 500)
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

private fun String.genreKey(): String = lowercase(Locale.ROOT)

private fun quantize(value: Double): Double = round(value.coerceIn(0.0, 1.0) / WEIGHT_QUANTUM) * WEIGHT_QUANTUM

private val WHITESPACE = Regex("\\s+")
private val INVALID_GENRES = setOf("<unknown>", "unknown", "none", "n/a")
private const val WEIGHT_QUANTUM = 0.02
