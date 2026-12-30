package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.InamiFoldRow
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.BandQBehavior
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandLayoutMode
import com.tanos.inami.model.EqualizerBandwidthMode
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.model.formatFrequency
import com.tanos.inami.model.formatGain
import com.tanos.inami.model.isSimpleCompatible
import com.tanos.inami.model.parseFrequencyInput
import com.tanos.inami.model.parseGainInput
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqualizerFrequencyEditor(
    state: EqualizerUiState,
    viewModel: EqualizerViewModel,
    modifier: Modifier = Modifier,
) {
    val compatible = state.activePreset.bands.filter(EqualizerBand::isSimpleCompatible).sortedBy(EqualizerBand::frequencyHz)
    val visibleBands = if (state.settings.uiMode == EqualizerUiMode.SIMPLE) compatible else state.activePreset.bands.sortedBy(EqualizerBand::frequencyHz)
    val lockedCount = state.activePreset.bands.size - compatible.size
    val selected = state.activePreset.bands.firstOrNull { it.id == state.selectedBandId }
    var showLayoutSheet by rememberSaveable { mutableStateOf(false) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<EqualizerBand?>(null) }
    var numericTarget by remember { mutableStateOf<NumericTarget?>(null) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    val simple = state.settings.uiMode == EqualizerUiMode.SIMPLE
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = cardShapes.extraLarge,
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EditorTitle(
                    simple = simple,
                    bandCount = visibleBands.size,
                    layout = state.activePreset.bandLayout?.mode?.displayName() ?: "Custom",
                    onResetGains = viewModel::resetAllGains,
                    onChangeLayout = { showLayoutSheet = true },
                )
                if (simple && lockedCount > 0) {
                    LockedFilters(state.activePreset.bands.filterNot(EqualizerBand::isSimpleCompatible))
                }
                EqualizerBandFaderBoard(state, visibleBands, viewModel, { numericTarget = it }, Modifier.fillMaxWidth())
            }
        }
        BandHeading(
            title = selected?.let { band ->
                band.label ?: stringResource(R.string.settings_band, state.activePreset.bands.indexOfFirst { it.id == band.id } + 1)
            },
            canUndo = state.canUndo,
            onUndo = viewModel::undoEdit,
            onDelete = { pendingRemove = selected },
            onAdd = { showAddDialog = true },
        )
        if (selected == null) {
            Text(
                stringResource(R.string.settings_tap_a_graph_node_or_fader_to),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (!simple) {
            SelectedBandEditor(state, selected, viewModel, { numericTarget = it }, { showFilterSheet = true })
        }
        state.editorMessage?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!simple && visibleBands.size > 31) {
            Text(stringResource(R.string.settings_large_equalizers_use_more_processing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            InamiConfirmDialog(
                title = stringResource(R.string.settings_remove_band, formatFrequency(band.frequencyHz)),
                text = if (abs(band.gainDb) > 0.001) stringResource(R.string.settings_this_band_has_gain, formatGain(band.gainDb)) else stringResource(R.string.settings_this_is_the_final_editable_band),
                confirmLabel = stringResource(R.string.settings_remove),
                onConfirm = { viewModel.removeBand(band.id); pendingRemove = null },
                onDismiss = { pendingRemove = null },
                icon = Icons.Rounded.Delete,
                destructive = true,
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
private fun EditorTitle(simple: Boolean, bandCount: Int, layout: String, onResetGains: () -> Unit, onChangeLayout: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(if (simple) R.string.settings_graphic_equalizer else R.string.settings_parametric_equalizer),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                stringResource(R.string.settings_bands, bandCount, layout),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val reset = stringResource(R.string.settings_reset_gains)
        InamiTooltip(reset) {
            IconButton(onClick = { haptic.quickClick(); onResetGains() }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Default.RestartAlt, contentDescription = reset)
            }
        }
        OutlinedButton(onClick = { haptic.quickClick(); onChangeLayout() }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.settings_change))
        }
    }
}

@Composable
private fun LockedFilters(locked: List<EqualizerBand>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val count = if (open) 2 else 1
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        InamiFoldRow(
            index = 0,
            count = count,
            title = stringResource(R.string.settings_advanced_filters_active, locked.size),
            detail = stringResource(R.string.settings_these_filters_remain_active_and_locked_in),
            open = open,
            onToggle = { open = !open },
        )
        if (open) {
            SegmentedListItem(index = 1, count = count, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.weight(1f)) {
                    locked.forEach { band ->
                        Text("${band.type.displayName()} · ${formatFrequency(band.frequencyHz)}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun BandHeading(title: String?, canUndo: Boolean, onUndo: () -> Unit, onDelete: () -> Unit, onAdd: () -> Unit) {
    val haptic = LocalHapticController.current
    val undo = stringResource(R.string.settings_undo)
    val delete = stringResource(R.string.eq_delete_band)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title ?: stringResource(R.string.settings_select_a_band),
            style = if (title != null) MaterialTheme.typography.headlineSmallEmphasized else MaterialTheme.typography.titleLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        InamiTooltip(undo) {
            IconButton(onClick = { haptic.quickClick(); onUndo() }, enabled = canUndo, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = undo)
            }
        }
        InamiTooltip(delete) {
            IconButton(onClick = { haptic.quickClick(); onDelete() }, enabled = title != null, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Delete, contentDescription = delete)
            }
        }
        FilledTonalButton(onClick = { haptic.quickClick(); onAdd() }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(start = 8.dp)) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(ButtonDefaults.IconSize))
            Text(stringResource(R.string.settings_add_2))
        }
    }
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
