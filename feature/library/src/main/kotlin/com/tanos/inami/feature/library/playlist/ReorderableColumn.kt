package com.tanos.inami.feature.library.playlist

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.tanos.inami.designsystem.InamiHapticFeedback
import com.tanos.inami.designsystem.LocalHapticController
import kotlin.math.roundToInt

class ReorderState internal constructor(
    val listState: LazyListState,
    private val onMove: (from: Int, to: Int) -> Unit,
    private val onDrop: () -> Unit,
    private val leadingItems: Int,
    private val movableCount: () -> Int,
    private val haptic: InamiHapticFeedback,
) {
    internal var draggingIndex by mutableStateOf<Int?>(null)
        private set
    internal var dragOffsetY by mutableStateOf(0f)
        private set

    fun isDragging(index: Int): Boolean = draggingIndex == index

    fun offsetFor(index: Int): Float = if (draggingIndex == index) dragOffsetY else 0f

    internal fun onDragStart(index: Int) {
        haptic.quickClick()
        draggingIndex = index
        dragOffsetY = 0f
    }

    internal fun onDrag(deltaY: Float) {
        val current = draggingIndex ?: return
        dragOffsetY += deltaY
        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current + leadingItems } ?: return
        val itemHeight = itemInfo.size.takeIf { it > 0 } ?: return
        val steps = (dragOffsetY / itemHeight).roundToInt()
        if (steps != 0) {
            val target = (current + steps)
                .coerceIn(0, (movableCount() - 1).coerceAtLeast(0))
            if (target != current) {
                haptic.microDialPrecision()
                onMove(current, target)
                draggingIndex = target
                dragOffsetY -= steps * itemHeight
            }
        }
    }

    internal fun onDragEnd() {
        if (draggingIndex != null) {
            haptic.raindropSplashClean()
            draggingIndex = null
            dragOffsetY = 0f
            onDrop()
        }
    }
}

/** [leadingItems] is how many list items come before the first movable row, of which there are [movableCount]. */
@Composable
fun rememberReorderState(
    onMove: (from: Int, to: Int) -> Unit,
    onDrop: () -> Unit,
    leadingItems: Int,
    movableCount: Int,
    listState: LazyListState = rememberLazyListState(),
): ReorderState {
    val haptic = LocalHapticController.current
    val currentCount by rememberUpdatedState(movableCount)
    return remember(listState, haptic) {
        ReorderState(listState, onMove, onDrop, leadingItems, { currentCount }, haptic)
    }
}

/** The row keeps its drag while it moves, so [index] may change under the finger. */
@Composable
fun Modifier.reorderHandle(state: ReorderState, index: Int): Modifier {
    val currentIndex by rememberUpdatedState(index)
    return pointerInput(state) {
        detectDragGesturesAfterLongPress(
            onDragStart = { state.onDragStart(currentIndex) },
            onDrag = { change, dragAmount ->
                change.consume()
                state.onDrag(dragAmount.y)
            },
            onDragEnd = { state.onDragEnd() },
            onDragCancel = { state.onDragEnd() },
        )
    }
}
