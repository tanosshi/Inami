package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController

/**
 * Soulseek is one person's free, donation-run network that only works because people share. Shown while it is
 * enabled, in the words of its own rules page, with the way to share back and to support it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun SoulseekCommunityNotice() {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    Icons.Rounded.VolunteerActivism,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    "Soulseek lives on sharing",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            NOTICE_POINTS.forEach { point ->
                Text(
                    "•  $point",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                NoticeLink("Soulseek rules") {
                    haptic.quickClick()
                    uriHandler.openUri(RULES_URL)
                }
                NoticeLink("Get the Soulseek client") {
                    haptic.quickClick()
                    uriHandler.openUri(CLIENT_URL)
                }
                NoticeLink("Support Soulseek") {
                    haptic.quickClick()
                    uriHandler.openUri(DONATE_URL)
                }
            }
        }
    }
}

/** Asked every time Soulseek is turned on, like the YouTube engine, so its rules are read before it is used. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekEnableDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.VolunteerActivism, contentDescription = null) },
        title = { Text("Enable Soulseek engine?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Soulseek is a free network run by its creators on donations, and it only works because " +
                        "people share. Before turning it on:",
                )
                NOTICE_POINTS.forEach { point -> Text("•  $point") }
                NoticeLink("Read the Soulseek rules") {
                    haptic.quickClick()
                    uriHandler.openUri(RULES_URL)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onConfirm()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("I'll follow them, enable")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NoticeLink(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) {
        Text(label)
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
    }
}

private val NOTICE_POINTS = listOf(
    "Inami can only download. Share a music folder back from the official Soulseek client on a computer, and keep " +
        "it shared, so you give to the network as well as take from it.",
    "Only share and download music you are legally allowed to, as the Soulseek rules ask.",
    "Access to Soulseek is a privilege its team can revoke at any time. Respect uploaders' queues and limits.",
)

private const val RULES_URL = "https://www.slsknet.org/news/node/681"
private const val CLIENT_URL = "https://www.slsknet.org/news/node/1"
private const val DONATE_URL = "http://www.slsknet.org/donate.php"
