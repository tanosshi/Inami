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
import kotlin.math.max
import kotlin.math.roundToInt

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
        val result = layoutGenreCloud(width, requestedHeight, sizes, gapPx, edgePx, constraints.maxHeight)
        val layoutHeight = max(requestedHeight, result.height)
            .coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(width, layoutHeight) {
            placeables.forEachIndexed { index, placeable ->
                val position = result.positions[index]
                placeable.placeRelative(position.x, position.y)
            }
        }
    }
}

private const val MINIMUM_GENRE_COUNT = 6
private val TAG_GAP = 5.dp
private val EDGE_PADDING = 10.dp
