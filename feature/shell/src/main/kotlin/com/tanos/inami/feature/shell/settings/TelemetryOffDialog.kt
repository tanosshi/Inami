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
import com.tanos.inami.designsystem.LocalHapticController

/** Says exactly what stops when local telemetry is switched off; shared by Settings and the setup guide. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TelemetryOffDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.QueryStats, contentDescription = null) },
        title = { Text("Turn off local statistics?") },
        text = {
            Text(
                "Inami stops recording usage stats. Play counts, history and recommendations keep working. " +
                    "Recorded data stays until you erase it in View telemetry.",
            )
        },
        confirmButton = {
            TextButton(onClick = { haptic.successPulse(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text("Turn off") }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Keep on") }
        },
    )
}
