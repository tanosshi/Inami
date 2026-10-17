package com.tanos.inami.remote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSessionManager
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.session.RemoteTargetValidation
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * "Connect to Inami" (FOCUS §127): nearby devices plus manual Host/IP and Port. Only a validated
 * host and port leave this screen; there is no address or link entry.
 */
@Composable
fun ConnectToInamiContent(
    nearby: List<InamiDevice>,
    onConnectDevice: (InamiDevice) -> Unit,
    onConnectTarget: (RemoteTarget) -> Unit,
    modifier: Modifier = Modifier,
    failure: String? = null,
    defaultPort: Int = RemoteSettings.DEFAULT_REMOTE_PORT,
) {
    val haptic = LocalHapticController.current
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf(defaultPort.toString()) }
    var inputError by rememberSaveable { mutableStateOf<String?>(null) }
    fun submit() {
        when (val result = validateManualTarget(host, port)) {
            is RemoteTargetValidation.Valid -> {
                inputError = null
                haptic.quickClick()
                onConnectTarget(result.target)
            }
            is RemoteTargetValidation.Invalid -> inputError = RemoteErrorMessages.forTarget(result.error)
        }
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Connect to Inami", style = MaterialTheme.typography.titleLarge)
        if (failure != null) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    text = failure,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        Text("Nearby devices", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (nearby.isEmpty()) {
            Text(
                text = "No Inami devices found nearby. Turn on Remote access on the other device, or enter its address below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            nearby.forEach { device ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(platformIcon(device.platform), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(device.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            RemoteUiText.platform(device.platform),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(onClick = {
                        haptic.quickClick()
                        onConnectDevice(device)
                    },
                        shapes = ButtonDefaults.shapes(),) { Text("Connect") }
                }
            }
        }
        Text("Manual", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            OutlinedTextField(
                value = host,
                onValueChange = {
                    host = it
                    inputError = null
                },
                label = { Text("Host / IP") },
                singleLine = true,
                isError = inputError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = port,
                onValueChange = { value ->
                    port = value.filter { it in '0'..'9' }.take(5)
                    inputError = null
                },
                label = { Text("Port") },
                singleLine = true,
                isError = inputError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                modifier = Modifier.width(112.dp),
            )
        }
        inputError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { submit() }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Connect") }
    }
}

/**
 * Pairing or connecting in progress (FOCUS §59): `Waiting for Galaxy S24+…` and the code both
 * devices show. Cancelling returns to this device.
 */
@Composable
fun PairingWaitingContent(
    deviceName: String,
    code: String?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LoadingIndicator(modifier = Modifier.size(32.dp))
        Text(
            text = if (code != null) "Waiting for $deviceName…" else "Connecting to $deviceName…",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (code != null) {
            Text(
                text = RemoteUiText.pairingCode(code),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 4.sp,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Check that $deviceName shows the same code, then allow this device there.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        OutlinedButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
    }
}

/**
 * The chosen device can't be reached right now (FOCUS §28, §132). Inami keeps retrying in the
 * background; the user may browse the cached library meanwhile or go back to this device.
 */
@Composable
fun RemoteUnreachableContent(
    deviceName: String,
    reconnecting: Boolean,
    onBrowseCached: () -> Unit,
    onUseThisDevice: () -> Unit,
    modifier: Modifier = Modifier,
    retryEnabled: Boolean = true,
    hostStopped: Boolean = false,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (reconnecting) LoadingIndicator(modifier = Modifier.size(32.dp))
        Text(
            text = when {
                reconnecting -> "Reconnecting to $deviceName…"
                hostStopped -> "Remote access is turned off on $deviceName"
                else -> "$deviceName is offline"
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = if (retryEnabled) "Inami keeps trying in the background. Meanwhile you can browse the library saved from $deviceName."
                else "Automatic reconnect is off. You can browse the library saved from $deviceName or connect again when it is available.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onBrowseCached, shapes = ButtonDefaults.shapes()) { Text("Browse cached library") }
        OutlinedButton(onClick = onUseThisDevice, shapes = ButtonDefaults.shapes()) { Text("Use this device") }
    }
}

/**
 * The whole connection flow bound to the session manager: choose or enter a device, then pair in the
 * same flow when the host asks for it (FOCUS §127). It follows the attempt the user starts here, or
 * one already running (started from the device selector), and only that attempt can finish it:
 * [onDone] runs when that device is connected or the user chooses to browse its cached library.
 * All connection work stays in [InamiSessionManager].
 */
@Composable
fun ConnectToInamiHost(
    sessionManager: InamiSessionManager,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    defaultPort: Int = RemoteSettings.DEFAULT_REMOTE_PORT,
) {
    val devices by sessionManager.knownDevices.collectAsStateWithLifecycle()
    val retryEnabled by sessionManager.reconnectAutomatically.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val flow = remember(sessionManager, scope) { RemoteConnectFlow(sessionManager, scope) }
    val screen by flow.screen.collectAsStateWithLifecycle()
    LaunchedEffect(screen) {
        if (screen == ConnectFlowScreen.Done) onDone()
    }
    when (val current = screen) {
        is ConnectFlowScreen.Waiting -> PairingWaitingContent(
            deviceName = current.deviceName,
            code = current.code,
            onCancel = { flow.cancel() },
            modifier = modifier,
        )
        is ConnectFlowScreen.Unreachable -> RemoteUnreachableContent(
            deviceName = current.deviceName,
            reconnecting = current.reconnecting,
            hostStopped = current.hostStopped,
            retryEnabled = retryEnabled,
            onBrowseCached = onDone,
            onUseThisDevice = { flow.cancel() },
            modifier = modifier,
        )
        is ConnectFlowScreen.Form -> ConnectToInamiContent(
            nearby = devices.filter { it.status == InamiDeviceStatus.AVAILABLE },
            onConnectDevice = { device -> flow.connect(device) },
            onConnectTarget = { target -> flow.connect(target) },
            failure = current.failure,
            defaultPort = defaultPort,
            modifier = modifier,
        )
        // The caller closes the flow; nothing more to show here.
        ConnectFlowScreen.Done -> Unit
    }
}
