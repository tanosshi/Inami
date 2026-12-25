package com.tanos.inami.designsystem.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonShapes
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.CornerPart

/*
 * Material's `…Defaults.shapesFor(height)`, connected groups and split buttons bring fixed pills that no theme reaches.
 * These stand in for them everywhere in the app and hand back Material's own while buttons are round.
 */

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun buttonShapesFor(height: Dp): ButtonShapes {
    val corners = LocalInamiCorners.current
    if (corners.hasRoundButtons) return ButtonDefaults.shapesFor(height)
    val scale = (height / ButtonDefaults.MinHeight).coerceAtLeast(1f)
    return ButtonShapes(
        shape = RoundedCornerShape(corners.radius(CornerPart.BUTTON) * scale),
        pressedShape = RoundedCornerShape(corners.pressedButton * scale),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun toggleButtonShapesFor(height: Dp): ToggleButtonShapes {
    val corners = LocalInamiCorners.current
    if (corners.hasRoundButtons) return ToggleButtonDefaults.shapesFor(height)
    return ToggleButtonShapes(
        shape = RoundedCornerShape(corners.radius(CornerPart.BUTTON)),
        pressedShape = RoundedCornerShape(corners.pressedButton),
        checkedShape = RoundedCornerShape(corners.checkedButton),
    )
}

/** For the button at [index] of a row of connected ones. A single button counts as the first. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun connectedButtonShapes(index: Int, lastIndex: Int): ToggleButtonShapes {
    val corners = LocalInamiCorners.current
    if (corners.hasRoundButtons) {
        return when (index) {
            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
        }
    }
    val outer = corners.radius(CornerPart.BUTTON)
    fun shape(inner: Dp): RoundedCornerShape {
        val start = if (index == 0) outer else inner
        val end = if (index == lastIndex) outer else inner
        return RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
    }
    return ToggleButtonShapes(
        shape = shape(minOf(outer, ConnectedInner)),
        pressedShape = shape(minOf(corners.pressedButton, ConnectedPressedInner)),
        checkedShape = RoundedCornerShape(outer),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun splitButtonLeadingShapes(height: Dp = SplitButtonDefaults.SmallContainerHeight): SplitButtonShapes =
    SplitButtonDefaults.leadingButtonShapesFor(height).withOuterCorner(height, leading = true)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun splitButtonTrailingShapes(height: Dp = SplitButtonDefaults.SmallContainerHeight): SplitButtonShapes =
    SplitButtonDefaults.trailingButtonShapesFor(height).withOuterCorner(height, leading = false)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SplitButtonShapes.withOuterCorner(height: Dp, leading: Boolean): SplitButtonShapes {
    val corners = LocalInamiCorners.current
    if (corners.hasRoundButtons) return this
    val scale = (height / ButtonDefaults.MinHeight).coerceAtLeast(1f)
    val outer = CornerSize(corners.radius(CornerPart.BUTTON) * scale)
    fun rejoin(shape: androidx.compose.ui.graphics.Shape?): RoundedCornerShape? = (shape as? RoundedCornerShape)?.let {
        if (leading) it.copy(topStart = outer, bottomStart = outer) else it.copy(topEnd = outer, bottomEnd = outer)
    }
    return SplitButtonShapes(
        shape = rejoin(shape) ?: shape,
        pressedShape = rejoin(pressedShape),
        checkedShape = if (leading) rejoin(checkedShape) else RoundedCornerShape(outer),
    )
}

private val ConnectedInner = 8.dp
private val ConnectedPressedInner = 4.dp
