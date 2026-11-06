package com.tanos.inami.remote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.runtime.key
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Connect to Inami", style = MaterialTheme.typography.headlineSmallEmphasized)
        Text(
            "Pick a device on your Wi-Fi, or type the address it shows under Remote › Share this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (failure != null) {
            Surface(shape = MaterialTheme.shapes.large, color = colors.errorContainer, modifier = Modifier.padding(top = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = colors.onErrorContainer)
                    Text(failure, style = MaterialTheme.typography.bodyMedium, color = colors.onErrorContainer)
                }
            }
        }
        SegmentedListHeader("Nearby")
        if (nearby.isEmpty()) {
            SegmentedListItem(index = 0, count = 1) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(40.dp)) }
                Column(Modifier.weight(1f)) {
                    Text("Looking for devices…", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Turn on sharing on the other device, or enter its address below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        } else {
            nearby.forEachIndexed { index, device ->
                key(device.id) {
                    SegmentedListItem(
                        index = index,
                        count = nearby.size,
                        onClick = { haptic.quickClick(); onConnectDevice(device) },
                        contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                    ) {
                        DeviceTile(platformIcon(device.platform), active = false)
                        Column(Modifier.weight(1f)) {
                            Text(device.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(RemoteUiText.platform(device.platform), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { haptic.quickClick(); onConnectDevice(device) }, shapes = ButtonDefaults.shapes()) {
                            Text("Connect")
                        }
                    }
                }
            }
        }
        SegmentedListHeader("By address")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            OutlinedTextField(
                value = host,
                onValueChange = {
                    host = it.trim()
                    inputError = null
                },
                label = { Text("IP address") },
                placeholder = { Text("192.168.1.20") },
                singleLine = true,
                isError = inputError != null,
                shape = MaterialTheme.shapes.large,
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
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (host.isNotBlank()) submit() }),
                modifier = Modifier.width(104.dp),
            )
        }
        inputError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error, modifier = Modifier.padding(start = 8.dp, top = 4.dp)) }
        Button(
            onClick = { submit() },
            enabled = host.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            shapes = ButtonDefaults.shapes(),
        ) { Text("Connect") }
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
                style = MaterialTheme.typography.displaySmallEmphasized,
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
