package com.tanos.inami.feature.shell

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.LocalExpandedPlayerVisibilityScope
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.feature.player.LocalPlayerDragLock
import com.tanos.inami.feature.player.PlayerDragLock
import com.tanos.inami.model.CornerPart
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

// In the app window, not a modal sheet, so its artwork can share an element with the mini player.
@Composable
internal fun ExpandedPlayerOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    collapsedHeight: Dp = 0.dp,
    theme: @Composable (content: @Composable () -> Unit) -> Unit = { it() },
    content: @Composable () -> Unit,
) {
    // The player is a full-height sheet that closes by dropping to the mini player's own rect: the
    // library is revealed from the top instead of the whole screen fading through a blank plate.
    val enterSpatial = InamiMotion.current.spatial<IntOffset>()
    val dropSpatial = InamiMotion.current.tuned<IntOffset>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    // Threshold matched to the slide's pixel cutoff so the fade ends when the sheet lands.
    val dropProgressSpec = InamiMotion.current.tuned<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = 0.001f,
    )
    val contentAlphaSpec = InamiMotion.current.effects<Float>()
    val collapsedPx = with(LocalDensity.current) { collapsedHeight.roundToPx() }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(enterSpatial) { (it - collapsedPx).coerceAtLeast(0) },
        exit = slideOutVertically(dropSpatial) { (it - collapsedPx).coerceAtLeast(0) },
    ) {
        val dropProgress = transition.animateFloat(
            transitionSpec = { dropProgressSpec },
            label = "PlayerDrop",
        ) { state -> if (state == EnterExitState.Visible) 0f else 1f }
        val contentAlpha = transition.animateFloat(
            transitionSpec = { contentAlphaSpec },
            label = "ExpandedPlayerAlpha",
        ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
        val exiting = transition.targetState == EnterExitState.PostExit
        val collapsedCorner = partCorner(CornerPart.MINI_PLAYER, 16.dp)
        // The plate rides its own drop: solid for the whole travel and dissolved only in the last
        // stretch, so the mini player fades in exactly where the sheet lands instead of the library
        // showing through the player. Clipping to an empty outline once faded drops the overlay out of
        // hit testing so the screen beneath responds.
        Box(
            Modifier.testTag("full_player").graphicsLayer {
                val plate = if (exiting) {
                    ((1f - dropProgress.value) / PlateFadeTail).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val faded = exiting && plate < HitTestAlphaCutoff
                this.alpha = if (faded) 0f else plate
                clip = faded
                shape = if (faded) NoHitShape else RectangleShape
            },
        ) {
            CompositionLocalProvider(LocalExpandedPlayerVisibilityScope provides this@AnimatedVisibility) {
                theme {
                    DismissiblePlayerSurface(
                        interactive = !exiting,
                        onDismiss = onDismiss,
                        topCornerRadius = collapsedCorner * dropProgress.value,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = contentAlpha.value },
                        ) { content() }
                    }
                }
            }
        }
    }
}

@Composable
private fun DismissiblePlayerSurface(
    interactive: Boolean,
    onDismiss: () -> Unit,
    topCornerRadius: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val scope = rememberCoroutineScope()
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val dragLock = remember { PlayerDragLock() }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val detached by remember { derivedStateOf { dragOffset > 0f || backProgress > 0f } }
    val settleSpec = InamiMotion.current.spatial<Float>()
    val backResetSpec = InamiMotion.current.fastSpatial<Float>()
    val velocityThreshold = with(LocalDensity.current) { DismissVelocity.toPx() }
    val haptic = LocalHapticController.current

    LaunchedEffect(interactive) {
        if (!interactive) return@LaunchedEffect
        if (dragOffset != 0f) launch { animate(dragOffset, 0f, animationSpec = settleSpec) { value, _ -> dragOffset = value } }
        if (backProgress != 0f) launch { animate(backProgress, 0f, animationSpec = backResetSpec) { value, _ -> backProgress = value } }
    }

    PredictiveBackHandler(enabled = interactive) { progress ->
        try {
            progress.collect { event -> backProgress = event.progress }
            currentOnDismiss()
        } catch (cancelled: CancellationException) {
            Animatable(backProgress).animateTo(0f, backResetSpec) { backProgress = value }
            throw cancelled
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dismissDistance = constraints.maxHeight * DismissFraction
        // One tick each way across the dismiss line tells the finger whether letting go will close the player.
        LaunchedEffect(dismissDistance) {
            snapshotFlow { dragOffset > dismissDistance }.drop(1).collect { haptic.microDialPrecision() }
        }
        fun settle(velocity: Float) {
            // A flick that started on a seek control never moved the player, so it can't close it.
            if (dragOffset <= 0f) return
            scope.launch {
                if (dragOffset > dismissDistance || velocity > velocityThreshold) {
                    haptic.sectionClose()
                    currentOnDismiss()
                } else if (dragOffset > 0f) {
                    // Bounded so an upward fling's velocity can't overshoot the spring past the top edge.
                    Animatable(dragOffset)
                        .apply { updateBounds(lowerBound = 0f) }
                        .animateTo(0f, settleSpec, velocity) { dragOffset = value }
                }
            }
        }
        val nestedScroll = remember(dismissDistance) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (dragLock.isHeld || available.y >= 0f || dragOffset <= 0f) return Offset.Zero
                    val consumed = maxOf(available.y, -dragOffset)
                    dragOffset += consumed
                    return Offset(0f, consumed)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (dragLock.isHeld || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                    dragOffset += available.y
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dragOffset <= 0f) return Velocity.Zero
                    settle(available.y)
                    return available
                }
            }
        }
        val draggableState = rememberDraggableState { delta ->
            if (!dragLock.isHeld) dragOffset = (dragOffset + delta).coerceAtLeast(0f)
        }
        val cornerRadius = maxOf(if (detached) partCorner(CornerPart.SHEET, 28.dp) else 0.dp, topCornerRadius)
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragOffset.roundToInt()) }
                .graphicsLayer {
                    val scale = 1f - backProgress * PredictiveBackShrink
                    scaleX = scale
                    scaleY = scale
                }
                .nestedScroll(nestedScroll)
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Vertical,
                    onDragStopped = { velocity -> settle(velocity) },
                ),
            shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius),
            color = MaterialTheme.colorScheme.surface,
        ) {
            CompositionLocalProvider(LocalPlayerDragLock provides dragLock) {
                content()
            }
        }
    }
}

private const val DismissFraction = 0.22f

/** Share of the drop over which the landed sheet dissolves into the mini player. */
private const val PlateFadeTail = 0.2f

private const val HitTestAlphaCutoff = 0.05f
private const val PredictiveBackShrink = 0.1f
private val DismissVelocity = 1_200.dp

private object NoHitShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect.Zero)
}
