package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R

/** Says exactly what stops when the listening stats are switched off; shared by Settings and the setup guide. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TelemetryOffDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.QueryStats, contentDescription = null) },
        title = { Text(stringResource(R.string.settings_turn_off_listening_stats), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Text(
                stringResource(R.string.settings_inami_stops_counting_what_you_use_play),
            )
        },
        confirmButton = {
            Button(onClick = { haptic.successPulse(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_turn_off)) }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_keep_on)) }
        },
    )
}
