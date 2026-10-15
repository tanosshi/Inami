package com.tanos.inami.feature.library.home

import android.content.res.Configuration
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tanos.inami.feature.library.R
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        val targetHeight = genreCloudHeightDp(
            tagCount = visibleCount,
            availableWidthDp = availableWidthDp,
            landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            fontScale = density.fontScale,
        )

        Column(modifier = Modifier.fillMaxWidth()) {
            HomeSectionHeader(
                title = stringResource(R.string.home_your_taste),
                subtitle = stringResource(R.string.home_your_taste_description),
                actionLabel = stringResource(R.string.see_all_genres),
                onAction = onSeeAllClick,
                modifier = Modifier.padding(horizontal = HomeEdgePadding),
            )

            GenreTagCloud(
                tags = visibleTags,
                fontRange = fontRange,
                targetHeightPx = with(density) { targetHeight.dp.roundToPx() },
                onGenreClick = onGenreClick,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .padding(start = HomeEdgePadding - EDGE_PADDING, top = 4.dp, end = HomeEdgePadding - EDGE_PADDING),
            )
        }
    }
}

@Composable
private fun GenreTagCloud(
    tags: List<GenreCloudTag>,
    fontRange: ClosedFloatingPointRange<Float>,
    targetHeightPx: Int,
    onGenreClick: (GenreCloudTag) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val gapPx = with(density) { TAG_GAP.roundToPx() }
    val edgePx = with(density) { EDGE_PADDING.roundToPx() }
    val seed = remember(tags) { tags.fold(17L) { acc, tag -> acc * 31 + tag.stableId.hashCode() } }
    val scope = rememberCoroutineScope()
    val pending = remember { PendingCloudLayout() }

    var revealed by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { Animatable(if (revealed) 1f else 0f) }
    val revealSpec = if (InamiMotion.current.enabled) {
        tween<Float>(REVEAL_DURATION_MS, easing = FastOutSlowInEasing)
    } else {
        snap()
    }
    val currentRevealSpec by rememberUpdatedState(revealSpec)
    val startReveal = remember(reveal) {
        {
            if (!revealed && !pending.revealStarted) {
                pending.revealStarted = true
                scope.launch {
                    reveal.animateTo(1f, currentRevealSpec)
                    revealed = true
                }
            }
        }
    }

    Layout(
        modifier = modifier,
        content = {
            tags.forEachIndexed { rank, tag ->
                key(tag.stableId) {
                    val description = stringResource(R.string.genre_tag_content_description, tag.name)
                    val fontSize = genreCloudFontSizeSp(tag.visualScore, tag.name.length, fontRange)
                    val score = tag.visualScore.coerceIn(0f, 1f)
                    val revealStart = rank.toFloat() / tags.size * REVEAL_STAGGER
                    Text(
                        text = tag.name,
                        style = TextStyle(
                            fontSize = fontSize.sp,
                            lineHeight = fontSize.sp,
                            fontWeight = cloudFontWeight(score),
                            letterSpacing = if (score >= 0.6f) (-0.02).em else 0.em,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both,
                            ),
                        ),
                        color = cloudTagColor(score, tag.stableId, colors),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .graphicsLayer {
                                val progress = ((reveal.value * (1f + REVEAL_STAGGER) - revealStart))
                                    .coerceIn(0f, 1f)
                                alpha = progress
                                scaleX = 0.8f + 0.2f * progress
                                scaleY = scaleX
                            }
                            .clip(TAG_SHAPE)
                            .semantics { contentDescription = description }
                            .clickable(role = Role.Button) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onGenreClick(tag)
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val childConstraints = Constraints(maxWidth = (width - edgePx * 2).coerceAtLeast(0))
        val placeables = measurables.map { it.measure(childConstraints) }
        val sizes = placeables.map { CloudTagSize(it.width, it.height) }
        val request = CloudLayoutRequest(width, targetHeightPx, sizes, gapPx, edgePx, seed)
        pending.version
        val result = GenreCloudLayoutMemo[request]
        if (result == null) {
            // The spiral is too heavy for a frame on slow devices; pack it off the main thread and reveal once ready.
            if (pending.request != request) {
                pending.request = request
                scope.launch {
                    val computed = withContext(Dispatchers.Default) {
                        layoutGenreCloud(width, targetHeightPx, sizes, gapPx, edgePx, seed)
                    }
                    GenreCloudLayoutMemo[request] = computed
                    pending.version++
                }
            }
            return@Layout layout(width, targetHeightPx.coerceIn(constraints.minHeight, constraints.maxHeight)) {}
        }
        startReveal()
        val height = result.height.coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val position = result.positions[index]
                placeable.placeRelative(position.x, position.y)
            }
        }
    }
}

private data class CloudLayoutRequest(
    val width: Int,
    val targetHeight: Int,
    val sizes: List<CloudTagSize>,
    val gap: Int,
    val edge: Int,
    val seed: Long,
)

private class PendingCloudLayout {
    var request: CloudLayoutRequest? = null
    var revealStarted = false
    var version by mutableIntStateOf(0)
}

/** Survives the lazy item leaving composition, so scrolling back to the cloud never re-packs it. */
private object GenreCloudLayoutMemo {
    private val entries = object : LinkedHashMap<CloudLayoutRequest, CloudLayoutResult>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CloudLayoutRequest, CloudLayoutResult>) =
            size > MAX_ENTRIES
    }

    operator fun get(request: CloudLayoutRequest): CloudLayoutResult? = synchronized(entries) { entries[request] }

    operator fun set(request: CloudLayoutRequest, result: CloudLayoutResult) {
        synchronized(entries) { entries[request] = result }
    }

    private const val MAX_ENTRIES = 6
}

private fun cloudFontWeight(score: Float): FontWeight = when {
    score >= 0.8f -> FontWeight.ExtraBold
    score >= 0.55f -> FontWeight.Bold
    score >= 0.3f -> FontWeight.Medium
    else -> FontWeight.Normal
}

private fun cloudTagColor(score: Float, stableId: String, colors: ColorScheme): Color {
    val accent = if (stableId.hashCode() and 1 == 0) colors.tertiary else colors.secondary
    return when {
        score >= 0.7f -> colors.primary
        score >= 0.4f -> accent
        else -> colors.onSurfaceVariant.copy(alpha = 0.6f + score)
    }
}

private const val MINIMUM_GENRE_COUNT = 6
private const val REVEAL_DURATION_MS = 900
private const val REVEAL_STAGGER = 0.6f
private val TAG_GAP = 6.dp
private val EDGE_PADDING = 8.dp
private val TAG_SHAPE = RoundedCornerShape(8.dp)
