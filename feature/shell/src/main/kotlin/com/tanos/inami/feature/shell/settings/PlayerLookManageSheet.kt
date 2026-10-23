package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.PlayerLookFile
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SAVED_PLAYER_LOOK_NAME_MAX
import kotlinx.coroutines.launch

private enum class ManageLookDialog { SAVE, IMPORT, IMPORT_FAILED, RESET, CLEAR }

/**
 * Saves the current look under a name, resets the look to the default, deletes every saved look, or imports a
 * shared one. Each action asks first, since a reset or a clear replaces what the user built.
 */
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
            Text("Current player style", style = MaterialTheme.typography.titleLargeEmphasized)
            Text(
                currentName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(4.dp))
            ManageAction(
                title = "Save as a preset",
                supporting = "Adds it to the presets under a name you pick",
                icon = Icons.Rounded.BookmarkAdd,
                kind = ManageActionKind.PRIMARY,
            ) {
                haptic.quickClick()
                dialog = ManageLookDialog.SAVE
            }
            ManageAction(
                title = "Reset player look",
                supporting = "Back to Artwork first, the default look",
                icon = Icons.Rounded.RestartAlt,
                kind = ManageActionKind.TONAL,
            ) {
                haptic.quickClick()
                dialog = ManageLookDialog.RESET
            }
            ManageAction(
                title = "Clear saved presets",
                supporting = if (savedNames.isEmpty()) "No saved presets yet" else "Built-in looks always stay",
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
                Text("Import a shared preset")
            }
        }
    }

    when (dialog) {
        ManageLookDialog.SAVE -> LookNameDialog(
            title = "Save as a preset",
            intro = "It joins the presets row, ready to come back to at any time.",
            icon = Icons.Rounded.BookmarkAdd,
            initial = suggestedName,
            takenNames = savedNames,
            replaceAllowed = true,
            confirmLabel = "Save",
            onConfirm = { name ->
                haptic.successPulse()
                closeAfter { onSave(name) }
            },
            onDismiss = { dialog = null },
        )
        ManageLookDialog.IMPORT -> imported?.let { file ->
            LookNameDialog(
                title = "Import preset",
                intro = "Adds the shared look to your presets. Your current look doesn't change until you pick it.",
                icon = Icons.Rounded.FileOpen,
                initial = file.name.ifEmpty { "Imported look" },
                takenNames = savedNames,
                replaceAllowed = true,
                confirmLabel = "Import",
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
            title = { Text("Couldn't import") },
            text = { Text("That file isn't an Inami player look. Share one from a saved preset's menu to get a file that works.") },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("OK") } },
        )
        ManageLookDialog.RESET -> ConfirmLookDialog(
            title = "Reset the player look?",
            text = "Every player look setting goes back to Artwork first. Your saved presets stay; save this look as a preset first if you want to keep it.",
            confirm = "Reset",
            icon = Icons.Rounded.RestartAlt,
            destructive = false,
            onConfirm = {
                haptic.successPulse()
                closeAfter(onReset)
            },
            onDismiss = { dialog = null },
        )
        ManageLookDialog.CLEAR -> ConfirmLookDialog(
            title = "Delete all saved presets?",
            text = if (savedNames.size == 1) {
                "“${savedNames.first()}” will be deleted. Built-in looks stay. This can't be undone."
            } else {
                "All ${savedNames.size} saved presets will be deleted. Built-in looks stay. This can't be undone."
            },
            confirm = "Delete",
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

/** The row under Player look in Player settings that opens [PlayerLookManageSheet]. */
@Composable
internal fun ManagePlayerStyleRow(viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val savedCount = settings.savedPlayerLooks.size
    SettingsActionRow(
        title = "Manage current player style",
        subtitle = when (savedCount) {
            0 -> "Save it as a preset, reset it, or import a shared one."
            1 -> "Save, reset or import presets. 1 saved preset."
            else -> "Save, reset or import presets. $savedCount saved presets."
        },
        actionLabel = "Manage",
        onClick = { open = true },
    )
    if (open) {
        val active = settings.activeLook()
        PlayerLookManageSheet(
            currentName = active.name(),
            suggestedName = if (active.isCustom) "My look" else active.name(),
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

/** A full-width action button with an icon and a one-line explanation under it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ManageAction(
    title: String,
    supporting: String,
    icon: ImageVector,
    kind: ManageActionKind,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
        Text(
            supporting,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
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
                    label = { Text("Name") },
                    singleLine = true,
                    isError = taken != null,
                    supportingText = {
                        Text(
                            when {
                                taken != null && replaceAllowed -> "Replaces your saved preset “$taken”"
                                taken != null -> "Another saved preset is already called “$taken”"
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
                Text(if (taken != null && replaceAllowed) "Replace" else confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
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
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
