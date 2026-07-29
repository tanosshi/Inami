package com.tanos.inami.feature.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiTheme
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
    canvasHeight: Dp = 36.dp,
    roundedTrackWidth: Dp = 7.dp,
    roundedThumbRadius: Dp = 7.dp,
    waveform: WaveformData? = null,
    modifier: Modifier = Modifier,
) {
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
    val shouldSnap = isScrubbing || interactionFraction != null || modelJumped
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

    LaunchedEffect(fraction, interactionFraction) {
        val selected = interactionFraction ?: return@LaunchedEffect
        if (abs(fraction - selected) <= SEEK_ACKNOWLEDGEMENT_TOLERANCE) {
            interactionFraction = null
        }
    }

    LaunchedEffect(interactionFraction) {
        val selected = interactionFraction ?: return@LaunchedEffect
        delay(SEEK_ACKNOWLEDGEMENT_TIMEOUT_MS)
        if (interactionFraction == selected) interactionFraction = null
    }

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
                setProgress { target ->
                    val selected = target.coerceIn(0f, 1f)
                    interactionFraction = selected
                    onProgressChange(selected)
                    onProgressChangeFinished(selected)
                    true
                }
            }
            .pointerInput(Unit) {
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
            .pointerInput(Unit) {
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
            animationSpec = tween(durationMillis = STYLE_MORPH_ANIMATION_MS),
            label = "progressBarStyleMorph",
        ) { animatedStyle ->
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = (interactionHeight - canvasHeight) / 2),
            ) {
        val centerY = size.height / 2f
        val activeX = size.width * animatedFraction
        when (animatedStyle) {
            ProgressBarStyle.ROUNDED -> {
                drawLine(
                    inactiveColor,
                    Offset(0f, centerY),
                    Offset(size.width, centerY),
                    roundedTrackWidth.toPx(),
                    StrokeCap.Round,
                )
                drawLine(
                    activeColor,
                    Offset(0f, centerY),
                    Offset(activeX, centerY),
                    roundedTrackWidth.toPx(),
                    StrokeCap.Round,
                )
                drawCircle(activeColor, roundedThumbRadius.toPx(), Offset(activeX, centerY))
            }
            ProgressBarStyle.WAVY -> {
                drawLine(inactiveColor, Offset(0f, centerY), Offset(size.width, centerY), 3.dp.toPx(), StrokeCap.Round)
                val path = Path().apply {
                    moveTo(0f, centerY)
                    var x = 0f
                    while (x <= activeX) {
                        val y = centerY + sin((x / 22.dp.toPx()) * PI * 2).toFloat() * 5.dp.toPx()
                        lineTo(x, y)
                        x += 2.dp.toPx()
                    }
                }
                drawPath(path, activeColor, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(activeColor, 5.dp.toPx(), Offset(activeX, centerY))
            }
            ProgressBarStyle.FLAT -> {
                drawRect(inactiveColor, Offset(0f, centerY - 1.dp.toPx()), Size(size.width, 2.dp.toPx()))
                drawRect(activeColor, Offset(0f, centerY - 2.dp.toPx()), Size(activeX, 4.dp.toPx()))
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
                val radius = 7.dp.toPx()
                drawLine(
                    inactiveColor,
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
                val trackHeight = 14.dp.toPx()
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
                        color = inactiveColor,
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
    }
    }
    }
}

private val MinimumProgressBarTouchHeight = 48.dp
private const val STYLE_MORPH_ANIMATION_MS = 240
private const val FLUID_ANIMATION_MS = 420
private const val WAVEFORM_LOAD_ANIMATION_MS = 140
private const val SEEK_JUMP_THRESHOLD = 0.015f
private const val SEEK_ACKNOWLEDGEMENT_TOLERANCE = 0.01f
private const val SEEK_ACKNOWLEDGEMENT_TIMEOUT_MS = 2_000L

@Preview(showBackground = true)
@Composable
private fun PlaybackProgressBarPreview() {
    InamiTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ProgressBarStyle.entries.forEach { style ->
                PlaybackProgressBar(
                    progress = 0.4f,
                    onProgressChange = {},
                    onProgressChangeFinished = {},
                    style = style,
                    activeColor = MaterialTheme.colorScheme.primary,
                    inactiveColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}
