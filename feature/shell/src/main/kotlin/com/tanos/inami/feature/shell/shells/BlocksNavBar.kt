package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupOuterCorner
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.feature.shell.nav.RouteMeta
import com.tanos.inami.feature.shell.nav.routeMeta

private val TileHeight = 64.dp
private val TileMinWidth = 56.dp
private val TileGap = 3.dp
private val BlocksSidePadding = 12.dp
private val BlocksVerticalPadding = 10.dp
private val TileOuterCorner = 24.dp

/** How much wider than designed a tab with a label gets for large text, before the label starts to shrink. */
@Composable
internal fun navTextGrowth(largest: Float): Float = LocalDensity.current.fontScale.coerceIn(1f, largest)

/** A label under a tab icon: it shrinks before it is cut off, because every tab has the same width. */
@Composable
internal fun NavTabLabel(label: String, style: TextStyle, color: ColorProducer, modifier: Modifier = Modifier) {
    val smallest = 8f / LocalDensity.current.fontScale.coerceAtLeast(1f)
    BasicText(
        text = label,
        modifier = modifier,
        style = style.copy(textAlign = TextAlign.Center),
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = smallest.sp, maxFontSize = style.fontSize),
    )
}

/** Square tiles joined into one block, of which the open tab's turns round. They scroll once they get too narrow. */
@Composable
internal fun BlocksNavBar(
    tabs: List<NavKey>,
    selectedIndex: Int,
    indicator: NavIndicatorState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    containerColor: Color,
    dim: Modifier,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val tileHeight = fontScaledHeight(TileHeight, 16.sp)
    Surface(color = containerColor, contentColor = MaterialTheme.colorScheme.onSurface, modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.windowInsetsPadding(dockedInsets()).fillMaxWidth()) {
            val room = maxWidth - BlocksSidePadding * 2 - TileGap * (tabs.size - 1)
            val tileWidth = (room / tabs.size).coerceAtLeast(TileMinWidth * navTextGrowth(1.6f))
            KeepSelectedTabInView(
                indicator = indicator,
                scrollState = scrollState,
                tabSizePx = with(density) { (tileWidth + TileGap).roundToPx() },
                tabsStartPx = with(density) { BlocksSidePadding.roundToPx() },
                viewportPx = constraints.maxWidth,
            )
            Row(
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .padding(horizontal = BlocksSidePadding, vertical = BlocksVerticalPadding)
                    .height(tileHeight)
                    .selectableGroup()
                    .then(dim),
                horizontalArrangement = Arrangement.spacedBy(TileGap),
            ) {
                tabs.forEachIndexed { index, route ->
                    key(route) {
                        BlockTile(
                            meta = routeMeta(route),
                            index = index,
                            last = index == tabs.lastIndex,
                            selected = index == selectedIndex,
                            enabled = enabled,
                            indicator = indicator,
                            onClick = { onSelect(index) },
                            modifier = Modifier.width(tileWidth).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockTile(
    meta: RouteMeta,
    index: Int,
    last: Boolean,
    selected: Boolean,
    enabled: Boolean,
    indicator: NavIndicatorState,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 1f else 0f, InamiMotion.current.fastSpatial(), label = "blockPress")
    val progress = rememberTabProgress(index, selected, indicator)
    val idle = colors.surfaceContainerHighest
    val active = colors.primary
    val idleContent = colors.onSurfaceVariant
    val activeContent = colors.onPrimary
    val outer = groupOuterCorner(TileOuterCorner)
    val inner = groupInnerCorner()
    val squeezed = groupInnerCorner(pressed = true)
    val tint = remember(progress, idleContent, activeContent) {
        ColorProducer { if (progress.value < 0.5f) idleContent else activeContent }
    }
    Column(
        modifier = modifier
            .graphicsLayer {
                val round = size.minDimension / 2f
                val roundness = progress.value
                fun corner(resting: Float): Float =
                    lerp(lerp(minOf(resting, round), round, roundness), minOf(squeezed.toPx(), round), press.value).coerceIn(0f, round)
                val start = corner(if (index == 0) outer.toPx() else inner.toPx())
                val end = corner(if (last) outer.toPx() else inner.toPx())
                shape = RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
                clip = true
            }
            .drawBehind { drawRect(lerp(idle, active, progress.value.coerceIn(0f, 1f))) }
            .indication(source, ripple())
            .navTab(meta, selected, enabled, source, onClick)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        NavTabIcon(meta = meta, selected = selected, interactionSource = source, tint = tint, fill = { progress.value })
        NavTabLabel(
            label = meta.label,
            style = if (selected) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
            color = tint,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
