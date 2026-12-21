package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val HapticMinIntervalMillis = 40L
private val FastScrollEdgeWidth = 56.dp

/**
 * The edge strip takes over drags that start in it, so it only arms once the content spans this many
 * screens. Below that it would swallow ordinary scrolls on the trailing edge and turn them into
 * whole-row jumps between a handful of positions.
 */
private const val FastScrollMinScreens = 3

private fun spansScreens(totalItems: Int, visibleItems: Int, canScroll: Boolean): Boolean =
    canScroll && visibleItems > 0 && totalItems >= visibleItems * FastScrollMinScreens
private val FastScrollThumbInset = 2.dp
private val FastScrollThumbDragWidth = 8.dp
private val FastScrollPreviewFingerGap = 40.dp
private val FastScrollPreviewEdgeMargin = 8.dp
private val FastScrollPreviewFlipHysteresis = 16.dp

private data class FastScrollPreview(
    val index: Int,
    val label: String,
)

@Composable
fun <T> InamiFastScrollbar(
    listState: LazyListState,
    items: List<T>,
    itemKey: (T) -> Any,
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
    val firstVisibleItemIndex = closestItemIndex(
        lazyIndex = listState.firstVisibleItemIndex,
        itemCount = items.size,
        itemToLazyIndex = itemToLazyIndex,
    )
    val worthFastScrolling by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            spansScreens(
                totalItems = info.totalItemsCount,
                visibleItems = info.visibleItemsInfo.size,
                canScroll = listState.canScrollBackward || listState.canScrollForward,
            )
        }
    }
    FastScrollbarEngine(
        items = items,
        itemKey = itemKey,
        labelForItem = labelForItem,
        currentItemIndex = firstVisibleItemIndex,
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
    itemKey: (T) -> Any,
    labelForItem: (item: T, index: Int, totalCount: Int) -> String,
    isEnabled: Boolean = true,
    onDraggingChanged: (Boolean) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val worthFastScrolling by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            spansScreens(
                totalItems = info.totalItemsCount,
                visibleItems = info.visibleItemsInfo.size,
                canScroll = gridState.canScrollBackward || gridState.canScrollForward,
            )
        }
    }
    FastScrollbarEngine(
        items = items,
        itemKey = itemKey,
        labelForItem = labelForItem,
        currentItemIndex = gridState.firstVisibleItemIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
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
    itemKey: (T) -> Any,
    labelForItem: (item: T, index: Int, totalCount: Int) -> String,
    currentItemIndex: Int,
    canScroll: Boolean,
    scrollToItem: suspend (Int) -> Unit,
    isEnabled: Boolean,
    showPreviewLabel: Boolean = true,
    onDraggingChanged: (Boolean) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val isActive = isEnabled && canScroll && items.size >= 2

    val currentItems by rememberUpdatedState(items)
    val currentLabelForItem by rememberUpdatedState(labelForItem)
    val currentScrollToItem by rememberUpdatedState(scrollToItem)
    val currentDraggingCallback by rememberUpdatedState(onDraggingChanged)
    val haptics = LocalHapticController.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val thumbHeightPx = with(density) { 56.dp.toPx() }
    val thumbDragWidthPx = with(density) { FastScrollThumbDragWidth.toPx() }
    val thumbInsetPx = with(density) { FastScrollThumbInset.toPx() }
    var dragX by remember { mutableFloatStateOf(0f) }
    val settleX = remember { Animatable(0f) }
    var trackHeightPx by remember { mutableFloatStateOf(0f) }
    var previewWidthPx by remember { mutableFloatStateOf(0f) }
    var previewFlipped by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<FastScrollPreview?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var lastDragIndex by remember { mutableIntStateOf(currentItemIndex) }
    val lastRequestedIndex = remember { intArrayOf(-1) }
    val lastHapticLabel = remember { arrayOfNulls<String>(1) }
    val lastHapticMark = remember { arrayOfNulls<TimeMark>(1) }
    val scrollRequests = remember { Channel<Int>(Channel.CONFLATED) }

    DisposableEffect(Unit) {
        onDispose {
            scrollRequests.close()
            currentDraggingCallback(false)
        }
    }

    LaunchedEffect(scrollRequests) {
        for (firstIndex in scrollRequests) {
            withFrameNanos { }
            var latestIndex = firstIndex
            while (true) {
                latestIndex = scrollRequests.tryReceive().getOrNull() ?: break
            }
            currentScrollToItem(latestIndex)
        }
    }

    LaunchedEffect(items, labelForItem, isDragging) {
        val currentPreview = preview ?: return@LaunchedEffect
        if (!isDragging || items.isEmpty()) return@LaunchedEffect
        val safeIndex = currentPreview.index.coerceIn(0, items.lastIndex)
        val updatedLabel = labelForItem(items[safeIndex], safeIndex, items.size)
        if (updatedLabel != currentPreview.label) {
            preview = FastScrollPreview(safeIndex, updatedLabel)
            if ((lastHapticMark[0]?.elapsedNow()?.inWholeMilliseconds ?: Long.MAX_VALUE) >= HapticMinIntervalMillis) {
                haptics.quickClick()
                lastHapticMark[0] = TimeSource.Monotonic.markNow()
            }
            lastHapticLabel[0] = updatedLabel
        }
    }

    fun scrollToIndex(index: Int, fromDrag: Boolean) {
        val snapshot = currentItems
        if (snapshot.isEmpty()) return
        val safeIndex = index.coerceIn(0, snapshot.lastIndex)
        if (safeIndex == lastRequestedIndex[0] && preview != null) return
        lastRequestedIndex[0] = safeIndex
        val label = currentLabelForItem(snapshot[safeIndex], safeIndex, snapshot.size)
        val previousLabel = preview?.label
        preview = FastScrollPreview(safeIndex, label)
        lastDragIndex = safeIndex
        if (fromDrag && isDragging && previousLabel != null && label != lastHapticLabel[0] && label != previousLabel) {
            if ((lastHapticMark[0]?.elapsedNow()?.inWholeMilliseconds ?: Long.MAX_VALUE) >= HapticMinIntervalMillis) {
                haptics.quickClick()
                lastHapticMark[0] = TimeSource.Monotonic.markNow()
            }
            lastHapticLabel[0] = label
        }
        scrollRequests.trySend(safeIndex)
    }

    val motion = InamiMotion.current

    LaunchedEffect(isDragging) {
        if (isDragging) return@LaunchedEffect
        settleX.snapTo(dragX)
        settleX.animateTo(0f, motion.fastSpatial())
    }

    fun scrollFromY(y: Float, fromDrag: Boolean) {
        val range = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val fraction = ((y - thumbHeightPx / 2f) / range).coerceIn(0f, 1f)
        scrollToIndex(fastScrollIndex(fraction, currentItems.size), fromDrag)
    }

    val rawProgress = fastScrollFraction(currentItemIndex, items.size)
    val animatedProgress = if (isDragging) fastScrollFraction(lastDragIndex, items.size) else rawProgress
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 6.dp,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "fast scrollbar width",
    )
    val thumbAlpha by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = InamiMotion.current.fastEffects(),
        label = "fast scrollbar emphasis",
    )
    val previewLabel = preview?.label
    val firstKey = items.firstOrNull()?.let(itemKey)
    val lastKey = items.lastOrNull()?.let(itemKey)

    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()
    val topPaddingPx = with(density) { topPadding.toPx() }
    val edgeWidthPx = with(density) { FastScrollEdgeWidth.toPx() }
    val previewGapPx = with(density) { FastScrollPreviewFingerGap.toPx() }
    val previewMarginPx = with(density) { FastScrollPreviewEdgeMargin.toPx() }
    val previewHysteresisPx = with(density) { FastScrollPreviewFlipHysteresis.toPx() }
    val thumbRestCenterPx = thumbInsetPx + thumbDragWidthPx / 2f
    val previewSide by animateFloatAsState(
        targetValue = if (previewFlipped) 1f else 0f,
        animationSpec = motion.fastSpatial(),
        label = "fast scroll preview side",
    )
    val gestureModifier = if (isActive) {
        Modifier.pointerInput(items.size, firstKey, lastKey, layoutDirection, topPadding, motion.speed, motion.calm) {
            val trackWidthPx = size.width.toFloat()
            val trailingEdgeStart = trackWidthPx - edgeWidthPx
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                val isInTrailingEdge = when (layoutDirection) {
                    LayoutDirection.Ltr -> down.position.x >= trailingEdgeStart
                    LayoutDirection.Rtl -> down.position.x <= edgeWidthPx
                }
                if (!isInTrailingEdge) return@awaitEachGesture

                var dragStarted = false
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes
                            .firstOrNull { it.id == down.id }
                            ?: break
                        if (!change.pressed) break

                        val deltaY = change.position.y - down.position.y
                        if (!dragStarted) {
                            if (abs(deltaY) <= touchSlop) continue
                            dragStarted = true
                            isDragging = true
                            lastRequestedIndex[0] = -1
                            lastHapticLabel[0] = null
                            lastHapticMark[0] = null
                            currentDraggingCallback(true)
                        }
                        change.consume()
                        val fingerXFromEdge = when (layoutDirection) {
                            LayoutDirection.Ltr -> size.width - change.position.x
                            LayoutDirection.Rtl -> change.position.x
                        }
                        dragX = fastScrollThumbX(
                            fingerXFromEdge = fingerXFromEdge,
                            trackWidthPx = trackWidthPx,
                            thumbWidthPx = thumbDragWidthPx,
                            insetPx = thumbInsetPx,
                        )
                        val flipped = fastScrollPreviewFlipped(
                            thumbCenterFromEdge = thumbRestCenterPx - dragX,
                            previewWidthPx = previewWidthPx,
                            gapPx = previewGapPx,
                            trackWidthPx = trackWidthPx,
                            marginPx = previewMarginPx,
                            hysteresisPx = previewHysteresisPx,
                            flipped = previewFlipped,
                        )
                        if (flipped != previewFlipped) previewFlipped = flipped
                        scrollFromY(change.position.y - topPaddingPx, fromDrag = true)
                    }
                } finally {
                    if (dragStarted) {
                        isDragging = false
                        currentDraggingCallback(false)
                    }
                }
            }
        }
    } else {
        Modifier
    }

    fun thumbOffsetX(): Int = if (isDragging) dragX.roundToInt() else settleX.value.roundToInt()

    Box(modifier.fillMaxSize().then(gestureModifier)) {
        content()
        if (!isActive) return@Box
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(top = topPadding, bottom = bottomPadding)
                .width(FastScrollEdgeWidth)
                .fillMaxHeight()
                .onSizeChanged { trackHeightPx = it.height.toFloat() }
                .semantics {
                    contentDescription = "Fast scroll"
                    stateDescription = previewLabel ?: items.getOrNull(currentItemIndex)?.let {
                        labelForItem(it, currentItemIndex, items.size)
                    }.orEmpty()
                    progressBarRangeInfo = ProgressBarRangeInfo(animatedProgress, 0f..1f)
                    setProgress { value ->
                        scrollToIndex(fastScrollIndex(value, currentItems.size), fromDrag = false)
                        true
                    }
                },
        ) {
            val availableHeight = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
            val thumbOffset = (availableHeight * animatedProgress).roundToInt()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 2.dp)
                    .offset { IntOffset(thumbOffsetX(), thumbOffset) }
                    .graphicsLayer { alpha = thumbAlpha }
                    .size(width = thumbWidth, height = 56.dp)
                    .clip(RoundedCornerShape(50))
                    .graphicsLayer {
                        shadowElevation = if (isDragging) 3.dp.toPx() else 0f
                    }
                    .then(
                        Modifier.graphicsLayer {
                            clip = true
                            shape = RoundedCornerShape(50)
                        },
                    ),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxSize(),
                ) {}
            }

            val visiblePreview = preview
            AnimatedVisibility(
                visible = showPreviewLabel && visiblePreview != null && isDragging,
                enter = fadeIn(InamiMotion.current.fastEffects()) +
                    scaleIn(InamiMotion.current.fastSpatial(), initialScale = 0.9f) +
                    slideInHorizontally(InamiMotion.current.fastSpatial()) { width ->
                        if (layoutDirection == LayoutDirection.Ltr) width / 5 else -width / 5
                    },
                exit = fadeOut(InamiMotion.current.fastEffects()) +
                    scaleOut(InamiMotion.current.fastSpatial(), targetScale = 0.92f) +
                    slideOutHorizontally(InamiMotion.current.fastSpatial()) { width ->
                        if (layoutDirection == LayoutDirection.Ltr) width / 5 else -width / 5
                    },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .onSizeChanged { previewWidthPx = it.width.toFloat() }
                    .offset {
                        val previewHeight = with(density) { 44.dp.toPx() }
                        val centered = thumbOffset + (thumbHeightPx - previewHeight) / 2f
                        IntOffset(
                            fastScrollPreviewX(
                                thumbX = thumbOffsetX().toFloat(),
                                thumbRestCenterPx = thumbRestCenterPx,
                                previewWidthPx = previewWidthPx,
                                gapPx = previewGapPx,
                                side = previewSide,
                            ).roundToInt(),
                            centered.coerceIn(0f, (trackHeightPx - previewHeight).coerceAtLeast(0f)).roundToInt(),
                        )
                    },
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shape = MaterialTheme.shapes.largeIncreased,
                    tonalElevation = 3.dp,
                    modifier = Modifier.animateContentSize(
                        animationSpec = InamiMotion.current.fastSpatial(),
                    ),
                ) {
                    AnimatedContent(
                        targetState = visiblePreview ?: FastScrollPreview(0, ""),
                        transitionSpec = {
                            val direction = if (targetState.index >= initialState.index) 1 else -1
                            (slideInVertically(motion.fastSpatial()) { it * direction / 2 } + fadeIn(motion.fastEffects()))
                                .togetherWith(
                                    slideOutVertically(motion.fastSpatial()) { -it * direction / 2 } + fadeOut(motion.fastEffects()),
                                )
                        },
                        contentKey = FastScrollPreview::label,
                        label = "fast scroll preview label",
                    ) { target ->
                        Text(
                            text = target.label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        )
                    }
                }
            }
        }
    }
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
