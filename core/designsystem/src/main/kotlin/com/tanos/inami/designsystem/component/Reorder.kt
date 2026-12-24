package com.tanos.inami.designsystem.component

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tanos.inami.designsystem.LocalHapticController
import kotlin.math.roundToInt

/**
 * Drag-to-reorder for list rows of a similar height. The row follows the pointer while dragging, and the
 * move is sent once when the drag ends, so a remote host receives one edit per drag, not one per row.
 */
@Stable
class ReorderState {
    var draggingIndex by mutableStateOf<Int?>(null)
        private set
    var offsetPx by mutableFloatStateOf(0f)
        private set
    private var rowHeightPx = 1f

    fun start(index: Int, rowHeightPx: Float) {
        draggingIndex = index
        offsetPx = 0f
        this.rowHeightPx = rowHeightPx.coerceAtLeast(1f)
    }

    /** Moves the dragged row and returns true when it crosses into another slot. */
    fun drag(deltaPx: Float, count: Int): Boolean {
        val from = draggingIndex ?: return false
        val before = targetIndex(from, offsetPx, rowHeightPx, count)
        offsetPx += deltaPx
        return targetIndex(from, offsetPx, rowHeightPx, count) != before
    }

    /** Ends the drag and returns the move to apply, or null when the row did not leave its slot. */
    fun finish(count: Int): Pair<Int, Int>? {
        val from = draggingIndex ?: return null
        val to = targetIndex(from, offsetPx, rowHeightPx, count)
        cancel()
        return (from to to).takeIf { from != to }
    }

    fun cancel() {
        draggingIndex = null
        offsetPx = 0f
    }

    companion object {
        fun targetIndex(from: Int, offsetPx: Float, rowHeightPx: Float, count: Int): Int =
            (from + (offsetPx / rowHeightPx.coerceAtLeast(1f)).roundToInt()).coerceIn(0, (count - 1).coerceAtLeast(0))
    }
}

@Composable
fun rememberReorderState(): ReorderState = remember { ReorderState() }

/** Lifts the dragged row above its neighbours and moves it with the pointer. */
fun Modifier.reorderableRow(state: ReorderState, index: Int): Modifier =
    zIndex(if (state.draggingIndex == index) 1f else 0f)
        .graphicsLayer { translationY = if (state.draggingIndex == index) state.offsetPx else 0f }

/**
 * The handle that starts a drag, plus "Move up" and "Move down" actions for screen readers and keyboards.
 * [rowHeightPx] is the height of one row, used to turn the drag distance into positions. [touchPadding] widens
 * the area that reacts; rows with room for it should pass 12 dp for a full 48 dp target.
 */
@Composable
fun ReorderHandle(
    state: ReorderState,
    index: Int,
    count: Int,
    rowHeightPx: Float,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    touchPadding: Dp = 0.dp,
) {
    val haptic = LocalHapticController.current
    Icon(
        imageVector = Icons.Filled.DragHandle,
        contentDescription = "Reorder",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .size(24.dp + touchPadding * 2)
            .semantics {
                customActions = listOfNotNull(
                    CustomAccessibilityAction("Move up") { onMove(index, index - 1); true }.takeIf { index > 0 },
                    CustomAccessibilityAction("Move down") { onMove(index, index + 1); true }.takeIf { index < count - 1 },
                )
            }
            .pointerInput(index, count) {
                detectDragGestures(
                    onDragStart = {
                        haptic.quickClick()
                        state.start(index, rowHeightPx)
                    },
                    onDragEnd = {
                        val move = state.finish(count)
                        if (move != null) {
                            haptic.raindropSplashClean()
                            onMove(move.first, move.second)
                        } else {
                            haptic.sectionClose()
                        }
                    },
                    onDragCancel = state::cancel,
                    onDrag = { change, amount ->
                        change.consume()
                        if (state.drag(amount.y, count)) haptic.microDialPrecision()
                    },
                )
            }
            .padding(touchPadding),
    )
}
