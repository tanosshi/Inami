package com.tanos.inami.feature.shell.settings.playback

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.StepSlider
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.model.ReverbSpace
import com.tanos.inami.model.SoundShape
import kotlin.math.abs
import kotlin.math.roundToInt

private const val STEP_PERCENT = 5

@Composable
internal fun SoundEffectsRow(shape: SoundShape) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.settings_effects)
    SettingsNavigationRow(
        icon = settingsIconFor(title),
        title = title,
        subtitle = shape.summary() ?: stringResource(R.string.settings_effects_off),
        onClick = { choosing = true },
    )
    if (choosing) SoundEffectsSheet(onDismiss = { choosing = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoundEffectsSheet(onDismiss: () -> Unit, viewModel: SoundEffectsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        SoundEffectsPanel(
            shape = state.shape,
            enabled = !state.blockedByBitPerfect,
            onChange = viewModel::set,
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
internal fun SoundEffectsPanel(
    shape: SoundShape,
    enabled: Boolean,
    onChange: (SoundShape) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val change: (SoundShape) -> Unit = { next ->
        if (next != shape) {
            haptic.infiniteScrollTick()
            onChange(next)
        }
    }

    RevealColumn(modifier, spacing = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.settings_effects),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    haptic.successPulse()
                    onChange(SoundShape())
                },
                enabled = enabled && shape != SoundShape(),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.settings_effects_reset)) }
        }

        AnimatedVisibility(
            visible = !enabled,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = cardShapes.largeIncreased,
            ) {
                Text(
                    stringResource(R.string.settings_effects_blocked),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        PercentSlider(
            name = stringResource(R.string.settings_effects_bass),
            value = shape.bassPercent,
            valueText = percentText(shape.bassPercent),
            enabled = enabled,
            onChange = { change(shape.copy(bassPercent = it)) },
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_effects_reverb), style = MaterialTheme.typography.titleMediumEmphasized)
            val names = ReverbSpace.entries.associateWith { it.label() }
            InamiConnectedChoiceGroup(
                options = ReverbSpace.entries,
                selected = shape.reverb,
                onSelect = { onChange(shape.copy(reverb = it)) },
                label = { names.getValue(it) },
                disabledReason = { "bit-perfect output is on".takeUnless { enabled } },
            )
        }

        AnimatedVisibility(
            visible = shape.reverb != ReverbSpace.OFF,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            PercentSlider(
                name = stringResource(R.string.settings_effects_amount),
                value = shape.reverbPercent,
                valueText = percentText(shape.reverbPercent),
                enabled = enabled,
                onChange = { change(shape.copy(reverbPercent = it)) },
            )
        }

        PercentSlider(
            name = stringResource(R.string.settings_effects_balance),
            value = shape.balance,
            valueText = shape.balanceText(),
            range = -100..100,
            enabled = enabled,
            onChange = { change(shape.copy(balance = it)) },
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = shape.mono, enabled = enabled, role = Role.Switch) {
                    haptic.toggleSwitch()
                    onChange(shape.copy(mono = it))
                }
                .padding(bottom = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_effects_mono), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.settings_effects_mono_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            InamiSwitch(checked = shape.mono, onCheckedChange = null, enabled = enabled)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PercentSlider(
    name: String,
    value: Int,
    valueText: String,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    range: IntRange = 0..100,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f))
            Text(
                valueText,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StepSlider(
            name = name,
            valueText = valueText,
            value = value.toFloat(),
            range = range.first.toFloat()..range.last.toFloat(),
            enabled = enabled,
            onSlide = { onChange((it / STEP_PERCENT).roundToInt() * STEP_PERCENT) },
            onStep = { step -> onChange((value + step * STEP_PERCENT).coerceIn(range)) },
            centered = range.first < 0,
        )
    }
}

@Composable
private fun percentText(percent: Int): String = if (percent == 0) stringResource(R.string.settings_reverb_off) else "$percent%"

@Composable
private fun ReverbSpace.label(): String = stringResource(
    when (this) {
        ReverbSpace.OFF -> R.string.settings_reverb_off
        ReverbSpace.ROOM -> R.string.settings_reverb_room
        ReverbSpace.HALL -> R.string.settings_reverb_hall
        ReverbSpace.CATHEDRAL -> R.string.settings_reverb_cathedral
    },
)

@Composable
private fun SoundShape.balanceText(): String = when {
    balance == 0 -> stringResource(R.string.settings_effects_balance_middle)
    balance < 0 -> stringResource(R.string.settings_effects_balance_left, abs(balance).toString())
    else -> stringResource(R.string.settings_effects_balance_right, balance.toString())
}

/** One line for the settings row; null while songs sound as recorded. */
@Composable
private fun SoundShape.summary(): String? = listOfNotNull(
    if (bassPercent > 0) "${stringResource(R.string.settings_effects_bass)} $bassPercent%" else null,
    if (reverb != ReverbSpace.OFF && reverbPercent > 0) "${stringResource(R.string.settings_effects_reverb)}: ${reverb.label()}" else null,
    if (balance != 0) balanceText() else null,
    if (mono) stringResource(R.string.settings_effects_mono) else null,
).joinToString(" · ").ifEmpty { null }
