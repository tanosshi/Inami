package com.tanos.inami.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

internal val SwipeOpenDistance = 56.dp
internal const val MaxStretchFactor = 1.5f

/** Pulled up, the bar rounds off towards the player it opens. */
private val StretchedCornerGain = 12.dp

/** How far the bar has been pulled up, and the outline it has there, for whatever is drawn behind or above it. */
@Stable
class MiniPlayerStretchState {
    var pullUpPx by mutableFloatStateOf(0f)

    /** The resting bar in window coordinates. */
    internal var restingBounds by mutableStateOf(Rect.Zero)
    internal var restingCorner by mutableStateOf(0.dp)

    /** On the album cover the outline is the cover's, which is scaled up with the pull, corners included. */
    internal var onCover by mutableStateOf(false)
}

val LocalMiniPlayerStretch = staticCompositionLocalOf<MiniPlayerStretchState?> { null }

internal fun Density.pulledCorner(resting: Dp, pullUpPx: Float): CornerRadius {
    val progress = (pullUpPx / (SwipeOpenDistance.toPx() * MaxStretchFactor)).coerceIn(0f, 1f)
    return CornerRadius(lerp(resting.toPx(), (resting + StretchedCornerGain).toPx(), progress))
}

/**
 * For a layer that lies above the mini player and ends at its top edge: leaves out the outline of the pulled bar,
 * so the stretch shows instead of disappearing under the layer. Draw phase only.
 */
@Composable
fun Modifier.makeWayForMiniPlayer(stretch: MiniPlayerStretchState): Modifier {
    val path = remember { Path() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInWindow() }
        .drawWithContent {
            val pull = stretch.pullUpPx
            val bar = stretch.restingBounds.translate(-origin)
            if (pull <= 0f || bar.isEmpty) {
                drawContent()
                return@drawWithContent
            }
            val corner = if (stretch.onCover) {
                val resting = stretch.restingCorner.toPx()
                CornerRadius(resting, resting * (bar.height + pull) / bar.height)
            } else {
                pulledCorner(stretch.restingCorner, pull)
            }
            path.reset()
            path.addRoundRect(
                RoundRect(bar.left, bar.top - pull, bar.right, bar.bottom, topLeftCornerRadius = corner, topRightCornerRadius = corner),
            )
            clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
        }
}
