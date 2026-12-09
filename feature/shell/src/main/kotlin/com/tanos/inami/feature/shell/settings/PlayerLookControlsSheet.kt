package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The sheet has two heights: the header alone, or the header plus the controls. */
internal enum class LookSheetStop { PEEK, OPEN }

/**
 * The controls sheet under the preview. Only the 48dp handle drags it, so scrolling the controls can never
 * resize or close it; tapping the handle is the single-pointer way to switch heights.
 */
@Composable
internal fun PlayerLookControlsSheet(
    stop: LookSheetStop,
    openHeight: Dp,
    onStopChange: (LookSheetStop) -> Unit,
    header: @Composable () -> Unit,
    body: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    onReservedHeightChange: (Dp) -> Unit = {},
) {
    val density = LocalDensity.current
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val openPx = with(density) { openHeight.toPx() }
    val height = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    val expanded by remember { derivedStateOf { height.value > 0.5f } }
    val flingPx = with(density) { 400.dp.toPx() }

    LaunchedEffect(stop, openPx) {
        if (dragging) return@LaunchedEffect
        height.animateTo(if (stop == LookSheetStop.OPEN) openPx else 0f, motion.spatial())
    }
    var announced by remember { mutableStateOf(false) }
    LaunchedEffect(stop) {
        if (!announced) {
            announced = true
            return@LaunchedEffect
        }
        if (stop == LookSheetStop.OPEN) haptic.sectionOpen() else haptic.sectionClose()
    }

    fun settle(velocity: Float) {
        val open = when {
            abs(velocity) > flingPx -> velocity < 0f
            else -> height.value > openPx / 2f
        }
        onStopChange(if (open) LookSheetStop.OPEN else LookSheetStop.PEEK)
        scope.launch {
            dragging = false
            height.animateTo(if (open) openPx else 0f, motion.spatial())
        }
    }

    BackHandler(enabled = stop == LookSheetStop.OPEN) { onStopChange(LookSheetStop.PEEK) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size -> onReservedHeightChange(with(density) { size.height.toDp() }) },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .draggable(
                            state = rememberDraggableState { delta ->
                                dragging = true
                                scope.launch { height.snapTo((height.value - delta).coerceIn(0f, openPx)) }
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity -> settle(velocity) },
                        )
                        .clickable(onClickLabel = if (stop == LookSheetStop.OPEN) "Hide controls" else "Show controls") {
                            haptic.quickClick()
                            onStopChange(if (stop == LookSheetStop.OPEN) LookSheetStop.PEEK else LookSheetStop.OPEN)
                        }
                        .semantics {
                            contentDescription = "Controls"
                            stateDescription = if (stop == LookSheetStop.OPEN) "Expanded" else "Collapsed"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BottomSheetDefaults.DragHandle()
                }
                header()
            }
            if (expanded) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .layout { measurable, constraints ->
                            val revealed = height.value.roundToInt()
                            val placeable = measurable.measure(
                                constraints.copy(minHeight = revealed, maxHeight = revealed),
                            )
                            layout(placeable.width, revealed) { placeable.place(0, 0) }
                        }
                        .clipToBounds(),
                ) {
                    // The body keeps its open size while closing, so it clips instead of relaying out each frame.
                    body(Modifier.fillMaxWidth().height(openHeight))
                }
            }
        }
    }
}
