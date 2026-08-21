package com.tanos.inami.feature.library.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

private data class SharedGenreCloudTag(
    val genre: SharedHomeGenre,
    val visualScore: Float,
)

@Composable
internal fun SharedHomeGenreCloudSection(
    genres: List<SharedHomeGenre>,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (genres.size <= MINIMUM_GENRE_COUNT) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val widthDp = maxWidth.value.roundToInt()
        val visibleCount = visibleHomeGenreCount(genres.size, density.fontScale)
        val tags = remember(genres, visibleCount) { weightedGenreTags(genres).take(visibleCount) }
        val fontRange = genreCloudFontRange(visibleCount, widthDp)
        val cloudHeight = genreCloudHeightDp(visibleCount, widthDp, widthDp >= 600, density.fontScale)
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Your genres", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Based on your library and listening",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onOpenGenres) { Text("See all") }
            }
            AdaptiveSharedGenreCloud(
                tags = tags,
                fontRange = fontRange,
                onGenreClick = onGenreClick,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .heightIn(min = cloudHeight.dp),
            )
        }
    }
}

@Composable
private fun AdaptiveSharedGenreCloud(
    tags: List<SharedGenreCloudTag>,
    fontRange: ClosedFloatingPointRange<Float>,
    onGenreClick: (Long, String) -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { TAG_GAP.roundToPx() }
    val edgePx = with(density) { EDGE_PADDING.roundToPx() }
    Layout(
        modifier = modifier,
        content = {
            tags.forEach { tag ->
                key(tag.genre.id) {
                    val fontSize = genreCloudFontSizeSp(tag.visualScore, tag.genre.name.length, fontRange)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = "Open ${tag.genre.name} genre" }
                            .clickable(role = Role.Button) { onGenreClick(tag.genre.id, tag.genre.name) }
                            .padding(horizontal = 3.dp),
                    ) {
                        Text(
                            text = tag.genre.name,
                            color = lerp(
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                MaterialTheme.colorScheme.primary,
                                tag.visualScore.coerceIn(0f, 1f),
                            ),
                            fontSize = fontSize.sp,
                            fontWeight = if (tag.visualScore >= 0.72f) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val childConstraints = Constraints(maxWidth = (width - edgePx * 2).coerceAtLeast(0))
        val placeables = measurables.map { it.measure(childConstraints) }
        val sizes = placeables.map { SharedCloudTagSize(it.width, it.height) }
        val requestedHeight = constraints.minHeight.coerceAtLeast(edgePx * 2)
        val packed = packGenreCloud(width, requestedHeight, sizes, gapPx, edgePx)
        val result = if (packed.size == sizes.size) SharedCloudLayoutResult(packed, requestedHeight)
        else packGenreRows(width, sizes, gapPx, edgePx)
        val layoutHeight = max(requestedHeight, result.height).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, layoutHeight) {
            placeables.forEachIndexed { index, placeable ->
                result.positions[index].let { placeable.placeRelative(it.x, it.y) }
            }
        }
    }
}

internal data class SharedCloudTagSize(val width: Int, val height: Int)
internal data class SharedCloudTagPosition(val x: Int, val y: Int)
internal data class SharedCloudLayoutResult(val positions: List<SharedCloudTagPosition>, val height: Int)

internal fun packGenreCloud(
    width: Int,
    height: Int,
    sizes: List<SharedCloudTagSize>,
    gap: Int,
    edge: Int,
    maxCandidates: Int = 900,
): List<SharedCloudTagPosition> {
    if (width <= edge * 2 || height <= edge * 2) return emptyList()
    val positions = ArrayList<SharedCloudTagPosition>(sizes.size)
    val rectangles = ArrayList<SharedCloudRect>(sizes.size)
    val centerX = width / 2f
    val centerY = height / 2f
    sizes.forEach { size ->
        var accepted: SharedCloudRect? = null
        for (candidate in 0 until maxCandidates) {
            val angle = candidate * SPIRAL_ANGLE_STEP
            val radius = candidate * SPIRAL_RADIUS_STEP
            val left = (centerX + radius * cos(angle) - size.width / 2f).roundToInt()
            val top = (centerY + radius * sin(angle) - size.height / 2f).roundToInt()
            val rectangle = SharedCloudRect(left, top, left + size.width, top + size.height)
            if (rectangle.left < edge || rectangle.top < edge || rectangle.right > width - edge || rectangle.bottom > height - edge) continue
            if (rectangles.none { it.overlaps(rectangle, gap) }) {
                accepted = rectangle
                break
            }
        }
        if (accepted == null) return positions
        rectangles += accepted
        positions += SharedCloudTagPosition(accepted.left, accepted.top)
    }
    return positions
}

internal fun packGenreRows(width: Int, sizes: List<SharedCloudTagSize>, gap: Int, edge: Int): SharedCloudLayoutResult {
    val rows = mutableListOf<MutableList<Int>>()
    val rowWidths = mutableListOf<Int>()
    val rowHeights = mutableListOf<Int>()
    val availableWidth = (width - edge * 2).coerceAtLeast(1)
    sizes.forEachIndexed { index, size ->
        val row = rows.lastOrNull()
        val currentWidth = rowWidths.lastOrNull() ?: 0
        val addedWidth = if (row.isNullOrEmpty()) size.width else gap + size.width
        if (row == null || currentWidth + addedWidth > availableWidth) {
            rows += mutableListOf(index)
            rowWidths += size.width
            rowHeights += size.height
        } else {
            row += index
            rowWidths[rows.lastIndex] += addedWidth
            rowHeights[rows.lastIndex] = max(rowHeights.last(), size.height)
        }
    }
    val positions = MutableList(sizes.size) { SharedCloudTagPosition(0, 0) }
    var y = edge
    rows.forEachIndexed { rowIndex, indices ->
        var x = ((width - rowWidths[rowIndex]) / 2).coerceAtLeast(edge)
        indices.forEach { itemIndex ->
            val size = sizes[itemIndex]
            positions[itemIndex] = SharedCloudTagPosition(x, y + (rowHeights[rowIndex] - size.height) / 2)
            x += size.width + gap
        }
        y += rowHeights[rowIndex] + gap
    }
    return SharedCloudLayoutResult(positions, (y - gap + edge).coerceAtLeast(edge * 2))
}

private fun weightedGenreTags(genres: List<SharedHomeGenre>): List<SharedGenreCloudTag> {
    val weighted = genres
        .filter { it.name.isNotBlank() && it.name.trim().lowercase() !in INVALID_GENRES }
        .sortedWith(compareByDescending<SharedHomeGenre> { max(it.playCount, it.trackCount) }.thenBy { it.name.lowercase() })
    if (weighted.isEmpty()) return emptyList()
    val compressed = weighted.map { ln(1.0 + max(it.playCount, it.trackCount).toDouble()) }
    val minimum = compressed.min()
    val maximum = compressed.max()
    val lastRank = weighted.lastIndex.coerceAtLeast(1)
    return weighted.mapIndexed { rank, genre ->
        val normalized = if (maximum == minimum) 0.5 else ((compressed[rank] - minimum) / (maximum - minimum)).coerceIn(0.0, 1.0)
        val rankScore = 1.0 - rank.toDouble() / lastRank
        SharedGenreCloudTag(genre, (round((normalized * 0.75 + rankScore * 0.25) / 0.02) * 0.02).toFloat())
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
    val cap = when {
        fontScale >= 2f -> 14
        fontScale >= 1.6f -> 20
        fontScale >= 1.3f -> 30
        else -> 42
    }
    return minOf(base, cap)
}

internal fun genreCloudFontRange(count: Int, widthDp: Int): ClosedFloatingPointRange<Float> {
    val base = when (count) {
        in 7..10 -> 18f..44f
        in 11..18 -> 15f..38f
        in 19..26 -> 13f..32f
        in 27..36 -> 12f..28f
        else -> 11f..25f
    }
    val widthFactor = when {
        widthDp < 340 -> 0.88f
        widthDp >= 600 -> 1.08f
        else -> 1f
    }
    return max(11f, base.start * widthFactor)..(base.endInclusive * widthFactor)
}

internal fun genreCloudFontSizeSp(score: Float, nameLength: Int, range: ClosedFloatingPointRange<Float>): Float {
    val value = score.coerceIn(0f, 1f)
    val eased = value * value * (3f - 2f * value)
    val lengthFactor = when (nameLength) {
        in 0..10 -> 1f
        in 11..18 -> 0.92f
        in 19..26 -> 0.82f
        else -> 0.72f
    }
    return ((range.start + (range.endInclusive - range.start) * eased) * lengthFactor).coerceIn(range.start, range.endInclusive)
}

internal fun genreCloudHeightDp(count: Int, widthDp: Int, landscape: Boolean, fontScale: Float): Int {
    val base = when (count) {
        in 7..10 -> 200
        in 11..18 -> 260
        in 19..26 -> 320
        in 27..36 -> 390
        else -> 440
    }
    val widthAdjustment = when {
        widthDp < 340 -> 36
        widthDp >= 840 -> -60
        widthDp >= 600 -> -36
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

private data class SharedCloudRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun overlaps(other: SharedCloudRect, gap: Int): Boolean =
        left < other.right + gap && right + gap > other.left && top < other.bottom + gap && bottom + gap > other.top
}

private const val MINIMUM_GENRE_COUNT = 6
private const val SPIRAL_ANGLE_STEP = 0.43f
private const val SPIRAL_RADIUS_STEP = 0.72f
private val TAG_GAP = 5.dp
private val EDGE_PADDING = 10.dp
private val INVALID_GENRES = setOf("<unknown>", "unknown", "none", "n/a")
