package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ONLINE_MIX_INTERVALS
import com.tanos.inami.model.ONLINE_MIX_LOOKAHEAD_RANGE
import com.tanos.inami.model.ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE
import kotlin.math.roundToInt

@Composable
internal fun SmartShuffleOnlineMixSettings(viewModel: ListeningHabitsSettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val mix = state.habits.onlineMix
    AnimatedVisibility(
        visible = state.smartShuffleEnabled && state.onlineMixAvailable,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        RevealColumn(spacing = 8.dp) {
            SwitchRow(
                title = stringResource(R.string.settings_mix_in_online_songs),
                subtitle = stringResource(R.string.settings_add_fitting_online_songs),
                checked = mix.enabled,
                enabled = state.loaded,
                onCheckedChange = viewModel::setOnlineMixEnabled,
            )
            SwitchRow(
                title = stringResource(R.string.settings_hold_shuffle_for_radio),
                subtitle = stringResource(R.string.settings_tap_shuffle_for_smart_shuffle_hold_it),
                checked = mix.holdToStart,
                enabled = state.loaded,
                onCheckedChange = viewModel::setOnlineRadioHoldToStart,
            )
            AnimatedVisibility(
                visible = mix.enabled,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                OnlineMixOptions(state, viewModel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnlineMixOptions(state: ListeningHabitsUiState, viewModel: ListeningHabitsSettingsViewModel) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val mix = state.habits.onlineMix
    RevealColumn(
        modifier = Modifier.padding(start = 52.dp),
        spacing = 12.dp,
    ) {
        AnimatedVisibility(visible = state.offlineMode) {
            MixNotice(Icons.Rounded.CloudOff, stringResource(R.string.settings_paused_while_offline))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MixChip(label = stringResource(R.string.settings_similar), selected = true, enabled = false, onClick = {})
            MixChip(
                label = stringResource(R.string.settings_underplayed),
                selected = mix.includeUnderplayed,
                onClick = {
                    haptic.toggleSwitch()
                    viewModel.setOnlineMixUnderplayed(!mix.includeUnderplayed)
                },
            )
            MixChip(
                label = stringResource(R.string.settings_forgotten),
                selected = mix.includeForgotten,
                onClick = {
                    haptic.toggleSwitch()
                    viewModel.setOnlineMixForgotten(!mix.includeForgotten)
                },
            )
        }
        MixStepSlider(
            title = stringResource(R.string.settings_how_often),
            value = mix.interval.coerceIn(ONLINE_MIX_INTERVALS.first(), ONLINE_MIX_INTERVALS.last()),
            range = ONLINE_MIX_INTERVALS.first()..ONLINE_MIX_INTERVALS.last(),
            valueLabel = { "Every $it songs" },
            onCommit = viewModel::setOnlineMixInterval,
        ) { shown -> SupportingLine(stringResource(R.string.settings_one_online_song_after_every_of_yours, shown)) }
        MixStepSlider(
            title = stringResource(R.string.settings_lined_up_ahead),
            value = mix.lookahead.coerceIn(ONLINE_MIX_LOOKAHEAD_RANGE),
            range = ONLINE_MIX_LOOKAHEAD_RANGE,
            valueLabel = { if (it == 1) "1 song" else "$it songs" },
            onCommit = viewModel::setOnlineMixLookahead,
        ) { shown ->
            SupportingLine(stringResource(R.string.settings_online_songs_found_before_their_turn_so))
            AnimatedVisibility(
                visible = shown > ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                MixNotice(
                    icon = Icons.Rounded.Warning,
                    text = stringResource(R.string.settings_above_wastes_requests, ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE),
                    warning = true,
                )
            }
        }
    }
}

@Composable
private fun MixNotice(icon: ImageVector, text: String, warning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (warning) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (warning) colors.onErrorContainer else colors.onSecondaryContainer,
        shape = cardShapes.large,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun MixStepSlider(
    title: String,
    value: Int,
    range: IntRange,
    valueLabel: (Int) -> String,
    onCommit: (Int) -> Unit,
    below: @Composable (shown: Int) -> Unit = {},
) {
    val haptic = LocalHapticController.current
    var dragging by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(value) { dragging = null }
    val shown = dragging ?: value
    RevealColumn(spacing = 2.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueLabel(shown), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = shown.toFloat(),
            onValueChange = {
                val step = it.roundToInt().coerceIn(range)
                if (step != shown) {
                    haptic.infiniteScrollTick()
                    dragging = step
                }
            },
            onValueChangeFinished = { dragging?.let(onCommit) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueLabel(shown)
            },
        )
        below(shown)
    }
}

@Composable
private fun MixChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = cardShapes.extraLargeIncreased,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}
