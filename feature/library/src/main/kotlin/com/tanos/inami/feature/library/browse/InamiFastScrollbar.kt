package com.tanos.inami.feature.library.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest

private const val HapticMinIntervalMillis = 40L

/** The trailing strip where holding still and then dragging starts a fast scroll. */
private val FastScrollLaneWidth = 56.dp

/** The visible pill can be grabbed directly, within this distance of the edge. */
private val FastScrollThumbTouchWidth = 48.dp
private val FastScrollThumbTouchMargin = 20.dp

/** Closer to the edge than this the pill takes the whole touch; further in, taps still reach the row's buttons. */
private val FastScrollThumbOwnedWidth = 24.dp

/** The area kept free of the system back swipe moves in these steps, so scrolling does not update it every frame. */
private val GestureExclusionStep = 24.dp
private val FastScrollThumbHeight = 56.dp
/** How long a touch is watched before it is judged; until then the list scrolls as usual. */
private const val ThumbDecisionMillis = 40L
private const val LaneDecisionMillis = 120L

/**
 * Speed limits for a grab. Recorded swipes along the edge ran at 570 dp/s and up over the lane's decision time,
 * drags meant for the bar mostly below 470 dp/s. A finger that rested first, or that is on the pill, may go faster.
 */
private val FastScrollMaxLaneSpeed = 500.dp
private val FastScrollMaxAimedSpeed = 900.dp

/** The finger's current speed is measured over a span between these two. */
private const val SpeedMinSpanMillis = 12L
private const val SpeedWindowMillis = 32L
private const val ThumbLingerMillis = 2000L

/** The bar only arms once the content spans this many screens; below that plain scrolling is quicker. */
private const val FastScrollMinScreens = 3f

/** An armed bar stays until here, as the visible count changes by a row while scrolling. */
private const val FastScrollKeepScreens = 2.4f

internal fun spansScreens(totalItems: Int, visibleItems: Int, canScroll: Boolean, armed: Boolean): Boolean =
    canScroll && visibleItems > 0 && totalItems >= visibleItems * if (armed) FastScrollKeepScreens else FastScrollMinScreens

private val FastScrollThumbInset = 2.dp
private val FastScrollThumbDragWidth = 8.dp
private val FastScrollPreviewFingerGap = 40.dp
private val FastScrollPreviewEdgeMargin = 8.dp
private val FastScrollPreviewFlipHysteresis = 16.dp
private val FastScrollPreviewMaxWidth = 240.dp

private data class FastScrollPreview(
    val index: Int,
    val label: String,
)

internal enum class FastScrollIntent { WAIT, GRAB, PASS }

/**
 * Decides whether a touch in the trailing lane means the scrollbar or the list, by its speed once it has been
 * watched for long enough. [recentSpeed] is the finger's speed now and [rested] whether it stayed within the
 * slop until the decision; speeds are in px per second.
 */
internal fun fastScrollIntent(
    deltaX: Float,
    deltaY: Float,
    elapsedMillis: Long,
    recentSpeed: Float,
    rested: Boolean,
    onThumb: Boolean,
    touchSlop: Float,
    maxLaneSpeed: Float,
    maxAimedSpeed: Float,
    longPressMillis: Long,
): FastScrollIntent {
    if (maxOf(abs(deltaX), abs(deltaY)) <= touchSlop) {
        // Past the long press the row underneath has already reacted.
        return if (elapsedMillis >= longPressMillis) FastScrollIntent.PASS else FastScrollIntent.WAIT
    }
    if (abs(deltaY) <= abs(deltaX)) return FastScrollIntent.PASS
    if (elapsedMillis < fastScrollDecisionMillis(onThumb)) return FastScrollIntent.WAIT
    val speed = if (rested) recentSpeed else maxOf(recentSpeed, abs(deltaY) * 1000f / elapsedMillis)
    val limit = if (onThumb || rested) maxAimedSpeed else maxLaneSpeed
    return if (speed > limit) FastScrollIntent.PASS else FastScrollIntent.GRAB
}

internal fun fastScrollDecisionMillis(onThumb: Boolean): Long = if (onThumb) ThumbDecisionMillis else LaneDecisionMillis

/** Items scrolled past the top and still below the bottom, partial ones counted by their hidden share. */
private fun LazyListState.itemsAbove(): Float {
    val index = firstVisibleItemIndex
    val size = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: 0
    return index + hiddenShare(firstVisibleItemScrollOffset, size)
}

private fun LazyListState.itemsBelow(): Float {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    val end = info.viewportEndOffset - info.afterContentPadding
    var below = info.totalItemsCount - 1f - (visible.lastOrNull()?.index ?: return 0f)
    for (position in visible.indices.reversed()) {
        val item = visible[position]
        val hidden = item.offset + item.size - end
        if (hidden <= 0) break
        below += hiddenShare(hidden, item.size)
    }
    return below
}

private fun LazyGridState.itemsAbove(): Float {
    val index = firstVisibleItemIndex
    val visible = layoutInfo.visibleItemsInfo
    val first = visible.firstOrNull { it.index == index } ?: return index.toFloat()
    return index + hiddenShare(firstVisibleItemScrollOffset, first.size.height) * visible.count { it.row == first.row }
}

private fun LazyGridState.itemsBelow(): Float {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    val end = info.viewportEndOffset - info.afterContentPadding
    var below = info.totalItemsCount - 1f - (visible.lastOrNull()?.index ?: return 0f)
    for (position in visible.indices.reversed()) {
        val item = visible[position]
        below += hiddenShare(item.offset.y + item.size.height - end, item.size.height)
    }
    return below
}

private fun hiddenShare(hidden: Int, size: Int): Float =
    if (size <= 0) 0f else (hidden.toFloat() / size).coerceIn(0f, 1f)

@Composable
fun <T> InamiFastScrollbar(
    listState: LazyListState,
    items: List<T>,
    itemToLazyIndex: (Int) -> Int = { it },
    labelForItem: (item: T, index: Int, totalCount: Int) -> String,
    isEnabled: Boolean = true,
    /** False when the list has no meaningful order (a playlist's own order), so a label bubble would only mislead. */
    showPreviewLabel: Boolean = true,
    onDraggingChanged: (Boolean) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val worthFastScrolling by remember(listState) {
        var armed = false
        derivedStateOf {
            val info = listState.layoutInfo
            armed = spansScreens(
                totalItems = info.totalItemsCount,
                visibleItems = info.visibleItemsInfo.size,
                canScroll = listState.canScrollBackward || listState.canScrollForward,
                armed = armed,
            )
            armed
        }
    }
    FastScrollbarEngine(
        items = items,
        labelForItem = labelForItem,
        currentItemIndex = { closestItemIndex(listState.firstVisibleItemIndex, items.size, itemToLazyIndex) },
        itemsAbove = { listState.itemsAbove() },
        itemsBelow = { listState.itemsBelow() },
        totalCount = { listState.layoutInfo.totalItemsCount },
        isScrolling = { listState.isScrollInProgress },
        canScroll = worthFastScrolling,
        // The top of the track is the top of the list, headers included, not the first item below them.
        scrollToItem = { index -> listState.scrollToItem(if (index == 0) 0 else itemToLazyIndex(index)) },
        isEnabled = isEnabled,
        showPreviewLabel = showPreviewLabel,
        onDraggingChanged = onDraggingChanged,
        contentPadding = contentPadding,
        modifier = modifier,
        content = content,
    )
}

@Composable
fun <T> InamiFastGridScrollbar(
    gridState: LazyGridState,
    items: List<T>,
    labelForItem: (item: T, index: Int, totalCount: Int) -> String,
    isEnabled: Boolean = true,
    onDraggingChanged: (Boolean) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val worthFastScrolling by remember(gridState) {
        var armed = false
        derivedStateOf {
            val info = gridState.layoutInfo
            armed = spansScreens(
                totalItems = info.totalItemsCount,
                visibleItems = info.visibleItemsInfo.size,
                canScroll = gridState.canScrollBackward || gridState.canScrollForward,
                armed = armed,
            )
            armed
        }
    }
    FastScrollbarEngine(
        items = items,
        labelForItem = labelForItem,
        currentItemIndex = { gridState.firstVisibleItemIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)) },
        itemsAbove = { gridState.itemsAbove() },
        itemsBelow = { gridState.itemsBelow() },
        totalCount = { gridState.layoutInfo.totalItemsCount },
        isScrolling = { gridState.isScrollInProgress },
        canScroll = worthFastScrolling,
        scrollToItem = { index -> gridState.scrollToItem(index) },
        isEnabled = isEnabled,
        onDraggingChanged = onDraggingChanged,
        contentPadding = contentPadding,
        modifier = modifier,
        content = content,
    )
}

@Composable
private fun <T> FastScrollbarEngine(
    items: List<T>,
    labelForItem: (item: T, index: Int, totalCount: Int) -> String,
    currentItemIndex: () -> Int,
    itemsAbove: () -> Float,
    itemsBelow: () -> Float,
    totalCount: () -> Int,
    isScrolling: () -> Boolean,
    canScroll: Boolean,
    scrollToItem: suspend (Int) -> Unit,
    isEnabled: Boolean,
    showPreviewLabel: Boolean = true,
    onDraggingChanged: (Boolean) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val motion = InamiMotion.current
    val haptics by rememberUpdatedState(LocalHapticController.current)
    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()

    val currentItems by rememberUpdatedState(items)
    val currentLabelForItem by rememberUpdatedState(labelForItem)
    val currentScrollToItem by rememberUpdatedState(scrollToItem)
    val currentDraggingCallback by rememberUpdatedState(onDraggingChanged)
    val currentItemsAbove by rememberUpdatedState(itemsAbove)
    val currentItemsBelow by rememberUpdatedState(itemsBelow)
    val currentTotalCount by rememberUpdatedState(totalCount)
    val currentIsScrolling by rememberUpdatedState(isScrolling)
    val topPaddingPx by rememberUpdatedState(with(density) { topPadding.toPx() })

    val thumbHeightPx = with(density) { FastScrollThumbHeight.toPx() }
    val thumbDragWidthPx = with(density) { FastScrollThumbDragWidth.toPx() }
    val thumbInsetPx = with(density) { FastScrollThumbInset.toPx() }
    val previewGapPx = with(density) { FastScrollPreviewFingerGap.toPx() }
    val previewMarginPx = with(density) { FastScrollPreviewEdgeMargin.toPx() }
    val previewHysteresisPx = with(density) { FastScrollPreviewFlipHysteresis.toPx() }
    val thumbRestCenterPx = thumbInsetPx + thumbDragWidthPx / 2f

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val settleX = remember { Animatable(0f) }
    var trackHeightPx by remember { mutableFloatStateOf(0f) }
    var previewWidthPx by remember { mutableFloatStateOf(0f) }
    var previewFlipped by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<FastScrollPreview?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var isThumbHeld by remember { mutableStateOf(false) }
    var scrolledRecently by remember { mutableStateOf(false) }
    val lastRequestedIndex = remember { intArrayOf(-1) }
    val lastHapticMark = remember { arrayOfNulls<TimeMark>(1) }
    val scrollRequests = remember { Channel<Int>(Channel.CONFLATED) }

    // A drag in progress keeps the bar alive even if the visible count dips below the threshold on the way.
    val isActive = isEnabled && items.size >= 2 && (canScroll || isDragging)
    val currentIsActive by rememberUpdatedState(isActive)
    fun isThumbShown() = scrolledRecently || isThumbHeld || isDragging

    DisposableEffect(Unit) {
        onDispose {
            scrollRequests.close()
            currentDraggingCallback(false)
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { currentIsScrolling() || isDragging }.collectLatest { moving ->
            if (!moving) delay(ThumbLingerMillis)
            scrolledRecently = moving
        }
    }

    LaunchedEffect(scrollRequests) {
        for (firstIndex in scrollRequests) {
            withFrameNanos { }
            val latestIndex = scrollRequests.tryReceive().getOrNull() ?: firstIndex
            try {
                currentScrollToItem(latestIndex)
            } catch (_: CancellationException) {
                // The list still letting go of the finger, or a second finger, outranks this request: ask again next frame.
                currentCoroutineContext().ensureActive()
                if (isDragging) scrollRequests.trySend(scrollRequests.tryReceive().getOrNull() ?: latestIndex)
            }
        }
    }

    fun tick() {
        val sinceLast = lastHapticMark[0]?.elapsedNow()?.inWholeMilliseconds ?: Long.MAX_VALUE
        if (sinceLast < HapticMinIntervalMillis) return
        haptics.quickClick()
        lastHapticMark[0] = TimeSource.Monotonic.markNow()
    }

    LaunchedEffect(items, labelForItem, isDragging) {
        val currentPreview = preview ?: return@LaunchedEffect
        if (!isDragging || items.isEmpty()) return@LaunchedEffect
        val safeIndex = currentPreview.index.coerceIn(0, items.lastIndex)
        val updatedLabel = labelForItem(items[safeIndex], safeIndex, items.size)
        if (updatedLabel != currentPreview.label) {
            preview = FastScrollPreview(safeIndex, updatedLabel)
            tick()
        }
    }

    LaunchedEffect(isDragging) {
        if (isDragging) return@LaunchedEffect
        settleX.snapTo(dragX)
        settleX.animateTo(0f, motion.fastSpatial())
    }

    fun scrollFraction(): Float {
        val above = currentItemsAbove()
        val range = above + currentItemsBelow()
        return if (range <= 0f) 0f else above / range
    }

    fun visibleCount(): Int = (currentTotalCount() - currentItemsAbove() - currentItemsBelow()).toInt()

    fun thumbTop(): Float =
        (trackHeightPx - thumbHeightPx).coerceAtLeast(0f) * if (isDragging) dragFraction else scrollFraction()

    fun thumbOffsetX(): Int = if (isDragging) dragX.roundToInt() else settleX.value.roundToInt()

    fun scrollToFraction(fraction: Float, visibleCount: Int) {
        val snapshot = currentItems
        if (snapshot.isEmpty()) return
        val labelIndex = fastScrollIndex(fraction, snapshot.size)
        val previous = preview
        if (previous?.index != labelIndex) {
            val label = currentLabelForItem(snapshot[labelIndex], labelIndex, snapshot.size)
            preview = FastScrollPreview(labelIndex, label)
            if (isDragging && previous != null && label != previous.label) tick()
        }
        val target = fastScrollTopIndex(fraction, snapshot.size, visibleCount)
        if (target == lastRequestedIndex[0]) return
        lastRequestedIndex[0] = target
        scrollRequests.trySend(target)
    }

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging || isThumbHeld) FastScrollThumbDragWidth else 6.dp,
        animationSpec = motion.fastSpatial(),
        label = "fast scrollbar width",
    )
    val thumbAlpha = animateFloatAsState(
        targetValue = if (isThumbShown()) 1f else 0f,
        animationSpec = motion.fastEffects(),
        label = "fast scrollbar visibility",
    )
    val thumbColor = animateColorAsState(
        targetValue = if (isDragging || isThumbHeld) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = motion.fastEffects(),
        label = "fast scrollbar color",
    )
    val previewSide = animateFloatAsState(
        targetValue = if (previewFlipped) 1f else 0f,
        animationSpec = motion.fastSpatial(),
        label = "fast scroll preview side",
    )

    // Always attached and keyed on the layout alone. Compose drops everything below a removed pointer node from
    // the running gesture, so switching this on and off took the drag away from the list and gave it to the tabs.
    val gestureModifier = Modifier.pointerInput(layoutDirection, density) {
        val touchSlop = viewConfiguration.touchSlop
        val longPressMillis = viewConfiguration.longPressTimeoutMillis
        val laneWidthPx = FastScrollLaneWidth.toPx()
        val thumbTouchWidthPx = FastScrollThumbTouchWidth.toPx()
        val thumbTouchMarginPx = FastScrollThumbTouchMargin.toPx()
        val thumbOwnedWidthPx = FastScrollThumbOwnedWidth.toPx()
        val maxLaneSpeedPx = FastScrollMaxLaneSpeed.toPx()
        val maxAimedSpeedPx = FastScrollMaxAimedSpeed.toPx()
        fun fromEdge(x: Float) = if (layoutDirection == LayoutDirection.Ltr) size.width - x else x

        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial,
            )
            if (!currentIsActive) return@awaitEachGesture
            val downFromEdge = fromEdge(down.position.x)
            if (downFromEdge > laneWidthPx) return@awaitEachGesture

            val thumbTopAtDown = thumbTop()
            val onThumb = isThumbShown() &&
                downFromEdge <= thumbTouchWidthPx &&
                down.position.y - topPaddingPx in
                (thumbTopAtDown - thumbTouchMarginPx)..(thumbTopAtDown + thumbHeightPx + thumbTouchMarginPx)
            val ownsTouch = onThumb && downFromEdge <= thumbOwnedWidthPx
            isThumbHeld = onThumb
            if (ownsTouch) {
                // Keeps the row underneath from being tapped or long-pressed; the list can still scroll.
                down.consume()
            }

            var dragStarted = false
            var grabOffsetY = 0f
            var visibleAtGrab = 0
            var rested = true
            var recentSpeed = 0f
            var speedFromY = down.position.y
            var speedFromMillis = down.uptimeMillis
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial)
                        .changes
                        .firstOrNull { it.id == down.id }
                        ?: break
                    if (!change.pressed || change.isConsumed || !currentIsActive) break

                    val y = change.position.y - topPaddingPx
                    if (!dragStarted) {
                        val deltaX = change.position.x - down.position.x
                        val deltaY = change.position.y - down.position.y
                        val elapsedMillis = change.uptimeMillis - down.uptimeMillis
                        val spanMillis = change.uptimeMillis - speedFromMillis
                        if (spanMillis >= SpeedMinSpanMillis) {
                            recentSpeed = abs(change.position.y - speedFromY) * 1000f / spanMillis
                        }
                        if (spanMillis >= SpeedWindowMillis) {
                            speedFromY = change.position.y
                            speedFromMillis = change.uptimeMillis
                        }
                        if (elapsedMillis < fastScrollDecisionMillis(onThumb) && abs(deltaY) > touchSlop) rested = false
                        val intent = fastScrollIntent(
                            deltaX = deltaX,
                            deltaY = deltaY,
                            elapsedMillis = elapsedMillis,
                            recentSpeed = recentSpeed,
                            rested = rested,
                            onThumb = onThumb,
                            touchSlop = touchSlop,
                            maxLaneSpeed = maxLaneSpeedPx,
                            maxAimedSpeed = maxAimedSpeedPx,
                            longPressMillis = if (ownsTouch) Long.MAX_VALUE else longPressMillis,
                        )
                        if (intent == FastScrollIntent.WAIT) continue
                        if (intent == FastScrollIntent.PASS) break
                        dragStarted = true
                        // The pill stays where it was grabbed; from the lane it comes to the finger.
                        grabOffsetY = if (onThumb) y - (thumbTop() + thumbHeightPx / 2f) else 0f
                        visibleAtGrab = visibleCount()
                        dragFraction = scrollFraction()
                        preview = null
                        lastRequestedIndex[0] = -1
                        isDragging = true
                        tick()
                        currentDraggingCallback(true)
                    }
                    change.consume()
                    val trackWidthPx = size.width.toFloat()
                    dragX = fastScrollThumbX(
                        fingerXFromEdge = fromEdge(change.position.x),
                        trackWidthPx = trackWidthPx,
                        thumbWidthPx = thumbDragWidthPx,
                        insetPx = thumbInsetPx,
                    )
                    previewFlipped = fastScrollPreviewFlipped(
                        thumbCenterFromEdge = thumbRestCenterPx - dragX,
                        previewWidthPx = previewWidthPx,
                        gapPx = previewGapPx,
                        trackWidthPx = trackWidthPx,
                        marginPx = previewMarginPx,
                        hysteresisPx = previewHysteresisPx,
                        flipped = previewFlipped,
                    )
                    val range = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                    dragFraction = ((y - grabOffsetY - thumbHeightPx / 2f) / range).coerceIn(0f, 1f)
                    scrollToFraction(dragFraction, visibleAtGrab)
                }
            } finally {
                isThumbHeld = false
                if (dragStarted) {
                    isDragging = false
                    currentDraggingCallback(false)
                }
            }
        }
    }

    // With gesture navigation the back swipe starts on the same edge and would cancel a slightly slanted grab.
    val thumbExclusion = if (isActive && isThumbShown()) {
        Modifier.systemGestureExclusion { coordinates ->
            with(density) {
                val step = GestureExclusionStep.toPx()
                val margin = FastScrollThumbTouchMargin.toPx()
                val reach = FastScrollThumbTouchWidth.toPx() - thumbInsetPx
                val top = thumbTop()
                val steppedTop = floor((top - margin) / step) * step - top
                val width = coordinates.size.width.toFloat()
                Rect(
                    left = if (layoutDirection == LayoutDirection.Ltr) width - reach else -thumbInsetPx,
                    top = steppedTop,
                    right = if (layoutDirection == LayoutDirection.Ltr) width + thumbInsetPx else reach,
                    bottom = steppedTop + thumbHeightPx + margin * 2 + step,
                )
            }
        }
    } else {
        Modifier
    }

    Box(modifier.fillMaxSize().then(gestureModifier)) {
        content()
        if (!isActive) return@Box
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(top = topPadding, bottom = bottomPadding)
                .width(FastScrollLaneWidth)
                .fillMaxHeight()
                .onSizeChanged { trackHeightPx = it.height.toFloat() }
                .semantics {
                    val index = currentItemIndex()
                    contentDescription = "Fast scroll"
                    stateDescription = items.getOrNull(index)?.let { labelForItem(it, index, items.size) }.orEmpty()
                    progressBarRangeInfo = ProgressBarRangeInfo(fastScrollFraction(index, items.size), 0f..1f)
                    setProgress { value ->
                        lastRequestedIndex[0] = -1
                        scrollToFraction(value.coerceIn(0f, 1f), visibleCount())
                        true
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = FastScrollThumbInset)
                    .offset { IntOffset(thumbOffsetX(), thumbTop().roundToInt()) }
                    .then(thumbExclusion)
                    .size(width = thumbWidth, height = FastScrollThumbHeight)
                    .graphicsLayer {
                        alpha = thumbAlpha.value
                        shape = CircleShape
                        clip = true
                        shadowElevation = if (isDragging) 3.dp.toPx() else 0f
                    }
                    .drawBehind { drawRect(thumbColor.value) },
            )

            val visiblePreview = preview
            AnimatedVisibility(
                visible = showPreviewLabel && visiblePreview != null && isDragging,
                enter = fadeIn(motion.fastEffects()) +
                    scaleIn(motion.fastSpatial(), initialScale = 0.9f) +
                    slideInHorizontally(motion.fastSpatial()) { width ->
                        if (layoutDirection == LayoutDirection.Ltr) width / 5 else -width / 5
                    },
                exit = fadeOut(motion.fastEffects()) +
                    scaleOut(motion.fastSpatial(), targetScale = 0.92f) +
                    slideOutHorizontally(motion.fastSpatial()) { width ->
                        if (layoutDirection == LayoutDirection.Ltr) width / 5 else -width / 5
                    },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val previewHeight = 44.dp.toPx()
                        val centered = thumbTop() + (thumbHeightPx - previewHeight) / 2f
                        IntOffset(
                            fastScrollPreviewX(
                                thumbX = thumbOffsetX().toFloat(),
                                thumbRestCenterPx = thumbRestCenterPx,
                                previewWidthPx = previewWidthPx,
                                gapPx = previewGapPx,
                                side = previewSide.value,
                            ).roundToInt(),
                            centered.coerceIn(0f, (trackHeightPx - previewHeight).coerceAtLeast(0f)).roundToInt(),
                        )
                    }
                    // The label is wider than the lane it hangs from.
                    .wrapContentWidth(Alignment.End, unbounded = true)
                    .onSizeChanged { previewWidthPx = it.width.toFloat() },
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shape = cardShapes.largeIncreased,
                    tonalElevation = 3.dp,
                    modifier = Modifier
                        .widthIn(max = FastScrollPreviewMaxWidth)
                        .animateContentSize(animationSpec = motion.fastSpatial()),
                ) {
                    // Swapped at once: letters pass faster than a transition, which would leave the bubble blank.
                    Text(
                        text = visiblePreview?.label.orEmpty(),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    )
                }
            }
        }
    }
}

/** The item to put at the top for [fraction]: the last screenful is the end of the track, so only the end asks for the last item. */
fun fastScrollTopIndex(fraction: Float, itemCount: Int, visibleCount: Int): Int {
    if (itemCount <= 1) return 0
    if (fraction >= 1f) return itemCount - 1
    return (fraction.coerceAtLeast(0f) * (itemCount - visibleCount).coerceIn(1, itemCount - 1)).roundToInt()
}

fun fastScrollIndex(fraction: Float, itemCount: Int): Int {
    if (itemCount <= 1) return 0
    return (fraction.coerceIn(0f, 1f) * (itemCount - 1)).roundToInt()
}

fun fastScrollFraction(index: Int, itemCount: Int): Float {
    if (itemCount <= 1) return 0f
    return index.coerceIn(0, itemCount - 1).toFloat() / (itemCount - 1)
}

/**
 * Offset of the pill from its resting trailing spot so its centre sits under the finger anywhere across the track;
 * never positive. Negative moves toward the start edge; `Modifier.offset` mirrors it in RTL.
 */
fun fastScrollThumbX(
    fingerXFromEdge: Float,
    trackWidthPx: Float,
    thumbWidthPx: Float,
    insetPx: Float,
): Float {
    if (trackWidthPx <= 0f) return 0f
    val restingCenter = insetPx + thumbWidthPx / 2f
    val maxCenter = (trackWidthPx - restingCenter).coerceAtLeast(restingCenter)
    return restingCenter - fingerXFromEdge.coerceIn(restingCenter, maxCenter)
}

/** Whether the preview sits on the edge side of the finger because the start side has no room; [hysteresisPx] stops flicker at the boundary. */
fun fastScrollPreviewFlipped(
    thumbCenterFromEdge: Float,
    previewWidthPx: Float,
    gapPx: Float,
    trackWidthPx: Float,
    marginPx: Float,
    hysteresisPx: Float,
    flipped: Boolean,
): Boolean {
    val needed = thumbCenterFromEdge + gapPx + previewWidthPx
    val limit = trackWidthPx - marginPx
    return if (flipped) needed > limit - hysteresisPx else needed > limit
}

fun fastScrollPreviewX(
    thumbX: Float,
    thumbRestCenterPx: Float,
    previewWidthPx: Float,
    gapPx: Float,
    side: Float,
): Float {
    val center = thumbRestCenterPx - thumbX
    val startSide = -(center + gapPx)
    val edgeSide = minOf(0f, -(center - gapPx - previewWidthPx))
    return startSide + (edgeSide - startSide) * side
}

fun closestItemIndex(
    lazyIndex: Int,
    itemCount: Int,
    itemToLazyIndex: (Int) -> Int,
): Int {
    if (itemCount <= 1) return 0
    var low = 0
    var high = itemCount - 1
    while (low <= high) {
        val middle = (low + high) ushr 1
        val mapped = itemToLazyIndex(middle)
        when {
            mapped < lazyIndex -> low = middle + 1
            mapped > lazyIndex -> high = middle - 1
            else -> return middle
        }
    }
    return low.coerceIn(0, itemCount - 1)
}
