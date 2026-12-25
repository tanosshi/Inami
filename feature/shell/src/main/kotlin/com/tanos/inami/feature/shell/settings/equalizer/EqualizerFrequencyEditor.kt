package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Surface
import androidx.compose.material3.toShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.BandQBehavior
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandLayoutMode
import com.tanos.inami.model.EqualizerBandLayoutRequest
import com.tanos.inami.model.EqualizerBandSpacing
import com.tanos.inami.model.EqualizerBandwidthMode
import com.tanos.inami.model.EqualizerChannelTarget
import com.tanos.inami.model.EqualizerCurvePoint
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.model.formatFrequency
import com.tanos.inami.model.formatGain
import com.tanos.inami.model.isSimpleCompatible
import com.tanos.inami.model.parseFrequencyInput
import com.tanos.inami.model.parseGainInput
import com.tanos.inami.model.supportsGainControl
import com.tanos.inami.playback.audio.equalizer.FilterCoefficientFactory
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.rememberSliderDetentHaptics

// Sections (top-level declarations, file order — search the name):
//   EqualizerInteractiveGraph()
//   EqualizerFrequencyEditor()
//   EqualizerBandFaderBoard()
//   EqualizerBandFader()
//   SelectedBandEditor()
//   ValueControl()
//   EqualizerBandLayoutSheet()
//   AddBandDialog()
//   NumericValueSheet()
//   FilterTypeSheet()
//   GraphResponsePoint
//   NumericTarget
//   NumericKind
//   calculateResponse()
//   nodeOffset()
//   frequencyToX()
//   offsetToFrequency()
//   gainToY()
//   offsetToGain()
//   frequencyToSlider()
//   sliderToFrequency()
//   frequencyStep()
//   suggestedFrequency()
//   fixedCount()
//   displayName()
//   FaderThumbSize
//   label()
//   icon()
//   shortName()
//   formatInputNumber()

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
        shape = MaterialTheme.shapes.extraLarge,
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
                            shape = MaterialTheme.shapes.extraLargeIncreased,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqualizerFrequencyEditor(
    state: EqualizerUiState,
    viewModel: EqualizerViewModel,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val compatible = state.activePreset.bands.filter(EqualizerBand::isSimpleCompatible).sortedBy(EqualizerBand::frequencyHz)
    val visibleBands = if (state.settings.uiMode == EqualizerUiMode.SIMPLE) compatible else state.activePreset.bands.sortedBy(EqualizerBand::frequencyHz)
    val lockedCount = state.activePreset.bands.size - compatible.size
    val selected = state.activePreset.bands.firstOrNull { it.id == state.selectedBandId }
    var showLayoutSheet by rememberSaveable { mutableStateOf(false) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<EqualizerBand?>(null) }
    var numericTarget by remember { mutableStateOf<NumericTarget?>(null) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var advancedDetailsExpanded by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = modifier.animateContentSize(InamiMotion.current.spatial()),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(
                        if (state.settings.uiMode == EqualizerUiMode.SIMPLE) stringResource(R.string.settings_graphic_equalizer) else stringResource(R.string.settings_parametric_equalizer),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        stringResource(R.string.settings_bands, visibleBands.size, state.activePreset.bandLayout?.mode?.displayName() ?: "Custom"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { stateDescription = "${visibleBands.size} bands" },
                    )
                }
                OutlinedButton(onClick = { haptic.quickClick(); showLayoutSheet = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_change)) }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(shape = MaterialTheme.shapes.extraLargeIncreased, onClick = { haptic.quickClick(); showAddDialog = true }, label = { Text(stringResource(R.string.settings_add_2)) }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
                AssistChip(
                    shape = MaterialTheme.shapes.extraLargeIncreased,
                    onClick = { haptic.quickClick(); selected?.let { pendingRemove = it } },
                    enabled = selected != null,
                    label = { Text(stringResource(R.string.settings_remove)) },
                    leadingIcon = { Icon(Icons.Default.Remove, null, Modifier.size(18.dp)) },
                )
                AssistChip(shape = MaterialTheme.shapes.extraLargeIncreased, onClick = { haptic.quickClick(); showLayoutSheet = true }, label = { Text(stringResource(R.string.settings_spread)) }, leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) })
                AssistChip(shape = MaterialTheme.shapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.resetAllGains() }, label = { Text(stringResource(R.string.settings_reset_gains)) }, leadingIcon = { Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp)) })
                AssistChip(shape = MaterialTheme.shapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.undoEdit() }, enabled = state.canUndo, label = { Text(stringResource(R.string.settings_undo)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(18.dp)) })
            }
            if (state.settings.uiMode == EqualizerUiMode.SIMPLE && lockedCount > 0) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                    onClick = { haptic.quickClick(); advancedDetailsExpanded = !advancedDetailsExpanded },
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.settings_advanced_filters_active, lockedCount), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_these_filters_remain_active_and_locked_in), style = MaterialTheme.typography.bodySmall)
                        if (advancedDetailsExpanded) {
                            state.activePreset.bands.filterNot(EqualizerBand::isSimpleCompatible).forEach { band ->
                                Text("${band.type.displayName()} · ${formatFrequency(band.frequencyHz)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 840.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                        EqualizerBandFaderBoard(state, visibleBands, viewModel, { numericTarget = it }, Modifier.weight(1.35f))
                        if (state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                            SelectedBandEditor(
                                state,
                                selected,
                                viewModel,
                                { numericTarget = it },
                                { showFilterSheet = true },
                                { pendingRemove = it },
                                Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        EqualizerBandFaderBoard(state, visibleBands, viewModel, { numericTarget = it }, Modifier.fillMaxWidth())
                        if (state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                            SelectedBandEditor(
                                state,
                                selected,
                                viewModel,
                                { numericTarget = it },
                                { showFilterSheet = true },
                                { pendingRemove = it },
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            state.editorMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.settings.uiMode == EqualizerUiMode.ADVANCED && visibleBands.size > 31) {
                Text(stringResource(R.string.settings_large_equalizers_use_more_processing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
    if (showLayoutSheet) {
        EqualizerBandLayoutSheet(
            state = state,
            onDismiss = { showLayoutSheet = false },
            onApply = {
                viewModel.applyBandLayout(it)
                showLayoutSheet = false
            },
        )
    }
    if (showAddDialog) {
        AddBandDialog(
            defaultFrequency = suggestedFrequency(compatible, selected),
            onDismiss = { showAddDialog = false },
            onAdd = { frequency, gain, automatic ->
                viewModel.addBand(frequency, gain, automatic)
                showAddDialog = false
            },
        )
    }
    pendingRemove?.let { band ->
        if (abs(band.gainDb) > 0.001 || visibleBands.size <= if (state.settings.uiMode == EqualizerUiMode.SIMPLE) 3 else 1) {
            AlertDialog(
                onDismissRequest = { pendingRemove = null },
                title = { Text(stringResource(R.string.settings_remove_band, formatFrequency(band.frequencyHz))) },
                text = { Text(if (abs(band.gainDb) > 0.001) stringResource(R.string.settings_this_band_has_gain, formatGain(band.gainDb)) else stringResource(R.string.settings_this_is_the_final_editable_band)) },
                confirmButton = { Button(onClick = { haptic.quickClick(); viewModel.removeBand(band.id); pendingRemove = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_remove)) } },
                dismissButton = { TextButton(onClick = { haptic.quickClick(); pendingRemove = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
            )
        } else {
            LaunchedEffect(band.id) {
                viewModel.removeBand(band.id)
                pendingRemove = null
            }
        }
    }
    numericTarget?.let { target ->
        NumericValueSheet(target, onDismiss = { numericTarget = null }) { value ->
            when (target.kind) {
                NumericKind.FREQUENCY -> parseFrequencyInput(value)?.let { frequency ->
                    viewModel.updateBand(target.band.id) { it.copy(frequencyHz = frequency) }
                }
                NumericKind.GAIN -> parseGainInput(value)?.let { gain ->
                    viewModel.updateBand(target.band.id) { it.copy(gainDb = gain) }
                }
                NumericKind.Q -> value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.05..50.0 }?.let { q ->
                    viewModel.updateBand(target.band.id) { it.copy(q = q, qBehavior = BandQBehavior.MANUAL) }
                }
                NumericKind.BANDWIDTH -> value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.05..10.0 }?.let { bandwidth ->
                    viewModel.updateBand(target.band.id) {
                        it.copy(
                            bandwidthOctaves = bandwidth,
                            bandwidthMode = EqualizerBandwidthMode.OCTAVES,
                            qBehavior = BandQBehavior.MANUAL,
                        )
                    }
                }
            }
            numericTarget = null
        }
    }
    if (showFilterSheet && selected != null) {
        FilterTypeSheet(selected, onDismiss = { showFilterSheet = false }) { type ->
            viewModel.updateBand(selected.id) { it.copy(type = type) }
            showFilterSheet = false
        }
    }
}

@Composable
private fun EqualizerBandFaderBoard(
    state: EqualizerUiState,
    bands: List<EqualizerBand>,
    viewModel: EqualizerViewModel,
    onNumeric: (NumericTarget) -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val selectedIndex = bands.indexOfFirst { it.id == state.selectedBandId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
    }
    if (bands.isEmpty()) {
        InamiEmptyState(
            message = stringResource(R.string.settings_no_editable_bands_in_this_mode),
            icon = Icons.Outlined.Tune,
            compact = true,
            modifier = modifier.height(180.dp),
        )
        return
    }
    LazyRow(
        state = listState,
        modifier = modifier.heightIn(min = 280.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(bands, key = EqualizerBand::id) { band ->
            EqualizerBandFader(
                band = band,
                gainRangeDb = state.gainRangeDb,
                selected = band.id == state.selectedBandId,
                onSelect = { viewModel.selectBand(band.id) },
                onGainStart = viewModel::beginContinuousEdit,
                onGainChange = { gain -> viewModel.updateBand(band.id) { it.copy(gainDb = gain) } },
                onGainEnd = viewModel::endContinuousEdit,
                onFrequencyClick = { onNumeric(NumericTarget(band, NumericKind.FREQUENCY)) },
                onGainClick = { onNumeric(NumericTarget(band, NumericKind.GAIN)) },
            )
        }
    }
}

@Composable
private fun EqualizerBandFader(
    band: EqualizerBand,
    gainRangeDb: Float,
    selected: Boolean,
    onSelect: () -> Unit,
    onGainStart: () -> Unit,
    onGainChange: (Double) -> Unit,
    onGainEnd: () -> Unit,
    onFrequencyClick: () -> Unit,
    onGainClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var trackHeightPx by remember { mutableStateOf(1f) }
    var dragging by remember(band.id) { mutableStateOf(false) }
    var dragGain by remember(band.id) { mutableStateOf(band.gainDb) }
    var lastWholeDb by remember(band.id) { mutableIntStateOf(0) }
    LaunchedEffect(band.gainDb, dragging) {
        if (!dragging) dragGain = band.gainDb
    }
    val supportsGain = band.type.supportsGainControl()
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val fill by animateColorAsState(if (selected) colors.primary else colors.secondary, motion.fastEffects(), label = "faderFill")
    val thumbColor by animateColorAsState(if (selected) colors.onPrimary else colors.onSecondary, motion.fastEffects(), label = "faderThumb")
    val track = colors.surfaceContainerHighest
    val neutral = colors.outline
    val density = LocalDensity.current
    val thumbShape = MaterialShapes.Cookie9Sided.toShape()
    val thumbPath = remember(density, thumbShape) {
        val sizePx = with(density) { FaderThumbSize.toPx() }
        when (val outline = thumbShape.createOutline(Size(sizePx, sizePx), LayoutDirection.Ltr, density)) {
            is Outline.Generic -> outline.path
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        }
    }
    val valueRange = -gainRangeDb..gainRangeDb
    Column(
        Modifier.width(64.dp).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            onClick = { haptic.quickClick(); onSelect(); if (supportsGain) onGainClick() },
            enabled = supportsGain,
            shape = CircleShape,
            color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            modifier = Modifier.heightIn(min = 36.dp).widthIn(min = 56.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(
                    if (supportsGain) formatGain(if (dragging) dragGain else band.gainDb) else band.type.shortName(),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    maxLines = 1,
                )
            }
        }
        Box(
            Modifier
                .width(44.dp)
                .height(200.dp)
                .semantics {
                    stateDescription = "${formatFrequency(band.frequencyHz)}, ${formatGain(band.gainDb)}"
                    if (supportsGain) {
                        progressBarRangeInfo = ProgressBarRangeInfo(band.gainDb.toFloat(), valueRange)
                        setProgress { value -> onGainChange(value.toDouble()); true }
                        customActions = listOf(
                            CustomAccessibilityAction("Increase gain") { onGainChange((band.gainDb + 0.5).coerceAtMost(gainRangeDb.toDouble())); true },
                            CustomAccessibilityAction("Decrease gain") { onGainChange((band.gainDb - 0.5).coerceAtLeast(-gainRangeDb.toDouble())); true },
                            CustomAccessibilityAction("Edit frequency") { onFrequencyClick(); true },
                            CustomAccessibilityAction("Edit gain precisely") { onGainClick(); true },
                        )
                    }
                    onClick("Select band") { onSelect(); true }
                }
                .pointerInput(band.id, supportsGain, gainRangeDb) {
                    if (supportsGain) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragging = true
                                dragGain = band.gainDb
                                lastWholeDb = band.gainDb.roundToInt()
                                haptic.quickClick()
                                onSelect()
                                onGainStart()
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val delta = -dragAmount / trackHeightPx * gainRangeDb * 2f
                                val raw = (dragGain + delta).coerceIn(-gainRangeDb.toDouble(), gainRangeDb.toDouble())
                                dragGain = when {
                                    abs(raw) < 0.08 -> 0.0
                                    abs(raw - raw.toInt()) < 0.04 -> raw.toInt().toDouble()
                                    else -> raw
                                }
                                val wholeDb = dragGain.roundToInt()
                                if (wholeDb != lastWholeDb) {
                                    if (wholeDb == 0) haptic.toggleSwitch() else haptic.microDialPrecision()
                                    lastWholeDb = wholeDb
                                }
                                onGainChange(dragGain)
                            },
                            onDragEnd = {
                                dragging = false
                                onGainEnd()
                            },
                            onDragCancel = {
                                dragging = false
                                onGainEnd()
                            },
                        )
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize().onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }) {
                val width = size.width
                val radius = CornerRadius(width / 2f)
                drawRoundRect(track, cornerRadius = radius)
                val center = size.height / 2f
                drawLine(neutral.copy(alpha = 0.4f), Offset(width * 0.3f, center), Offset(width * 0.7f, center), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                if (!supportsGain) {
                    drawCircle(neutral, 7.dp.toPx(), Offset(width / 2f, center))
                    return@Canvas
                }
                val thumb = FaderThumbSize.toPx()
                val shownGain = if (dragging) dragGain else band.gainDb
                val normalized = ((shownGain.toFloat() + gainRangeDb) / (gainRangeDb * 2f)).coerceIn(0f, 1f)
                val travel = size.height - width
                val thumbY = width / 2f + travel * (1f - normalized)
                val top = minOf(center, thumbY) - width / 2f
                val bottom = maxOf(center, thumbY) + width / 2f
                drawRoundRect(fill, topLeft = Offset(0f, top), size = Size(width, bottom - top), cornerRadius = radius)
                translate(left = width / 2f - thumb / 2f, top = thumbY - thumb / 2f) {
                    rotate(degrees = (shownGain.toFloat() / gainRangeDb) * 180f, pivot = Offset(thumb / 2f, thumb / 2f)) {
                        drawPath(thumbPath, thumbColor)
                    }
                }
            }
        }
        TextButton(
            onClick = { haptic.quickClick(); onSelect(); onFrequencyClick() },
            modifier = Modifier.heightIn(min = 40.dp),
            shapes = ButtonDefaults.shapes(),
        ) {
            AnimatedContent(formatFrequency(band.frequencyHz), label = "frequency") {
                Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SelectedBandEditor(
    state: EqualizerUiState,
    band: EqualizerBand?,
    viewModel: EqualizerViewModel,
    onNumeric: (NumericTarget) -> Unit,
    onFilterType: () -> Unit,
    onRemove: (EqualizerBand) -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (band == null) {
                Text(stringResource(R.string.settings_select_a_band), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_tap_a_graph_node_or_fader_to), style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(band.label ?: stringResource(R.string.settings_band, state.activePreset.bands.indexOfFirst { it.id == band.id } + 1), style = MaterialTheme.typography.titleMedium)
                    Text("${formatFrequency(band.frequencyHz)} · ${band.type.displayName()}", style = MaterialTheme.typography.bodySmall)
                    if (band.frequencyHz > state.spectrum.sampleRate * 0.49) {
                        Text(
                            stringResource(R.string.settings_inactive_at_khz_sample_rate, state.spectrum.sampleRate / 1_000.0),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                InamiSwitch(checked = band.enabled, onCheckedChange = { enabled -> haptic.toggleSwitch(); viewModel.updateBand(band.id) { it.copy(enabled = enabled) } })
            }
            if (state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { haptic.quickClick(); onFilterType() }, shapes = ButtonDefaults.shapes()) { Text(band.type.displayName()) }
                    FilterChip(
                        shape = MaterialTheme.shapes.extraLargeIncreased,
                        selected = state.soloBandId == band.id,
                        onClick = { haptic.quickClick(); viewModel.setSoloBand(band.id) },
                        label = { Text(stringResource(R.string.settings_solo)) },
                    )
                }
            }
            ValueControl(
                label = if (band.type in listOf(EqualizerFilterType.LOW_PASS, EqualizerFilterType.HIGH_PASS)) stringResource(R.string.settings_cutoff) else stringResource(R.string.settings_frequency),
                value = formatFrequency(band.frequencyHz),
                sliderValue = frequencyToSlider(band.frequencyHz),
                range = 0f..1f,
                onSliderStart = viewModel::beginContinuousEdit,
                onSliderChange = { value -> viewModel.updateBand(band.id) { it.copy(frequencyHz = sliderToFrequency(value)) } },
                onSliderEnd = viewModel::endContinuousEdit,
                onPrecise = { onNumeric(NumericTarget(band, NumericKind.FREQUENCY)) },
                onMinus = { viewModel.updateBand(band.id) { it.copy(frequencyHz = (it.frequencyHz - frequencyStep(it.frequencyHz)).coerceAtLeast(10.0)) } },
                onPlus = { viewModel.updateBand(band.id) { it.copy(frequencyHz = (it.frequencyHz + frequencyStep(it.frequencyHz)).coerceAtMost(40_000.0)) } },
            )
            if (band.type.supportsGainControl()) {
                ValueControl(
                    label = stringResource(R.string.settings_gain),
                    value = formatGain(band.gainDb),
                    sliderValue = band.gainDb.toFloat(),
                    range = -24f..24f,
                    onSliderStart = viewModel::beginContinuousEdit,
                    onSliderChange = { value -> viewModel.updateBand(band.id) { it.copy(gainDb = value.toDouble()) } },
                    onSliderEnd = viewModel::endContinuousEdit,
                    onPrecise = { onNumeric(NumericTarget(band, NumericKind.GAIN)) },
                    onMinus = { viewModel.updateBand(band.id) { it.copy(gainDb = (it.gainDb - 0.5).coerceAtLeast(-24.0)) } },
                    onPlus = { viewModel.updateBand(band.id) { it.copy(gainDb = (it.gainDb + 0.5).coerceAtMost(24.0)) } },
                )
            }
            val autoWidth = band.qBehavior == BandQBehavior.AUTOMATIC_FROM_SPACING
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (autoWidth) stringResource(R.string.settings_width_automatic) else stringResource(R.string.settings_width_manual), style = MaterialTheme.typography.labelLarge)
                    if (autoWidth) Text(stringResource(R.string.settings_adjusted_from_neighboring_frequencies), style = MaterialTheme.typography.bodySmall)
                }
                InamiSwitch(
                    checked = autoWidth,
                    onCheckedChange = { automatic -> haptic.toggleSwitch()
                        viewModel.updateBand(band.id) {
                            it.copy(qBehavior = if (automatic) BandQBehavior.AUTOMATIC_FROM_SPACING else BandQBehavior.MANUAL)
                        }
                    },
                )
            }
            if (!autoWidth || state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                if (state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            shape = MaterialTheme.shapes.extraLargeIncreased,
                            selected = band.bandwidthMode == EqualizerBandwidthMode.Q,
                            onClick = { haptic.quickClick(); viewModel.updateBand(band.id) { it.copy(bandwidthMode = EqualizerBandwidthMode.Q) } },
                            label = { Text("Q") },
                        )
                        FilterChip(
                            shape = MaterialTheme.shapes.extraLargeIncreased,
                            selected = band.bandwidthMode == EqualizerBandwidthMode.OCTAVES,
                            onClick = {
                                haptic.quickClick()
                                viewModel.updateBand(band.id) {
                                    it.copy(
                                        bandwidthMode = EqualizerBandwidthMode.OCTAVES,
                                        bandwidthOctaves = it.bandwidthOctaves ?: 1.0,
                                        qBehavior = BandQBehavior.MANUAL,
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.settings_bandwidth)) },
                        )
                    }
                }
                if (band.bandwidthMode == EqualizerBandwidthMode.OCTAVES) {
                    val bandwidth = band.bandwidthOctaves ?: 1.0
                    ValueControl(
                        label = stringResource(R.string.settings_bandwidth),
                        value = "${String.format(Locale.ROOT, "%.2f", bandwidth)} oct",
                        sliderValue = bandwidth.toFloat(),
                        range = 0.05f..10f,
                        onSliderStart = viewModel::beginContinuousEdit,
                        onSliderChange = { value ->
                            viewModel.updateBand(band.id) {
                                it.copy(
                                    bandwidthOctaves = value.toDouble(),
                                    bandwidthMode = EqualizerBandwidthMode.OCTAVES,
                                    qBehavior = BandQBehavior.MANUAL,
                                )
                            }
                        },
                        onSliderEnd = viewModel::endContinuousEdit,
                        onPrecise = { onNumeric(NumericTarget(band, NumericKind.BANDWIDTH)) },
                        onMinus = {
                            viewModel.updateBand(band.id) {
                                it.copy(bandwidthOctaves = ((it.bandwidthOctaves ?: 1.0) - 0.1).coerceAtLeast(0.05))
                            }
                        },
                        onPlus = {
                            viewModel.updateBand(band.id) {
                                it.copy(bandwidthOctaves = ((it.bandwidthOctaves ?: 1.0) + 0.1).coerceAtMost(10.0))
                            }
                        },
                    )
                } else {
                    ValueControl(
                        label = "Q",
                        value = String.format(Locale.ROOT, "%.2f", band.q),
                        sliderValue = band.q.toFloat().coerceIn(0.05f, 12f),
                        range = 0.05f..12f,
                        onSliderStart = viewModel::beginContinuousEdit,
                        onSliderChange = { q -> viewModel.updateBand(band.id) { it.copy(q = q.toDouble(), qBehavior = BandQBehavior.MANUAL) } },
                        onSliderEnd = viewModel::endContinuousEdit,
                        onPrecise = { onNumeric(NumericTarget(band, NumericKind.Q)) },
                        onMinus = { viewModel.updateBand(band.id) { it.copy(q = (it.q - 0.1).coerceAtLeast(0.05), qBehavior = BandQBehavior.MANUAL) } },
                        onPlus = { viewModel.updateBand(band.id) { it.copy(q = (it.q + 0.1).coerceAtMost(50.0), qBehavior = BandQBehavior.MANUAL) } },
                    )
                }
            }
            if (state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                if (band.type in listOf(EqualizerFilterType.LOW_SHELF, EqualizerFilterType.HIGH_SHELF)) {
                    Text(stringResource(R.string.settings_shelf_slope, String.format(Locale.ROOT, "%.2f", band.shelfSlope)), style = MaterialTheme.typography.labelLarge)
                    val slopeTicks = rememberSliderDetentHaptics(0.1f..1f)
                    Slider(
                        value = band.shelfSlope.toFloat(),
                        onValueChange = { slope -> slopeTicks(slope); viewModel.updateBand(band.id) { it.copy(shelfSlope = slope.toDouble()) } },
                        valueRange = 0.1f..1f,
                    )
                }
                if (band.type in listOf(EqualizerFilterType.LOW_PASS, EqualizerFilterType.HIGH_PASS)) {
                    Text(stringResource(R.string.settings_order), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2, 4, 6, 8).forEach { order ->
                            FilterChip(shape = MaterialTheme.shapes.extraLargeIncreased, selected = band.order == order, onClick = { haptic.quickClick(); viewModel.updateBand(band.id) { it.copy(order = order) } }, label = { Text(order.toString()) })
                        }
                    }
                }
                Text(stringResource(R.string.settings_channel), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EqualizerChannelTarget.entries.forEach { channel ->
                        FilterChip(
                            shape = MaterialTheme.shapes.extraLargeIncreased,
                            selected = band.channelTarget == channel,
                            onClick = { haptic.quickClick(); viewModel.updateBand(band.id) { it.copy(channelTarget = channel) } },
                            label = { Text(channel.name.lowercase().replaceFirstChar(Char::uppercase)) },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(shape = MaterialTheme.shapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.resetBand(band.id) }, label = { Text(stringResource(R.string.settings_reset)) }, leadingIcon = { Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp)) })
                if (state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                    AssistChip(shape = MaterialTheme.shapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.duplicateBand(band.id) }, label = { Text(stringResource(R.string.settings_duplicate)) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp)) })
                }
                AssistChip(shape = MaterialTheme.shapes.extraLargeIncreased, onClick = { haptic.quickClick(); onRemove(band) }, label = { Text(stringResource(R.string.shell_delete)) }, leadingIcon = { Icon(Icons.Default.Delete, null, Modifier.size(18.dp)) })
            }
        }
    }
}

@Composable
private fun ValueControl(
    label: String,
    value: String,
    sliderValue: Float,
    range: ClosedFloatingPointRange<Float>,
    onSliderStart: () -> Unit,
    onSliderChange: (Float) -> Unit,
    onSliderEnd: () -> Unit,
    onPrecise: () -> Unit,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = { haptic.quickClick(); onPrecise() }, shapes = ButtonDefaults.shapes()) { Text(value) }
    }
    val sliderTicks = rememberSliderDetentHaptics(range)
    Slider(
        value = sliderValue.coerceIn(range),
        onValueChange = {
            sliderTicks(it)
            onSliderStart()
            onSliderChange(it)
        },
        onValueChangeFinished = onSliderEnd,
        valueRange = range,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        InamiTooltip(stringResource(R.string.settings_decrease, label)) {
            IconButton(onClick = { haptic.microDialPrecision(); onMinus() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.settings_decrease, label)) }
        }
        InamiTooltip(stringResource(R.string.settings_increase, label)) {
            IconButton(onClick = { haptic.microDialPrecision(); onPlus() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.settings_increase, label)) }
        }
        InamiTooltip(stringResource(R.string.settings_edit_precisely, label)) {
            IconButton(onClick = { haptic.quickClick(); onPrecise() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.settings_edit_precisely, label)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqualizerBandLayoutSheet(
    state: EqualizerUiState,
    onDismiss: () -> Unit,
    onApply: (EqualizerBandLayoutRequest) -> Unit,
) {
    val haptic = LocalHapticController.current
    val current = state.activePreset.bandLayout
    var mode by rememberSaveable { mutableStateOf(current?.mode ?: EqualizerBandLayoutMode.CUSTOM) }
    var countText by rememberSaveable { mutableStateOf((current?.preferredBandCount ?: 10).toString()) }
    var minimumText by rememberSaveable { mutableStateOf(formatInputNumber(current?.minimumFrequencyHz ?: 20.0)) }
    var maximumText by rememberSaveable { mutableStateOf(formatInputNumber(current?.maximumFrequencyHz ?: 20_000.0)) }
    var preserve by rememberSaveable { mutableStateOf(true) }
    val count = countText.toIntOrNull()?.coerceIn(3, 31) ?: 10
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.settings_band_layout), style = MaterialTheme.typography.headlineSmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    EqualizerBandLayoutMode.FIVE_BAND,
                    EqualizerBandLayoutMode.TEN_BAND,
                    EqualizerBandLayoutMode.FIFTEEN_BAND,
                    EqualizerBandLayoutMode.TWENTY_BAND,
                    EqualizerBandLayoutMode.THIRTY_ONE_BAND,
                    EqualizerBandLayoutMode.CUSTOM,
                ).forEach { item ->
                    FilterChip(shape = MaterialTheme.shapes.extraLargeIncreased, selected = mode == item, onClick = { haptic.quickClick(); mode = item }, label = { Text(item.displayName()) })
                }
            }
            if (mode == EqualizerBandLayoutMode.CUSTOM) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { haptic.quickClick(); countText = (count - 1).coerceAtLeast(3).toString() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.Remove, stringResource(R.string.settings_fewer_bands)) }
                    OutlinedTextField(
                        value = countText,
                        onValueChange = { countText = it.filter(Char::isDigit).take(2) },
                        label = { Text(stringResource(R.string.settings_number_of_bands)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).semantics { stateDescription = "$count bands" },
                    )
                    IconButton(onClick = { haptic.quickClick(); countText = (count + 1).coerceAtMost(31).toString() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.Add, stringResource(R.string.settings_more_bands)) }
                }
                OutlinedTextField(value = minimumText, onValueChange = { minimumText = it }, label = { Text(stringResource(R.string.settings_lowest_frequency)) }, suffix = { Text(stringResource(R.string.settings_hz)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = maximumText, onValueChange = { maximumText = it }, label = { Text(stringResource(R.string.settings_highest_frequency)) }, suffix = { Text(stringResource(R.string.settings_hz)) }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.settings_spacing_logarithmic), style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_preserve_current_curve), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings_fit_the_new_bands_to_the_current), style = MaterialTheme.typography.bodySmall)
                }
                InamiSwitch(checked = preserve, onCheckedChange = { haptic.toggleSwitch(); preserve = it })
            }
            val minimum = parseFrequencyInput(minimumText) ?: 20.0
            val maximum = parseFrequencyInput(maximumText) ?: 20_000.0
            Button(
                onClick = {
                    haptic.quickClick()
                    onApply(
                        EqualizerBandLayoutRequest(
                            mode = mode,
                            bandCount = mode.fixedCount() ?: count,
                            minimumFrequencyHz = minimum,
                            maximumFrequencyHz = maximum,
                            spacing = EqualizerBandSpacing.LOGARITHMIC,
                            preserveCurrentCurve = preserve,
                        ),
                    )
                },
                enabled = minimum < maximum,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.settings_apply)) }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun AddBandDialog(
    defaultFrequency: Double,
    onDismiss: () -> Unit,
    onAdd: (Double, Double, Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    var frequency by rememberSaveable { mutableStateOf(formatInputNumber(defaultFrequency)) }
    var gain by rememberSaveable { mutableStateOf("0") }
    var automatic by rememberSaveable { mutableStateOf(true) }
    val parsedFrequency = parseFrequencyInput(frequency)
    val parsedGain = parseGainInput(gain)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_add_frequency_band)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = frequency, onValueChange = { frequency = it }, label = { Text(stringResource(R.string.settings_frequency)) }, suffix = { Text(stringResource(R.string.settings_hz)) })
                OutlinedTextField(value = gain, onValueChange = { gain = it }, label = { Text(stringResource(R.string.settings_gain)) }, suffix = { Text("dB") })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_automatic_width))
                    InamiSwitch(checked = automatic, onCheckedChange = { haptic.toggleSwitch(); automatic = it })
                }
            }
        },
        confirmButton = { Button(onClick = { haptic.quickClick(); onAdd(parsedFrequency ?: return@Button, parsedGain ?: return@Button, automatic) }, enabled = parsedFrequency != null && parsedGain != null, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_add_2)) } },
        dismissButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NumericValueSheet(
    target: NumericTarget,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
) {
    val haptic = LocalHapticController.current
    var value by rememberSaveable(target.band.id, target.kind) {
        mutableStateOf(
            when (target.kind) {
                NumericKind.FREQUENCY -> formatInputNumber(target.band.frequencyHz)
                NumericKind.GAIN -> String.format(Locale.ROOT, "%.2f", target.band.gainDb)
                NumericKind.Q -> String.format(Locale.ROOT, "%.3f", target.band.q)
                NumericKind.BANDWIDTH -> String.format(Locale.ROOT, "%.3f", target.band.bandwidthOctaves ?: 1.0)
            },
        )
    }
    val valid = when (target.kind) {
        NumericKind.FREQUENCY -> parseFrequencyInput(value) != null
        NumericKind.GAIN -> parseGainInput(value) != null
        NumericKind.Q -> value.replace(',', '.').toDoubleOrNull()?.let { it in 0.05..50.0 } == true
        NumericKind.BANDWIDTH -> value.replace(',', '.').toDoubleOrNull()?.let { it in 0.05..10.0 } == true
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.settings_edit, target.kind.name.lowercase()), style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(target.kind.name.lowercase().replaceFirstChar(Char::uppercase)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = !valid,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { haptic.quickClick(); onApply(value) }, enabled = valid, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_apply)) }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterTypeSheet(
    band: EqualizerBand,
    onDismiss: () -> Unit,
    onSelect: (EqualizerFilterType) -> Unit,
) {
    val haptic = LocalHapticController.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_filter_type), style = MaterialTheme.typography.headlineSmall)
            EqualizerFilterType.entries.forEach { type ->
                Card(
                    onClick = { haptic.quickClick(); onSelect(type) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (band.type == type) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(type.displayName())
                        Text(type.shortName(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

internal data class GraphResponsePoint(val frequencyHz: Double, val gainDb: Double)

private data class NumericTarget(val band: EqualizerBand, val kind: NumericKind)

private enum class NumericKind { FREQUENCY, GAIN, Q, BANDWIDTH }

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

private fun frequencyToSlider(frequency: Double): Float =
    (log10(frequency.coerceIn(10.0, 40_000.0) / 10.0) / log10(4_000.0)).toFloat()

private fun sliderToFrequency(value: Float): Double = 10.0 * 4_000.0.pow(value.coerceIn(0f, 1f).toDouble())

private fun frequencyStep(frequency: Double): Double = when {
    frequency < 100.0 -> 1.0
    frequency < 1_000.0 -> 5.0
    else -> 50.0
}

private fun suggestedFrequency(bands: List<EqualizerBand>, selected: EqualizerBand?): Double {
    val sorted = bands.sortedBy(EqualizerBand::frequencyHz)
    selected?.let { band ->
        val index = sorted.indexOfFirst { it.id == band.id }
        val next = sorted.getOrNull(index + 1)
        if (next != null) return kotlin.math.sqrt(band.frequencyHz * next.frequencyHz)
    }
    return sorted.zipWithNext().maxByOrNull { (left, right) -> ln(right.frequencyHz / left.frequencyHz) }
        ?.let { (left, right) -> kotlin.math.sqrt(left.frequencyHz * right.frequencyHz) }
        ?: 1_000.0
}

private fun EqualizerBandLayoutMode.fixedCount(): Int? = when (this) {
    EqualizerBandLayoutMode.FIVE_BAND -> 5
    EqualizerBandLayoutMode.TEN_BAND -> 10
    EqualizerBandLayoutMode.FIFTEEN_BAND -> 15
    EqualizerBandLayoutMode.TWENTY_BAND -> 20
    EqualizerBandLayoutMode.THIRTY_ONE_BAND -> 31
    EqualizerBandLayoutMode.CUSTOM -> null
}

private fun EqualizerBandLayoutMode.displayName(): String = when (this) {
    EqualizerBandLayoutMode.FIVE_BAND -> "5"
    EqualizerBandLayoutMode.TEN_BAND -> "10"
    EqualizerBandLayoutMode.FIFTEEN_BAND -> "15"
    EqualizerBandLayoutMode.TWENTY_BAND -> "20"
    EqualizerBandLayoutMode.THIRTY_ONE_BAND -> "31"
    EqualizerBandLayoutMode.CUSTOM -> "Custom"
}

private val FaderThumbSize = 26.dp

private fun EqualizerGraphTool.label(): String = when (this) {
    EqualizerGraphTool.SELECT -> "Move"
    EqualizerGraphTool.DRAW -> "Draw"
    EqualizerGraphTool.ADD -> "Add"
}

private fun EqualizerGraphTool.icon(): ImageVector = when (this) {
    EqualizerGraphTool.SELECT -> Icons.Default.TouchApp
    EqualizerGraphTool.DRAW -> Icons.Default.Edit
    EqualizerGraphTool.ADD -> Icons.Default.Add
}

private fun EqualizerFilterType.displayName(): String = name.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

private fun EqualizerFilterType.shortName(): String = when (this) {
    EqualizerFilterType.PEAK -> "PK"
    EqualizerFilterType.LOW_SHELF -> "LS"
    EqualizerFilterType.HIGH_SHELF -> "HS"
    EqualizerFilterType.LOW_PASS -> "LP"
    EqualizerFilterType.HIGH_PASS -> "HP"
    EqualizerFilterType.BAND_PASS_SKIRT, EqualizerFilterType.BAND_PASS_PEAK -> "BP"
    EqualizerFilterType.NOTCH -> "NO"
    EqualizerFilterType.ALL_PASS -> "AP"
    EqualizerFilterType.TILT -> "TL"
}

private fun formatInputNumber(value: Double): String = if (value == value.toLong().toDouble()) value.toLong().toString() else String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
