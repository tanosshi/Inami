package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.WideMiniPlayerHost
import com.tanos.inami.designsystem.component.topNavigationScrollTarget
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.shell.activity.LocalMiniPlayerAnchor
import com.tanos.inami.feature.shell.nav.RouteMeta
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.BottomBarStyle
import com.tanos.inami.model.CornerPart
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

internal const val DisabledAlpha = 0.38f
private const val SpotlightGrowth = 2.4f
private const val LiquidSquash = 0.14f
private const val LiquidStretchPerVelocity = 0.045f
private const val LiquidMaxStretch = 0.85f
private const val TextPreferredVisibleTabs = 4

private val FloatingItemWidth = 64.dp
private val FloatingItemHeight = 48.dp
internal val FloatingPadding = 8.dp
private val FloatingIndicatorInset = 4.dp
private val DockedBarHeight = 64.dp
private val TextTabMinWidth = 88.dp
private val TextTabMaxWidth = 144.dp
private val TextPillHeight = 40.dp
private val TextPillInset = 6.dp
private val SpotlightBarHeight = 72.dp
private val SpotlightPillHeight = 48.dp
private val SpotlightGap = 4.dp

/**
 * Where the bar's selection sits, in tab units. While the user drags the pager it is snapped to
 * the pager's exact position every frame; otherwise it springs to the selected tab.
 */
@Stable
internal class NavIndicatorState(val position: Animatable<Float, AnimationVector1D>) {
    var following by mutableStateOf(false)
        internal set

    /** How much of tab [index] the indicator covers, 0 to 1. */
    fun coverage(index: Int): Float = coverage(position.value, position.value, index)
}

private fun coverage(low: Float, high: Float, index: Int): Float =
    (min(index + 1f, high + 1f) - max(index.toFloat(), low)).coerceIn(0f, 1f)

@Composable
internal fun rememberNavIndicator(pagerState: PagerState, selectedIndex: Int, tabCount: Int): NavIndicatorState {
    val motion = InamiMotion.current
    val state = remember { NavIndicatorState(Animatable(selectedIndex.toFloat())) }
    val dragged by pagerState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) {
        if (dragged) state.following = true
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling -> if (!scrolling) state.following = false }
    }
    LaunchedEffect(state.following, selectedIndex, tabCount) {
        val last = (tabCount - 1).coerceAtLeast(0).toFloat()
        if (state.following) {
            snapshotFlow { (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, last) }
                .collect { state.position.snapTo(it) }
        } else {
            state.position.animateTo(selectedIndex.toFloat().coerceIn(0f, last), navSpring(motion, 0.78f, 700f))
        }
    }
    return state
}

/**
 * Per-tab 0..1 progress: follows the indicator frame by frame during a swipe, and springs on its
 * own after a tap so tabs between the old and new one stay untouched.
 */
@Composable
internal fun rememberTabProgress(index: Int, selected: Boolean, indicator: NavIndicatorState): Animatable<Float, AnimationVector1D> {
    val motion = InamiMotion.current
    val progress = remember { Animatable(if (selected) 1f else 0f) }
    LaunchedEffect(indicator.following, selected, index) {
        if (indicator.following) {
            snapshotFlow { indicator.coverage(index) }.collect { progress.snapTo(it) }
        } else {
            progress.animateTo(if (selected) 1f else 0f, navSpring(motion, 0.7f, 900f))
        }
    }
    return progress
}

/**
 * Mini player plus bottom navigation. Docked bars sit under a full-width mini player so both read
 * as one sheet, optionally over the blurred cover of the playing song; the floating bar hovers
 * above it and takes the cover on its own pill, with the mini player matching separately. The dock
 * has [dockCover] instead of a mini player, which only comes back below a page that covers the tabs.
 * The bar's top is published to the mini player anchor so floating activity indicators clear it.
 */
@Composable
internal fun BottomNavChrome(
    style: BottomBarStyle,
    tabs: List<NavKey>,
    pagerState: PagerState,
    selectedIndex: Int,
    enabled: Boolean,
    miniPlayerActive: Boolean,
    chromeCovered: Boolean,
    labels: Boolean,
    albumBackdrop: Boolean,
    onSelect: (Int) -> Unit,
    dockCover: @Composable () -> Unit,
    miniPlayer: @Composable (includeNavigationBarInset: Boolean, transparent: Boolean) -> Unit,
) {
    val anchor = LocalMiniPlayerAnchor.current
    DisposableEffect(anchor) {
        onDispose { anchor?.navBarTopInWindow = Float.NaN }
    }
    val reportTop = if (anchor == null) {
        Modifier
    } else {
        Modifier.onGloballyPositioned { anchor.navBarTopInWindow = it.boundsInWindow().top }
    }
    Column(Modifier.fillMaxWidth()) {
        if (style == BottomBarStyle.FLOATING || style == BottomBarStyle.DOCK) {
            val dock = style == BottomBarStyle.DOCK
            AlbumCoverTheme(enabled = albumBackdrop) { cover ->
                if (!chromeCovered) {
                    InamiBottomNavBar(
                        style = style,
                        tabs = tabs,
                        pagerState = pagerState,
                        selectedIndex = selectedIndex,
                        enabled = enabled,
                        onSelect = onSelect,
                        modifier = reportTop,
                        navigationBarInset = dock || !miniPlayerActive,
                        cover = cover,
                        dockCover = dockCover.takeIf { miniPlayerActive },
                    )
                    if (dock) {
                        DisposableEffect(anchor) {
                            // The mini player that was here under the last covering page left its place behind.
                            anchor?.topInWindow = Float.NaN
                            onDispose { }
                        }
                    }
                }
                if (!dock || chromeCovered) {
                    // Around the rounded mini player the tab below would peek out under a covering page.
                    Box(if (chromeCovered) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier) {
                        WideMiniPlayerHost(if (dock) Modifier.fadesIn() else Modifier) {
                            AlbumCoverSurface(cover, Modifier.fillMaxWidth(), ChromeShape) {
                                miniPlayer(true, cover != null)
                            }
                        }
                    }
                }
            }
        } else {
            AlbumCoverChrome(enabled = albumBackdrop) { onCover ->
                Column(Modifier.fillMaxWidth()) {
                    miniPlayer(chromeCovered, onCover)
                    if (!chromeCovered) {
                        InamiBottomNavBar(
                            style = style,
                            tabs = tabs,
                            pagerState = pagerState,
                            selectedIndex = selectedIndex,
                            enabled = enabled,
                            onSelect = onSelect,
                            modifier = reportTop,
                            labels = labels,
                            containerColor = if (onCover) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Bottom navigation in one of the [BottomBarStyle] looks. [onSelect] also fires for the tab that
 * is already selected so the shell can pop it back to its root.
 */
@Composable
internal fun InamiBottomNavBar(
    style: BottomBarStyle,
    tabs: List<NavKey>,
    pagerState: PagerState,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    navigationBarInset: Boolean = true,
    labels: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    cover: String? = null,
    dockCover: (@Composable () -> Unit)? = null,
) {
    if (tabs.isEmpty()) return
    val indicator = rememberNavIndicator(pagerState, selectedIndex, tabs.size)
    // Mid-swipe the highlight moves to the page past the halfway point instead of waiting for the settle.
    val swipedPage by remember(pagerState) { derivedStateOf { pagerState.currentPage } }
    val shownIndex = (if (indicator.following) swipedPage else selectedIndex).coerceIn(0, tabs.lastIndex)
    val contentAlpha = animateFloatAsState(
        targetValue = if (enabled) 1f else DisabledAlpha,
        animationSpec = InamiMotion.current.fastEffects(),
        label = "bottomNavEnabled",
    )
    val dim = Modifier.graphicsLayer { alpha = contentAlpha.value }
    when (style) {
        BottomBarStyle.FLOATING -> FloatingNavBar(tabs, shownIndex, indicator, enabled, onSelect, navigationBarInset, dim, modifier, cover)
        BottomBarStyle.STANDARD -> StandardNavBar(tabs, shownIndex, indicator, enabled, onSelect, labels, containerColor, modifier)
        BottomBarStyle.TEXT -> TextNavBar(tabs, shownIndex, indicator, enabled, onSelect, containerColor, dim, modifier)
        BottomBarStyle.SPOTLIGHT -> SpotlightNavBar(tabs, shownIndex, indicator, enabled, onSelect, containerColor, dim, modifier)
        BottomBarStyle.BLOCKS -> BlocksNavBar(tabs, shownIndex, indicator, enabled, onSelect, containerColor, dim, modifier)
        BottomBarStyle.DOCK -> DockNavBar(tabs, shownIndex, indicator, enabled, onSelect, navigationBarInset, dim, modifier, cover, dockCover)
    }
}

/** Brings in something that takes another's place, which a hard swap would make jump. */
@Composable
internal fun Modifier.fadesIn(): Modifier {
    val motion = InamiMotion.current
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, motion.effects()) }
    return graphicsLayer { alpha = entrance.value }
}

private fun navSpring(motion: InamiMotion, dampingRatio: Float, stiffness: Float): AnimationSpec<Float> =
    when (motion.speed) {
        AnimationSpeed.NONE -> snap()
        AnimationSpeed.FAST -> spring(motion.damping(dampingRatio), stiffness)
        AnimationSpeed.SLOW -> spring(motion.damping(dampingRatio), stiffness / 2.5f)
    }

internal fun Modifier.navTab(
    meta: RouteMeta,
    selected: Boolean,
    enabled: Boolean,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
): Modifier = selectable(
    selected = selected,
    interactionSource = interactionSource,
    indication = null,
    enabled = enabled,
    role = Role.Tab,
    onClick = onClick,
).testTag("tab_" + meta.label.lowercase())

@Composable
internal fun dockedInsets(): WindowInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

/** Scrolls a bar of equally long tabs only as far as it takes to show the selected one. */
@Composable
internal fun KeepSelectedTabInView(
    indicator: NavIndicatorState,
    scrollState: ScrollState,
    tabSizePx: Int,
    tabsStartPx: Int,
    viewportPx: Int,
) {
    val motion = InamiMotion.current
    LaunchedEffect(indicator, scrollState, tabSizePx, tabsStartPx, viewportPx) {
        snapshotFlow { indicator.position.targetValue.roundToInt() to scrollState.maxValue }
            .distinctUntilChanged()
            .collectLatest { (tab, maxScroll) ->
                val target = topNavigationScrollTarget(
                    tabIndex = tab,
                    tabWidthPx = tabSizePx,
                    tabsStartOffsetPx = tabsStartPx,
                    viewportWidthPx = viewportPx,
                    scrollValue = scrollState.value,
                    maxScrollValue = maxScroll,
                )
                if (target != null && target != scrollState.value) {
                    scrollState.animateScrollTo(target, motion.spatial())
                }
            }
    }
}

/**
 * A pill that floats over the content. The selected tab sits in a liquid indicator: while it
 * travels its trailing edge lags by an amount set by its speed, so it stretches and thins in
 * flight, and each icon fills and recolours as the indicator passes over it. With [cover] the pill
 * is filled with the blurred artwork instead of its flat container.
 */
@Composable
private fun FloatingNavBar(
    tabs: List<NavKey>,
    selectedIndex: Int,
    indicator: NavIndicatorState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    navigationBarInset: Boolean,
    dim: Modifier,
    modifier: Modifier,
    cover: String?,
) {
    val insets = if (navigationBarInset) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(insets)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        FloatingPill(
            tabs = tabs,
            selectedIndex = selectedIndex,
            indicator = indicator,
            enabled = enabled,
            onSelect = onSelect,
            dim = dim,
            cover = cover,
            modifier = Modifier.widthIn(max = FloatingItemWidth * tabs.size + FloatingPadding * 2).fillMaxWidth(),
        )
    }
}

/** The pill itself. With a [contentWidth] wider than the pill its tabs scroll sideways on [scrollState]. */
@Composable
internal fun FloatingPill(
    tabs: List<NavKey>,
    selectedIndex: Int,
    indicator: NavIndicatorState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    dim: Modifier,
    cover: String?,
    modifier: Modifier = Modifier,
    scrollState: ScrollState? = null,
    contentWidth: Dp = Dp.Unspecified,
    indicatorInset: Dp = FloatingIndicatorInset,
) {
    val colors = MaterialTheme.colorScheme
    val count = tabs.size
    val indicatorColor = colors.primary
    val activeColor = colors.onPrimary
    val idleColor = colors.onSurfaceVariant
    val range = remember(indicator, count) { LiquidRange(indicator.position, (count - 1).toFloat()) }
    val barShape = partShape(CornerPart.FLOATING_BAR)
    val barCorner = partCorner(CornerPart.FLOATING_BAR)
    val itemCorner = if (barCorner >= CornerPart.FLOATING_BAR.largest.dp) FloatingItemHeight / 2 else (barCorner - FloatingPadding).coerceAtLeast(0.dp)
    Box(
        modifier = modifier
            .shadow(6.dp, barShape)
            .clip(barShape),
    ) {
        AlbumCoverSurface(
            cover = cover,
            modifier = Modifier.matchParentSize(),
            shape = barShape,
            base = colors.surfaceContainerHigh,
            blurRadius = 20.dp,
            followsPull = false,
        )
        Row(
            modifier = (if (scrollState == null) Modifier.fillMaxWidth() else Modifier.horizontalScroll(scrollState).width(contentWidth))
                .background(
                    if (cover == null) colors.surfaceContainerHigh else Color.Transparent,
                    barShape,
                )
                .drawBehind {
                    val pad = FloatingPadding.toPx()
                    val inset = indicatorInset.toPx()
                    val cell = (size.width - pad * 2) / count
                    val start = range.low()
                    val end = range.high()
                    val height = (size.height - pad * 2) * (1f - LiquidSquash * (end - start).coerceAtMost(1f))
                    val left = pad + start * cell + inset
                    val right = pad + (end + 1f) * cell - inset
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - right else left, (size.height - height) / 2f),
                        size = Size(right - left, height),
                        cornerRadius = CornerRadius(itemCorner.toPx().coerceAtMost(height / 2f)),
                    )
                }
                .padding(FloatingPadding)
                .selectableGroup(),
        ) {
            tabs.forEachIndexed { index, route ->
                key(route) {
                    val meta = routeMeta(route)
                    val source = remember { MutableInteractionSource() }
                    val covered = remember(range, index) { { coverage(range.low(), range.high(), index) } }
                    val tint = remember(covered, activeColor, idleColor) {
                        ColorProducer { lerp(idleColor, activeColor, covered()) }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(FloatingItemHeight)
                            .clip(RoundedCornerShape(itemCorner))
                            .indication(source, ripple())
                            .navTab(meta, index == selectedIndex, enabled, source) { onSelect(index) }
                            .semantics { contentDescription = meta.label }
                            .then(dim),
                        contentAlignment = Alignment.Center,
                    ) {
                        NavTabIcon(
                            meta = meta,
                            selected = index == selectedIndex,
                            interactionSource = source,
                            tint = tint,
                            fill = covered,
                        )
                    }
                }
            }
        }
    }
}

/** Indicator span in tab units: the trailing edge lags behind in proportion to the indicator's speed. */
private class LiquidRange(private val position: Animatable<Float, AnimationVector1D>, private val last: Float) {
    private fun stretch(): Float = (abs(position.velocity) * LiquidStretchPerVelocity).coerceAtMost(LiquidMaxStretch)

    fun low(): Float =
        if (position.velocity > 0f) (position.value - stretch()).coerceAtLeast(0f) else position.value

    fun high(): Float =
        if (position.velocity < 0f) (position.value + stretch()).coerceAtMost(last) else position.value
}

/** The Material 3 Expressive short navigation bar: icon over an optional label, pill indicator behind the icon. */
@Composable
private fun StandardNavBar(
    tabs: List<NavKey>,
    selectedIndex: Int,
    indicator: NavIndicatorState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    labels: Boolean,
    containerColor: Color,
    modifier: Modifier,
) {
    ShortNavigationBar(
        modifier = modifier,
        containerColor = containerColor,
        windowInsets = dockedInsets(),
    ) {
        tabs.forEachIndexed { index, route ->
            key(route) {
                val meta = routeMeta(route)
                val source = remember { MutableInteractionSource() }
                val selected = index == selectedIndex
                val progress = rememberTabProgress(index, selected, indicator)
                ShortNavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(index) },
                    icon = {
                        val color = LocalContentColor.current
                        NavTabIcon(
                            meta = meta,
                            selected = selected,
                            interactionSource = source,
                            tint = { color },
                            fill = { progress.value },
                        )
                    },
                    label = if (labels) {
                        { Text(meta.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    } else {
                        null
                    },
                    enabled = enabled,
                    interactionSource = source,
                    modifier = Modifier
                        .testTag("tab_" + meta.label.lowercase())
                        .then(if (labels) Modifier else Modifier.semantics { contentDescription = meta.label }),
                )
            }
        }
    }
}

/**
 * Labels only, laid out like the top tab row: fixed-width tabs that scroll sideways once they no
 * longer fit, a pill that slides with the pager, and auto-scroll that keeps the selected tab in view.
 */
@Composable
private fun TextNavBar(
    tabs: List<NavKey>,
    selectedIndex: Int,
    indicator: NavIndicatorState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    containerColor: Color,
    dim: Modifier,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val pillColor = colors.secondaryContainer
    Surface(color = containerColor, contentColor = colors.onSurface, modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .windowInsetsPadding(dockedInsets())
                .fillMaxWidth()
                .height(DockedBarHeight),
        ) {
            val tabWidth = (maxWidth / tabs.size.coerceAtMost(TextPreferredVisibleTabs)).coerceIn(TextTabMinWidth, TextTabMaxWidth)
            val tabsWidth = tabWidth * tabs.size
            val contentWidth = if (tabsWidth > maxWidth) tabsWidth else maxWidth
            val tabsStart = (contentWidth - tabsWidth) / 2
            val tabWidthPx = with(density) { tabWidth.roundToPx() }
            val tabsStartPx = with(density) { tabsStart.roundToPx() }
            val viewportPx = constraints.maxWidth

            KeepSelectedTabInView(indicator, scrollState, tabWidthPx, tabsStartPx, viewportPx)

            Box(Modifier.fillMaxSize().horizontalScroll(scrollState).then(dim)) {
                Row(
                    modifier = Modifier
                        .width(contentWidth)
                        .fillMaxHeight()
                        .drawBehind {
                            val inset = TextPillInset.toPx()
                            val height = TextPillHeight.toPx()
                            val start = tabsStartPx + tabWidthPx * indicator.position.value
                            drawRoundRect(
                                color = pillColor,
                                topLeft = Offset(
                                    x = (if (layoutDirection == LayoutDirection.Rtl) size.width - start - tabWidthPx else start) + inset,
                                    y = (size.height - height) / 2f,
                                ),
                                size = Size(tabWidthPx - inset * 2, height),
                                cornerRadius = CornerRadius(height / 2f),
                            )
                        }
                        .padding(start = tabsStart)
                        .selectableGroup(),
                ) {
                    tabs.forEachIndexed { index, route ->
                        key(route) {
                            TextNavItem(
                                meta = routeMeta(route),
                                index = index,
                                selected = index == selectedIndex,
                                enabled = enabled,
                                indicator = indicator,
                                onClick = { onSelect(index) },
                                modifier = Modifier.width(tabWidth),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TextNavItem(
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
    val press = rememberPressScale(source, pressedScale = 0.9f)
    val idleColor = colors.onSurfaceVariant
    val activeColor = colors.onSecondaryContainer
    val textColor = remember(indicator, index, idleColor, activeColor) {
        ColorProducer { lerp(idleColor, activeColor, indicator.coverage(index)) }
    }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .navTab(meta, selected, enabled, source, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(TextPillHeight)
                .padding(horizontal = TextPillInset)
                .graphicsLayer {
                    scaleX = press.value
                    scaleY = press.value
                }
                .clip(CircleShape)
                .indication(source, ripple())
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = meta.label,
                style = if (selected) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.titleSmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Inami's own look: the selected tab takes the room of more than two tabs and opens into a filled
 * pill with its name, while the others collapse to icons. Widths are set in the measure pass from
 * each tab's progress, so following a swipe relayouts the bar without recomposing it.
 */
@Composable
private fun SpotlightNavBar(
    tabs: List<NavKey>,
    selectedIndex: Int,
    indicator: NavIndicatorState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    containerColor: Color,
    dim: Modifier,
    modifier: Modifier,
) {
    val progresses = tabs.mapIndexed { index, route ->
        key(route) { rememberTabProgress(index, index == selectedIndex, indicator) }
    }
    Surface(color = containerColor, contentColor = MaterialTheme.colorScheme.onSurface, modifier = modifier.fillMaxWidth()) {
        Layout(
            content = {
                tabs.forEachIndexed { index, route ->
                    key(route) {
                        SpotlightNavItem(
                            meta = routeMeta(route),
                            selected = index == selectedIndex,
                            enabled = enabled,
                            progress = progresses[index],
                            onClick = { onSelect(index) },
                            dim = dim,
                        )
                    }
                }
            },
            modifier = Modifier
                .windowInsetsPadding(dockedInsets())
                .fillMaxWidth()
                .height(SpotlightBarHeight)
                .padding(horizontal = 12.dp)
                .selectableGroup(),
        ) { measurables, constraints ->
            val gap = SpotlightGap.roundToPx()
            val count = measurables.size
            val available = (constraints.maxWidth - gap * (count - 1)).coerceAtLeast(0)
            val weights = FloatArray(count) { index ->
                val growth = progresses.getOrNull(index)?.value?.coerceAtLeast(0f) ?: 0f
                1f + (SpotlightGrowth - 1f) * growth
            }
            val total = weights.sum()
            val placeables = measurables.mapIndexed { index, measurable ->
                val width = (available * weights[index] / total).roundToInt()
                measurable.measure(Constraints.fixed(width, constraints.maxHeight))
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                var x = 0
                placeables.forEach { placeable ->
                    placeable.placeRelative(x, 0)
                    x += placeable.width + gap
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SpotlightNavItem(
    meta: RouteMeta,
    selected: Boolean,
    enabled: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
    onClick: () -> Unit,
    dim: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val source = remember { MutableInteractionSource() }
    val pillColor = colors.primary
    val idleColor = colors.onSurfaceVariant
    val activeColor = colors.onPrimary
    val tint = remember(progress, idleColor, activeColor) {
        ColorProducer { lerp(idleColor, activeColor, progress.value.coerceIn(0f, 1f)) }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navTab(meta, selected, enabled, source, onClick)
            .semantics { contentDescription = meta.label }
            .then(dim),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(SpotlightPillHeight)
                .drawBehind {
                    val value = progress.value.coerceIn(0f, 1f)
                    if (value > 0f) {
                        drawRoundRect(color = pillColor, alpha = value, cornerRadius = CornerRadius(size.height / 2f))
                    }
                }
                .clip(CircleShape)
                .indication(source, ripple())
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavTabIcon(
                meta = meta,
                selected = selected,
                interactionSource = source,
                tint = tint,
                fill = { progress.value },
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(motion.fastEffects()) + expandHorizontally(motion.fastSpatial(), expandFrom = Alignment.Start),
                exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.fastSpatial(), shrinkTowards = Alignment.Start),
            ) {
                Text(
                    text = meta.label,
                    modifier = Modifier.padding(start = 8.dp).clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = activeColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
