package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.PlaybackRate
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.roundToInt

private val SpeedPresets = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedPitchSheet(
    onDismiss: () -> Unit,
    viewModel: SpeedPitchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        SpeedPitchPanel(
            state = state,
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
internal fun SpeedPitchPanel(
    state: SpeedPitchUiState,
    onChange: (PlaybackRate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val rate = state.rate
    val enabled = !state.blockedByBitPerfect

    RevealColumn(modifier, spacing = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Speed and pitch", style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.weight(1f))
            TextButton(
                onClick = {
                    haptic.successPulse()
                    onChange(PlaybackRate(linked = rate.linked))
                },
                enabled = enabled && !rate.isNormal,
                shapes = ButtonDefaults.shapes(),
            ) { Text("Reset") }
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
                    "Bit-perfect output sends songs to the DAC unchanged, so they play at normal speed. " +
                        "Turn it off in Audio output to use this.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(rate.speedLabel(), style = MaterialTheme.typography.displayMediumEmphasized)
            Text(
                rate.lengthText(state.songDurationMs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StepSlider(
                name = "Speed",
                valueText = rate.speedLabel(),
                value = PlaybackRate.octavesOf(rate.speed),
                range = PlaybackRate.octavesOf(PlaybackRate.SpeedRange.start)..
                    PlaybackRate.octavesOf(PlaybackRate.SpeedRange.endInclusive),
                enabled = enabled,
                onSlide = { octaves ->
                    val next = rate.withSpeed(PlaybackRate.speedAt(octaves))
                    if (next != rate) {
                        haptic.infiniteScrollTick()
                        onChange(next)
                    }
                },
                onStep = { step -> onChange(rate.withSpeed(rate.speed + step * PlaybackRate.SPEED_STEP)) },
            )
            InamiConnectedChoiceGroup(
                options = SpeedPresets,
                selected = rate.speed,
                onSelect = { onChange(rate.withSpeed(it)) },
                label = ::speedText,
                disabledReason = { "bit-perfect output is on".takeUnless { enabled } },
            )
        }

        AnimatedVisibility(
            visible = !rate.linked,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Pitch", style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f))
                    Text(
                        rate.pitchText(),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StepSlider(
                    name = "Pitch",
                    valueText = rate.pitchText(),
                    value = rate.semitones.toFloat(),
                    range = PlaybackRate.SemitoneRange.first.toFloat()..PlaybackRate.SemitoneRange.last.toFloat(),
                    enabled = enabled,
                    onSlide = { semitones ->
                        val next = rate.withSemitones(semitones.roundToInt())
                        if (next != rate) {
                            haptic.infiniteScrollTick()
                            onChange(next)
                        }
                    },
                    onStep = { step -> onChange(rate.withSemitones(rate.semitones + step)) },
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = rate.linked, enabled = enabled, role = Role.Switch) {
                    haptic.toggleSwitch()
                    onChange(rate.copy(linked = it))
                }
                .padding(bottom = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Pitch follows speed", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Faster sounds higher, slower sounds deeper, like a record.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            InamiSwitch(checked = rate.linked, onCheckedChange = null, enabled = enabled)
        }
    }
}

/** A slider with a button on each side for one exact step. [centered] fills it from its middle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepSlider(
    name: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onSlide: (Float) -> Unit,
    onStep: (Int) -> Unit,
    centered: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StepButton(Icons.Rounded.Remove, "$name down", enabled && value > range.start + EDGE) { onStep(-1) }
        val sliderState = remember(range) { SliderState(value, 0, range) }
        sliderState.value = value
        Slider(
            state = sliderState,
            onValueChange = onSlide,
            enabled = enabled,
            interactionSource = remember { MutableInteractionSource() },
            track = {
                if (centered) SliderDefaults.CenteredTrack(sliderState = it, enabled = enabled)
                else SliderDefaults.Track(sliderState = it, enabled = enabled)
            },
            modifier = Modifier
                .weight(1f)
                .semantics {
                    contentDescription = name
                    stateDescription = valueText
                },
        )
        StepButton(Icons.Rounded.Add, "$name up", enabled && value < range.endInclusive - EDGE) { onStep(1) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StepButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    InamiTooltip(label) {
        FilledTonalIconButton(
            onClick = {
                haptic.microDialPrecision()
                onClick()
            },
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(icon, contentDescription = label) }
    }
}

private const val EDGE = 0.001f

private fun speedText(speed: Float): String = DecimalFormat("0.##").format(speed) + "×"

fun PlaybackRate.speedLabel(): String = speedText(speed)

fun PlaybackRate.pitchText(): String = when {
    semitones == 0 -> "Normal"
    else -> "${if (semitones > 0) "+" else "−"}${abs(semitones)} ${if (abs(semitones) == 1) "semitone" else "semitones"}"
}

/** One line for a settings row or a menu; null while songs play as recorded. */
fun PlaybackRate.summary(): String? = when {
    isNormal -> null
    linked || semitones == 0 -> speedLabel()
    speed == 1f -> pitchText()
    else -> "${speedLabel()}, ${pitchText()}"
}

/** Fits beside the sleep timer in the player's top bar. */
internal fun PlaybackRate.shortLabel(): String? = when {
    speed != 1f -> speedLabel()
    isNormal -> null
    else -> "${if (semitones > 0) "+" else "−"}${abs(semitones)} st"
}

private fun PlaybackRate.lengthText(durationMs: Long): String = when {
    durationMs <= 0L -> "For every song, until you change it back"
    speed == 1f -> "This song lasts ${formatTime(durationMs)}"
    else -> "This song lasts ${formatTime(playedDurationMs(durationMs))} instead of ${formatTime(durationMs)}"
}
