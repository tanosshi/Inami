package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.feature.shell.nav.RouteMeta
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.model.SideNavStyle
import kotlin.math.roundToInt

private val TextBarWidth = 56.dp
private val TextBlockWidth = 50.dp
private val TextItemPadding = 16.dp
private val TextItemMin = 72.dp
private val TextItemMax = 168.dp
private val IconsBarWidth = 80.dp
private val IconsItemHeight = 68.dp
private val IconsPillWidth = 56.dp
private val IconsPillHeight = 32.dp

/** Room the bar takes from the pages, with whatever the screen itself cuts off on that edge. */
@Composable
internal fun sideNavWidth(style: SideNavStyle, atEnd: Boolean): Dp {
    val edge = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val inset = if (atEnd) edge.calculateEndPadding(direction) else edge.calculateStartPadding(direction)
    return inset + if (style == SideNavStyle.TEXT) TextBarWidth else IconsBarWidth * navTextGrowth(1.3f)
}

/**
 * The pages along one edge of a phone. It only reacts to taps: a sideways drag from the edge belongs to Android's back
 * gesture. [bottomPadding] is what the mini player covers, the bar's own surface runs on below it.
 */
@Composable
internal fun SideNavBar(
    style: SideNavStyle,
    tabs: List<NavKey>,
    pagerState: PagerState,
    selectedIndex: Int,
    enabled: Boolean,
    atEnd: Boolean,
    onRight: Boolean,
    bottomPadding: Dp,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val indicator = rememberNavIndicator(pagerState, selectedIndex, tabs.size)
    val swipedPage by remember(pagerState) { derivedStateOf { pagerState.currentPage } }
    val shownIndex = (if (indicator.following) swipedPage else selectedIndex).coerceIn(0, tabs.lastIndex)
    val contentAlpha = animateFloatAsState(
        targetValue = if (enabled) 1f else DisabledAlpha,
        animationSpec = InamiMotion.current.fastEffects(),
        label = "sideNavEnabled",
    )
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val text = style == SideNavStyle.TEXT
    val selectedStyle = MaterialTheme.typography.titleMediumEmphasized.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold)
    val longestName = if (text) longestName(tabs, selectedStyle) else 0
    val iconItem = fontScaledHeight(IconsItemHeight, 16.sp)
    BoxWithConstraints(
        modifier = modifier
            .width(sideNavWidth(style, atEnd))
            .clip(if (atEnd) cardShape(topStart = 28.dp) else cardShape(topEnd = 28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(if (atEnd) WindowInsetsSides.End else WindowInsetsSides.Start))
            .padding(bottom = bottomPadding),
    ) {
        val viewport = constraints.maxHeight
        val item = with(density) {
            if (text) {
                sideItemLength(
                    viewport = viewport,
                    count = tabs.size,
                    needed = longestName + (TextItemPadding * 2).roundToPx(),
                    min = TextItemMin.roundToPx(),
                    max = TextItemMax.roundToPx(),
                )
            } else {
                iconItem.roundToPx()
            }
        }
        val start = ((viewport - item * tabs.size) / 2).coerceAtLeast(0)
        KeepSelectedTabInView(indicator, scrollState, tabSizePx = item, tabsStartPx = start, viewportPx = viewport)
        Box(Modifier.fillMaxSize().verticalScroll(scrollState).graphicsLayer { alpha = contentAlpha.value }) {
            val blockShape = if (atEnd) cardShape(topStart = 24.dp, bottomStart = 24.dp) else cardShape(topEnd = 24.dp, bottomEnd = 24.dp)
            if (text) {
                Box(
                    Modifier
                        .align(if (atEnd) Alignment.TopEnd else Alignment.TopStart)
                        .offset { IntOffset(0, start + (item * indicator.position.value).roundToInt()) }
                        .size(width = TextBlockWidth, height = with(density) { item.toDp() })
                        .background(MaterialTheme.colorScheme.primary, blockShape),
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = with(density) { start.toDp() })
                    .selectableGroup(),
            ) {
                tabs.forEachIndexed { index, route ->
                    key(route) {
                        val itemModifier = Modifier.fillMaxWidth().height(with(density) { item.toDp() })
                        val selected = index == shownIndex
                        if (text) {
                            SideTextItem(
                                meta = routeMeta(route),
                                index = index,
                                selected = selected,
                                enabled = enabled,
                                indicator = indicator,
                                selectedStyle = selectedStyle,
                                shape = blockShape,
                                atEnd = atEnd,
                                clockwise = onRight,
                                onClick = { onSelect(index) },
                                modifier = itemModifier,
                            )
                        } else {
                            SideIconItem(
                                meta = routeMeta(route),
                                index = index,
                                selected = selected,
                                enabled = enabled,
                                indicator = indicator,
                                onClick = { onSelect(index) },
                                modifier = itemModifier,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Tabs share the height, but never get shorter than their name needs nor so long that two of them look like panels. */
internal fun sideItemLength(viewport: Int, count: Int, needed: Int, min: Int, max: Int): Int =
    maxOf(needed, min, minOf(viewport / count.coerceAtLeast(1), max))

@Composable
private fun longestName(tabs: List<NavKey>, style: TextStyle): Int {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    return remember(tabs, style, measurer, density) {
        tabs.maxOf { measurer.measure(routeMeta(it).label, style, softWrap = false, maxLines = 1).size.width }
    }
}

@Composable
private fun SideTextItem(
    meta: RouteMeta,
    index: Int,
    selected: Boolean,
    enabled: Boolean,
    indicator: NavIndicatorState,
    selectedStyle: TextStyle,
    shape: Shape,
    atEnd: Boolean,
    clockwise: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val press = rememberPressScale(source, pressedScale = 0.9f)
    val idleColor = MaterialTheme.colorScheme.onSurfaceVariant
    val activeColor = MaterialTheme.colorScheme.onPrimary
    val color = remember(indicator, index, idleColor, activeColor) {
        ColorProducer { lerp(idleColor, activeColor, indicator.coverage(index)) }
    }
    Box(
        modifier = modifier.navTab(meta, selected, enabled, source, onClick),
        contentAlignment = if (atEnd) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .width(TextBlockWidth)
                .fillMaxSize()
                .clip(shape)
                .indication(source, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = meta.label,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = press.value
                        scaleY = press.value
                    }
                    .quarterTurn(clockwise),
                style = if (selected) selectedStyle else MaterialTheme.typography.titleMedium,
                color = color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Turns text on its side and swaps its measured width and height along with it. */
private fun Modifier.quarterTurn(clockwise: Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints(maxWidth = constraints.maxHeight))
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer(
            x = (placeable.height - placeable.width) / 2,
            y = (placeable.width - placeable.height) / 2,
        ) { rotationZ = if (clockwise) 90f else -90f }
    }
}

@Composable
private fun SideIconItem(
    meta: RouteMeta,
    index: Int,
    selected: Boolean,
    enabled: Boolean,
    indicator: NavIndicatorState,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val progress = rememberTabProgress(index, selected, indicator)
    val pill = colors.secondaryContainer
    val idle = colors.onSurfaceVariant
    val active = colors.onSecondaryContainer
    val activeLabel = colors.secondary
    val tint = remember(progress, idle, active) { ColorProducer { lerp(idle, active, progress.value.coerceIn(0f, 1f)) } }
    val labelColor = remember(progress, idle, activeLabel) {
        ColorProducer { lerp(idle, activeLabel, progress.value.coerceIn(0f, 1f)) }
    }
    Column(
        modifier = modifier.navTab(meta, selected, enabled, source, onClick).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier
                .size(IconsPillWidth, IconsPillHeight)
                .clip(CircleShape)
                .indication(source, ripple())
                .drawBehind {
                    val shown = progress.value.coerceIn(0f, 1f)
                    if (shown > 0f) {
                        val width = size.width * shown
                        drawRoundRect(
                            color = pill,
                            topLeft = Offset((size.width - width) / 2f, 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            NavTabIcon(meta = meta, selected = selected, interactionSource = source, tint = tint, fill = { progress.value })
        }
        NavTabLabel(
            label = meta.label,
            style = if (selected) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
            color = labelColor,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
