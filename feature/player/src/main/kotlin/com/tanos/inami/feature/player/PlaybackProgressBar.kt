package com.tanos.inami.feature.player

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.playback.analysis.placeholderWaveform
import com.tanos.inami.playback.analysis.WaveformData
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun PlaybackProgressBar(
    progress: Float,
    onProgressChange: (Float) -> Unit,
    onProgressChangeFinished: (Float) -> Unit,
    style: ProgressBarStyle,
    activeColor: Color,
    inactiveColor: Color,
    stateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    isPlaying: Boolean = true,
    fluid: Boolean = true,
    isScrubbing: Boolean = false,
    microTransitions: Boolean = false,
    canvasHeight: Dp = 36.dp,
    roundedTrackWidth: Dp = 7.dp,
    roundedThumbRadius: Dp = 7.dp,
    waveform: WaveformData? = null,
    ribbonColors: RibbonColors? = null,
    skippedRanges: List<ClosedFloatingPointRange<Float>> = LocalSkippedRanges.current,
    wavyMetrics: WavyProgressMetrics = WavyProgressMetrics.Default,
    thumbColor: Color = activeColor,
    waveWhilePaused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val enabled = com.tanos.inami.app.LocalBackendUiPolicy.current.playback
    val fraction = progress.coerceIn(0f, 1f)
    val interactionHeight = maxOf(canvasHeight, MinimumProgressBarTouchHeight)
    var isPointerHeld by remember { mutableStateOf(false) }
    val effectiveStyle = stateStyles.resolve(
        defaultStyle = style,
        isDragging = isPointerHeld,
        isPlaying = isPlaying,
    )
    var interactionFraction by remember { mutableStateOf<Float?>(null) }
    var previousModelFraction by remember { mutableFloatStateOf(fraction) }
    val modelJumped = fraction < previousModelFraction ||
        abs(fraction - previousModelFraction) >= SEEK_JUMP_THRESHOLD
    val renderedTarget = interactionFraction ?: fraction
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val shouldSnap = isScrubbing || interactionFraction != null || modelJumped || !windowFocused
    val animatedFraction by animateFloatAsState(
        targetValue = renderedTarget,
        animationSpec = if (fluid && !shouldSnap) {
            tween(durationMillis = FLUID_ANIMATION_MS, easing = LinearEasing)
        } else {
            snap()
        },
        label = "playbackProgress",
    )
    val loadedWaveformFraction by animateFloatAsState(
        targetValue = waveform?.loadedFraction ?: 0f,
        animationSpec = tween(durationMillis = WAVEFORM_LOAD_ANIMATION_MS, easing = LinearEasing),
        label = "waveformLoaded",
    )

    SideEffect {
        previousModelFraction = fraction
    }

    // The finger owns the bar while it is down: the player only moves after the release, so the
    // still-stale model position must never clear the held value and yank the bar back mid-scrub.
    val holdingScrub = isPointerHeld || isScrubbing

    LaunchedEffect(fraction, interactionFraction, holdingScrub) {
        if (holdingScrub) return@LaunchedEffect
        val selected = interactionFraction ?: return@LaunchedEffect
        if (abs(fraction - selected) <= SEEK_ACKNOWLEDGEMENT_TOLERANCE) {
            interactionFraction = null
        }
    }

    LaunchedEffect(interactionFraction, holdingScrub) {
        if (holdingScrub) return@LaunchedEffect
        val selected = interactionFraction ?: return@LaunchedEffect
        delay(SEEK_ACKNOWLEDGEMENT_TIMEOUT_MS)
        if (interactionFraction == selected) interactionFraction = null
    }

    val slimExpansion by animateFloatAsState(
        targetValue = if (isPointerHeld || isScrubbing) 1f else 0f,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "slimExpansion",
    )
    // The bar thickens under the finger and settles back on release, the drag cue from the seek bar doc.
    val pressExpansion by animateFloatAsState(
        targetValue = if (microTransitions && (isPointerHeld || isScrubbing)) 1f else 0f,
        animationSpec = InamiMotion.current.tuned<Float>(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "seekPressExpansion",
    )
    val waveStyleActive = effectiveStyle == ProgressBarStyle.WAVY
    val waveAmplitude by animateFloatAsState(
        targetValue = if (waveStyleActive && (isPlaying || waveWhilePaused) && !isPointerHeld && !isScrubbing) 1f else 0f,
        animationSpec = InamiMotion.current.slowSpatial(),
        label = "waveAmplitude",
    )
    val wavePhase = remember { mutableFloatStateOf(0f) }
    val waveFlows = InamiMotion.current.decorative
    LaunchedEffect(waveStyleActive, isPlaying, windowFocused, waveFlows) {
        if (!waveStyleActive || !isPlaying || !windowFocused || !waveFlows) return@LaunchedEffect
        var lastFrame = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val elapsedSeconds = (now - lastFrame) / 1_000_000_000f
                wavePhase.floatValue = (wavePhase.floatValue + elapsedSeconds / WAVE_PERIOD_SECONDS) % 1f
                lastFrame = now
            }
        }
    }
    val wavePath = remember { Path() }
    val ribbonActive = effectiveStyle == ProgressBarStyle.RIBBON
    val ribbonClock = rememberEasedClock(
        running = ribbonActive && isPlaying && windowFocused && !isPointerHeld && !isScrubbing,
        wrapSeconds = RibbonClockWrap,
    )
    val ribbonAmplitude by animateFloatAsState(
        targetValue = if (isPointerHeld || isScrubbing) 0f else 1f,
        animationSpec = InamiMotion.current.fastEffects(),
        label = "ribbonAmplitude",
    )
    val ribbon = remember(activeColor, ribbonColors) { ribbonColors ?: RibbonColors.of(activeColor) }
    val ribbonPaths = remember { RibbonPaths() }

    var lastDragFraction by remember { mutableFloatStateOf(fraction) }
    val haptics = LocalHapticController.current
    var lastHapticBucket by remember { mutableStateOf(-1) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(interactionHeight)
            .semantics {
                contentDescription = "Playback position"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = renderedTarget,
                    range = 0f..1f,
                )
                if (enabled) setProgress { target ->
                    val selected = target.coerceIn(0f, 1f)
                    interactionFraction = selected
                    onProgressChange(selected)
                    onProgressChangeFinished(selected)
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPointerHeld = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPointerHeld = false
                        }
                    },
                    onTap = { offset ->
                        val selected = (offset.x / size.width).coerceIn(0f, 1f)
                        interactionFraction = selected
                        lastDragFraction = selected
                        haptics.quickClick()
                        onProgressChangeFinished(selected)
                    },
                )
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isPointerHeld = true
                        lastDragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        interactionFraction = lastDragFraction
                        onProgressChange(lastDragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        lastDragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        interactionFraction = lastDragFraction
                        val bucket = (lastDragFraction * 20).toInt()
                        if (bucket != lastHapticBucket) {
                            lastHapticBucket = bucket
                            haptics.microDialPrecision()
                        }
                        onProgressChange(lastDragFraction)
                    },
                    onDragEnd = {
                        isPointerHeld = false
                        haptics.quickClick()
                        onProgressChangeFinished(lastDragFraction)
                    },
                    onDragCancel = {
                        isPointerHeld = false
                    },
                )
            },
    ) {
        Crossfade(
            targetState = effectiveStyle,
            modifier = Modifier.fillMaxSize(),
            animationSpec = InamiMotion.current.effects(),
            label = "progressBarStyleMorph",
        ) { animatedStyle ->
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = (interactionHeight - canvasHeight) / 2)
                    // Cutting gaps and dimming need the bar drawn on its own layer first.
                    .graphicsLayer {
                        compositingStrategy = if (skippedRanges.isEmpty()) CompositingStrategy.Auto else CompositingStrategy.Offscreen
                    },
            ) {
        val centerY = size.height / 2f
        val activeX = size.width * animatedFraction
        // The doc lifts the unplayed side's opacity while the bar is held; on an opaque track that
        // reads as a slight brightening toward the played colour.
        val pressInactive = if (pressExpansion > 0f) {
            androidx.compose.ui.graphics.lerp(inactiveColor, activeColor, PressInactiveLift * pressExpansion)
        } else {
            inactiveColor
        }
        when (animatedStyle) {
            ProgressBarStyle.ROUNDED -> {
                val stroke = lerp(roundedTrackWidth, PressedRoundedTrack, pressExpansion).toPx()
                val thumbHalfWidth = lerp(roundedThumbRadius, PressedRoundedThumbHalfWidth, pressExpansion).toPx()
                val thumbHalfHeight = lerp(roundedThumbRadius, PressedRoundedThumbHalfHeight, pressExpansion).toPx()
                // Pressed, the fill pulls back from the thumb so the handle reads as its own piece.
                val thumbGap = PressedThumbGap.toPx() * pressExpansion
                drawLine(
                    pressInactive,
                    Offset(0f, centerY),
                    Offset(size.width, centerY),
                    stroke,
                    StrokeCap.Round,
                )
                drawLine(
                    activeColor,
                    Offset(0f, centerY),
                    Offset((activeX - thumbGap).coerceAtLeast(stroke / 2f), centerY),
                    stroke,
                    StrokeCap.Round,
                )
                drawOval(
                    color = activeColor,
                    topLeft = Offset(activeX - thumbHalfWidth, centerY - thumbHalfHeight),
                    size = Size(thumbHalfWidth * 2f, thumbHalfHeight * 2f),
                )
            }
            ProgressBarStyle.WAVY -> {
                val stroke = wavyMetrics.strokeWidth.toPx()
                val halfStroke = stroke / 2f
                val gap = wavyMetrics.trackGap.toPx()
                val thumbHalfWidth = wavyMetrics.thumbWidth.toPx() / 2f
                val thumbX = activeX.coerceIn(thumbHalfWidth, size.width - thumbHalfWidth)
                val activeEnd = thumbX - thumbHalfWidth - gap
                val inactiveStart = thumbX + thumbHalfWidth + gap
                if (inactiveStart < size.width - halfStroke) {
                    drawLine(
                        inactiveColor,
                        Offset(inactiveStart + halfStroke, centerY),
                        Offset(size.width - halfStroke, centerY),
                        stroke,
                        StrokeCap.Round,
                    )
                    if (wavyMetrics.stopIndicator) {
                        drawCircle(activeColor, WaveStopIndicatorRadius.toPx(), Offset(size.width - halfStroke, centerY))
                    }
                }
                if (activeEnd > halfStroke) {
                    val wavelength = wavyMetrics.wavelength.toPx()
                    val amplitude = wavyMetrics.amplitude.toPx() * waveAmplitude.coerceAtLeast(0f)
                    val phase = wavePhase.floatValue
                    val step = WaveSampleStep.toPx()
                    wavePath.reset()
                    var x = halfStroke
                    wavePath.moveTo(x, centerY)
                    while (x < activeEnd) {
                        x = (x + step).coerceAtMost(activeEnd)
                        // Ramp the wave in over the first wavelength so it leaves the start cap flat.
                        val ramp = ((x - halfStroke) / wavelength).coerceIn(0f, 1f)
                        val angle = ((x / wavelength) - phase) * 2f * PI.toFloat()
                        wavePath.lineTo(x, centerY + sin(angle) * amplitude * ramp)
                    }
                    drawPath(wavePath, activeColor, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                drawRoundRect(
                    color = thumbColor,
                    topLeft = Offset(thumbX - thumbHalfWidth, centerY - wavyMetrics.thumbHeight.toPx() / 2f),
                    size = Size(thumbHalfWidth * 2f, wavyMetrics.thumbHeight.toPx()),
                    cornerRadius = CornerRadius(thumbHalfWidth),
                )
            }
            ProgressBarStyle.FLAT -> {
                val trackHeight = lerp(FlatTrackHeight, PressedFlatTrackHeight, pressExpansion).toPx()
                val activeHeight = lerp(FlatActiveHeight, PressedFlatActiveHeight, pressExpansion).toPx()
                drawRect(pressInactive, Offset(0f, centerY - trackHeight / 2f), Size(size.width, trackHeight))
                drawRect(activeColor, Offset(0f, centerY - activeHeight / 2f), Size(activeX, activeHeight))
            }
            ProgressBarStyle.SEGMENTED -> {
                val gap = 4.dp.toPx()
                val segment = (size.width - gap * 11) / 12f
                repeat(12) { index ->
                    val left = index * (segment + gap)
                    drawRoundRect(
                        color = if (left < activeX) activeColor else inactiveColor,
                        topLeft = Offset(left, centerY - 4.dp.toPx()),
                        size = Size(segment, 8.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                }
            }
            ProgressBarStyle.DOTS -> {
                repeat(18) { index ->
                    val x = size.width * index / 17f
                    drawCircle(
                        color = if (x <= activeX) activeColor else inactiveColor,
                        radius = if (x <= activeX) 3.5.dp.toPx() else 2.5.dp.toPx(),
                        center = Offset(x, centerY),
                    )
                }
            }
            ProgressBarStyle.CAPSULE -> {
                val radius = lerp(CapsuleRadius, PressedCapsuleRadius, pressExpansion).toPx()
                drawLine(
                    pressInactive,
                    Offset(radius, centerY),
                    Offset(size.width - radius, centerY),
                    radius * 2f,
                    StrokeCap.Round,
                )
                if (activeX > 0f) {
                    drawLine(
                        activeColor,
                        Offset(radius, centerY),
                        Offset(activeX.coerceAtLeast(radius), centerY),
                        radius * 2f,
                        StrokeCap.Round,
                    )
                }
            }
            ProgressBarStyle.SPLIT_MARKER -> {
                val gap = 7.dp.toPx()
                val trackHeight = lerp(SplitTrackHeight, PressedSplitTrackHeight, pressExpansion).toPx()
                val markerWidth = 3.dp.toPx()
                if (activeX > gap) {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(0f, centerY - trackHeight / 2f),
                        size = Size((activeX - gap).coerceAtLeast(0f), trackHeight),
                        cornerRadius = CornerRadius(trackHeight / 2f),
                    )
                }
                if (activeX + gap < size.width) {
                    drawRoundRect(
                        color = pressInactive,
                        topLeft = Offset(activeX + gap, centerY - trackHeight / 2f),
                        size = Size(size.width - activeX - gap, trackHeight),
                        cornerRadius = CornerRadius(trackHeight / 2f),
                    )
                    drawCircle(
                        color = activeColor.copy(alpha = 0.72f),
                        radius = 2.dp.toPx(),
                        center = Offset(size.width - 7.dp.toPx(), centerY),
                    )
                }
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(activeX - markerWidth / 2f, centerY - 20.dp.toPx()),
                    size = Size(markerWidth, 40.dp.toPx()),
                    cornerRadius = CornerRadius(markerWidth / 2f),
                )
            }
            ProgressBarStyle.SLIM -> {
                val thickness = SlimTrackHeight.toPx() + (SlimTrackHeightActive - SlimTrackHeight).toPx() * slimExpansion
                val radius = CornerRadius(thickness / 2f)
                val top = centerY - thickness / 2f
                drawRoundRect(inactiveColor, Offset(0f, top), Size(size.width, thickness), radius)
                if (activeX > 0f) {
                    drawRoundRect(activeColor, Offset(0f, top), Size(activeX.coerceAtLeast(thickness), thickness), radius)
                }
            }
            ProgressBarStyle.RIBBON -> drawRibbonWaves(
                paths = ribbonPaths,
                fraction = animatedFraction,
                centerY = centerY + RibbonRise.toPx() / 2f,
                clock = ribbonClock.floatValue,
                amplitude = ribbonAmplitude,
                colors = ribbon,
                inactive = inactiveColor,
            )
            ProgressBarStyle.WAVEFORM -> {
                val waveformData = waveform
                val amps = waveformData?.amplitudes ?: placeholderWaveform()
                val placeholder = if (waveformData?.complete == true) null else placeholderWaveform(amps.size)
                val slot = size.width / amps.size
                val barWidth = slot / 1.6f
                val maxHalf = size.height / 2f - 2.dp.toPx()
                amps.forEachIndexed { index, amp ->
                    val centerX = slot * index + slot / 2f
                    val loaded = waveformData?.complete == true ||
                        ((index + 1f) / amps.size.toFloat()) <= loadedWaveformFraction
                    val displayAmp = if (loaded) amp else placeholder?.getOrNull(index) ?: amp
                    val halfHeight = displayAmp.coerceAtLeast(0.08f) * maxHalf
                    val played = centerX <= activeX
                    drawRoundRect(
                        color = when {
                            played -> activeColor
                            !loaded -> inactiveColor.copy(alpha = inactiveColor.alpha * 0.35f)
                            else -> inactiveColor
                        },
                        topLeft = Offset(centerX - barWidth / 2f, centerY - halfHeight),
                        size = Size(barWidth, halfHeight * 2f),
                        cornerRadius = CornerRadius(barWidth / 2f),
                    )
                }
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(activeX - 1.5.dp.toPx(), centerY - maxHalf),
                    size = Size(3.dp.toPx(), maxHalf * 2f),
                    cornerRadius = CornerRadius(1.5.dp.toPx()),
                )
            }
        }
        if (skippedRanges.isNotEmpty()) {
            drawSkippedRanges(
                ranges = skippedRanges,
                activeX = activeX,
                thumbClearance = animatedStyle.thumbClearance(roundedThumbRadius, wavyMetrics).toPx(),
                cutGaps = animatedStyle.hasContinuousTrack(),
            )
        }
    }
    }
    }
}

/** Gap on each side of a skipped part plus a fade; the thumb's clearance is never cut or faded. */
private fun DrawScope.drawSkippedRanges(
    ranges: List<ClosedFloatingPointRange<Float>>,
    activeX: Float,
    thumbClearance: Float,
    cutGaps: Boolean,
) {
    val halfGap = if (cutGaps) SkippedTrackGap.toPx() / 2f else 0f
    val width = size.width
    fun cut(edge: Float) {
        if (edge <= halfGap || edge >= width - halfGap) return
        if (abs(edge - activeX) < thumbClearance + halfGap) return
        drawRect(Color.Black, Offset(edge - halfGap, 0f), Size(halfGap * 2f, size.height), blendMode = BlendMode.Clear)
    }
    fun fade(from: Float, to: Float) {
        if (to <= from) return
        drawRect(SkippedFade, Offset(from, 0f), Size(to - from, size.height), blendMode = BlendMode.DstIn)
    }
    ranges.forEach { range ->
        val start = range.start * width
        val end = range.endInclusive * width
        if (cutGaps) {
            cut(start)
            cut(end)
        }
        val fadeStart = if (start <= halfGap) start else start + halfGap
        val fadeEnd = if (end >= width - halfGap) end else end - halfGap
        fade(fadeStart, minOf(fadeEnd, activeX - thumbClearance))
        fade(maxOf(fadeStart, activeX + thumbClearance), fadeEnd)
    }
}

private fun ProgressBarStyle.hasContinuousTrack(): Boolean = when (this) {
    ProgressBarStyle.SEGMENTED, ProgressBarStyle.DOTS, ProgressBarStyle.WAVEFORM -> false
    else -> true
}

private fun ProgressBarStyle.thumbClearance(roundedThumbRadius: Dp, wavy: WavyProgressMetrics): Dp = when (this) {
    ProgressBarStyle.ROUNDED -> roundedThumbRadius + 2.dp
    ProgressBarStyle.WAVY -> wavy.thumbWidth / 2 + wavy.trackGap
    ProgressBarStyle.SPLIT_MARKER -> 9.dp
    ProgressBarStyle.WAVEFORM -> 3.dp
    else -> 0.dp
}

private val SkippedTrackGap = 4.dp
private val SkippedFade = Color.Black.copy(alpha = 0.38f)
private val MinimumProgressBarTouchHeight = 48.dp
private val SlimTrackHeight = 6.dp
private val SlimTrackHeightActive = 12.dp

/** Full press dimensions the bar grows into; at rest each of these is replaced by the style's own size. */
private val PressedRoundedTrack = 18.dp
private val PressedRoundedThumbHalfWidth = 5.5.dp
private val PressedRoundedThumbHalfHeight = 13.dp
private val PressedThumbGap = 3.dp
private val PressedCapsuleRadius = 11.dp
private val PressedSplitTrackHeight = 22.dp
private val FlatTrackHeight = 2.dp
private val FlatActiveHeight = 4.dp
private val PressedFlatTrackHeight = 5.dp
private val PressedFlatActiveHeight = 10.dp
private val CapsuleRadius = 7.dp
private val SplitTrackHeight = 14.dp
private const val PressInactiveLift = 0.18f
/** Wavy bar geometry; [Default] follows M3 wavy tokens enlarged for touch, [Hairline] is a thin 2dp line. */
@Immutable
data class WavyProgressMetrics(
    val wavelength: Dp,
    val amplitude: Dp,
    val strokeWidth: Dp,
    val trackGap: Dp,
    val thumbWidth: Dp,
    val thumbHeight: Dp,
    val stopIndicator: Boolean,
) {
    companion object {
        // From M3 wavy progress tokens: 40dp wavelength, 4dp track gap. Stroke, amplitude and thumb are
        // enlarged for a touch seek bar; that sizing is Inami's own decision, not an M3 value.
        val Default = WavyProgressMetrics(
            wavelength = 40.dp,
            amplitude = 4.dp,
            strokeWidth = 5.dp,
            trackGap = 4.dp,
            thumbWidth = 4.dp,
            thumbHeight = 24.dp,
            stopIndicator = true,
        )
        val Hairline = WavyProgressMetrics(
            wavelength = 20.dp,
            amplitude = 2.dp,
            strokeWidth = 2.dp,
            trackGap = 3.dp,
            thumbWidth = 4.dp,
            thumbHeight = 16.dp,
            stopIndicator = false,
        )
    }
}

private val WaveStopIndicatorRadius = 2.dp
private val WaveSampleStep = 2.dp
private const val WAVE_PERIOD_SECONDS = 1.6f
private const val FLUID_ANIMATION_MS = 420
private const val WAVEFORM_LOAD_ANIMATION_MS = 140
private const val SEEK_JUMP_THRESHOLD = 0.015f
private const val SEEK_ACKNOWLEDGEMENT_TOLERANCE = 0.01f
private const val SEEK_ACKNOWLEDGEMENT_TIMEOUT_MS = 2_000L

