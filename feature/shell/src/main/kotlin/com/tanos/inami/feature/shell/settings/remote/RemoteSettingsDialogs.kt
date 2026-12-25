package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission

@Composable
internal fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEach { option ->
                    SelectableOption(
                        selected = option == selected,
                        onClick = { haptic.quickClick(); onChoose(option) },
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
    )
}

@Composable
internal fun AccessDialog(
    device: RemotePairedDeviceUi,
    onConfirm: (RemoteAccessLevel, Set<RemotePermission>) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var level by remember { mutableStateOf(device.accessLevel) }
    var custom by remember { mutableStateOf(device.permissions intersect RemoteSettingsText.CUSTOM_PERMISSIONS.toSet()) }
    val customEmpty = level == RemoteAccessLevel.CUSTOM && custom.isEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_what_can_do, device.name)) },
        text = {
            RevealColumn(Modifier.verticalScroll(rememberScrollState()), spacing = 2.dp) {
                RemoteAccessLevel.entries.forEach { option ->
                    SelectableOption(
                        selected = level == option,
                        onClick = { haptic.quickClick(); level = option },
                    ) {
                        RadioButton(selected = level == option, onClick = null)
                        Column(Modifier.weight(1f)) {
                            Text(RemoteSettingsText.accessLevel(option), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                RemoteSettingsText.accessLevelDescription(option),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = level == RemoteAccessLevel.CUSTOM) {
                    Column(Modifier.padding(start = 12.dp, top = 4.dp)) {
                        RemoteSettingsText.CUSTOM_PERMISSIONS.forEach { permission ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(value = permission in custom, role = Role.Checkbox) { on ->
                                        haptic.toggleSwitch()
                                        custom = if (on) custom + permission else custom - permission
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = permission in custom, onCheckedChange = null)
                                Text(
                                    RemoteSettingsText.permission(permission),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(level, if (level == RemoteAccessLevel.CUSTOM) custom else emptySet()) },
                enabled = !customEmpty,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
    )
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
    var text by remember { mutableStateOf(initial) }
    val problem = validate(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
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
            TextButton(onClick = { onConfirm(text) }, enabled = problem == null && text != initial, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.settings_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
    )
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { haptic.quickClick(); onConfirm() }, shapes = ButtonDefaults.shapes()) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
    )
}

@Composable
private fun SelectableOption(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0f),
        animationSpec = InamiMotion.current.effects(),
        label = "remoteOptionContainer",
    )
    Surface(color = container, shape = cardShapes.large) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}
