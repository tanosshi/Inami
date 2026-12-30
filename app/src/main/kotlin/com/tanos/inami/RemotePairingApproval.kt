package com.tanos.inami

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.auth.RemotePairingPrompt
import com.tanos.inami.remote.android.pairingAccessDescription
import com.tanos.inami.remote.ui.RemotePairingPromptOwner
import com.tanos.inami.remote.ui.RemoteUiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A device asking to connect to this one, over any screen. The Remote settings page shows the request itself. */
@Composable
internal fun RemotePairingApproval(controller: RemoteHostController) {
    val settings by controller.settingsStore.settings.collectAsStateWithLifecycle()
    val pageOpen by RemotePairingPromptOwner.shownOnPage.collectAsStateWithLifecycle()
    val prompt by controller.pendingPairing.collectAsStateWithLifecycle()
    if (!settings.enabled) return
    val request = prompt?.takeIf { pageOpen == 0 }
    if (request != null) key(request.challenge.requestId) { PairingDialog(controller, request) }
    NotificationExplanation(controller, visible = request == null)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PairingDialog(controller: RemoteHostController, request: RemotePairingPrompt) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticController.current
    val name = remember(request) { request.client.name.filterNot(Char::isISOControl) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val deny = { if (!busy) controller.deny(request.challenge.requestId) }
    AlertDialog(
        onDismissRequest = { deny() },
        icon = { Icon(Icons.Rounded.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text(
                "Let “$name” connect?",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${RemoteUiText.platform(request.client.platform.name)} · Asks for ${pairingAccessDescription(request).lowercase()}")
                PairingCode(RemoteUiText.pairingCode(request.challenge.code), Modifier.padding(top = 16.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)) }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    haptic.successPulse()
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            if (!controller.approveRequested(request.challenge.requestId, request.challenge.code)) {
                                error = "This request has expired. Connect again from the other device."
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = "Couldn't save pairing. Please try again."
                        } finally {
                            busy = false
                        }
                    }
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                if (busy) LoadingIndicator(Modifier.size(24.dp)) else Text("Allow")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    haptic.quickClick()
                    deny()
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Deny") }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PairingCode(code: String, modifier: Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(code, style = MaterialTheme.typography.displaySmallEmphasized, maxLines = 1)
            Text("The other device must show this code", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}

/** Asked once, the first time Remote is on without the notification permission. */
@Composable
private fun NotificationExplanation(controller: RemoteHostController, visible: Boolean) {
    val context = LocalContext.current
    var permissionHandled by rememberSaveable { mutableStateOf(false) }
    var explain by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        controller.refreshPairingNotification()
    }
    LaunchedEffect(Unit) {
        // A car has no notification shade to approve from; there the request shows inside Inami.
        if (!permissionHandled && Build.VERSION.SDK_INT >= 33 &&
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionHandled = true
            explain = withContext(Dispatchers.IO) { context.claimFirstExplanation() }
        }
    }
    if (explain && visible) {
        InamiConfirmDialog(
            title = "Show pairing requests?",
            text = "Notifications let you approve nearby devices while Inami is in the background. You can also approve them inside Inami.",
            confirmLabel = "Turn on notifications",
            onConfirm = {
                explain = false
                if (Build.VERSION.SDK_INT >= 33) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = { explain = false },
            icon = Icons.Rounded.NotificationsActive,
            dismissLabel = "Later",
        )
    }
}

private fun Context.claimFirstExplanation(): Boolean {
    val preferences = getSharedPreferences("inami_remote_pairing_ui", Context.MODE_PRIVATE)
    if (preferences.getBoolean("notifications_explained", false)) return false
    return preferences.edit().putBoolean("notifications_explained", true).commit()
}
