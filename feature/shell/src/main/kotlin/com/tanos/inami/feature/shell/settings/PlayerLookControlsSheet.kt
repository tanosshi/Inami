package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The three heights the sheet settles at: the header alone, the settings with the player above, both. */
internal enum class LookSheetStop { PEEK, HALF, FULL }

/**
 * The controls sheet under the preview. Only the 48dp handle drags it, so scrolling the controls can never
 * resize or close it; tapping the handle walks the three heights.
 */
@Composable
internal fun PlayerLookControlsSheet(
    stop: LookSheetStop,
    halfHeight: Dp,
    fullHeight: Dp,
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
    val height = remember { Animatable(0f) }
    var chromePx by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val flingPx = with(density) { 380.dp.toPx() }
    val minBodyPx = with(density) { 132.dp.toPx() }

    val halfBodyPx = (with(density) { halfHeight.toPx() } - chromePx).coerceAtLeast(minBodyPx)
    val fullBodyPx = (with(density) { fullHeight.toPx() } - chromePx).coerceAtLeast(halfBodyPx + minBodyPx)
    val targets = remember(chromePx, halfBodyPx, fullBodyPx) { listOf(0f, halfBodyPx, fullBodyPx) }
    val viewportPx = height.value.roundToInt()

    LaunchedEffect(stop, targets) {
        if (dragging || chromePx <= 0f) return@LaunchedEffect
        height.animateTo(targets[stop.ordinal], motion.spatial())
    }

    fun settle(velocity: Float) {
        val next = when {
            abs(velocity) > flingPx -> {
                val step = if (velocity < 0f) 1 else -1
                LookSheetStop.entries[(stop.ordinal + step).coerceIn(0, LookSheetStop.entries.lastIndex)]
            }
            else -> LookSheetStop.entries[targets.indices.minBy { abs(targets[it] - height.value) }]
        }
        onStopChange(next)
        scope.launch {
            dragging = false
            height.animateTo(targets[next.ordinal], motion.spatial())
        }
    }

    BackHandler(enabled = stop != LookSheetStop.PEEK) {
        onStopChange(if (stop == LookSheetStop.FULL) LookSheetStop.HALF else LookSheetStop.PEEK)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size -> onReservedHeightChange(with(density) { size.height.toDp() }) },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            Column(Modifier.onSizeChanged { chromePx = it.height.toFloat() }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .draggable(
                            state = rememberDraggableState { delta ->
                                dragging = true
                                scope.launch {
                                    height.snapTo((height.value - delta).coerceIn(0f, fullBodyPx))
                                }
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity -> settle(velocity) },
                        )
                        .clickable(onClickLabel = if (stop == LookSheetStop.PEEK) "Show the settings" else "Change the sheet height") {
                            haptic.quickClick()
                            onStopChange(
                                when (stop) {
                                    LookSheetStop.PEEK -> LookSheetStop.HALF
                                    LookSheetStop.HALF -> LookSheetStop.FULL
                                    LookSheetStop.FULL -> LookSheetStop.PEEK
                                },
                            )
                        }
                        .semantics {
                            contentDescription = "Settings sheet"
                            stateDescription = when (stop) {
                                LookSheetStop.PEEK -> "Collapsed"
                                LookSheetStop.HALF -> "Half height"
                                LookSheetStop.FULL -> "Full height"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BottomSheetDefaults.DragHandle()
                }
                header()
            }
            if (viewportPx <= 1) Spacer(Modifier.fillMaxWidth().height(LocalLookBottomInset.current))
            if (viewportPx > 1) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(with(density) { viewportPx.toDp() })
                        .clipToBounds(),
                ) {
                    body(Modifier.fillMaxWidth().fillMaxHeight())
                }
            }
        }
    }
}
