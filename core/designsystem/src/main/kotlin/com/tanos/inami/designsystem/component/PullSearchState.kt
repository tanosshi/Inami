package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiHapticFeedback
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pull down past the top of a list to open search, the way a hard overscroll gesture should feel:
 * the pull tracks the finger, arms at the halfway point with a precision tick, and opens on release
 * — either from a slow deliberate pull past the full distance or a hard fling from a short pull.
 * Attach with `Modifier.nestedScroll(state)` on a parent of the scrolling list; it only reads
 * overscroll (never consumes), so the stretch effect underneath stays intact. The gate decides
 * where the gesture is valid, e.g. `rootPane && !listState.canScrollBackward`.
 */
@Stable
class PullSearchState internal constructor(
    private val slowPullPx: Float,
    private val flingPullPx: Float,
    private val flingVelocityPx: Float,
    private val haptic: InamiHapticFeedback,
    private val settleSpec: FiniteAnimationSpec<Float>,
    private val scope: CoroutineScope,
    private val gate: () -> Boolean,
    private val onOpenSearch: () -> Unit,
) : NestedScrollConnection {

    /** Pull progress 0..1, quantised to 1/20 steps while dragging so recomposition stays throttled. */
    val progress: Float
        get() = if (settling) settleValue.value else dragProgress

    /** True once the pull passed the arm threshold; flips back only below the disarm threshold. */
    var armed: Boolean by mutableStateOf(false)
        private set

    private var dragProgress by mutableFloatStateOf(0f)
    private val settleValue = Animatable(0f)
    private var settling by mutableStateOf(false)
    private var settleJob: Job? = null

    private var rawPull = 0f
    private var lastTensionStep = 0

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!gate() || source != NestedScrollSource.UserInput) return Offset.Zero
        track(available.y)
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (gate() && (rawPull >= slowPullPx || (rawPull >= flingPullPx && available.y >= flingVelocityPx))) {
            haptic.pullRefreshRelease()
            onOpenSearch()
        }
        reset()
        return Velocity.Zero
    }

    private fun track(delta: Float) {
        settleJob?.cancel()
        settling = false
        val wasArmed = armed
        rawPull = (rawPull + delta).coerceIn(0f, slowPullPx * OVERSHOOT_HEADROOM)
        val depth = (rawPull / slowPullPx).coerceIn(0f, 1f)
        val step = (depth * TENSION_STEPS).toInt()
        if (step > lastTensionStep && step > 0) haptic.pullRefreshTension(depth)
        lastTensionStep = step
        armed = if (armed) rawPull >= slowPullPx * DISARM_RATIO else rawPull >= slowPullPx * ARM_RATIO
        if (armed && !wasArmed) haptic.microDialPrecision()
        dragProgress = quantized(rawPull)
    }

    private fun reset() {
        rawPull = 0f
        lastTensionStep = 0
        armed = false
        if (dragProgress == 0f && !settling) return
        settleJob?.cancel()
        settleJob = scope.launch {
            settling = true
            settleValue.snapTo(dragProgress)
            dragProgress = 0f
            settleValue.animateTo(0f, settleSpec)
            settling = false
        }
    }

    private fun quantized(value: Float): Float =
        ((value / slowPullPx).coerceIn(0f, 1f) * PROGRESS_STEPS).roundToInt() / PROGRESS_STEPS.toFloat()

    companion object {
        /** Where the preview shows "you can let go now" (precision tick). */
        const val ARM_RATIO = 0.5f

        /** Armed stays armed until the pull drops this low, so jitter at the boundary cannot re-tick. */
        const val DISARM_RATIO = 0.4f

        /** Haptic tension granularity: one tick per tenth of the pull depth. */
        const val TENSION_STEPS = 10

        /** Recomposition granularity of [progress]: one step per twentieth. */
        const val PROGRESS_STEPS = 20

        /** Raw pull keeps counting a little past the trigger so a strong pull never feels clipped. */
        const val OVERSHOOT_HEADROOM = 1.25f
    }
}

@Composable
fun rememberPullSearchState(
    slowPullDistance: Dp = 120.dp,
    flingPullDistance: Dp = 24.dp,
    flingVelocity: Dp = 2000.dp,
    gate: () -> Boolean = { true },
    onOpenSearch: () -> Unit,
): PullSearchState {
    val density = LocalDensity.current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val scope = rememberCoroutineScope()
    val currentGate by rememberUpdatedState(gate)
    val currentOpen by rememberUpdatedState(onOpenSearch)
    return remember(density, motion, slowPullDistance, flingPullDistance, flingVelocity) {
        PullSearchState(
            slowPullPx = slowPullDistance.value * density.density,
            flingPullPx = flingPullDistance.value * density.density,
            flingVelocityPx = flingVelocity.value * density.density,
            haptic = haptic,
            settleSpec = motion.fastSpatial(),
            scope = scope,
            gate = { currentGate() },
            onOpenSearch = { currentOpen() },
        )
    }
}
