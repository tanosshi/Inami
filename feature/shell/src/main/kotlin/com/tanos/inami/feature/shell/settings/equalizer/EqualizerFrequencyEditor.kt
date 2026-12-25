package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.BandQBehavior
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandLayoutMode
import com.tanos.inami.model.EqualizerBandwidthMode
import com.tanos.inami.model.EqualizerChannelTarget
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.model.formatFrequency
import com.tanos.inami.model.formatGain
import com.tanos.inami.model.isSimpleCompatible
import com.tanos.inami.model.parseFrequencyInput
import com.tanos.inami.model.parseGainInput
import com.tanos.inami.model.supportsGainControl
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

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
        shape = cardShapes.extraLarge,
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
                AssistChip(shape = cardShapes.extraLargeIncreased, onClick = { haptic.quickClick(); showAddDialog = true }, label = { Text(stringResource(R.string.settings_add_2)) }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
                AssistChip(
                    shape = cardShapes.extraLargeIncreased,
                    onClick = { haptic.quickClick(); selected?.let { pendingRemove = it } },
                    enabled = selected != null,
                    label = { Text(stringResource(R.string.settings_remove)) },
                    leadingIcon = { Icon(Icons.Default.Remove, null, Modifier.size(18.dp)) },
                )
                AssistChip(shape = cardShapes.extraLargeIncreased, onClick = { haptic.quickClick(); showLayoutSheet = true }, label = { Text(stringResource(R.string.settings_spread)) }, leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) })
                AssistChip(shape = cardShapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.resetAllGains() }, label = { Text(stringResource(R.string.settings_reset_gains)) }, leadingIcon = { Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp)) })
                AssistChip(shape = cardShapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.undoEdit() }, enabled = state.canUndo, label = { Text(stringResource(R.string.settings_undo)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(18.dp)) })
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
                        shape = cardShapes.extraLargeIncreased,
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
                            shape = cardShapes.extraLargeIncreased,
                            selected = band.bandwidthMode == EqualizerBandwidthMode.Q,
                            onClick = { haptic.quickClick(); viewModel.updateBand(band.id) { it.copy(bandwidthMode = EqualizerBandwidthMode.Q) } },
                            label = { Text("Q") },
                        )
                        FilterChip(
                            shape = cardShapes.extraLargeIncreased,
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
                            FilterChip(shape = cardShapes.extraLargeIncreased, selected = band.order == order, onClick = { haptic.quickClick(); viewModel.updateBand(band.id) { it.copy(order = order) } }, label = { Text(order.toString()) })
                        }
                    }
                }
                Text(stringResource(R.string.settings_channel), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EqualizerChannelTarget.entries.forEach { channel ->
                        FilterChip(
                            shape = cardShapes.extraLargeIncreased,
                            selected = band.channelTarget == channel,
                            onClick = { haptic.quickClick(); viewModel.updateBand(band.id) { it.copy(channelTarget = channel) } },
                            label = { Text(channel.name.lowercase().replaceFirstChar(Char::uppercase)) },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(shape = cardShapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.resetBand(band.id) }, label = { Text(stringResource(R.string.settings_reset)) }, leadingIcon = { Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp)) })
                if (state.settings.uiMode == EqualizerUiMode.ADVANCED) {
                    AssistChip(shape = cardShapes.extraLargeIncreased, onClick = { haptic.quickClick(); viewModel.duplicateBand(band.id) }, label = { Text(stringResource(R.string.settings_duplicate)) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp)) })
                }
                AssistChip(shape = cardShapes.extraLargeIncreased, onClick = { haptic.quickClick(); onRemove(band) }, label = { Text(stringResource(R.string.shell_delete)) }, leadingIcon = { Icon(Icons.Default.Delete, null, Modifier.size(18.dp)) })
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

private fun frequencyToSlider(frequency: Double): Float =
    (log10(frequency.coerceIn(10.0, 40_000.0) / 10.0) / log10(4_000.0)).toFloat()

private fun sliderToFrequency(value: Float): Double = 10.0 * 4_000.0.pow(value.coerceIn(0f, 1f).toDouble())

private fun frequencyStep(frequency: Double): Double = when {
    frequency < 100.0 -> 1.0
    frequency < 1_000.0 -> 5.0
    else -> 50.0
}

internal fun EqualizerBandLayoutMode.displayName(): String = when (this) {
    EqualizerBandLayoutMode.FIVE_BAND -> "5"
    EqualizerBandLayoutMode.TEN_BAND -> "10"
    EqualizerBandLayoutMode.FIFTEEN_BAND -> "15"
    EqualizerBandLayoutMode.TWENTY_BAND -> "20"
    EqualizerBandLayoutMode.THIRTY_ONE_BAND -> "31"
    EqualizerBandLayoutMode.CUSTOM -> "Custom"
}

internal fun EqualizerGraphTool.label(): String = when (this) {
    EqualizerGraphTool.SELECT -> "Move"
    EqualizerGraphTool.DRAW -> "Draw"
    EqualizerGraphTool.ADD -> "Add"
}

internal fun EqualizerGraphTool.icon(): ImageVector = when (this) {
    EqualizerGraphTool.SELECT -> Icons.Default.TouchApp
    EqualizerGraphTool.DRAW -> Icons.Default.Edit
    EqualizerGraphTool.ADD -> Icons.Default.Add
}

internal fun EqualizerFilterType.displayName(): String = name.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

internal fun EqualizerFilterType.shortName(): String = when (this) {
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
