package com.tanos.inami.feature.shell.headgestures

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.HeadGestureAction
import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.playback.headgesture.HeadAngles
import com.tanos.inami.playback.headgesture.HeadGestureSensitivity
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

/**
 * Everything for one gesture: a ghost head looping the move, try it, add scans, what it does, on/off
 * and delete. Try and scan need live head tracking and say so when it's missing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PresetSheet(
    preset: HeadGesturePreset,
    sensitivity: Float,
    live: Boolean,
    pose: StateFlow<StagePose>,
    angles: StateFlow<HeadAngles>,
    onTry: () -> Unit,
    onAddScans: () -> Unit,
    onAction: (HeadGestureAction) -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val trigger = HeadGestureSensitivity.triggerDegrees(sensitivity, preset.peakDegrees).roundToInt()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).background(colors.tertiaryContainer, MaterialShapes.Cookie7Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(preset.motion.icon, contentDescription = null, tint = colors.onTertiaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        preset.name,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        if (preset.scans == 0) {
                            stringResource(R.string.head_built_in_counts_past_add_scans_so, trigger)
                        } else {
                            stringResource(R.string.head_learned_from_counts_past, preset.sourceLabel(), trigger)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                InamiSwitch(
                    checked = preset.enabled,
                    onCheckedChange = {
                        haptic.toggleSwitch()
                        onToggle(it)
                    },
                    modifier = Modifier.semantics { role = Role.Switch },
                )
            }
            Surface(shape = cardShapes.extraLarge, color = colors.surfaceContainerHigh) {
                Column(Modifier.padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    HeadStage(
                        pose = pose,
                        angles = angles,
                        mood = StageMood.READY,
                        demo = preset.motion.demo(preset.repetitions),
                        triggerDegrees = { trigger.toFloat() },
                        onRecenter = {},
                        readouts = false,
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                    )
                    Text(
                        preset.motion.instruction(preset.repetitions),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        haptic.quickClick()
                        onTry()
                    },
                    enabled = live,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Filled.TouchApp, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.shell_try_it), modifier = Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onAddScans()
                    },
                    enabled = live,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.head_add_scans), modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (!live) {
                Text(
                    stringResource(R.string.head_connect_your_buds_on_the_head_gestures),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.head_what_it_does),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = colors.primary,
                modifier = Modifier.semantics { heading() },
            )
            ActionPicker(selected = preset.action, onSelect = onAction)
            TextButton(
                onClick = {
                    haptic.quickClick()
                    confirmDelete = true
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.align(Alignment.End),
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.head_delete_gesture), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            title = { Text(stringResource(R.string.head_delete, preset.name.lowercase())) },
            text = {
                Text(
                    if (preset.scans > 0) {
                        stringResource(R.string.head_its_go_with_it_you_can_record, preset.sourceLabel())
                    } else {
                        stringResource(R.string.head_you_can_bring_it_back_later_with)
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        confirmDelete = false
                        onDelete()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                ) { Text(stringResource(R.string.shell_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_keep)) }
            },
        )
    }
}

/** Every action as icon chips, grouped by what they control; picks apply at once. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ActionPicker(selected: HeadGestureAction, onSelect: (HeadGestureAction) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ACTION_GROUPS.forEach { (group, actions) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(group, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { action ->
                        val chosen = action == selected
                        FilterChip(
                            selected = chosen,
                            onClick = {
                                if (!chosen) {
                                    haptic.quickClick()
                                    onSelect(action)
                                }
                            },
                            label = { Text(action.label) },
                            leadingIcon = {
                                Icon(
                                    if (chosen) Icons.Filled.Check else action.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            },
                            modifier = Modifier.semantics { role = Role.RadioButton },
                        )
                    }
                }
            }
        }
    }
}
