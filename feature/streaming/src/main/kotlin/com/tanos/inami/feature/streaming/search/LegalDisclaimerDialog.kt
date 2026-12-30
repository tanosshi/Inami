package com.tanos.inami.feature.streaming.search

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.runtime.Composable
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun LegalDisclaimerDialog(
    onAccept: () -> Unit,
) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = { /* must explicitly accept; not dismissible */ },
        icon = { Icon(Icons.Filled.Gavel, contentDescription = null) },
        title = { Text("Before you search", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Text(
                "Inami does not host, bundle, or distribute any audio. It is a generic extractor " +
                    "front-end. You are responsible for ensuring that what you search, stream, and " +
                    "download is legal in your jurisdiction. Extractor binaries are fetched and " +
                    "updated from their upstream maintainers.",
            )
        },
        confirmButton = {
            Button(onClick = { haptic.quickClick(); onAccept() }, shapes = ButtonDefaults.shapes()) { Text("I understand") }
        },
    )
}
