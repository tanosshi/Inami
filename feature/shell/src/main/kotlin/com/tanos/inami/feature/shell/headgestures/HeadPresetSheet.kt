package com.tanos.inami.feature.shell.headgestures

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiActionRow
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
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
    var choosingAction by rememberSaveable { mutableStateOf(false) }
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
            PresetRows(
                action = preset.action,
                live = live,
                onChange = { choosingAction = true },
                onTry = onTry,
                onAddScans = onAddScans,
                onDelete = { confirmDelete = true },
            )
        }
    }
    if (choosingAction) {
        InamiSheet(
            title = stringResource(R.string.head_what_it_does),
            subtitle = preset.name,
            onDismiss = { choosingAction = false },
        ) {
            ActionPicker(
                selected = preset.action,
                onSelect = {
                    onAction(it)
                    choosingAction = false
                },
            )
        }
    }
    if (confirmDelete) {
        InamiConfirmDialog(
            title = stringResource(R.string.head_delete, preset.name.lowercase()),
            text = if (preset.scans > 0) {
                stringResource(R.string.head_its_go_with_it_you_can_record, preset.sourceLabel())
            } else {
                stringResource(R.string.head_you_can_bring_it_back_later_with)
            },
            confirmLabel = stringResource(R.string.shell_delete),
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
            icon = Icons.Rounded.Delete,
            destructive = true,
            dismissLabel = stringResource(R.string.shell_keep),
        )
    }
}

@Composable
private fun PresetRows(
    action: HeadGestureAction,
    live: Boolean,
    onChange: () -> Unit,
    onTry: () -> Unit,
    onAddScans: () -> Unit,
    onDelete: () -> Unit,
) {
    val needsBuds = stringResource(R.string.head_connect_your_buds_on_the_head_gestures)
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        InamiActionRow(
            index = 0,
            count = PRESET_ROWS,
            title = action.label,
            detail = stringResource(R.string.head_what_it_does),
            icon = action.icon,
            onClick = onChange,
        ) {
            Text(
                stringResource(R.string.head_change),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        InamiActionRow(
            index = 1,
            count = PRESET_ROWS,
            title = stringResource(R.string.shell_try_it),
            detail = needsBuds.takeUnless { live },
            icon = Icons.Rounded.TouchApp,
            enabled = live,
            onClick = onTry,
        )
        InamiActionRow(
            index = 2,
            count = PRESET_ROWS,
            title = stringResource(R.string.head_add_scans),
            detail = if (live) stringResource(R.string.head_makes_it_more_reliable) else needsBuds,
            icon = Icons.Rounded.AddCircle,
            enabled = live,
            onClick = onAddScans,
        )
        InamiActionRow(
            index = 3,
            count = PRESET_ROWS,
            title = stringResource(R.string.head_delete_gesture),
            icon = Icons.Rounded.Delete,
            tint = MaterialTheme.colorScheme.error,
            onClick = onDelete,
        )
    }
}

private const val PRESET_ROWS = 4

/** Every action as one list, grouped by what it controls; a pick applies at once. */
@Composable
internal fun ActionPicker(selected: HeadGestureAction, onSelect: (HeadGestureAction) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        ACTION_GROUPS.forEach { (group, actions) ->
            SegmentedListHeader(group)
            actions.forEachIndexed { index, action ->
                ActionChoice(action, index, actions.size, chosen = action == selected) { onSelect(action) }
            }
        }
    }
}

@Composable
private fun ActionChoice(action: HeadGestureAction, index: Int, count: Int, chosen: Boolean, onPick: () -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val ink = if (chosen) colors.onSecondaryContainer else colors.onSurface
    SegmentedListItem(
        index = index,
        count = count,
        modifier = Modifier.semantics {
            role = Role.RadioButton
            this.selected = chosen
        },
        onClick = {
            haptic.quickClick()
            onPick()
        },
        containerColor = if (chosen) colors.secondaryContainer else colors.surfaceContainerHigh,
    ) {
        Icon(action.icon, contentDescription = null, tint = ink)
        InamiRowText(action.label, detail = null, color = ink)
        if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = ink)
    }
}
