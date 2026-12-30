package com.tanos.inami.feature.shell.settings.equalizer

import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.InamiChoiceRow
import com.tanos.inami.designsystem.component.InamiSheet
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandLayoutMode
import com.tanos.inami.model.EqualizerBandLayoutRequest
import com.tanos.inami.model.EqualizerBandSpacing
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.parseFrequencyInput
import com.tanos.inami.model.parseGainInput
import java.util.Locale
import kotlin.math.ln

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqualizerBandLayoutSheet(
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
            Text(stringResource(R.string.settings_band_layout), style = MaterialTheme.typography.headlineSmallEmphasized)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    EqualizerBandLayoutMode.FIVE_BAND,
                    EqualizerBandLayoutMode.TEN_BAND,
                    EqualizerBandLayoutMode.FIFTEEN_BAND,
                    EqualizerBandLayoutMode.TWENTY_BAND,
                    EqualizerBandLayoutMode.THIRTY_ONE_BAND,
                    EqualizerBandLayoutMode.CUSTOM,
                ).forEach { item ->
                    FilterChip(shape = cardShapes.extraLargeIncreased, selected = mode == item, onClick = { haptic.quickClick(); mode = item }, label = { Text(item.displayName()) })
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
internal fun AddBandDialog(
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
        title = { Text(stringResource(R.string.settings_add_frequency_band), style = MaterialTheme.typography.headlineSmallEmphasized) },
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
internal fun NumericValueSheet(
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
            Text(stringResource(R.string.settings_edit, stringResource(target.kind.label()).lowercase()), style = MaterialTheme.typography.headlineSmallEmphasized)
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(stringResource(target.kind.label())) },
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
internal fun FilterTypeSheet(
    band: EqualizerBand,
    onDismiss: () -> Unit,
    onSelect: (EqualizerFilterType) -> Unit,
) {
    val haptic = LocalHapticController.current
    InamiSheet(title = stringResource(R.string.settings_filter_type), onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            EqualizerFilterType.entries.forEachIndexed { index, type ->
                InamiChoiceRow(
                    index = index,
                    count = EqualizerFilterType.entries.size,
                    title = type.displayName(),
                    selected = band.type == type,
                    onClick = { haptic.quickClick(); onSelect(type) },
                ) { Text(type.shortName(), style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

internal data class NumericTarget(val band: EqualizerBand, val kind: NumericKind)

internal enum class NumericKind { FREQUENCY, GAIN, Q, BANDWIDTH }

private fun NumericKind.label(): Int = when (this) {
    NumericKind.FREQUENCY -> R.string.settings_frequency
    NumericKind.GAIN -> R.string.settings_gain
    NumericKind.Q -> R.string.eq_value_q
    NumericKind.BANDWIDTH -> R.string.eq_value_bandwidth
}

internal fun suggestedFrequency(bands: List<EqualizerBand>, selected: EqualizerBand?): Double {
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

private fun formatInputNumber(value: Double): String = if (value == value.toLong().toDouble()) value.toLong().toString() else String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
