package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController

@Composable
internal fun RecycleBinToggle(viewModel: LibraryDisplaySettingsViewModel = hiltViewModel()) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    var confirmingOff by rememberSaveable { mutableStateOf(false) }
    val enabled = display?.recycleBinEnabled ?: true
    SwitchRow(
        title = "Use the recycling bin",
        subtitle = if (enabled) {
            "Deleted songs wait here first, so you can bring them back."
        } else {
            "Deleted songs are removed from this device straight away."
        },
        checked = enabled,
        enabled = display != null,
        optimistic = false,
        onCheckedChange = { wantOn ->
            if (wantOn) viewModel.update { it.copy(recycleBinEnabled = true) } else confirmingOff = true
        },
    )
    if (confirmingOff) {
        AlertDialog(
            onDismissRequest = { confirmingOff = false },
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete songs for good?") },
            text = {
                Text(
                    "Without the recycling bin, deleting a song removes its file from this device right away. " +
                        "This is permanent and can't be undone. Songs already in the bin stay there until they expire.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.successPulse()
                        confirmingOff = false
                        viewModel.update { it.copy(recycleBinEnabled = false) }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Turn off") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingOff = false }, shapes = ButtonDefaults.shapes()) { Text("Keep it on") }
            },
        )
    }
}

@Composable
internal fun RecyclingBinSettingsBlock(
    onOpenRecyclingBin: () -> Unit,
    viewModel: LibraryDisplaySettingsViewModel = hiltViewModel(),
) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    val retention by viewModel.recycleBinRetentionDays.collectAsStateWithLifecycle()
    SettingsGroupedColumn {
        SettingsSubheader("Recycling bin")
        SettingsNavigationRow(
            icon = Icons.Filled.Delete,
            title = "Open recycling bin",
            subtitle = "Restore or remove deleted songs",
            onClick = onOpenRecyclingBin,
        )
        RecycleBinToggle(viewModel)
        FallbackRowVisibility(display?.recycleBinEnabled ?: true) {
            SettingsSliderRow(
                title = "Keep deleted songs for",
                value = (retention ?: RecycleBinDefaultDays).coerceIn(1, 14).toFloat(),
                valueRange = 1f..14f,
                steps = 12,
                valueLabel = { days -> days.roundToInt().let { if (it == 1) "1 day" else "$it days" } },
                onValueCommit = { viewModel.setRecycleBinRetentionDays(it.roundToInt()) },
                enabled = retention != null,
            )
        }
    }
}

private const val RecycleBinDefaultDays = 3
