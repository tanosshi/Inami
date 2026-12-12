package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

private const val SideInsetFraction = 0.01f

@Composable
fun WideMiniPlayerHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxWidth().symmetricSideInset()) {
        content()
    }
}

/** Rounds the inset once and applies it to both sides, so an odd leftover pixel never lands on one edge. */
private fun Modifier.symmetricSideInset() = layout { measurable, constraints ->
    val inset = if (constraints.hasBoundedWidth) (constraints.maxWidth * SideInsetFraction).roundToInt() else 0
    val width = (constraints.maxWidth - inset * 2).coerceAtLeast(0)
    val placeable = measurable.measure(
        if (constraints.hasBoundedWidth) constraints.copy(minWidth = width, maxWidth = width) else constraints,
    )
    val layoutWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
    layout(layoutWidth, placeable.height) {
        placeable.place(inset, 0)
    }
}
