package com.tanos.inami.feature.shell.headgestures

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.East
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.North
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.South
import androidx.compose.material.icons.filled.SpatialTracking
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.West
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import com.tanos.inami.feature.shell.settings.SettingsIconTile
import com.tanos.inami.feature.shell.settings.SettingsItemRole
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsRole
import com.tanos.inami.model.HeadGestureAction
import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.model.HeadGesturePresets
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.HeadMotion
import com.tanos.inami.playback.headgesture.HeadGestureDetector

internal val HeadMotion.icon: ImageVector
    get() = when (this) {
        HeadMotion.TILT_RIGHT -> Icons.AutoMirrored.Filled.RotateRight
        HeadMotion.TILT_LEFT -> Icons.AutoMirrored.Filled.RotateLeft
        HeadMotion.NOD -> Icons.Filled.South
        HeadMotion.LOOK_UP -> Icons.Filled.North
        HeadMotion.TURN_RIGHT -> Icons.Filled.East
        HeadMotion.TURN_LEFT -> Icons.Filled.West
    }

internal fun HeadMotion.demo(repetitions: Int): StageDemo = when (this) {
    HeadMotion.TILT_RIGHT -> StageDemo(0.0, 0.0, 1.0, repetitions)
    HeadMotion.TILT_LEFT -> StageDemo(0.0, 0.0, -1.0, repetitions)
    HeadMotion.NOD -> StageDemo(0.0, 1.0, 0.0, repetitions)
    HeadMotion.LOOK_UP -> StageDemo(0.0, -1.0, 0.0, repetitions)
    HeadMotion.TURN_RIGHT -> StageDemo(1.0, 0.0, 0.0, repetitions)
    HeadMotion.TURN_LEFT -> StageDemo(-1.0, 0.0, 0.0, repetitions)
}

internal fun HeadMotion.instruction(repetitions: Int): String {
    val move = when (this) {
        HeadMotion.TILT_RIGHT -> "Tilt toward your right shoulder"
        HeadMotion.TILT_LEFT -> "Tilt toward your left shoulder"
        HeadMotion.NOD -> "Nod your chin down"
        HeadMotion.LOOK_UP -> "Tip your chin up"
        HeadMotion.TURN_RIGHT -> "Glance to your right"
        HeadMotion.TURN_LEFT -> "Glance to your left"
    }
    return when (repetitions) {
        1 -> "$move, once."
        2 -> "$move. Twice, like a knock-knock."
        else -> "$move. Three quick times."
    }
}

internal val HeadGestureAction.icon: ImageVector
    get() = when (this) {
        HeadGestureAction.NONE -> Icons.Filled.Block
        HeadGestureAction.NEXT -> Icons.Filled.SkipNext
        HeadGestureAction.PREVIOUS -> Icons.Filled.SkipPrevious
        HeadGestureAction.PLAY_PAUSE -> Icons.Filled.PlayArrow
        HeadGestureAction.RESTART_SONG -> Icons.Filled.Replay
        HeadGestureAction.SEEK_FORWARD -> Icons.Filled.Forward10
        HeadGestureAction.SEEK_BACK -> Icons.Filled.Replay10
        HeadGestureAction.TOGGLE_FAVORITE -> Icons.Filled.Favorite
        HeadGestureAction.TOGGLE_SHUFFLE -> Icons.Filled.Shuffle
        HeadGestureAction.CYCLE_REPEAT -> Icons.Filled.Repeat
        HeadGestureAction.VOLUME_UP -> Icons.AutoMirrored.Filled.VolumeUp
        HeadGestureAction.VOLUME_DOWN -> Icons.AutoMirrored.Filled.VolumeDown
        HeadGestureAction.TOGGLE_AMBIENCE -> Icons.Filled.Waves
        HeadGestureAction.NEXT_AMBIENCE_SOUND -> Icons.Filled.WaterDrop
        HeadGestureAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    }

internal val ACTION_GROUPS: List<Pair<String, List<HeadGestureAction>>> = listOf(
    "Playback" to listOf(
        HeadGestureAction.NEXT,
        HeadGestureAction.PREVIOUS,
        HeadGestureAction.PLAY_PAUSE,
        HeadGestureAction.RESTART_SONG,
        HeadGestureAction.SEEK_FORWARD,
        HeadGestureAction.SEEK_BACK,
    ),
    "Queue and library" to listOf(
        HeadGestureAction.TOGGLE_FAVORITE,
        HeadGestureAction.TOGGLE_SHUFFLE,
        HeadGestureAction.CYCLE_REPEAT,
    ),
    "Volume" to listOf(HeadGestureAction.VOLUME_UP, HeadGestureAction.VOLUME_DOWN),
    "Ambience" to listOf(HeadGestureAction.TOGGLE_AMBIENCE, HeadGestureAction.NEXT_AMBIENCE_SOUND),
    "Timer" to listOf(HeadGestureAction.SLEEP_TIMER),
    "Off" to listOf(HeadGestureAction.NONE),
)

internal fun HeadGesturePreset.sourceLabel(): String = when (scans) {
    0 -> "Built-in"
    1 -> "1 scan"
    else -> "$scans scans"
}

/** Why the master switch can't turn on, or null when it can. */
internal fun HeadGestureSettings.enableBlocker(hasBuds: Boolean): String? = when {
    gestures.isEmpty() -> "Record a gesture first."
    !hasActiveGesture -> "Give a gesture an action first."
    budsAddress == null && !hasBuds -> "Pair and connect Galaxy Buds first."
    else -> null
}

/**
 * The master switch, every gesture and gesture feedback as one connected settings group, followed by
 * the record button. Rows react at once; saving happens in the ViewModel.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeadGesturesSection(
    settings: HeadGestureSettings,
    hasBuds: Boolean,
    canRecord: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPreset: (HeadGesturePreset) -> Unit,
    onTogglePreset: (HeadGesturePreset, Boolean) -> Unit,
    onToggleVibrate: (Boolean) -> Unit,
    onRecord: () -> Unit,
    onRestoreDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val blocker = settings.enableBlocker(hasBuds)
    val missingDefaults = HeadGesturePresets.DEFAULTS.any { default ->
        settings.gestures.none { it.id == default.id || (it.motion == default.motion && it.repetitions == default.repetitions) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsGroupedColumn {
            MasterSwitch(
                checked = settings.enabled && blocker == null,
                enabled = blocker == null || settings.enabled,
                subtitle = when {
                    blocker != null -> blocker
                    settings.enabled -> stringResource(R.string.head_listening_while_music_plays_on, settings.budsName ?: "your buds")
                    else -> stringResource(R.string.head_uses_a_little_earbud_battery_while_music)
                },
                onToggle = onToggleEnabled,
            )
            SettingsSubheader(stringResource(R.string.head_your_gestures))
            settings.gestures.forEach { preset ->
                GesturePresetRow(
                    preset = preset,
                    overlaps = settings.gestures.any { it !== preset && it.enabled && preset.enabled && HeadGestureDetector.overlaps(it, preset) },
                    onClick = { onOpenPreset(preset) },
                    onToggle = { onTogglePreset(preset, it) },
                )
            }
            if (settings.gestures.isEmpty()) {
                SettingsNote(stringResource(R.string.head_no_gestures_yet_record_one_or_bring))
            }
            SettingsSubheader(stringResource(R.string.head_feedback))
            SwitchRow(
                icon = Icons.Filled.Vibration,
                title = stringResource(R.string.head_vibrate_when_a_gesture_fires),
                subtitle = null,
                checked = settings.vibrateOnGesture,
                enabled = true,
                onToggle = onToggleVibrate,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = {
                    haptic.quickClick()
                    onRecord()
                },
                enabled = canRecord,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                modifier = Modifier.weight(1f).heightIn(min = ButtonDefaults.MediumContainerHeight),
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MediumContainerHeight)),
                )
                Text(stringResource(R.string.head_record_a_gesture), modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
            }
            if (missingDefaults) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onRestoreDefaults()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.head_defaults), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        if (!canRecord) {
            Text(
                stringResource(R.string.head_recording_needs_live_head_tracking),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun MasterSwitch(checked: Boolean, enabled: Boolean, subtitle: String, onToggle: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (checked) colors.primaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "headGesturesMaster",
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .settingsRole(SettingsItemRole.PLAIN)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) {
                haptic.toggleSwitch()
                onToggle(it)
            },
        shape = cardShapes.extraLarge,
        color = container,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 18.dp).alpha(if (enabled) 1f else 0.6f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(48.dp).background(if (checked) colors.primary else colors.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.SpatialTracking,
                    contentDescription = null,
                    tint = if (checked) colors.onPrimary else colors.onSecondaryContainer,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.shell_head_gestures),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = if (checked) colors.onPrimaryContainer else colors.onSurface,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (checked) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
            InamiSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GesturePresetRow(
    preset: HeadGesturePreset,
    overlaps: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val surface = rememberSettingsCardSurface()
    val active = preset.enabled && preset.action != HeadGestureAction.NONE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainer, RectangleShape)
            .clickable(interactionSource = surface.interactionSource, indication = LocalIndication.current, onClickLabel = stringResource(R.string.head_gesture_options)) {
                haptic.quickClick()
                onClick()
            }
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .background(
                    if (active) colors.tertiaryContainer else colors.surfaceContainerHighest,
                    (if (preset.scans > 0) MaterialShapes.Cookie7Sided else MaterialShapes.Pill).toShape(),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                preset.motion.icon,
                contentDescription = null,
                tint = if (active) colors.onTertiaryContainer else colors.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(preset.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(preset.action.icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                Text(
                    "${preset.action.label} · ${preset.sourceLabel()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (overlaps) {
                Text(
                    stringResource(R.string.head_close_to_another_gesture_so_both_match),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }
        }
        InamiSwitch(
            checked = preset.enabled,
            onCheckedChange = {
                haptic.toggleSwitch()
                onToggle(it)
            },
        )
    }
}

@Composable
internal fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainer, RectangleShape)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
            ) {
                haptic.toggleSwitch()
                onToggle(it)
            }
            .alpha(if (enabled) 1f else 0.38f)
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsIconTile(icon, colors.secondaryContainer, colors.onSecondaryContainer)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        InamiSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
