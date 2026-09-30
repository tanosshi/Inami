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
import kotlin.math.max
import kotlin.math.roundToInt

private data class SharedGenreCloudTag(
    val genre: HomeDashboardGenre,
    val visualScore: Float,
)

@Composable
internal fun HomeDashboardGenreCloudSection(
    genres: List<HomeDashboardGenre>,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val weightedTags = remember(genres) { weightedGenreTags(genres) }
    if (weightedTags.size <= MINIMUM_GENRE_COUNT) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val widthDp = maxWidth.value.roundToInt()
        val visibleCount = visibleHomeGenreCount(weightedTags.size, density.fontScale)
        val tags = remember(weightedTags, visibleCount) { weightedTags.take(visibleCount) }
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
        val sizes = placeables.map { CloudTagSize(it.width, it.height) }
        val requestedHeight = constraints.minHeight.coerceAtLeast(edgePx * 2)
        val result = layoutGenreCloud(width, requestedHeight, sizes, gapPx, edgePx, constraints.maxHeight)
        val layoutHeight = max(requestedHeight, result.height).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, layoutHeight) {
            placeables.forEachIndexed { index, placeable ->
                result.positions[index].let { placeable.placeRelative(it.x, it.y) }
            }
        }
    }
}


private fun weightedGenreTags(genres: List<HomeDashboardGenre>): List<SharedGenreCloudTag> {
    val byId = genres.associateBy(HomeDashboardGenre::id)
    return buildHomeGenreCloudTags(
        genres.map { com.tanos.inami.model.Genre(it.id, it.name, it.trackCount) },
        genres.map { com.tanos.inami.model.GenrePlayCount(it.name, it.playCount) },
    ).map { tag -> SharedGenreCloudTag(byId.getValue(tag.genreId).copy(name = tag.name), tag.visualScore) }
}

private const val MINIMUM_GENRE_COUNT = 6
private val TAG_GAP = 5.dp
private val EDGE_PADDING = 10.dp
