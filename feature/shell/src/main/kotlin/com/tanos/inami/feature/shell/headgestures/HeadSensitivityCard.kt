package com.tanos.inami.feature.shell.headgestures

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiSwitch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsIconTile
import com.tanos.inami.playback.headgesture.HeadGestureSensitivity
import com.tanos.inami.playback.headgesture.HeadGestureTiming
import kotlin.math.roundToInt

/**
 * Collapsed to one summary row by default; the header shows the current level and trigger angle so
 * the value stays readable without opening it. Saved once the drag ends, not per frame; [onPreview]
 * drives the Stage's trigger band meanwhile.
 */
@Composable
internal fun HeadSensitivityCard(
    sensitivity: Float,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    snapCheck: Boolean,
    onSnapCheckChange: (Boolean) -> Unit,
    moveTime: Float,
    onMoveTimeCommit: (Float) -> Unit,
    onPreview: (Float?) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    var value by remember { mutableFloatStateOf(sensitivity) }
    LaunchedEffect(sensitivity) { value = sensitivity }
    val position = HeadGestureSensitivity.position(value)
    val trigger = HeadGestureSensitivity.triggerDegrees(value).roundToInt()
    val description = SENSITIVITY_DESCRIPTIONS[position]
    var time by remember { mutableFloatStateOf(moveTime) }
    LaunchedEffect(moveTime) { time = moveTime }
    val timePosition = HeadGestureTiming.position(time)
    val timeLabel = MOVE_TIME_LABELS[timePosition]
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, motion.spatial(), label = "sensitivityChevron")
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerHigh,
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = if (expanded) stringResource(R.string.shell_collapse) else stringResource(R.string.shell_expand)) {
                        if (expanded) haptic.sectionClose() else haptic.sectionOpen()
                        onExpandedChange(!expanded)
                    }
                    .padding(start = 16.dp, end = 20.dp, top = 14.dp, bottom = 14.dp)
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsIconTile(Icons.Filled.Tune, colors.secondaryContainer, colors.onSecondaryContainer)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.head_sensitivity), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        listOfNotNull(
                            stringResource(R.string.head_past, description.first, trigger),
                            timeLabel.takeIf { timePosition > 0 },
                            stringResource(R.string.head_snap_check).takeIf { snapCheck },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
                        color = colors.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevron },
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
            ) {
                Column(
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(description.second, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Slider(
                        value = value,
                        onValueChange = { next ->
                            val nextPosition = HeadGestureSensitivity.position(next)
                            if (nextPosition != position) haptic.microDialPrecision()
                            value = next
                            onPreview(next)
                        },
                        onValueChangeFinished = {
                            value = HeadGestureSensitivity.valueOf(HeadGestureSensitivity.position(value))
                            onPreview(null)
                            onCommit(value)
                        },
                        steps = HeadGestureSensitivity.POSITIONS - 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { stateDescription = "${description.first}, triggers past $trigger degrees" },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.head_feather), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        Text(stringResource(R.string.head_precise), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    }
                    val maxMove = HeadGestureTiming.maxMoveMs(time) / 1000.0
                    val gap = HeadGestureTiming.pairGapMs(time) / 1000.0
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.head_move_time), style = MaterialTheme.typography.titleMedium)
                        Text(
                            timeLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.primary,
                        )
                    }
                    Text(
                        stringResource(R.string.head_up_to_s_per_move_and_s, "%.1f".format(maxMove), "%.1f".format(gap)) +
                            if (snapCheck && timePosition >= 2) stringResource(R.string.head_snap_check_may_skip_slow_moves) else "",
                        style = MaterialTheme.typography.bodyMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
                        color = colors.onSurfaceVariant,
                    )
                    Slider(
                        value = time,
                        onValueChange = { next ->
                            if (HeadGestureTiming.position(next) != timePosition) haptic.microDialPrecision()
                            time = next
                        },
                        onValueChangeFinished = {
                            time = HeadGestureTiming.valueOf(HeadGestureTiming.position(time))
                            onMoveTimeCommit(time)
                        },
                        steps = HeadGestureTiming.POSITIONS - 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { stateDescription = "$timeLabel, up to ${"%.1f".format(maxMove)} seconds per move" },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.head_quick), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        Text(stringResource(R.string.head_unhurried), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .toggleable(value = snapCheck, role = Role.Switch) {
                                haptic.toggleSwitch()
                                onSnapCheckChange(it)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.head_snap_check_2), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.head_only_quick_moves_count_so_slow_looks),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        InamiSwitch(checked = snapCheck, onCheckedChange = null)
                    }
                }
            }
        }
    }
}

private val MOVE_TIME_LABELS = listOf("Quick", "Steady", "Relaxed", "Slow", "Unhurried")

private val SENSITIVITY_DESCRIPTIONS = listOf(
    "Feather" to "A small flick is enough. Turn on Snap check so slow movement can't trigger anything.",
    "Light" to "Gentle tilts and nods count. Keep Snap check on if you move around a lot.",
    "Relaxed" to "Small moves count. Easy, but the odd head-bop may skip a song.",
    "Balanced" to "A clear but comfortable move. Right for most people.",
    "Firm" to "Needs a deliberate move. Fewer surprises while you vibe.",
    "Strict" to "A big, clear move. Good for workouts and dancing.",
    "Precise" to "Only big, clean moves count. Hardly ever fires by accident.",
)
