package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiActionRow
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiFoldRow
import com.tanos.inami.designsystem.component.InamiSwitchRow
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.BandQBehavior
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandwidthMode
import com.tanos.inami.model.EqualizerChannelTarget
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.formatFrequency
import com.tanos.inami.model.formatGain
import com.tanos.inami.model.supportsGainControl
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/** The three values of a band, which side it is for, and everything rarer folded away. */
@Composable
internal fun SelectedBandEditor(
    state: EqualizerUiState,
    band: EqualizerBand,
    viewModel: EqualizerViewModel,
    onNumeric: (NumericTarget) -> Unit,
    onFilterType: () -> Unit,
) {
    val hint = MaterialTheme.typography.bodyMedium
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (band.frequencyHz > state.spectrum.sampleRate * 0.49) {
        Text(stringResource(R.string.settings_inactive_at_khz_sample_rate, state.spectrum.sampleRate / 1_000.0), style = hint, color = quiet)
    }
    BandValues(band, viewModel, onNumeric)
    Text(stringResource(R.string.eq_tap_a_number_to_type_it), style = hint, color = quiet)
    Column {
        SegmentedListHeader(stringResource(R.string.eq_applies_to))
        val names = EqualizerChannelTarget.entries.associateWith { stringResource(it.label()) }
        InamiConnectedChoiceGroup(
            options = EqualizerChannelTarget.entries,
            selected = band.channelTarget,
            onSelect = { side -> viewModel.updateBand(band.id) { it.copy(channelTarget = side) } },
            label = { names.getValue(it) },
            maxPerLine = EqualizerChannelTarget.entries.size,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    MoreBandOptions(state, band, viewModel, onFilterType)
}

@Composable
private fun BandValues(band: EqualizerBand, viewModel: EqualizerViewModel, onNumeric: (NumericTarget) -> Unit) {
    val change: ((EqualizerBand) -> EqualizerBand) -> Unit = { viewModel.updateBand(band.id, it) }
    val hasGain = band.type.supportsGainControl()
    val count = if (hasGain) 3 else 2
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        ValueRow(
            index = 0,
            count = count,
            label = stringResource(if (band.type.isPass()) R.string.settings_cutoff else R.string.settings_frequency),
            value = formatFrequency(band.frequencyHz),
            sliderValue = frequencyToSlider(band.frequencyHz),
            range = 0f..1f,
            viewModel = viewModel,
            onSlide = { value -> change { it.copy(frequencyHz = sliderToFrequency(value)) } },
            onStep = { way -> change { it.copy(frequencyHz = (it.frequencyHz + way * frequencyStep(it.frequencyHz)).coerceIn(10.0, 40_000.0)) } },
            onType = { onNumeric(NumericTarget(band, NumericKind.FREQUENCY)) },
        )
        if (hasGain) {
            ValueRow(
                index = 1,
                count = count,
                label = stringResource(R.string.settings_gain),
                value = formatGain(band.gainDb),
                sliderValue = band.gainDb.toFloat(),
                range = -24f..24f,
                viewModel = viewModel,
                onSlide = { value -> change { it.copy(gainDb = value.toDouble()) } },
                onStep = { way -> change { it.copy(gainDb = (it.gainDb + way * 0.5).coerceIn(-24.0, 24.0)) } },
                onType = { onNumeric(NumericTarget(band, NumericKind.GAIN)) },
            )
        }
        val octaves = band.bandwidthMode == EqualizerBandwidthMode.OCTAVES
        ValueRow(
            index = count - 1,
            count = count,
            label = stringResource(R.string.eq_width),
            value = if (octaves) "${decimals(band.bandwidthOctaves ?: 1.0)} oct" else decimals(band.q),
            sliderValue = (if (octaves) band.bandwidthOctaves ?: 1.0 else band.q).toFloat(),
            range = if (octaves) 0.05f..10f else 0.05f..12f,
            viewModel = viewModel,
            // A width set by hand is no longer worked out from the neighbours.
            onSlide = { value -> change { if (octaves) it.withOctaves(value.toDouble()) else it.withQ(value.toDouble()) } },
            onStep = { way ->
                change { if (octaves) it.withOctaves((it.bandwidthOctaves ?: 1.0) + way * 0.1) else it.withQ(it.q + way * 0.1) }
            },
            onType = { onNumeric(NumericTarget(band, if (octaves) NumericKind.BANDWIDTH else NumericKind.Q)) },
        )
    }
}

@Composable
private fun ValueRow(
    index: Int,
    count: Int,
    label: String,
    value: String,
    sliderValue: Float,
    range: ClosedFloatingPointRange<Float>,
    viewModel: EqualizerViewModel,
    onSlide: (Float) -> Unit,
    onStep: (Int) -> Unit,
    onType: () -> Unit,
) {
    val haptic = LocalHapticController.current
    SegmentedListItem(index = index, count = count) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                StepButton(Icons.Rounded.Remove, stringResource(R.string.settings_decrease, label)) { onStep(-1) }
                FilledTonalButton(
                    onClick = { haptic.quickClick(); onType() },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.ExtraSmallContainerHeight),
                    modifier = Modifier.widthIn(min = 88.dp),
                ) { Text(value, style = MaterialTheme.typography.labelLarge.tabularFigures(), maxLines = 1) }
                StepButton(Icons.Rounded.Add, stringResource(R.string.settings_increase, label)) { onStep(1) }
            }
            EditSlider(sliderValue, range, viewModel, onSlide)
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    InamiTooltip(label) {
        IconButton(onClick = { haptic.microDialPrecision(); onClick() }, shapes = IconButtonDefaults.shapes()) {
            Icon(icon, contentDescription = label)
        }
    }
}

/** One drag is one step to undo. */
@Composable
private fun EditSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    viewModel: EqualizerViewModel,
    onSlide: (Float) -> Unit,
) {
    val ticks = rememberSliderDetentHaptics(range)
    Slider(
        value = value.coerceIn(range),
        onValueChange = {
            ticks(it)
            viewModel.beginContinuousEdit()
            onSlide(it)
        },
        onValueChangeFinished = viewModel::endContinuousEdit,
        valueRange = range,
    )
}

@Composable
private fun MoreBandOptions(state: EqualizerUiState, band: EqualizerBand, viewModel: EqualizerViewModel, onFilterType: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val change: ((EqualizerBand) -> EqualizerBand) -> Unit = { viewModel.updateBand(band.id, it) }
    val container = MaterialTheme.colorScheme.surfaceContainer
    val shelf = band.type == EqualizerFilterType.LOW_SHELF || band.type == EqualizerFilterType.HIGH_SHELF
    val extra = shelf || band.type.isPass()
    val count = if (!open) 1 else if (extra) 9 else 8
    val automatic = band.qBehavior == BandQBehavior.AUTOMATIC_FROM_SPACING
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        InamiFoldRow(
            index = 0,
            count = count,
            title = stringResource(R.string.eq_more_for_this_band),
            detail = band.type.displayName(),
            open = open,
            onToggle = { open = !open },
            containerColor = container,
        )
        if (!open) return@Column
        InamiActionRow(
            index = 1,
            count = count,
            title = stringResource(R.string.settings_filter_type),
            detail = band.type.displayName(),
            icon = Icons.Rounded.FilterAlt,
            onClick = onFilterType,
            containerColor = container,
        ) { Icon(Icons.Rounded.ChevronRight, contentDescription = null) }
        InamiSwitchRow(2, count, stringResource(R.string.eq_band_on), band.enabled, { on -> change { it.copy(enabled = on) } }, containerColor = container)
        InamiSwitchRow(
            index = 3,
            count = count,
            title = stringResource(R.string.settings_solo),
            detail = stringResource(R.string.eq_solo_detail),
            checked = state.soloBandId == band.id,
            onCheckedChange = { viewModel.setSoloBand(band.id) },
            containerColor = container,
        )
        InamiSwitchRow(
            index = 4,
            count = count,
            title = stringResource(R.string.settings_automatic_width),
            detail = stringResource(R.string.settings_adjusted_from_neighboring_frequencies),
            checked = automatic,
            onCheckedChange = { on -> change { it.copy(qBehavior = if (on) BandQBehavior.AUTOMATIC_FROM_SPACING else BandQBehavior.MANUAL) } },
            containerColor = container,
        )
        SegmentedListItem(index = 5, count = count) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.eq_width_in), style = MaterialTheme.typography.titleMedium)
                val octaves = stringResource(R.string.eq_octaves)
                InamiConnectedChoiceGroup(
                    options = EqualizerBandwidthMode.entries,
                    selected = band.bandwidthMode,
                    onSelect = { unit ->
                        change { if (unit == EqualizerBandwidthMode.Q) it.copy(bandwidthMode = unit) else it.withOctaves(it.bandwidthOctaves ?: 1.0) }
                    },
                    label = { if (it == EqualizerBandwidthMode.Q) "Q" else octaves },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (extra) {
            SegmentedListItem(index = 6, count = count) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (shelf) {
                        Text(stringResource(R.string.settings_shelf_slope, decimals(band.shelfSlope)), style = MaterialTheme.typography.titleMedium)
                        EditSlider(band.shelfSlope.toFloat(), 0.1f..1f, viewModel) { slope -> change { it.copy(shelfSlope = slope.toDouble()) } }
                    } else {
                        Text(stringResource(R.string.settings_order), style = MaterialTheme.typography.titleMedium)
                        InamiConnectedChoiceGroup(
                            options = listOf(2, 4, 6, 8),
                            selected = band.order,
                            onSelect = { order -> change { it.copy(order = order) } },
                            label = Int::toString,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        InamiActionRow(count - 2, count, stringResource(R.string.settings_duplicate), Icons.Rounded.ContentCopy, { viewModel.duplicateBand(band.id) }, containerColor = container)
        InamiActionRow(count - 1, count, stringResource(R.string.eq_reset_band), Icons.Rounded.RestartAlt, { viewModel.resetBand(band.id) }, containerColor = container)
    }
}

private fun EqualizerBand.withQ(value: Double) = copy(q = value.coerceIn(0.05, 50.0), qBehavior = BandQBehavior.MANUAL)

private fun EqualizerBand.withOctaves(value: Double) = copy(
    bandwidthOctaves = value.coerceIn(0.05, 10.0),
    bandwidthMode = EqualizerBandwidthMode.OCTAVES,
    qBehavior = BandQBehavior.MANUAL,
)

private fun EqualizerFilterType.isPass() = this == EqualizerFilterType.LOW_PASS || this == EqualizerFilterType.HIGH_PASS

private fun EqualizerChannelTarget.label(): Int = when (this) {
    EqualizerChannelTarget.ALL -> R.string.eq_side_both
    EqualizerChannelTarget.LEFT -> R.string.eq_side_left
    EqualizerChannelTarget.RIGHT -> R.string.eq_side_right
    EqualizerChannelTarget.MID -> R.string.eq_side_middle
    EqualizerChannelTarget.SIDE -> R.string.eq_side_sides
}

private fun decimals(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

private fun frequencyToSlider(frequency: Double): Float =
    (log10(frequency.coerceIn(10.0, 40_000.0) / 10.0) / log10(4_000.0)).toFloat()

private fun sliderToFrequency(value: Float): Double = 10.0 * 4_000.0.pow(value.coerceIn(0f, 1f).toDouble())

private fun frequencyStep(frequency: Double): Double = when {
    frequency < 100.0 -> 1.0
    frequency < 1_000.0 -> 5.0
    else -> 50.0
}
