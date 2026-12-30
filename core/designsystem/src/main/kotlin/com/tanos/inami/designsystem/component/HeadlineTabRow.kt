package com.tanos.inami.designsystem.component

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.model.TabIndicatorStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * [TabIndicatorStyle.HEADLINE]: the page names themselves in display type. The open page's name leads the row and the
 * next ones run off the edge. A swipe between pages carries the row along; it can also be dragged to look further ahead.
 */
@Composable
internal fun HeadlineTabRow(
    labels: List<String>,
    pagerState: PagerState,
    selectedIndex: Int,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val idleStyle = MaterialTheme.typography.displayMedium
    val selectedStyle = MaterialTheme.typography.displayMediumEmphasized
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    // Both weights fit, so no name moves its neighbours when it gets selected.
    val labelWidths = remember(labels, idleStyle, selectedStyle, textMeasurer, density) {
        labels.map { label ->
            maxOf(
                textMeasurer.measure(label, idleStyle, softWrap = false, maxLines = 1).size.width,
                textMeasurer.measure(label, selectedStyle, softWrap = false, maxLines = 1).size.width,
            ) + 1
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(HeadlineRowHeight, HeadlineText))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val viewport = constraints.maxWidth
        val metrics = remember(labelWidths, viewport, density) {
            with(density) {
                headlineMetrics(labelWidths, NamePadding.roundToPx(), HeadlineMargin.roundToPx(), viewport)
            }
        }
        val lastIndex = labels.lastIndex.toFloat()
        val position = remember(pagerState, lastIndex) {
            { (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, lastIndex) }
        }

        LaunchedEffect(pagerState, metrics, position) {
            snapshotFlow { metrics.scrollAt(position()) to scrollState.maxValue }
                .distinctUntilChanged()
                .collect { (target, _) -> scrollState.dispatchRawDelta((target - scrollState.value).toFloat()) }
        }

        Box(Modifier.fillMaxSize().horizontalScroll(scrollState)) {
            Row(
                modifier = Modifier
                    .width(with(density) { metrics.contentWidth.toDp() })
                    .fillMaxHeight()
                    .padding(start = with(density) { metrics.starts.first().toDp() })
                    .selectableGroup(),
                horizontalArrangement = Arrangement.Start,
            ) {
                labels.forEachIndexed { index, label ->
                    val interactionSource = remember { MutableInteractionSource() }
                    val selected = index == selectedIndex
                    val idleColor = MaterialTheme.colorScheme.outline
                    val selectedColor = MaterialTheme.colorScheme.onSurface
                    val color = remember(index, position, idleColor, selectedColor) {
                        ColorProducer { lerp(selectedColor, idleColor, abs(position() - index).coerceIn(0f, 1f)) }
                    }
                    Box(
                        modifier = Modifier
                            .testTag("tab_" + label.lowercase())
                            .width(with(density) { metrics.widths[index].toDp() })
                            .fillMaxHeight()
                            .pressScale(interactionSource)
                            .clip(cardShape(20.dp))
                            .selectable(
                                selected = selected,
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                role = Role.Tab,
                                onClick = { onTabClick(index) },
                            )
                            .padding(horizontal = NamePadding),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicText(
                            text = label,
                            style = if (selected) selectedStyle else idleStyle,
                            color = color,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Where every name lies in the row and how far the row scrolls for each of them, in pixels. */
@Immutable
internal class HeadlineMetrics(val starts: IntArray, val widths: IntArray, val contentWidth: Int, private val scrolls: Boolean) {
    /** Scroll value that puts the name at [position], which may lie between two names, at the start edge. */
    fun scrollAt(position: Float): Int {
        if (!scrolls) return 0
        val index = position.toInt().coerceIn(0, starts.lastIndex)
        val next = (index + 1).coerceAtMost(starts.lastIndex)
        val start = starts[index] + (starts[next] - starts[index]) * (position - index)
        return start.roundToInt() - starts[0]
    }
}

/** A row that fits stays where it is. A longer one ends with room for the last name to reach the start edge as well. */
internal fun headlineMetrics(labelWidths: List<Int>, padding: Int, margin: Int, viewport: Int): HeadlineMetrics {
    val widest = (viewport - margin * 2 + padding * 2).coerceAtLeast(1)
    val widths = IntArray(labelWidths.size) { (labelWidths[it] + padding * 2).coerceAtMost(widest) }
    val starts = IntArray(widths.size)
    var next = (margin - padding).coerceAtLeast(0)
    for (index in widths.indices) {
        starts[index] = next
        next += widths[index]
    }
    val scrolls = next > viewport
    val contentWidth = if (scrolls) starts.last() - starts[0] + viewport else viewport
    return HeadlineMetrics(starts, widths, contentWidth, scrolls)
}

private val HeadlineRowHeight: Dp = 60.dp
private val HeadlineText = 52.sp
private val HeadlineMargin: Dp = 16.dp

/** Half the 22 dp between two names, so the names touch each other as touch targets. */
private val NamePadding: Dp = 11.dp
