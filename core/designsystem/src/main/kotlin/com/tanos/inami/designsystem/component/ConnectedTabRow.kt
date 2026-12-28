package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.TabIndicatorStyle
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * [TabIndicatorStyle.CONNECTED]: a connected button group. Every tab has its own container and the selected one opens
 * into a full pill.
 *
 * The row follows the pager's exact position, so a swipe morphs it under the finger. That position is only read while
 * drawing; reading it in composition would recompose every tab on each frame of a swipe.
 */
@Composable
internal fun ConnectedTabRow(
    labels: List<String>,
    pagerState: PagerState,
    selectedIndex: Int,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icon: TopTabIcon? = null,
) {
    val scrollState = rememberScrollState()
    val motion = InamiMotion.current
    val density = LocalDensity.current
    val selectedStyle = MaterialTheme.typography.titleSmallEmphasized
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    // The heavier style is the wider one, so a tab keeps its width when it gets selected.
    val labelWidths = remember(labels, selectedStyle, textMeasurer, density) {
        labels.map { textMeasurer.measure(it, selectedStyle, softWrap = false, maxLines = 1).size.width + 1 }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(ConnectedRowHeight, TabLabelText))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val viewport = constraints.maxWidth
        val metrics = remember(labelWidths, viewport, icon != null, density) {
            with(density) {
                topTabMetrics(
                    labelWidths = labelWidths,
                    padding = TabPadding.roundToPx() * 2,
                    iconWidth = if (icon != null) (TabIconSize + TabIconGap).roundToPx() else 0,
                    minWidth = MinimumTabWidth.roundToPx(),
                    gap = TabGap.roundToPx(),
                    margin = RowMargin.roundToPx(),
                    viewport = viewport,
                    maxGroupWidth = MaximumGroupWidth.roundToPx(),
                )
            }
        }
        val lastIndex = labels.lastIndex.toFloat()
        val position = { (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, lastIndex) }

        LaunchedEffect(pagerState, metrics, viewport) {
            snapshotFlow { pagerState.currentPage to scrollState.maxValue }
                .distinctUntilChanged()
                .collectLatest { (page, maxScroll) ->
                    if (page !in metrics.starts.indices) return@collectLatest
                    val target = tabScrollTarget(metrics.starts[page], metrics.widths[page], viewport, scrollState.value, maxScroll)
                    if (target != null && target != scrollState.value) {
                        scrollState.animateScrollTo(value = target, animationSpec = motion.spatial())
                    }
                }
        }

        val contentWidth = with(density) { metrics.contentWidth.toDp() }
        Box(Modifier.fillMaxSize().horizontalScroll(scrollState)) {
            Row(
                modifier = Modifier
                    .width(contentWidth)
                    .fillMaxHeight()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(TabGap),
            ) {
                // The arrangement adds one gap after this spacer.
                Spacer(Modifier.width(with(density) { (metrics.starts.first() - metrics.gap).coerceAtLeast(0).toDp() }))
                labels.forEachIndexed { index, label ->
                    val interactionSource = remember { MutableInteractionSource() }
                    val selected = index == selectedIndex
                    val style = if (selected) selectedStyle else MaterialTheme.typography.titleSmall
                    val tabModifier = Modifier
                        .testTag("tab_" + label.lowercase())
                        .width(with(density) { metrics.widths[index].toDp() })
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onTabClick(index) },
                        )
                    val selection = remember(index, position) { { (1f - abs(position() - index)).coerceIn(0f, 1f) } }
                    ConnectedTab(
                        label = label,
                        style = style,
                        first = index == 0,
                        last = index == labels.lastIndex,
                        selection = selection,
                        interactionSource = interactionSource,
                        modifier = tabModifier,
                        icon = icon?.takeIf { metrics.showsIcons }?.let { draw ->
                            { tint -> draw(index, interactionSource, tint, selection, Modifier.size(TabIconSize)) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedTab(
    label: String,
    style: TextStyle,
    first: Boolean,
    last: Boolean,
    selection: () -> Float,
    interactionSource: MutableInteractionSource,
    modifier: Modifier,
    icon: (@Composable (ColorProducer) -> Unit)?,
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 1f else 0f, InamiMotion.current.fastSpatial(), label = "tabPress")
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val selectedContainer = MaterialTheme.colorScheme.primary
    val content = MaterialTheme.colorScheme.onSurfaceVariant
    val selectedContent = MaterialTheme.colorScheme.onPrimary
    // Blending the label along with its container would make both meet at the same tone halfway through a swipe.
    val tint = ColorProducer { if (selection() < 0.5f) content else selectedContent }
    val outerCorner = partCorner(CornerPart.FLOATING_BAR)
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(fontScaledHeight(ConnectedTabHeight, TabLabelText))
                .graphicsLayer {
                    val full = minOf(outerCorner.toPx(), size.height / 2f)
                    val resting = lerp(minOf(InnerCorner.toPx(), full), full, selection())
                    val inner = lerp(resting, minOf(PressedCorner.toPx(), full), press.value).coerceAtLeast(0f)
                    val start = if (first) full else inner
                    val end = if (last) full else inner
                    shape = RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
                    clip = true
                }
                .drawBehind { drawRect(lerp(container, selectedContainer, connectedFill(selection()))) }
                .indication(interactionSource, LocalIndication.current),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TabIconGap, Alignment.CenterHorizontally),
        ) {
            icon?.invoke(tint)
            TabLabel(label, style, tint)
        }
    }
}

@Composable
private fun TabLabel(label: String, style: TextStyle, color: ColorProducer) {
    BasicText(label, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, color = color)
}

/** The container changes colour in the middle of a swipe, so its label has a clear background for most of the way. */
private fun connectedFill(selection: Float): Float {
    val progress = ((selection - 0.35f) / 0.3f).coerceIn(0f, 1f)
    return progress * progress * (3f - 2f * progress)
}

/** Where every tab lies in the scrolling row, in pixels from its start edge. */
@Immutable
internal class TopTabMetrics(
    val starts: IntArray,
    val widths: IntArray,
    val gap: Int,
    val contentWidth: Int,
    val showsIcons: Boolean,
)

/**
 * Tabs are as wide as their label. Room that is left over is shared between them, so a few tabs span the row, and
 * icons only join when everything still fits without scrolling.
 */
internal fun topTabMetrics(
    labelWidths: List<Int>,
    padding: Int,
    iconWidth: Int,
    minWidth: Int,
    gap: Int,
    margin: Int,
    viewport: Int,
    maxGroupWidth: Int,
): TopTabMetrics {
    val count = labelWidths.size
    val gaps = gap * (count - 1)
    val room = (viewport - margin * 2).coerceAtLeast(0)
    fun widthsWith(icon: Int) = IntArray(count) { (labelWidths[it] + padding + icon).coerceAtLeast(minWidth) }

    val withIcons = if (iconWidth > 0) widthsWith(iconWidth).takeIf { it.sum() + gaps <= room } else null
    val widths = withIcons ?: widthsWith(0)
    val spare = (minOf(room, maxGroupWidth) - gaps - widths.sum()).coerceAtLeast(0)
    for (index in widths.indices) widths[index] += spare / count + if (index < spare % count) 1 else 0

    val groupWidth = widths.sum() + gaps
    val starts = IntArray(count)
    var next = margin + ((room - groupWidth) / 2).coerceAtLeast(0)
    for (index in starts.indices) {
        starts[index] = next
        next += widths[index] + gap
    }
    return TopTabMetrics(starts, widths, gap, maxOf(viewport, groupWidth + margin * 2), withIcons != null)
}

private val ConnectedRowHeight: Dp = 56.dp
private val ConnectedTabHeight: Dp = 40.dp
private val RowMargin: Dp = 16.dp
private val TabGap: Dp = 2.dp
private val TabPadding: Dp = 16.dp
private val TabIconSize: Dp = 20.dp
private val TabIconGap: Dp = 8.dp
private val InnerCorner: Dp = 8.dp
private val PressedCorner: Dp = 4.dp
private val MinimumTabWidth: Dp = 48.dp
private val MaximumGroupWidth: Dp = 640.dp
