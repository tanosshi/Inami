package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** Says exactly what stops when local telemetry is switched off; shared by Settings and the setup guide. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TelemetryOffDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.QueryStats, contentDescription = null) },
        title = { Text("Turn off local statistics?") },
        text = {
            Text(
                "Inami stops recording the statistics in Diagnostics › View telemetry: favourite listening hours, " +
                    "most opened pages and settings, and how often each source finds something. Play counts, " +
                    "history and recommendations keep working. What was already recorded stays until you erase it " +
                    "on that screen. None of it ever leaves your phone.",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text("Turn off") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Keep on") }
        },
    )
}
