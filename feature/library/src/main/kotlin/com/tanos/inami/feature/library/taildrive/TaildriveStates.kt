package com.tanos.inami.feature.library.taildrive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LockPerson
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDecorativeShape
import com.tanos.inami.model.TaildrivePath

private data class PanelAction(val label: String, val primary: Boolean = false, val run: () -> Unit)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TaildriveStatePanel(
    icon: ImageVector,
    title: String,
    body: String,
    actions: List<PanelAction>,
    error: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val container: Color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val content: Color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 440.dp)
                .semantics(mergeDescendants = true) {
                    liveRegion = if (error) LiveRegionMode.Assertive else LiveRegionMode.Polite
                },
        ) {
            Box(
                modifier = Modifier.size(96.dp).background(container, InamiDecorativeShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(40.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    actions.forEach { action ->
                        val onClick = {
                            haptic.quickClick()
                            action.run()
                        }
                        if (action.primary) {
                            Button(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(action.label) }
                        } else {
                            FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(action.label) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TaildriveFailureState(
    content: TaildriveContent.Failed,
    atTop: Boolean,
    onRetry: () -> Unit,
    onGoToTop: () -> Unit,
    onEnterAddress: () -> Unit,
    onCopyPolicy: () -> Unit,
) {
    val context = LocalContext.current
    val tailscale = remember { context.packageManager.getLaunchIntentForPackage(TAILSCALE_PACKAGE) }
    val unreachable = content.failure == TaildriveFailure.UNREACHABLE || content.failure == TaildriveFailure.TIMEOUT
    val policyProblem = content.failure == TaildriveFailure.DEVICE_OFFLINE || content.failure == TaildriveFailure.ACCESS_DENIED
    val actions = buildList {
        add(PanelAction("Try again", primary = true, run = onRetry))
        if (unreachable && tailscale != null) add(PanelAction("Open Tailscale") { openTailscale(context, tailscale) })
        if (policyProblem) add(PanelAction("Copy policy example", run = onCopyPolicy))
        if (content.failure == TaildriveFailure.NOT_FOUND || policyProblem) add(PanelAction("Enter address", run = onEnterAddress))
        if (!atTop) add(PanelAction("Go to top", run = onGoToTop))
    }
    TaildriveStatePanel(
        icon = when {
            unreachable -> Icons.Rounded.CloudOff
            policyProblem -> Icons.Rounded.LockPerson
            else -> Icons.Rounded.FolderOpen
        },
        title = when (content.failure) {
            TaildriveFailure.UNREACHABLE, TaildriveFailure.TIMEOUT -> "Taildrive isn't reachable"
            TaildriveFailure.DEVICE_OFFLINE -> "That device didn't answer"
            TaildriveFailure.ACCESS_DENIED -> "No access to this share"
            TaildriveFailure.NOT_FOUND -> "Folder not found"
            TaildriveFailure.OFFLINE_MODE -> "Offline mode is on"
            else -> "Couldn't open this folder"
        },
        body = content.message,
        actions = actions,
        error = true,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun TaildriveEmptyState(
    path: TaildrivePath,
    onEnterAddress: () -> Unit,
    onCopyPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enter = PanelAction("Enter address", primary = true, run = onEnterAddress)
    val copy = PanelAction("Copy policy example", run = onCopyPolicy)
    when (path.depth) {
        0, 1 -> TaildriveStatePanel(
            icon = Icons.Rounded.LockPerson,
            title = if (path.depth == 0) "No Taildrive shares" else "No shared devices visible",
            body = "Taildrive only lists devices this phone may open, and never lists this phone's own shares. " +
                "Give this phone drive:access and add a tailscale.com/cap/drive grant for the sharing device in " +
                "your tailnet policy, or enter a share's address directly.",
            actions = listOf(enter, copy),
            error = false,
            modifier = modifier,
        )
        TaildrivePath.MACHINE_DEPTH -> TaildriveStatePanel(
            icon = Icons.Rounded.FolderOff,
            title = "Nothing shared from ${path.name}",
            body = "Share a music folder on that device with “tailscale drive share music <folder>”, " +
                "or enter the share's address.",
            actions = listOf(enter),
            error = false,
            modifier = modifier,
        )
        else -> TaildriveStatePanel(
            icon = Icons.Rounded.MusicOff,
            title = "No music here",
            body = "This folder has no songs or folders Inami can play.",
            actions = emptyList(),
            error = false,
            modifier = modifier,
        )
    }
}

@Composable
internal fun TaildriveAddressDialog(
    current: TaildrivePath?,
    onOpen: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val initial = current?.takeIf { it.depth > 0 }?.let { if (it.isInsideShare) it.key else it.key + "/" }.orEmpty()
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val submit = {
        haptic.quickClick()
        if (onOpen(input.text)) onDismiss() else invalid = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
        title = { Text("Go to address", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Type tailnet/device/share, using the device's Tailscale name, or paste a " +
                        "http://100.100.100.100:8080 address.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        invalid = false
                    },
                    placeholder = { Text("example.ts.net/my-pc/music") },
                    singleLine = true,
                    isError = invalid,
                    supportingText = if (invalid) {
                        { Text("Enter at least the tailnet, for example example.ts.net/my-pc/music.") }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = submit, enabled = input.text.isNotBlank(), shapes = ButtonDefaults.shapes()) { Text("Open") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

internal fun copyTaildrivePolicy(context: Context) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Taildrive policy", TAILDRIVE_POLICY_EXAMPLE))
}

private fun openTailscale(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
}

private const val TAILSCALE_PACKAGE = "com.tailscale.ipn"

private val TAILDRIVE_POLICY_EXAMPLE = """
"nodeAttrs": [
  {
    "target": ["autogroup:member"],
    "attr": ["drive:share", "drive:access"]
  }
],
"grants": [
  {
    "src": ["autogroup:member"],
    "dst": ["*"],
    "app": {
      "tailscale.com/cap/drive": [{ "shares": ["*"], "access": "ro" }]
    }
  }
]
""".trimIndent()
