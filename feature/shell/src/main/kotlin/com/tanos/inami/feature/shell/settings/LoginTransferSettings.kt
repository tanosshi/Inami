package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.LoginTransferRepository
import com.tanos.inami.data.WrongPassphraseException
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LoginTransferUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val failed: Boolean = false,
    val pendingImport: Uri? = null,
    val wrongPassphrase: Boolean = false,
)

@HiltViewModel
class LoginTransferViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: LoginTransferRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val _state = MutableStateFlow(LoginTransferUiState())
    val state: StateFlow<LoginTransferUiState> = _state.asStateFlow()

    private var exportPassphrase: CharArray? = null

    /** Held here, not in composition, so it survives the activity being recreated behind the file picker. */
    fun prepareExport(passphrase: CharArray) {
        exportPassphrase?.fill(' ')
        exportPassphrase = passphrase
    }

    fun export(target: Uri?) {
        val passphrase = exportPassphrase ?: return
        exportPassphrase = null
        if (target == null) return passphrase.fill(' ')
        launchBusy { writeExport(target, passphrase) }
    }

    private suspend fun writeExport(target: Uri, passphrase: CharArray) {
        repository.exportAll(passphrase)
            .mapCatching { sealed -> write(target, sealed) }
            .fold(
                onSuccess = { finish("Logins exported. Keep the passphrase: the file can't be opened without it.") },
                onFailure = { fail("Export failed: ${it.userMessage ?: "unknown error"}") },
            )
        passphrase.fill(' ')
    }

    fun import(source: Uri) = launchBusy {
        val text = read(source) ?: return@launchBusy fail("Import failed: can't read that file")
        if (repository.requiresPassphrase(text)) {
            _state.update { it.copy(busy = false, pendingImport = source, wrongPassphrase = false) }
        } else {
            importText(text, null)
        }
    }

    fun unlockImport(passphrase: CharArray) {
        val source = _state.value.pendingImport ?: return
        launchBusy {
            val text = read(source) ?: return@launchBusy fail("Import failed: can't read that file")
            importText(text, passphrase)
            passphrase.fill(' ')
        }
    }

    fun cancelImport() = _state.update { it.copy(pendingImport = null, wrongPassphrase = false) }

    private suspend fun importText(text: String, passphrase: CharArray?) {
        repository.importAll(text, passphrase).fold(
            onSuccess = { result -> finish(result.message) },
            onFailure = { error ->
                if (error is WrongPassphraseException) {
                    _state.update { it.copy(busy = false, wrongPassphrase = true) }
                } else {
                    fail("Import failed: ${error.userMessage ?: "invalid file"}")
                }
            },
        )
    }

    override fun onCleared() {
        exportPassphrase?.fill(' ')
    }

    private fun launchBusy(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null, failed = false) }
        viewModelScope.launch { block() }
    }

    private fun finish(message: String) =
        _state.update { LoginTransferUiState(message = message) }

    private fun fail(message: String) =
        _state.update { LoginTransferUiState(message = message, failed = true) }

    private suspend fun write(target: Uri, text: String) = withContext(ioDispatcher) {
        val stream = context.contentResolver.openOutputStream(target, "wt") ?: error("Can't write that file")
        stream.bufferedWriter().use { it.write(text) }
    }

    private suspend fun read(source: Uri): String? = withContext(ioDispatcher) {
        runCatching { context.contentResolver.openInputStream(source)?.bufferedReader()?.use { it.readText() } }
            .getOrNull()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LoginTransferSettings(viewModel: LoginTransferViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    var askExportPassphrase by rememberSaveable { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
        viewModel::export,
    )
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::import)
    }

    SettingsSubheader(stringResource(R.string.settings_account_logins))
    SettingsNote(
        stringResource(R.string.settings_move_sign_ins_to_another_device_encrypted),
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(
            onClick = { haptic.quickClick(); askExportPassphrase = true },
            enabled = !state.busy,
            modifier = Modifier.weight(1f),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(stringResource(R.string.settings_export_logins), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        OutlinedButton(
            onClick = { haptic.quickClick(); importer.launch(arrayOf("application/json", "text/plain")) },
            enabled = !state.busy,
            modifier = Modifier.weight(1f),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(stringResource(R.string.settings_import_logins), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
    }
    AnimatedContent(targetState = state.busy to state.message, label = "login-transfer-status") { (busy, message) ->
        when {
            busy -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingIndicator(Modifier.size(24.dp))
                Text(stringResource(R.string.settings_working_2), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            message != null -> Text(
                message,
                color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            else -> Unit
        }
    }

    if (askExportPassphrase) {
        PassphraseDialog(
            title = stringResource(R.string.settings_protect_your_logins),
            text = stringResource(R.string.settings_anyone_with_this_file_and_passphrase_can),
            confirmLabel = stringResource(R.string.settings_choose_file),
            confirmRequired = true,
            onDismiss = { askExportPassphrase = false },
            onConfirm = { passphrase ->
                askExportPassphrase = false
                haptic.successPulse()
                viewModel.prepareExport(passphrase)
                exporter.launch("inami-logins.json")
            },
        )
    }

    if (state.pendingImport != null) {
        PassphraseDialog(
            title = stringResource(R.string.settings_unlock_login_file),
            text = stringResource(R.string.settings_enter_the_passphrase_used_when_these),
            confirmLabel = stringResource(R.string.settings_import),
            confirmRequired = false,
            error = if (state.wrongPassphrase) stringResource(R.string.settings_that_passphrase_doesnt_open_this_file) else null,
            busy = state.busy,
            onDismiss = viewModel::cancelImport,
            onConfirm = viewModel::unlockImport,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PassphraseDialog(
    title: String,
    text: String,
    confirmLabel: String,
    confirmRequired: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit,
    error: String? = null,
    busy: Boolean = false,
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val tooShort = passphrase.length < LoginTransferRepository.MIN_PASSPHRASE_LENGTH
    val mismatch = confirmRequired && confirmation != passphrase
    val canConfirm = !busy && passphrase.isNotEmpty() && (!confirmRequired || (!tooShort && !mismatch))
    val submit = { if (canConfirm) onConfirm(passphrase.toCharArray()) }
    val transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation()
    val fieldShape = cardShapes.large

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text)
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text(stringResource(R.string.settings_passphrase)) },
                    singleLine = true,
                    enabled = !busy,
                    isError = error != null,
                    supportingText = when {
                        error != null -> ({ Text(error) })
                        confirmRequired && passphrase.isNotEmpty() && tooShort ->
                            ({ Text(stringResource(R.string.settings_at_least_characters, LoginTransferRepository.MIN_PASSPHRASE_LENGTH)) })
                        else -> null
                    },
                    shape = fieldShape,
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (confirmRequired) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    trailingIcon = {
                        InamiTooltip(if (visible) stringResource(R.string.settings_hide_passphrase) else stringResource(R.string.settings_show_passphrase)) {
                            IconButton(onClick = { visible = !visible }, shapes = IconButtonDefaults.shapes()) {
                                Icon(
                                    if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (visible) stringResource(R.string.settings_hide_passphrase) else stringResource(R.string.settings_show_passphrase),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (confirmRequired) {
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it },
                        label = { Text(stringResource(R.string.settings_repeat_passphrase)) },
                        singleLine = true,
                        isError = confirmation.isNotEmpty() && mismatch,
                        supportingText = if (confirmation.isNotEmpty() && mismatch) ({ Text(stringResource(R.string.settings_passphrases_dont_match)) }) else null,
                        shape = fieldShape,
                        visualTransformation = transformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = canConfirm, shapes = ButtonDefaults.shapes()) {
                if (busy) LoadingIndicator(Modifier.size(20.dp)) else Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
        },
    )
}
