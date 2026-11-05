package com.tanos.inami.designsystem.component

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException

@Stable
class PredictiveBackState internal constructor() {
    var progress by mutableFloatStateOf(0f)
        internal set
    internal var swipeEdge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
}

/**
 * Back handling for a full-screen overlay with the system predictive-back preview: while the gesture is
 * held the surface shrinks toward the swipe edge (apply [predictiveBack] to its root), a release calls
 * [onBack], a cancel springs it back. If [onBack] keeps the overlay (for example a "discard changes?"
 * prompt), the surface returns to full size after the exit window.
 */
@Composable
fun rememberPredictiveBack(enabled: Boolean = true, onBack: () -> Unit): PredictiveBackState {
    val state = remember { PredictiveBackState() }
    val currentOnBack by rememberUpdatedState(onBack)
    val motion = InamiMotion.current
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event ->
                state.swipeEdge = event.swipeEdge
                state.progress = if (motion.enabled) event.progress else 0f
            }
            currentOnBack()
            if (state.progress > 0f) {
                delay(KEPT_AFTER_COMMIT_MS)
                animate(state.progress, 0f, animationSpec = motion.spatial()) { value, _ -> state.progress = value }
            }
        } catch (cancelled: CancellationException) {
            animate(state.progress, 0f, animationSpec = motion.fastSpatial()) { value, _ -> state.progress = value }
            throw cancelled
        }
    }
    return state
}

/** Draws the predictive-back preview for [state]: scale to 90 %, a small shift toward the edge and rounding corners. */
fun Modifier.predictiveBack(state: PredictiveBackState): Modifier = graphicsLayer {
    val p = state.progress
    if (p > 0f) {
        val scale = lerp(1f, PREVIEW_SCALE, p)
        scaleX = scale
        scaleY = scale
        val direction = if (state.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
        translationX = direction * PREVIEW_SHIFT.toPx() * p
        shape = RoundedCornerShape(PREVIEW_CORNER * p)
        clip = true
    }
}

private const val PREVIEW_SCALE = 0.9f
private val PREVIEW_SHIFT = 8.dp
private val PREVIEW_CORNER = 32.dp

// An overlay that really closes leaves composition within its exit animation; one still here has kept itself open.
private const val KEPT_AFTER_COMMIT_MS = 450L
