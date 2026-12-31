package com.tanos.inami.provider.soulseek.ui

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController

/** Asked every time Soulseek is turned on, like the YouTube engine, so its rules are read before it is used. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekEnableDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.VolunteerActivism, contentDescription = null) },
        title = { Text("Turn on Soulseek?", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Soulseek is a free network run by its creators on donations, and it only works because " +
                        "people share. Before turning it on:",
                )
                SOULSEEK_RULES.forEach { rule -> Text("•  $rule") }
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        runCatching { uriHandler.openUri(SOULSEEK_RULES_URL) }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Read the Soulseek rules")
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.quickClick()
                    onConfirm()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("I'll follow them")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

internal val SOULSEEK_RULES = listOf(
    "Share back. $SOULSEEK_SHARING_PROMISE Others can download them while Inami is open.",
    "Only share and download music you are legally allowed to.",
    "Access is a privilege the Soulseek team can revoke at any time. Respect uploaders' queues and limits.",
)

internal const val SOULSEEK_RULES_URL = "https://www.slsknet.org/news/node/681"
internal const val SOULSEEK_CLIENT_URL = "https://www.slsknet.org/news/node/1"
internal const val SOULSEEK_DONATE_URL = "http://www.slsknet.org/donate.php"
