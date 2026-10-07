package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.remote.ui.RemoteUiText

@Composable
fun PairingRequestCard(request: RemotePairingRequestUi, onAllow: () -> Unit, onDeny: () -> Unit) {
    val haptic = LocalHapticController.current
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Allow ${request.deviceName} to control this device?", style = MaterialTheme.typography.titleMedium)
            Text(RemoteUiText.platform(request.platform), style = MaterialTheme.typography.bodyMedium)
            Text("Requested access: ${request.access}", style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "Code: ${RemoteUiText.pairingCode(request.code)}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { haptic.quickClick(); onDeny() }, shapes = ButtonDefaults.shapes()) { Text("Deny") }
                Button(onClick = { haptic.successPulse(); onAllow() }, shapes = ButtonDefaults.shapes()) { Text("Allow") }
            }
        }
    }
}
