package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.playback.analysis.WaveformData
import com.tanos.inami.playback.analysis.placeholderWaveform

/** Cuts the start and end off the song that is playing, for this play or for good. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrimSheet(onDismiss: () -> Unit, viewModel: TrimViewModel = hiltViewModel()) {
    DisposableEffect(viewModel) {
        viewModel.open()
        onDispose(viewModel::close)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val waveform by viewModel.waveform.collectAsStateWithLifecycle()
    val position = viewModel.positionMs.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    LaunchedEffect(state.songLeft) { if (state.songLeft) onDismiss() }
    LaunchedEffect(state.saveFailed) { if (state.saveFailed) haptic.elasticBounce() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        TrimPanel(
            state = state,
            waveform = waveform,
            positionMs = { position.value },
            onSlide = viewModel::slide,
            onSettle = viewModel::commit,
            onStep = viewModel::step,
            onPlaceAtPlayhead = viewModel::placeAtPlayhead,
            onRemember = {
                if (it) haptic.successPulse() else haptic.toggleSwitch()
                viewModel.remember(it)
            },
            onReset = {
                haptic.successPulse()
                viewModel.reset()
            },
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrimPanel(
    state: TrimUiState,
    waveform: WaveformData?,
    positionMs: () -> Long,
    onSlide: (Long, Long) -> Unit,
    onSettle: () -> Unit,
    onStep: (TrimEdge, Int) -> Unit,
    onPlaceAtPlayhead: (TrimEdge) -> Unit,
    onRemember: (Boolean) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    RevealColumn(modifier, spacing = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Trim", style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.weight(1f))
            TextButton(onClick = onReset, enabled = state.editable && state.trimmed, shapes = ButtonDefaults.shapes()) {
                AnimatedContent(state.remembered, transitionSpec = motion.crossfade(), label = "trimReset") {
                    Text(if (it) "Forget" else "Reset")
                }
            }
        }

        Column {
            Text(
                formatTime(state.endMs - state.startMs),
                style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
            )
            Text(
                state.summary(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!state.lengthKnown) {
            Box(Modifier.fillMaxWidth().height(WAVE_HEIGHT), contentAlignment = Alignment.Center) { LoadingIndicator() }
        } else {
            TrimWave(state, waveform, positionMs, onSlide, onSettle)
        }

        AnimatedVisibility(
            visible = state.editable,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            // The two halves meet at a square seam, like the cut they stand for.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                EdgeRow(
                    title = "Starts at",
                    edge = "Start",
                    timeMs = state.startMs,
                    shape = cardShape(topStart = 20.dp, topEnd = 20.dp),
                    canGoDown = state.startMs > 0L,
                    canGoUp = state.startMs < state.maxStartMs,
                    onStep = { onStep(TrimEdge.START, it) },
                    onPlaceAtPlayhead = { onPlaceAtPlayhead(TrimEdge.START) },
                )
                EdgeRow(
                    title = "Ends at",
                    edge = "End",
                    timeMs = state.endMs,
                    shape = cardShape(bottomEnd = 20.dp, bottomStart = 20.dp),
                    canGoDown = state.endMs > state.minEndMs,
                    canGoUp = state.endMs < state.durationMs,
                    onStep = { onStep(TrimEdge.END, it) },
                    onPlaceAtPlayhead = { onPlaceAtPlayhead(TrimEdge.END) },
                )
            }
        }

        val canRemember = state.editable && state.trimmed
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = state.remembered, enabled = canRemember, role = Role.Switch, onValueChange = onRemember)
                .padding(bottom = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Remember for this song", style = MaterialTheme.typography.bodyLarge)
                Text(
                    when {
                        state.saveFailed -> "That couldn't be saved. Try again."
                        !canRemember -> "Move the start or the end first."
                        state.remembered -> "It plays like this every time, until you tap Forget."
                        else -> "Only this time. After that the whole song plays again."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.saveFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            InamiSwitch(checked = state.remembered, onCheckedChange = null, enabled = canRemember)
        }
    }
}

private fun TrimUiState.summary(): String = when {
    !lengthKnown -> "The length shows up once the song has loaded."
    tooShort -> "This song is too short to trim."
    trimmed -> "of ${formatTime(durationMs)}. This part repeats while you trim."
    else -> "The whole song. Drag a handle to cut the start or the end."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimWave(
    state: TrimUiState,
    waveform: WaveformData?,
    positionMs: () -> Long,
    onSlide: (Long, Long) -> Unit,
    onSettle: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val duration = state.durationMs.toFloat()
    val slider = remember(state.durationMs) { RangeSliderState(state.startMs.toFloat(), state.endMs.toFloat(), 0, 0f..duration) }
    slider.startValue = state.startMs.toFloat()
    slider.endValue = state.endMs.toFloat()
    val startSource = remember { MutableInteractionSource() }
    val endSource = remember { MutableInteractionSource() }
    val kept = MaterialTheme.colorScheme.primary
    val cut = MaterialTheme.colorScheme.outlineVariant
    val playhead = MaterialTheme.colorScheme.onSurface
    val amplitudes = remember(waveform) { waveform?.takeIf { it.complete }?.amplitudes ?: placeholderWaveform() }

    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = cardShapes.extraLarge) {
        RangeSlider(
            state = slider,
            onValueChange = { range ->
                // An untouched edge keeps its exact time; a float can't hold every millisecond of a long song.
                val start = if (range.start == slider.startValue) state.startMs else range.start.toLong()
                val end = if (range.endInclusive == slider.endValue) state.endMs else range.endInclusive.toLong()
                if (start / 1_000 != state.startMs / 1_000 || end / 1_000 != state.endMs / 1_000) haptic.infiniteScrollTick()
                onSlide(start, end)
            },
            onValueChangeFinished = onSettle,
            enabled = state.editable,
            startThumbInteractionSource = startSource,
            endThumbInteractionSource = endSource,
            startThumb = {
                SliderDefaults.Thumb(
                    interactionSource = startSource,
                    enabled = state.editable,
                    thumbSize = DpSize(4.dp, WAVE_HEIGHT),
                    modifier = Modifier.semantics {
                        contentDescription = "Start"
                        stateDescription = preciseTime(state.startMs)
                    },
                )
            },
            endThumb = {
                SliderDefaults.Thumb(
                    interactionSource = endSource,
                    enabled = state.editable,
                    thumbSize = DpSize(4.dp, WAVE_HEIGHT),
                    modifier = Modifier.semantics {
                        contentDescription = "End"
                        stateDescription = preciseTime(state.endMs)
                    },
                )
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(WAVE_HEIGHT)) {
                    val slot = size.width / amplitudes.size
                    val bar = slot / 1.6f
                    val from = size.width * (state.startMs / duration)
                    val to = size.width * (state.endMs / duration)
                    amplitudes.forEachIndexed { index, amplitude ->
                        val x = slot * index + slot / 2f
                        val half = amplitude.coerceAtLeast(0.08f) * (size.height / 2f - 8.dp.toPx())
                        drawRoundRect(
                            color = if (x in from..to) kept else cut,
                            topLeft = Offset(x - bar / 2f, center.y - half),
                            size = Size(bar, half * 2f),
                            cornerRadius = CornerRadius(bar / 2f),
                        )
                    }
                    val at = size.width * (positionMs() / duration).coerceIn(0f, 1f)
                    drawLine(playhead, Offset(at, 0f), Offset(at, size.height), strokeWidth = 2.dp.toPx())
                }
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EdgeRow(
    title: String,
    edge: String,
    timeMs: Long,
    shape: Shape,
    canGoDown: Boolean,
    canGoUp: Boolean,
    onStep: (Int) -> Unit,
    onPlaceAtPlayhead: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = shape) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(preciseTime(timeMs), style = MaterialTheme.typography.titleLargeEmphasized.tabularFigures())
            }
            StepButton(Icons.Rounded.Remove, "$edge earlier", canGoDown) { onStep(-1) }
            StepButton(Icons.Rounded.MyLocation, "$edge where it plays now", enabled = true, onPlaceAtPlayhead)
            StepButton(Icons.Rounded.Add, "$edge later", canGoUp) { onStep(1) }
        }
    }
}

private val WAVE_HEIGHT = 88.dp

/** Tenths of a second, the step of the buttons. */
internal fun preciseTime(ms: Long): String = "${formatTime(ms)}.${ms % 1_000 / 100}"
