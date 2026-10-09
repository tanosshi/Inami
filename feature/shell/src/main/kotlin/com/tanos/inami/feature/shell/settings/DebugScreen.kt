package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.LoginTransferRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Composable
fun DebugRoute(
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: DebugViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmCorruption by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmLoginExport by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val loginExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        uri?.let { target ->
            viewModel.exportLogins { text ->
                context.contentResolver.openOutputStream(target)?.bufferedWriter()?.use { it.write(text) }
            }
        }
    }
    val loginImporter = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { source ->
            val text = context.contentResolver.openInputStream(source)?.bufferedReader()?.use { it.readText() }
            if (text != null) viewModel.importLogins(text)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Destructive test tools",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            "These actions damage Inami's local index for recovery testing. Your actual music " +
                "files are never edited or deleted.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Login session transfer", style = MaterialTheme.typography.titleLarge)
        Text(
            "Exports full YouTube Music, Soulseek, and Last.fm sessions when available.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { confirmLoginExport = true },
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Export all logins")
        }
        OutlinedButton(
            onClick = { loginImporter.launch(arrayOf("application/json", "text/plain")) },
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Import all logins")
        }
        state.loginMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        OutlinedButton(
            onClick = { confirmCorruption = true },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Corrupt half of library")
        }
        Button(
            onClick = { confirmClear = true },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Clear library entirely")
        }
        state.message?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HeadTrackingDebugSection()
    }

    if (confirmLoginExport) {
        AlertDialog(
            onDismissRequest = { confirmLoginExport = false },
            title = { Text("Export full login sessions?") },
            text = {
                Text(
                    "This file contains reusable passwords, cookies, and session keys in plain text. " +
                        "Anyone with the file can access linked accounts. Store it securely and delete it after use.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLoginExport = false
                    loginExporter.launch("inami-login-sessions.json")
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Export", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLoginExport = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    if (confirmCorruption) {
        AlertDialog(
            onDismissRequest = { confirmCorruption = false },
            title = { Text("Corrupt half of the library?") },
            text = {
                Text(
                    "Each selected song receives one random fault: its artwork URI is removed, " +
                        "its extracted cover file is deleted, or its stored song URI is broken.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmCorruption = false
                    viewModel.corruptHalf()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Corrupt") }
            },
            dismissButton = {
                TextButton(onClick = { confirmCorruption = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the entire library?") },
            text = {
                Text("All indexed songs, albums, artists and extracted covers will be removed. Source music files remain untouched.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearLibrary()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Clear library", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
}

data class DebugUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val loginMessage: String? = null,
)

@HiltViewModel
class DebugViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val loginTransferRepository: LoginTransferRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(DebugUiState())
    val state: StateFlow<DebugUiState> = _state.asStateFlow()

    fun exportLogins(write: (String) -> Unit) {
        viewModelScope.launch {
            loginTransferRepository.exportAll()
                .onSuccess {
                    write(it)
                    _state.value = _state.value.copy(loginMessage = "Login sessions exported.")
                }
                .onFailure {
                    _state.value = _state.value.copy(loginMessage = "Export failed: " + (it.userMessage ?: "unknown error"))
                }
        }
    }

    fun importLogins(json: String) {
        viewModelScope.launch {
            loginTransferRepository.importAll(json)
                .onSuccess { result -> _state.value = _state.value.copy(loginMessage = result.message) }
                .onFailure {
                    _state.value = _state.value.copy(loginMessage = "Import failed: " + (it.userMessage ?: "invalid file"))
                }
        }
    }

    fun corruptHalf() = runAction { count ->
        val corrupted = libraryRepository.debugCorruptHalfLibrary()
        count("Corrupted $corrupted indexed song${if (corrupted == 1) "" else "s"}.")
    }

    fun clearLibrary() = runAction { done ->
        libraryRepository.debugClearLibrary()
        done("Library index cleared. Run a scan to rebuild it.")
    }

    private fun runAction(action: suspend ((String) -> Unit) -> Unit) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.value = DebugUiState(busy = true)
            _state.value = runCatching {
                var message = "Done."
                action { message = it }
                DebugUiState(message = message)
            }.getOrElse { error ->
                DebugUiState(message = "Debug action failed: ${error.userMessage ?: "unknown error"}")
            }
        }
    }
}
