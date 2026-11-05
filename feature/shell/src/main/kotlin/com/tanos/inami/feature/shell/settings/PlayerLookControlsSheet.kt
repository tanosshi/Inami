package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.InamiMotion
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import kotlin.math.abs

internal enum class LookSheetStop { COLLAPSED, OPEN, FULL }

@Stable
private class LookSheetState(initialPx: Float) {
    var openPx by mutableFloatStateOf(0f)
    var fullPx by mutableFloatStateOf(0f)
    var bodyPx by mutableFloatStateOf(initialPx)
    var dragging by mutableStateOf(false)
        private set
    private var startPx = 0f

    fun anchor(stop: LookSheetStop): Float = when (stop) {
        LookSheetStop.COLLAPSED -> 0f
        LookSheetStop.OPEN -> openPx
        LookSheetStop.FULL -> fullPx
    }

    fun dragBy(dy: Float): Float {
        if (!dragging) {
            dragging = true
            startPx = bodyPx
        }
        val before = bodyPx
        bodyPx = (bodyPx - dy).coerceIn(0f, fullPx)
        return before - bodyPx
    }

    /**
     * The stop to settle on. A fling or a deliberate drag moves one step from where the gesture began
     * (so a light swipe down from full lands on the presets, not all the way down); a passed stop
     * is skipped only when the sheet was dragged beyond it. Otherwise the nearest stop wins.
     */
    fun release(velocityY: Float, flingPx: Float, stepPx: Float): LookSheetStop {
        dragging = false
        val stops = LookSheetStop.entries.map { it to anchor(it) }
        val moved = bodyPx - startPx
        val shrinking = when {
            abs(velocityY) > flingPx -> velocityY > 0f
            abs(moved) > stepPx -> moved < 0f
            else -> return stops.minBy { abs(it.second - bodyPx) }.first
        }
        val candidates = stops.filter { if (shrinking) it.second < startPx - 1f else it.second > startPx + 1f }
        return candidates.minByOrNull { abs(it.second - bodyPx) }?.first
            ?: stops.minBy { abs(it.second - bodyPx) }.first
    }
}

@Composable
internal fun PlayerLookControlsSheet(
    stop: LookSheetStop,
    openBodyHeight: Dp,
    availableHeight: Dp,
    openTopClearance: Dp,
    onStopChange: (LookSheetStop) -> Unit,
    onReservedHeightChange: (Dp) -> Unit,
    header: @Composable () -> Unit,
    body: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val motion = InamiMotion.current
    val state = remember { LookSheetState(0f) }
    var chromePx by remember { mutableIntStateOf(0) }
    var settleTick by remember { mutableIntStateOf(0) }
    var releaseVelocity by remember { mutableFloatStateOf(0f) }
    var initialized by remember { mutableStateOf(false) }
    val navPx = WindowInsets.navigationBars.getBottom(density)
    val flingPx = with(density) { FlingVelocity.toPx() }
    val stepPx = with(density) { StepDistance.toPx() }
    val currentStop by rememberUpdatedState(stop)
    val stopChange by rememberUpdatedState(onStopChange)

    val clearPx = with(density) { (availableHeight - openTopClearance).toPx() } - chromePx - navPx
    state.openPx = minOf(with(density) { openBodyHeight.toPx() }, clearPx).coerceAtLeast(0f)
    state.fullPx = (with(density) { (availableHeight - FullTopGap).toPx() } - chromePx - navPx).coerceAtLeast(state.openPx)

    fun release(velocityY: Float) {
        val target = state.release(velocityY, flingPx, stepPx)
        releaseVelocity = velocityY
        if (target != currentStop) stopChange(target) else settleTick++
    }

    LaunchedEffect(stop, state.openPx, state.fullPx, settleTick, state.dragging) {
        if (state.dragging) return@LaunchedEffect
        val target = state.anchor(stop)
        if (!initialized) {
            state.bodyPx = target
            initialized = true
            return@LaunchedEffect
        }
        val velocity = -releaseVelocity
        releaseVelocity = 0f
        animate(state.bodyPx, target, velocity, motion.tuned(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { value, _ ->
            state.bodyPx = value
        }
    }

    val reserve by rememberUpdatedState(onReservedHeightChange)
    LaunchedEffect(chromePx, navPx) {
        snapshotFlow { minOf(state.bodyPx, state.openPx) }.collect { body ->
            reserve(with(density) { maxOf(0f, chromePx + navPx + body).toDp() })
        }
    }

    BackHandler(enabled = stop == LookSheetStop.FULL) { onStopChange(LookSheetStop.OPEN) }

    val haptic = LocalHapticController.current
    var lastStop by remember { mutableStateOf(stop) }
    LaunchedEffect(stop) {
        if (stop == lastStop) return@LaunchedEffect
        if (stop > lastStop) haptic.sectionOpen() else haptic.sectionClose()
        lastStop = stop
    }

    val connection = remember(state) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f || state.bodyPx >= state.fullPx) return Offset.Zero
                return Offset(0f, -state.dragBy(available.y))
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f || state.bodyPx <= 0f) return Offset.Zero
                return Offset(0f, -state.dragBy(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!state.dragging) return Velocity.Zero
                release(available.y)
                return available
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Column(Modifier.onSizeChanged { chromePx = it.height }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            state = rememberDraggableState { delta -> state.dragBy(delta) },
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity -> release(velocity) },
                        )
                        .clickable(onClickLabel = if (stop == LookSheetStop.COLLAPSED) "Expand settings" else "Collapse settings") {
                            onStopChange(if (stop == LookSheetStop.OPEN) LookSheetStop.COLLAPSED else LookSheetStop.OPEN)
                        }
                        .semantics {
                            stateDescription = when (stop) {
                                LookSheetStop.COLLAPSED -> "Collapsed"
                                LookSheetStop.OPEN -> "Expanded"
                                LookSheetStop.FULL -> "Full screen"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BottomSheetDefaults.DragHandle()
                }
                header()
            }
            val bodyHeight = with(density) { state.bodyPx.toDp() }
            if (state.bodyPx > 0.5f) {
                Box(Modifier.fillMaxWidth().height(bodyHeight).clipToBounds().nestedScroll(connection)) {
                    // While closing, the controls keep their open size and are clipped instead of re-laid out each frame.
                    body(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(maxOf(bodyHeight, with(density) { state.openPx.toDp() })))
                }
            }
        }
    }
}

private val FlingVelocity = 400.dp
private val StepDistance = 56.dp
private val FullTopGap = 8.dp
