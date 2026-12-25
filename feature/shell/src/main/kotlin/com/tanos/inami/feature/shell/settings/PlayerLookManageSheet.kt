package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.PlayerLookFile
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SAVED_PLAYER_LOOK_NAME_MAX
import kotlinx.coroutines.launch

private enum class ManageLookDialog { SAVE, IMPORT, IMPORT_FAILED, RESET, CLEAR }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerLookManageSheet(
    currentName: String,
    suggestedName: String,
    savedNames: List<String>,
    onSave: (String) -> Unit,
    onImport: (String, PlayerLookSnapshot) -> Unit,
    onReset: () -> Unit,
    onClearSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf<ManageLookDialog?>(null) }
    var imported by remember { mutableStateOf<PlayerLookFile?>(null) }
    var importing by remember { mutableStateOf(false) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val file = readPlayerLookFile(context, uri)
            importing = false
            imported = file
            dialog = if (file != null) ManageLookDialog.IMPORT else ManageLookDialog.IMPORT_FAILED
        }
    }

    fun closeAfter(action: () -> Unit) {
        action()
        dialog = null
        scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) onDismiss() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_current_player_style), style = MaterialTheme.typography.titleLargeEmphasized)
            Text(
                currentName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(4.dp))
            ManageAction(
                title = stringResource(R.string.settings_save_as_a_preset),
                icon = Icons.Rounded.BookmarkAdd,
                kind = ManageActionKind.PRIMARY,
            ) {
                haptic.quickClick()
                dialog = ManageLookDialog.SAVE
            }
            ManageAction(
                title = stringResource(R.string.settings_reset_player_look),
                icon = Icons.Rounded.RestartAlt,
                kind = ManageActionKind.TONAL,
            ) {
                haptic.quickClick()
                dialog = ManageLookDialog.RESET
            }
            ManageAction(
                title = stringResource(R.string.settings_clear_saved_presets),
                icon = Icons.Rounded.DeleteSweep,
                kind = ManageActionKind.DESTRUCTIVE,
                enabled = savedNames.isNotEmpty(),
            ) {
                haptic.quickClick()
                dialog = ManageLookDialog.CLEAR
            }
            TextButton(
                onClick = {
                    haptic.quickClick()
                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                },
                enabled = !importing,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                if (importing) {
                    LoadingIndicator(Modifier.size(ButtonDefaults.IconSize))
                } else {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                }
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.settings_import_a_shared_preset))
            }
        }
    }

    when (dialog) {
        ManageLookDialog.SAVE -> LookNameDialog(
            title = stringResource(R.string.settings_save_as_a_preset),
            intro = stringResource(R.string.settings_it_joins_the_presets_row_ready_to),
            icon = Icons.Rounded.BookmarkAdd,
            initial = suggestedName,
            takenNames = savedNames,
            replaceAllowed = true,
            confirmLabel = stringResource(R.string.settings_save),
            onConfirm = { name ->
                haptic.successPulse()
                closeAfter { onSave(name) }
            },
            onDismiss = { dialog = null },
        )
        ManageLookDialog.IMPORT -> imported?.let { file ->
            LookNameDialog(
                title = stringResource(R.string.settings_import_preset),
                intro = stringResource(R.string.settings_adds_the_shared_look_to_your_presets),
                icon = Icons.Rounded.FileOpen,
                initial = file.name.ifEmpty { stringResource(R.string.settings_imported_look) },
                takenNames = savedNames,
                replaceAllowed = true,
                confirmLabel = stringResource(R.string.settings_import),
                onConfirm = { name ->
                    haptic.successPulse()
                    closeAfter { onImport(name, file.look) }
                },
                onDismiss = { dialog = null },
            )
        }
        ManageLookDialog.IMPORT_FAILED -> AlertDialog(
            onDismissRequest = { dialog = null },
            icon = { Icon(Icons.Rounded.ErrorOutline, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_couldnt_import)) },
            text = { Text(stringResource(R.string.settings_that_file_isnt_an_inami_player_look)) },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_ok)) } },
        )
        ManageLookDialog.RESET -> ConfirmLookDialog(
            title = stringResource(R.string.settings_reset_the_player_look),
            text = stringResource(R.string.settings_every_player_look_setting_goes_back_to),
            confirm = stringResource(R.string.settings_reset),
            icon = Icons.Rounded.RestartAlt,
            destructive = false,
            onConfirm = {
                haptic.successPulse()
                closeAfter(onReset)
            },
            onDismiss = { dialog = null },
        )
        ManageLookDialog.CLEAR -> ConfirmLookDialog(
            title = stringResource(R.string.settings_delete_all_saved_presets),
            text = if (savedNames.size == 1) {
                stringResource(R.string.settings_will_be_deleted_built_in_looks_stay, savedNames.first())
            } else {
                stringResource(R.string.settings_all_saved_presets_will_be_deleted_built, savedNames.size)
            },
            confirm = stringResource(R.string.shell_delete),
            icon = Icons.Rounded.DeleteSweep,
            destructive = true,
            onConfirm = {
                haptic.heavyCameraShutter()
                closeAfter(onClearSaved)
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

@Composable
internal fun ManagePlayerStyleRow(viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val savedCount = settings.savedPlayerLooks.size
    SettingsNavigationRow(
        icon = settingsIconFor(stringResource(R.string.settings_manage_current_player_style)),
        title = stringResource(R.string.settings_manage_current_player_style),
        subtitle = when (savedCount) {
            0 -> stringResource(R.string.settings_save_reset_or_import)
            1 -> stringResource(R.string.settings_1_saved_preset)
            else -> stringResource(R.string.settings_saved_presets, savedCount)
        },
        onClick = { open = true },
    )
    if (open) {
        val active = settings.activeLook()
        PlayerLookManageSheet(
            currentName = active.name(),
            suggestedName = if (active.isCustom) stringResource(R.string.settings_my_look) else active.name(),
            savedNames = settings.savedPlayerLooks.map { it.name },
            onSave = viewModel::saveCurrentPlayerLook,
            onImport = viewModel::importPlayerLook,
            onReset = viewModel::resetPlayerLook,
            onClearSaved = viewModel::clearSavedPlayerLooks,
            onDismiss = { open = false },
        )
    }
}

private enum class ManageActionKind { PRIMARY, TONAL, DESTRUCTIVE }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ManageAction(
    title: String,
    icon: ImageVector,
    kind: ManageActionKind,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val content: @Composable RowScope.() -> Unit = {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(title)
    }
    val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    when (kind) {
        ManageActionKind.PRIMARY ->
            Button(onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes(), modifier = modifier, content = content)
        ManageActionKind.TONAL ->
            FilledTonalButton(onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes(), modifier = modifier, content = content)
        ManageActionKind.DESTRUCTIVE -> OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = modifier,
            content = content,
        )
    }
}

/**
 * Asks for a preset name. With [replaceAllowed] a taken name replaces that preset (and says so); without it a taken
 * name can't be confirmed.
 */
@Composable
internal fun LookNameDialog(
    title: String,
    intro: String,
    icon: ImageVector,
    initial: String,
    takenNames: List<String>,
    replaceAllowed: Boolean,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var field by remember {
        val start = initial.take(SAVED_PLAYER_LOOK_NAME_MAX)
        mutableStateOf(TextFieldValue(start, selection = TextRange(0, start.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val name = field.text.trim()
    val taken = takenNames.firstOrNull { it.equals(name, ignoreCase = true) }
    val valid = name.isNotEmpty() && (taken == null || replaceAllowed)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(intro)
                OutlinedTextField(
                    value = field,
                    onValueChange = { if (it.text.length <= SAVED_PLAYER_LOOK_NAME_MAX) field = it },
                    label = { Text(stringResource(R.string.settings_name)) },
                    singleLine = true,
                    isError = taken != null,
                    supportingText = {
                        Text(
                            when {
                                taken != null && replaceAllowed -> stringResource(R.string.settings_replaces_your_saved_preset, taken)
                                taken != null -> stringResource(R.string.settings_another_saved_preset_is_already_called, taken)
                                else -> "${field.text.length} / $SAVED_PLAYER_LOOK_NAME_MAX"
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(name) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = valid) {
                Text(if (taken != null && replaceAllowed) stringResource(R.string.settings_replace) else confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.shell_cancel)) } },
    )
}

@Composable
internal fun ConfirmLookDialog(
    title: String,
    text: String,
    confirm: String,
    icon: ImageVector,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (destructive) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.shell_cancel)) } },
    )
}
