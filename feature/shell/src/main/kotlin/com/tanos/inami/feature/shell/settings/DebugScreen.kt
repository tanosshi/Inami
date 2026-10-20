package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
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
)

@HiltViewModel
class DebugViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(DebugUiState())
    val state: StateFlow<DebugUiState> = _state.asStateFlow()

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
