package com.tanos.inami.feature.library.browse

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupOuterCorner

enum class SelectionRun {
    NONE,
    SINGLE,
    FIRST,
    MIDDLE,
    LAST,
    ;

    val connectsAbove: Boolean get() = this == MIDDLE || this == LAST
    val connectsBelow: Boolean get() = this == FIRST || this == MIDDLE
}

fun selectionRun(selected: Boolean, previousSelected: Boolean, nextSelected: Boolean): SelectionRun = when {
    !selected -> SelectionRun.NONE
    previousSelected && nextSelected -> SelectionRun.MIDDLE
    previousSelected -> SelectionRun.LAST
    nextSelected -> SelectionRun.FIRST
    else -> SelectionRun.SINGLE
}

/**
 * Rounded outer corners for the run, tight inner corners where it meets the selected row beside it. Read the shape
 * inside a draw or layer block so the corner animation never recomposes the row.
 */
@Composable
fun animateSelectionRunCorners(
    run: SelectionRun,
    restingCorner: Dp,
    selectedCorner: Dp = SelectionOuterCorner,
    pressedCorner: Dp? = null,
    pressed: Boolean = false,
): SelectionRunCorners {
    val motion = InamiMotion.current
    val alone = cardCorner(restingCorner)
    val joined = SelectionInnerCorner
    fun target(connected: Boolean): Dp = when {
        pressed && pressedCorner != null -> pressedCorner
        run == SelectionRun.NONE -> alone
        connected -> joined
        else -> selectedCorner
    }
    val top = animateDpAsState(target(run.connectsAbove), motion.fastSpatial(), label = "selectionRunTop")
    val bottom = animateDpAsState(target(run.connectsBelow), motion.fastSpatial(), label = "selectionRunBottom")
    return remember(top, bottom) { SelectionRunCorners(top, bottom) }
}

@Stable
class SelectionRunCorners(private val top: State<Dp>, private val bottom: State<Dp>) {
    /** The spring swings past its target, which is below zero on the way to a square corner. */
    fun shape(): Shape {
        val above = top.value.coerceAtLeast(0.dp)
        val below = bottom.value.coerceAtLeast(0.dp)
        return RoundedCornerShape(topStart = above, topEnd = above, bottomStart = below, bottomEnd = below)
    }
}

val SelectionOuterCorner: Dp
    @Composable @ReadOnlyComposable get() = groupOuterCorner(24.dp)
val SelectionInnerCorner: Dp
    @Composable @ReadOnlyComposable get() = groupInnerCorner(standard = 4.dp)
