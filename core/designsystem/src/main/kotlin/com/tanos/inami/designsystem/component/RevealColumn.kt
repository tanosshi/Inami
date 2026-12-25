package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import kotlin.math.roundToInt

/**
 * A [Column] for children that expand and shrink. `Arrangement.spacedBy` keeps the whole gap around a shrinking
 * `AnimatedVisibility` until it leaves the composition, so everything below jumps by that gap on the last frame.
 * Here the gap closes together with the child.
 *
 * A child shorter than [spacing] counts as shrinking, so a thin divider or progress bar needs its own padding.
 */
@Composable
fun RevealColumn(
    modifier: Modifier = Modifier,
    spacing: Dp,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val gaps = remember(spacing) { RevealSpacing(spacing) }
    Column(
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, constraints.constrainHeight(minOf(gaps.usedHeight, placeable.height))) {
                placeable.place(0, 0)
            }
        },
        verticalArrangement = gaps,
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

/** What an exit animation should keep drawing: the latest [value] that was not null. */
@Composable
fun <T : Any> rememberLastShown(value: T?): T? {
    val last = remember { LastShown<T>() }
    if (value != null) last.value = value
    return last.value
}

/** Not snapshot state: only a new value changes it, and that one already recomposes the caller. */
private class LastShown<T : Any>(var value: T? = null)

private class RevealSpacing(override val spacing: Dp) : Arrangement.Vertical {
    /** Set while the column measures itself, right before the layout modifier around it reads it. */
    var usedHeight = 0
        private set

    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        usedHeight = revealPositions(sizes, spacing.toPx(), outPositions)
    }
}

/** Fills [outPositions] and returns the height used. A gap is as open as the less visible of its two sides allows. */
internal fun revealPositions(sizes: IntArray, spacing: Float, outPositions: IntArray): Int {
    var y = 0f
    var shownAbove = 0f
    sizes.forEachIndexed { index, size ->
        val shown = if (spacing <= 0f) 1f else (size / spacing).coerceAtMost(1f)
        y += spacing * shown * shownAbove
        outPositions[index] = y.roundToInt()
        y += size
        shownAbove = (shownAbove + shown).coerceAtMost(1f)
    }
    return y.roundToInt()
}
