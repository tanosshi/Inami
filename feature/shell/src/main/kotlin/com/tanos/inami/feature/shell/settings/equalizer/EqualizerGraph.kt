package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerCurvePoint
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.model.isSimpleCompatible
import com.tanos.inami.model.supportsGainControl
import com.tanos.inami.playback.audio.equalizer.FilterCoefficientFactory
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
internal fun EqualizerInteractiveGraph(
    state: EqualizerUiState,
    viewModel: EqualizerViewModel,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val preset = state.activePreset
    val gainRange = state.gainRangeDb.toDouble()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var draggedBandId by remember { mutableStateOf<String?>(null) }
    var dragTickDb by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var lastDrawPreviewAt by remember { mutableLongStateOf(0L) }
    val drawnOffsets = remember { mutableStateListOf<Offset>() }
    val editableBands = remember(preset, state.settings.uiMode) {
        preset.bands.filter { state.settings.uiMode == EqualizerUiMode.ADVANCED || it.isSimpleCompatible() }
    }
    val graphBandKeys = remember(preset.bands) { preset.bands.map(EqualizerBand::id) }
    val currentPreset by rememberUpdatedState(preset)
    val currentEditableBands by rememberUpdatedState(editableBands)
    val response = remember(preset) { calculateResponse(preset) }
    val accent = MaterialTheme.colorScheme.primary
    val locked = MaterialTheme.colorScheme.outline
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val spectrumColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.34f)
    val spectrumPath = remember { Path() }
    val responsePath = remember { Path() }
    val responseFill = remember { Path() }
    val drawnPath = remember { Path() }
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = surface),
        shape = cardShapes.extraLarge,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InamiConnectedChoiceGroup(
                    options = EqualizerGraphTool.entries,
                    selected = state.graphTool,
                    onSelect = viewModel::setGraphTool,
                    label = { it.label() },
                    icon = { it.icon() },
                    iconOnly = true,
                )
                InamiTooltip(stringResource(R.string.settings_gain_range_db, state.gainRangeDb.toInt())) {
                    FilledTonalIconButton(
                        onClick = {
                            haptic.microDialPrecision()
                            val values = listOf(6f, 12f, 18f, 24f)
                            viewModel.setGainRange(values[(values.indexOf(state.gainRangeDb) + 1).mod(values.size)])
                        },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Text("${state.gainRangeDb.toInt()}", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
                InamiTooltip(stringResource(R.string.settings_undo)) {
                    FilledTonalIconButton(
                        onClick = { haptic.quickClick(); viewModel.undoEdit() },
                        enabled = state.canUndo,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.settings_undo))
                    }
                }
            }
            if (state.graphTool == EqualizerGraphTool.DRAW) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_smoothness), style = MaterialTheme.typography.labelLarge)
                    EqualizerDrawSmoothing.entries.forEach { smoothing ->
                        FilterChip(
                            shape = cardShapes.extraLargeIncreased,
                            selected = state.drawSmoothing == smoothing,
                            onClick = { haptic.quickClick(); viewModel.setDrawSmoothing(smoothing) },
                            label = { Text(smoothing.name.lowercase().replaceFirstChar(Char::uppercase)) },
                        )
                    }
                    TextButton(onClick = { haptic.quickClick(); viewModel.cancelDraw() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
                    Button(onClick = { haptic.successPulse(); viewModel.finishDraw() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_done)) }
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .semantics { stateDescription = "Editable equalizer response graph" },
            ) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(state.graphTool, graphBandKeys, gainRange) {
                            detectTapGestures { offset ->
                                val nearest = currentPreset.bands.minByOrNull { band ->
                                    (nodeOffset(band, size.width.toFloat(), size.height.toFloat(), gainRange) - offset).getDistance()
                                }?.takeIf { band ->
                                    (nodeOffset(band, size.width.toFloat(), size.height.toFloat(), gainRange) - offset).getDistance() <= 32.dp.toPx()
                                }
                                when (state.graphTool) {
                                    EqualizerGraphTool.SELECT -> {
                                        if (nearest != null) haptic.quickClick()
                                        viewModel.selectBand(nearest?.id)
                                    }
                                    EqualizerGraphTool.ADD -> {
                                        haptic.successPulse()
                                        viewModel.addBand(offsetToFrequency(offset.x, size.width.toFloat()), offsetToGain(offset.y, size.height.toFloat(), gainRange))
                                        viewModel.setGraphTool(EqualizerGraphTool.SELECT)
                                    }
                                    EqualizerGraphTool.DRAW -> Unit
                                }
                            }
                        }
                        .pointerInput(state.graphTool, graphBandKeys, gainRange) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    when (state.graphTool) {
                                        EqualizerGraphTool.SELECT -> {
                                            draggedBandId = currentEditableBands.minByOrNull { band ->
                                                (nodeOffset(band, size.width.toFloat(), size.height.toFloat(), gainRange) - offset).getDistance()
                                            }?.takeIf { band ->
                                                (nodeOffset(band, size.width.toFloat(), size.height.toFloat(), gainRange) - offset).getDistance() <= 36.dp.toPx()
                                            }?.id
                                            draggedBandId?.let {
                                                haptic.quickClick()
                                                dragTickDb = Int.MIN_VALUE
                                                viewModel.selectBand(it)
                                                viewModel.beginContinuousEdit()
                                            }
                                        }
                                        EqualizerGraphTool.DRAW -> {
                                            drawnOffsets.clear()
                                            drawnOffsets += offset
                                            lastDrawPreviewAt = 0L
                                            haptic.microDialPrecision()
                                            viewModel.beginContinuousEdit()
                                        }
                                        EqualizerGraphTool.ADD -> Unit
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    when (state.graphTool) {
                                        EqualizerGraphTool.SELECT -> draggedBandId?.let { bandId ->
                                            val wholeDb = offsetToGain(change.position.y, size.height.toFloat(), gainRange).roundToInt()
                                            if (dragTickDb != Int.MIN_VALUE && wholeDb != dragTickDb) haptic.microDialPrecision()
                                            dragTickDb = wholeDb
                                            viewModel.updateBand(bandId) { band ->
                                                band.copy(
                                                    frequencyHz = offsetToFrequency(change.position.x, size.width.toFloat()),
                                                    gainDb = if (band.type.supportsGainControl()) {
                                                        offsetToGain(change.position.y, size.height.toFloat(), gainRange)
                                                    } else {
                                                        band.gainDb
                                                    },
                                                )
                                            }
                                        }
                                        EqualizerGraphTool.DRAW -> {
                                            drawnOffsets += change.position
                                            val now = System.currentTimeMillis()
                                            if (now - lastDrawPreviewAt >= 100L && drawnOffsets.size >= 2) {
                                                lastDrawPreviewAt = now
                                                viewModel.applyDrawnCurve(
                                                    drawnOffsets.map { offset ->
                                                        EqualizerCurvePoint(
                                                            offsetToFrequency(offset.x, size.width.toFloat()),
                                                            offsetToGain(offset.y, size.height.toFloat(), gainRange),
                                                        )
                                                    },
                                                    commitUndo = false,
                                                )
                                            }
                                        }
                                        EqualizerGraphTool.ADD -> Unit
                                    }
                                },
                                onDragEnd = {
                                    when (state.graphTool) {
                                        EqualizerGraphTool.SELECT -> viewModel.endContinuousEdit()
                                        EqualizerGraphTool.DRAW -> {
                                            if (canvasSize.width > 0 && canvasSize.height > 0) {
                                                val points = drawnOffsets.map { offset ->
                                                    EqualizerCurvePoint(
                                                        offsetToFrequency(offset.x, canvasSize.width.toFloat()),
                                                        offsetToGain(offset.y, canvasSize.height.toFloat(), gainRange),
                                                    )
                                                }
                                                drawnOffsets.clear()
                                                haptic.successPulse()
                                                viewModel.applyDrawnCurve(points, commitUndo = true)
                                            }
                                        }
                                        EqualizerGraphTool.ADD -> Unit
                                    }
                                    draggedBandId = null
                                },
                                onDragCancel = {
                                    if (state.graphTool != EqualizerGraphTool.ADD) viewModel.endContinuousEdit()
                                    draggedBandId = null
                                },
                            )
                        },
                ) {
                    listOf(-gainRange, -gainRange / 2, 0.0, gainRange / 2, gainRange).forEach { db ->
                        val y = gainToY(db, size.height, gainRange)
                        drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = if (db == 0.0) 2f else 1f)
                    }
                    listOf(20.0, 100.0, 1_000.0, 10_000.0, 20_000.0).forEach { frequency ->
                        val x = frequencyToX(frequency, size.width)
                        drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                    if (state.spectrum.levelsDb.isNotEmpty()) {
                        spectrumPath.reset()
                        state.spectrum.levelsDb.forEachIndexed { index, level ->
                            val x = size.width * index / state.spectrum.levelsDb.lastIndex.coerceAtLeast(1)
                            val y = size.height * (1f - ((level + 100f) / 100f).coerceIn(0f, 1f))
                            if (index == 0) spectrumPath.moveTo(x, y) else spectrumPath.lineTo(x, y)
                        }
                        drawPath(spectrumPath, spectrumColor, style = Stroke(2f))
                    }
                    responsePath.reset()
                    responseFill.reset()
                    val zeroY = gainToY(0.0, size.height, gainRange)
                    responseFill.moveTo(0f, zeroY)
                    response.forEachIndexed { index, point ->
                        val x = frequencyToX(point.frequencyHz, size.width)
                        val y = gainToY(point.gainDb.coerceIn(-gainRange, gainRange), size.height, gainRange)
                        if (index == 0) responsePath.moveTo(x, y) else responsePath.lineTo(x, y)
                        responseFill.lineTo(x, y)
                    }
                    responseFill.lineTo(size.width, zeroY)
                    responseFill.close()
                    drawPath(responseFill, accent.copy(alpha = 0.16f))
                    drawPath(responsePath, accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                    preset.bands.forEach { band ->
                        val position = nodeOffset(band, size.width, size.height, gainRange)
                        val selected = band.id == state.selectedBandId
                        val editable = state.settings.uiMode == EqualizerUiMode.ADVANCED || band.isSimpleCompatible()
                        if (selected) drawCircle(accent.copy(alpha = 0.25f), radius = 18.dp.toPx(), center = position)
                        drawCircle(if (editable) accent else locked, radius = if (selected) 9.dp.toPx() else 7.dp.toPx(), center = position)
                        if (!editable) drawCircle(surface, radius = 3.dp.toPx(), center = position)
                    }
                    if (drawnOffsets.size > 1) {
                        drawnPath.reset()
                        drawnPath.moveTo(drawnOffsets.first().x, drawnOffsets.first().y)
                        var index = 1
                        while (index < drawnOffsets.size) {
                            drawnPath.lineTo(drawnOffsets[index].x, drawnOffsets[index].y)
                            index++
                        }
                        drawPath(drawnPath, accent.copy(alpha = 0.75f), style = Stroke(3f, cap = StrokeCap.Round))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.settings_20_hz), style = MaterialTheme.typography.labelSmall)
                Text(stringResource(R.string.settings_1_khz), style = MaterialTheme.typography.labelSmall)
                Text(stringResource(R.string.settings_20_khz), style = MaterialTheme.typography.labelSmall)
            }
            state.curveFitMaximumErrorDb?.let { maximum ->
                Text(
                    stringResource(R.string.settings_curve_fit_db_average_db_maximum, String.format(Locale.ROOT, "%.2f", state.curveFitRmsErrorDb ?: 0.0), String.format(Locale.ROOT, "%.2f", maximum)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (maximum > 2.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal data class GraphResponsePoint(val frequencyHz: Double, val gainDb: Double)

internal fun calculateResponse(preset: EqualizerPreset): List<GraphResponsePoint> {
    val sampleRate = 48_000
    val sections = preset.bands.flatMap { FilterCoefficientFactory.create(it, sampleRate) }
    return List(192) { index ->
        val frequency = 20.0 * (1_000.0).pow(index.toDouble() / 191.0)
        GraphResponsePoint(frequency, preset.preamp.userPreampDb + sections.sumOf { it.magnitudeDb(frequency, sampleRate) })
    }
}

private fun nodeOffset(band: EqualizerBand, width: Float, height: Float, gainRange: Double): Offset = Offset(
    frequencyToX(band.frequencyHz, width),
    gainToY(if (band.type.supportsGainControl()) band.gainDb else 0.0, height, gainRange),
)

private fun frequencyToX(frequency: Double, width: Float): Float =
    (ln(frequency.coerceIn(20.0, 20_000.0) / 20.0) / ln(1_000.0) * width).toFloat()

private fun offsetToFrequency(x: Float, width: Float): Double =
    20.0 * 1_000.0.pow((x / width.coerceAtLeast(1f)).coerceIn(0f, 1f).toDouble())

private fun gainToY(gain: Double, height: Float, range: Double): Float =
    (height * (1.0 - ((gain + range) / (range * 2.0)).coerceIn(0.0, 1.0))).toFloat()

private fun offsetToGain(y: Float, height: Float, range: Double): Double =
    (-range + (1.0 - (y / height.coerceAtLeast(1f)).coerceIn(0f, 1f)) * range * 2.0).coerceIn(-range, range)
