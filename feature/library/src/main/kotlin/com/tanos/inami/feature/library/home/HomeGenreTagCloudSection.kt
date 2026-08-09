package com.tanos.inami.feature.library.home

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.weight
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.feature.library.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun HomeGenreTagCloudSection(
    tags: List<GenreCloudTag>,
    onGenreClick: (GenreCloudTag) -> Unit,
    onSeeAllClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tags.size <= MINIMUM_GENRE_COUNT) return

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val configuration = LocalConfiguration.current
        val availableWidthDp = maxWidth.value.roundToInt()
        val visibleCount = visibleHomeGenreCount(tags.size, density.fontScale)
        val visibleTags = remember(tags, visibleCount) { tags.take(visibleCount) }
        val fontRange = genreCloudFontRange(visibleCount, availableWidthDp)
        val cloudHeight = genreCloudHeightDp(
            tagCount = visibleCount,
            availableWidthDp = availableWidthDp,
            landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            fontScale = density.fontScale,
        )

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_your_genres),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = stringResource(R.string.home_your_genres_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onSeeAllClick) {
                    Text(stringResource(R.string.see_all_genres))
                }
            }

            AdaptiveGenreTagCloud(
                tags = visibleTags,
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
private fun AdaptiveGenreTagCloud(
    tags: List<GenreCloudTag>,
    fontRange: ClosedFloatingPointRange<Float>,
    onGenreClick: (GenreCloudTag) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { TAG_GAP.roundToPx() }
    val edgePx = with(density) { EDGE_PADDING.roundToPx() }

    Layout(
        modifier = modifier,
        content = {
            tags.forEach { tag ->
                key(tag.stableId) {
                    val description = stringResource(R.string.genre_tag_content_description, tag.name)
                    val fontSize = genreCloudFontSizeSp(tag.visualScore, tag.name.length, fontRange)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = description }
                            .clickable(role = Role.Button) { onGenreClick(tag) }
                            .padding(horizontal = 3.dp),
                    ) {
                        Text(
                            text = tag.name,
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
        val sizes = placeables.map { CloudTagSize(it.width, it.height) }
        val requestedHeight = constraints.minHeight.coerceAtLeast(edgePx * 2)
        val packed = packGenreCloud(width, requestedHeight, sizes, gapPx, edgePx)
        val result = if (packed.size == sizes.size) {
            CloudLayoutResult(packed, requestedHeight)
        } else {
            packGenreRows(width, sizes, gapPx, edgePx)
        }
        val layoutHeight = constraints.constrainHeight(max(requestedHeight, result.height))

        layout(width, layoutHeight) {
            placeables.forEachIndexed { index, placeable ->
                val position = result.positions[index]
                placeable.placeRelative(position.x, position.y)
            }
        }
    }
}

internal data class CloudTagSize(val width: Int, val height: Int)
internal data class CloudTagPosition(val x: Int, val y: Int)
internal data class CloudLayoutResult(val positions: List<CloudTagPosition>, val height: Int)

internal fun packGenreCloud(
    width: Int,
    height: Int,
    sizes: List<CloudTagSize>,
    gap: Int,
    edge: Int,
    maxCandidates: Int = 900,
): List<CloudTagPosition> {
    if (width <= edge * 2 || height <= edge * 2) return emptyList()
    val positions = ArrayList<CloudTagPosition>(sizes.size)
    val rectangles = ArrayList<CloudRect>(sizes.size)
    val centerX = width / 2f
    val centerY = height / 2f

    sizes.forEach { size ->
        var accepted: CloudRect? = null
        for (candidate in 0 until maxCandidates) {
            val angle = candidate * SPIRAL_ANGLE_STEP
            val radius = candidate * SPIRAL_RADIUS_STEP
            val left = (centerX + radius * cos(angle) - size.width / 2f).roundToInt()
            val top = (centerY + radius * sin(angle) - size.height / 2f).roundToInt()
            val rectangle = CloudRect(left, top, left + size.width, top + size.height)
            if (rectangle.left < edge || rectangle.top < edge ||
                rectangle.right > width - edge || rectangle.bottom > height - edge
            ) continue
            if (rectangles.none { it.overlaps(rectangle, gap) }) {
                accepted = rectangle
                break
            }
        }
        if (accepted == null) return positions
        rectangles += accepted
        positions += CloudTagPosition(accepted.left, accepted.top)
    }
    return positions
}

internal fun packGenreRows(
    width: Int,
    sizes: List<CloudTagSize>,
    gap: Int,
    edge: Int,
): CloudLayoutResult {
    val rows = mutableListOf<MutableList<Int>>()
    val rowWidths = mutableListOf<Int>()
    val rowHeights = mutableListOf<Int>()
    val availableWidth = (width - edge * 2).coerceAtLeast(1)

    sizes.forEachIndexed { index, size ->
        val current = rows.lastOrNull()
        val currentWidth = rowWidths.lastOrNull() ?: 0
        val addedWidth = if (current.isNullOrEmpty()) size.width else gap + size.width
        if (current == null || currentWidth + addedWidth > availableWidth) {
            rows += mutableListOf(index)
            rowWidths += size.width
            rowHeights += size.height
        } else {
            current += index
            rowWidths[rows.lastIndex] += addedWidth
            rowHeights[rows.lastIndex] = max(rowHeights.last(), size.height)
        }
    }

    val positions = MutableList(sizes.size) { CloudTagPosition(0, 0) }
    var y = edge
    rows.forEachIndexed { rowIndex, indices ->
        var x = ((width - rowWidths[rowIndex]) / 2).coerceAtLeast(edge)
        indices.forEach { itemIndex ->
            val size = sizes[itemIndex]
            positions[itemIndex] = CloudTagPosition(x, y + (rowHeights[rowIndex] - size.height) / 2)
            x += size.width + gap
        }
        y += rowHeights[rowIndex] + gap
    }
    return CloudLayoutResult(positions, (y - gap + edge).coerceAtLeast(edge * 2))
}

private data class CloudRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun overlaps(other: CloudRect, gap: Int): Boolean =
        left < other.right + gap && right + gap > other.left &&
            top < other.bottom + gap && bottom + gap > other.top
}

private const val MINIMUM_GENRE_COUNT = 6
private const val SPIRAL_ANGLE_STEP = 0.43f
private const val SPIRAL_RADIUS_STEP = 0.72f
private val TAG_GAP = 5.dp
private val EDGE_PADDING = 10.dp
