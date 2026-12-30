package com.tanos.inami.feature.streaming.recognition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController

/** Says what identifying a song sends, and to whom, before the microphone is used for the first time. */
@Composable
fun RecognitionConsentDialog(agreeLabel: String, onAgree: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
        title = { Text("Identify songs with Shazam?", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ConsentPoint(
                    Icons.Rounded.Mic,
                    "Your phone listens",
                    "For up to 12 seconds, only after you tap the microphone. The recording stays on your phone and is never saved.",
                )
                ConsentPoint(
                    Icons.Rounded.CloudUpload,
                    "Shazam gets a fingerprint",
                    "A pattern of the sound that can't be turned back into audio, with the time and its length. " +
                        "Shazam, owned by Apple, also sees your IP address and that Inami asked.",
                )
                ConsentPoint(
                    Icons.Rounded.VolunteerActivism,
                    "Please use it respectfully",
                    "Inami isn't connected to Shazam and uses its service unofficially, so it can stop working. " +
                        "Use it for yourself, not over and over or automatically, and respect the people around you.",
                )
                TextButton(
                    onClick = { haptic.quickClick(); runCatching { uriHandler.openUri(SHAZAM_PRIVACY_URL) } },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Shazam's privacy policy") }
            }
        },
        confirmButton = {
            Button(onClick = { haptic.quickClick(); onAgree() }, shapes = ButtonDefaults.shapes()) { Text(agreeLabel) }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Not now") }
        },
    )
}

@Composable
private fun ConsentPoint(icon: ImageVector, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.onSurface)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private const val SHAZAM_PRIVACY_URL = "https://www.shazam.com/privacy"
