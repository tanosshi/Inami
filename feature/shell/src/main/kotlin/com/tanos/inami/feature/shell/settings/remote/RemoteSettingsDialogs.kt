package com.tanos.inami.feature.shell.settings.remote

import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiChoiceRow
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.Icons
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import androidx.compose.runtime.saveable.rememberSaveable
import com.tanos.inami.designsystem.util.setSaver

@Composable
internal fun <T> ChoiceSheet(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    InamiSheet(title = title, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            options.forEachIndexed { index, option ->
                InamiChoiceRow(
                    index = index,
                    count = options.size,
                    title = label(option),
                    selected = option == selected,
                    onClick = { haptic.quickClick(); onChoose(option) },
                ) { if (option == selected) Icon(Icons.Rounded.Check, contentDescription = null) }
            }
        }
    }
}

@Composable
internal fun AccessSheet(
    device: RemotePairedDeviceUi,
    onConfirm: (RemoteAccessLevel, Set<RemotePermission>) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var level by rememberSaveable { mutableStateOf(device.accessLevel) }
    var custom by rememberSaveable(stateSaver = setSaver()) {
        mutableStateOf(device.permissions intersect RemoteSettingsText.CUSTOM_PERMISSIONS.toSet())
    }
    val customEmpty = level == RemoteAccessLevel.CUSTOM && custom.isEmpty()
    InamiSheet(title = stringResource(R.string.settings_what_can_do, device.name), onDismiss = onDismiss) {
        RevealColumn(spacing = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                RemoteAccessLevel.entries.forEachIndexed { index, option ->
                    InamiChoiceRow(
                        index = index,
                        count = RemoteAccessLevel.entries.size,
                        title = RemoteSettingsText.accessLevel(option),
                        detail = RemoteSettingsText.accessLevelDescription(option),
                        selected = level == option,
                        onClick = { haptic.quickClick(); level = option },
                    ) { if (level == option) Icon(Icons.Rounded.Check, contentDescription = null) }
                }
            }
            AnimatedVisibility(visible = level == RemoteAccessLevel.CUSTOM) {
                Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                    RemoteSettingsText.CUSTOM_PERMISSIONS.forEachIndexed { index, permission ->
                        val on = permission in custom
                        SegmentedListItem(
                            index = index,
                            count = RemoteSettingsText.CUSTOM_PERMISSIONS.size,
                            onClick = {
                                haptic.toggleSwitch()
                                custom = if (on) custom - permission else custom + permission
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.semantics {
                                role = Role.Checkbox
                                toggleableState = ToggleableState(on)
                            },
                        ) {
                            InamiRowText(RemoteSettingsText.permission(permission), detail = null)
                            Checkbox(checked = on, onCheckedChange = null)
                        }
                    }
                }
            }
        }
        Button(
            onClick = {
                haptic.quickClick()
                onConfirm(level, if (level == RemoteAccessLevel.CUSTOM) custom else emptySet())
            },
            enabled = !customEmpty,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.settings_save)) }
    }
}

@Composable
internal fun TextEntryDialog(
    title: String,
    initial: String,
    validate: (String) -> String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    supporting: String? = null,
    numeric: Boolean = false,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val problem = validate(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = if (numeric) it.filter { char -> char in '0'..'9' }.take(5) else it },
                singleLine = true,
                isError = problem != null,
                supportingText = (problem ?: supporting)?.let { message -> { Text(message) } },
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
                shape = cardShapes.large,
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }, enabled = problem == null && text != initial, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
    )
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    InamiConfirmDialog(
        title = title,
        text = text,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        icon = Icons.Rounded.LinkOff,
        destructive = true,
    )
}
