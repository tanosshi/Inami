package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.settings.SettingsSearchActionRow
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.ui.ConnectToInamiContent
import com.tanos.inami.remote.ui.ConnectFlowScreen
import com.tanos.inami.remote.ui.PairingWaitingContent
import com.tanos.inami.remote.ui.RemoteConnectFlow
import com.tanos.inami.remote.ui.RemoteUnreachableContent
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSessionManager
import com.tanos.inami.remote.ui.RemoteDeviceDetailHost
import com.tanos.inami.remote.ui.RemoteUiText
import com.tanos.inami.remote.ui.deviceSelectorModel
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The shared Remote settings page on both platforms (FOCUS §125-126, D13): "Control other devices" and "Allow
 * this device to be controlled". A side whose controller is null is not available and says so instead of
 * pretending; platform differences (background availability) come from the controllers' state.
 */
@Composable
fun RemoteSettingsContent(
    client: RemoteClientSettingsController?,
    host: RemoteHostSettingsController?,
    layoutMode: InamiLayoutMode,
    modifier: Modifier = Modifier,
) {
    val now by produceState(Clock.System.now().toEpochMilliseconds()) {
        while (true) {
            delay(CLOCK_TICK_MS)
            value = Clock.System.now().toEpochMilliseconds()
        }
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RemoteGroupTitle("Control other devices")
        if (client == null) NotAvailable() else RemoteClientSection(client, layoutMode)
        RemoteGroupTitle("Allow this device to be controlled")
        if (host == null) NotAvailable() else RemoteHostSection(host, now)
    }
}

// Control other devices.

@Composable
private fun RemoteClientSection(client: RemoteClientSettingsController, layoutMode: InamiLayoutMode) {
    val manager = client.sessionManager
    val session by manager.activeSession.collectAsState()
    val devices by manager.knownDevices.collectAsState()
    val restoreLast by client.restoreLastDevice.collectAsState()
    val reconnect by client.reconnectAutomatically.collectAsState()
    val deviceControls = com.tanos.inami.app.LocalDeviceControls.current
    var detailsFor by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf(false) }
    var initialDevice by remember { mutableStateOf<InamiDevice?>(null) }
    DisposableEffect(client) {
        client.setDiscoveryActive(true)
        onDispose { client.setDiscoveryActive(false) }
    }
    val model = remember(client.thisDeviceName, session, devices) { deviceSelectorModel(client.thisDeviceName, session, devices) }
    fun connect(device: InamiDevice) {
        if (deviceControls != null) { deviceControls.connect(device); return }
        initialDevice = device
        connecting = true
    }
    Text(
        text = "Now controlling: " + (RemoteUiText.targetLabel(session) ?: "this device"),
        style = MaterialTheme.typography.bodyMedium,
    )
    SubsectionTitle("Paired devices")
    if (model.paired.isEmpty()) {
        Hint("No paired devices yet. Connect to a nearby device or enter its address.")
    }
    model.paired.forEach { entry ->
        DeviceRow(
            title = entry.device.displayName,
            description = listOfNotNull(entry.status, "In use".takeIf { entry.active }, "Playing".takeIf { entry.playing })
                .joinToString(" · "),
            primaryLabel = if (entry.active) null else (entry.action ?: "Connect"),
            onPrimary = { connect(entry.device) },
            onDetails = { detailsFor = entry.device.id },
        )
    }
    SubsectionTitle("Nearby")
    if (model.nearby.isEmpty()) {
        Hint("Looking for Inami devices with Remote access turned on…")
    }
    model.nearby.forEach { entry ->
        DeviceRow(
            title = entry.device.displayName,
            description = RemoteUiText.platform(entry.device.platform),
            primaryLabel = entry.action,
            onPrimary = { connect(entry.device) },
            onDetails = null,
        )
    }
    OutlinedButton(onClick = {
        if (deviceControls != null) deviceControls.connect(null)
        else { initialDevice = null; connecting = true }
    }, modifier = Modifier.fillMaxWidth()) {
        Text("Connect to another device")
    }
    SwitchRow(
        title = "Reconnect when Inami starts",
        subtitle = "Open the last controlled device again when you start Inami.",
        checked = restoreLast,
        onCheckedChange = { client.setRestoreLastDevice(it) },
    )
    SwitchRow(
        title = "Reconnect automatically",
        subtitle = "Keep trying in the background when the connection to a device drops.",
        checked = reconnect,
        onCheckedChange = { client.setReconnectAutomatically(it) },
    )
    client.playHere?.let { PlayHereSettingsSection(it) }

    detailsFor?.let { id ->
        RemoteDeviceDetailHost(sessionManager = manager, deviceId = id, layoutMode = layoutMode, onDismiss = { detailsFor = null })
    }
    if (connecting) {
        Dialog(onDismissRequest = { connecting = false }) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                SettingsConnectionFlow(
                    sessionManager = manager,
                    initialDevice = initialDevice,
                    onDone = { connecting = false },
                    modifier = Modifier
                        .widthIn(min = 320.dp, max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                )
            }
        }
    }
}

// The flow is created before starting the request, so even an immediate connection or failure
// belongs to the selected device. It also owns the manual form and its pairing/offline states.
@Composable
fun SettingsConnectionFlow(
    sessionManager: InamiSessionManager,
    initialDevice: InamiDevice?,
    onDone: () -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val flow = remember(sessionManager, scope) { RemoteConnectFlow(sessionManager, scope) }
    val screen by flow.screen.collectAsState()
    val devices by sessionManager.knownDevices.collectAsState()
    val retryEnabled by sessionManager.reconnectAutomatically.collectAsState()
    LaunchedEffect(flow, initialDevice) { initialDevice?.let(flow::connect) }
    LaunchedEffect(screen) { if (screen == ConnectFlowScreen.Done) onDone() }
    when (val current = screen) {
        is ConnectFlowScreen.Waiting -> PairingWaitingContent(
            deviceName = current.deviceName, code = current.code,
            onCancel = flow::cancel, modifier = modifier,
        )
        is ConnectFlowScreen.Unreachable -> RemoteUnreachableContent(
            deviceName = current.deviceName, reconnecting = current.reconnecting,
            hostStopped = current.hostStopped, retryEnabled = retryEnabled,
            onBrowseCached = onDone, onUseThisDevice = flow::cancel, modifier = modifier,
        )
        is ConnectFlowScreen.Form -> ConnectToInamiContent(
            nearby = devices.filter { it.status == InamiDeviceStatus.AVAILABLE },
            onConnectDevice = { flow.connect(it) }, onConnectTarget = { flow.connect(it) },
            failure = current.failure, modifier = modifier,
        )
        ConnectFlowScreen.Done -> Unit
    }
}
// Allow this device to be controlled.

@Composable
private fun RemoteHostSection(host: RemoteHostSettingsController, nowEpochMs: Long) {
    val state by host.state.collectAsState()
    val settings = state.settings
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<HostDialog?>(null) }
    fun perform(failureText: String, action: suspend () -> Unit) {
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failureText
            }
        }
    }
    // Always edit the newest stored settings, not the ones this composition started with.
    fun update(transform: (RemoteSettings) -> RemoteSettings) =
        perform("Couldn't save that change. Try again") { host.updateSettings(transform(host.state.value.settings)) }
    // While this page is open it shows pairing requests, and the app-wide dialog stays hidden (I12).
    DisposableEffect(host) {
        val release = com.tanos.inami.remote.ui.RemotePairingPromptOwner.claim()
        onDispose { release() }
    }

    SwitchRow(
        title = "Remote access",
        subtitle = "Allow other Inami devices on this local network to control this device.",
        checked = settings.enabled,
        onCheckedChange = { enabled -> update { it.copy(enabled = enabled) } },
    )
    state.pendingPairing?.let { request ->
        PairingRequestCard(
            request = request,
            onAllow = { perform("Couldn't allow this device. Try again") { check(host.approvePairing(request.requestId)) } },
            onDeny = { perform("Couldn't deny this request. Try again") { host.denyPairing(request.requestId) } },
        )
    }

    SubsectionTitle("This device")
    SettingsSearchActionRow(
        title = "Device name",
        description = settings.deviceName,
        actionLabel = "Rename",
        onClick = { dialog = HostDialog.DeviceName },
    )
    Text(
        text = when {
            !settings.enabled -> "Remote access is off"
            state.running -> RemoteSettingsText.addresses(state.addresses, state.port) ?: "Starting…"
            // A failed start is its own state, never mistaken for being in the background (I11).
            state.error != null -> "Not running"
            state.supportsBackgroundAvailability -> "Not running while Inami is in the background"
            else -> "Starting…"
        },
        style = MaterialTheme.typography.bodyMedium,
    )
    if (settings.enabled && state.running) {
        Text(RemoteSettingsText.connectedDevices(state.connectedDevices), style = MaterialTheme.typography.bodyMedium)
    }
    state.error?.let { ErrorText(it) }
    state.discoveryError?.let { Hint(it) }

    SubsectionTitle("Sharing")
    val sharing = settings.sharing
    SwitchRow("Playback control", "Let allowed devices play, pause, skip and change the queue here.", sharing.allowPlaybackControl, { on ->
        update { it.copy(sharing = it.sharing.copy(allowPlaybackControl = on)) }
    })
    SwitchRow("Send metadata", "Share song details such as album, genre and year.", sharing.sendMetadata, { on ->
        update { it.copy(sharing = it.sharing.copy(sendMetadata = on)) }
    })
    SwitchRow("Lookup details", "Let other devices find these songs in their own library or online.", sharing.allowLookupIdentity, { on ->
        update { it.copy(sharing = it.sharing.copy(allowLookupIdentity = on)) }
    })
    SwitchRow("Send artwork", "Share album and artist artwork.", sharing.sendArtwork, { on ->
        update { it.copy(sharing = it.sharing.copy(sendArtwork = on)) }
    })
    if (sharing.sendArtwork) {
        SwitchRow("Full-size artwork", "Off sends large artwork at a medium size, which uses less data.", sharing.fullSizeArtwork, { on ->
            update { it.copy(sharing = it.sharing.copy(fullSizeArtwork = on)) }
        })
    }
    SwitchRow("Send lyrics", "Share lyrics saved on this device.", sharing.sendLyrics, { on ->
        update { it.copy(sharing = it.sharing.copy(sendLyrics = on)) }
    })
    SwitchRow("Send listening history", "Share recently played songs.", sharing.sendListeningHistory, { on ->
        update { it.copy(sharing = it.sharing.copy(sendListeningHistory = on)) }
    })
    SwitchRow("Send play statistics", "Share play counts and most played songs.", sharing.sendPlayStatistics, { on ->
        update { it.copy(sharing = it.sharing.copy(sendPlayStatistics = on)) }
    })
    SwitchRow("Full library access", "Let allowed devices browse your whole library.", sharing.fullLibraryAccess, { on ->
        update { it.copy(sharing = it.sharing.copy(fullLibraryAccess = on)) }
    })
    SwitchRow("Playlist access", "Let allowed devices see and edit playlists.", sharing.playlistAccess, { on ->
        update { it.copy(sharing = it.sharing.copy(playlistAccess = on)) }
    })

    SubsectionTitle("Audio")
    val audio = sharing.audio
    SwitchRow("Allow streaming", "Let allowed devices play songs from this device on their own speakers.", audio.allowStreaming, { on ->
        update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(allowStreaming = on))) }
    })
    SwitchRow("Allow saving", "Let allowed devices save copies of songs from this device.", audio.allowFullFileDownloads, { on ->
        update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(allowFullFileDownloads = on))) }
    })
    SettingsSearchActionRow(
        title = "Simultaneous transfers",
        description = RemoteSettingsText.transfers(audio.maximumSimultaneousTransfers),
        actionLabel = "Change",
        onClick = { dialog = HostDialog.Transfers },
    )

    SubsectionTitle("Security")
    SwitchRow(
        title = "Require approval for new devices",
        subtitle = "Every new device must be allowed here, with the same code shown on both devices.",
        checked = settings.requirePairingApproval,
        onCheckedChange = { on ->
            if (on) update { it.copy(requirePairingApproval = true) } else dialog = HostDialog.StopApproval
        },
    )
    SubsectionTitle("Paired devices")
    if (state.pairedDevices.isEmpty()) Hint("No devices can control this one yet.")
    state.pairedDevices.forEach { device ->
        PairedDeviceRow(
            device = device,
            nowEpochMs = nowEpochMs,
            onRename = { dialog = HostDialog.Rename(device) },
            onChangeAccess = { dialog = HostDialog.Access(device) },
            onRevoke = { dialog = HostDialog.Revoke(device) },
            onForget = { dialog = HostDialog.Forget(device) },
        )
    }

    SubsectionTitle("Advanced")
    SwitchRow(
        title = "Show on the local network",
        subtitle = "Let nearby Inami devices find this one while Remote access is on.",
        checked = settings.discoveryEnabled,
        onCheckedChange = { on -> update { it.copy(discoveryEnabled = on) } },
    )
    SettingsSearchActionRow(
        title = "Port",
        description = settings.port.toString(),
        actionLabel = "Change",
        onClick = { dialog = HostDialog.Port },
    )
    SwitchRow(
        title = "Start automatically",
        subtitle = "Turn Remote access on when Inami starts.",
        checked = settings.startAutomatically,
        onCheckedChange = { on -> update { it.copy(startAutomatically = on) } },
    )
    if (state.supportsBackgroundAvailability) {
        SwitchRow(
            title = "Keep available in background",
            subtitle = "Stay reachable while Inami is in the background. Uses more battery.",
            checked = settings.keepAvailableInBackground,
            onCheckedChange = { on -> update { it.copy(keepAvailableInBackground = on) } },
        )
    } else {
        Text(RemoteSettingsText.AVAILABLE_WHILE_OPEN, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    error?.let { ErrorText(it) }

    when (val open = dialog) {
        null -> Unit
        HostDialog.DeviceName -> TextEntryDialog(
            title = "Device name",
            initial = settings.deviceName,
            validate = { RemoteSettingsText.deviceNameError(it) },
            onConfirm = { name ->
                dialog = null
                update { it.copy(deviceName = name.trim()) }
            },
            onDismiss = { dialog = null },
        )
        HostDialog.Port -> TextEntryDialog(
            title = "Port",
            initial = settings.port.toString(),
            numeric = true,
            validate = { if (RemoteSettingsText.parsePort(it) == null) "Enter a port between 1 and 65535" else null },
            onConfirm = { text ->
                dialog = null
                val port = RemoteSettingsText.parsePort(text)
                if (port != null) update { it.copy(port = port) }
            },
            onDismiss = { dialog = null },
        )
        is HostDialog.Rename -> TextEntryDialog(
            title = "Rename device",
            initial = open.device.name,
            validate = { RemoteSettingsText.deviceNameError(it) },
            onConfirm = { name ->
                dialog = null
                perform("Couldn't rename this device. Try again") { host.rename(open.device.id, name.trim()) }
            },
            onDismiss = { dialog = null },
        )
        is HostDialog.Access -> AccessDialog(
            device = open.device,
            onConfirm = { level, permissions ->
                dialog = null
                perform("Couldn't change access. Try again") { host.changeAccess(open.device.id, level, permissions) }
            },
            onDismiss = { dialog = null },
        )
        is HostDialog.Revoke -> ConfirmDialog(
            title = "Revoke ${open.device.name}?",
            text = "${open.device.name} can no longer control this device. It stays in this list as revoked " +
                "until you forget it, and it must pair again to reconnect.",
            confirmLabel = "Revoke",
            onConfirm = {
                dialog = null
                perform("Couldn't revoke this device. Try again") { host.revoke(open.device.id) }
            },
            onDismiss = { dialog = null },
        )
        is HostDialog.Forget -> ConfirmDialog(
            title = "Forget ${open.device.name}?",
            text = "${open.device.name} is removed from this list and can no longer connect. " +
                "To control this device again it must pair from the start.",
            confirmLabel = "Forget",
            onConfirm = {
                dialog = null
                perform("Couldn't forget this device. Try again") { host.forget(open.device.id) }
            },
            onDismiss = { dialog = null },
        )
        HostDialog.StopApproval -> ConfirmDialog(
            title = "Stop asking before pairing?",
            text = "Any Inami device on this network can then pair without your approval. It gets playback, " +
                "library and playlist access; anything more still has to be allowed here. Only do this on a " +
                "network you trust.",
            confirmLabel = "Stop asking",
            onConfirm = {
                dialog = null
                update { it.copy(requirePairingApproval = false) }
            },
            onDismiss = { dialog = null },
        )
        HostDialog.Transfers -> ChoiceDialog(
            title = "Simultaneous transfers",
            options = RemoteSettingsText.TRANSFER_CHOICES,
            selected = settings.sharing.audio.maximumSimultaneousTransfers,
            label = RemoteSettingsText::transfers,
            onChoose = { count ->
                dialog = null
                update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(maximumSimultaneousTransfers = count))) }
            },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
internal fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onChoose(option) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = option == selected, onClick = { onChoose(option) })
                        Text(label(option), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private sealed interface HostDialog {
    data object DeviceName : HostDialog

    data object Port : HostDialog

    data class Rename(val device: RemotePairedDeviceUi) : HostDialog

    data class Access(val device: RemotePairedDeviceUi) : HostDialog

    data class Revoke(val device: RemotePairedDeviceUi) : HostDialog

    data class Forget(val device: RemotePairedDeviceUi) : HostDialog

    data object StopApproval : HostDialog

    data object Transfers : HostDialog
}

@Composable
internal fun PairingRequestCard(request: RemotePairingRequestUi, onAllow: () -> Unit, onDeny: () -> Unit) {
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
                OutlinedButton(onClick = { haptic.quickClick(); onDeny() }) { Text("Deny") }
                Button(onClick = { haptic.successPulse(); onAllow() }) { Text("Allow") }
            }
        }
    }
}

@Composable
private fun PairedDeviceRow(
    device: RemotePairedDeviceUi,
    nowEpochMs: Long,
    onRename: () -> Unit,
    onChangeAccess: () -> Unit,
    onRevoke: () -> Unit,
    onForget: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(device.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                RemoteSettingsText.pairedDeviceSummary(device, nowEpochMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Actions for ${device.name}")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                if (!device.revoked) {
                    DropdownMenuItem(text = { Text("Change access") }, onClick = { menu = false; onChangeAccess() })
                    DropdownMenuItem(text = { Text("Revoke") }, onClick = { menu = false; onRevoke() })
                }
                DropdownMenuItem(text = { Text("Forget") }, onClick = { menu = false; onForget() })
            }
        }
    }
}

@Composable
private fun AccessDialog(
    device: RemotePairedDeviceUi,
    onConfirm: (RemoteAccessLevel, Set<RemotePermission>) -> Unit,
    onDismiss: () -> Unit,
) {
    var level by remember { mutableStateOf(device.accessLevel) }
    var custom by remember { mutableStateOf(device.permissions intersect RemoteSettingsText.CUSTOM_PERMISSIONS.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Access for ${device.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RemoteAccessLevel.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = level == option, role = Role.RadioButton, onClick = { level = option }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = level == option, onClick = null)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(RemoteSettingsText.accessLevel(option), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                RemoteSettingsText.accessLevelDescription(option),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (level == RemoteAccessLevel.CUSTOM) {
                    RemoteSettingsText.CUSTOM_PERMISSIONS.forEach { permission ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = permission in custom,
                                onCheckedChange = { on -> custom = if (on) custom + permission else custom - permission },
                            )
                            Text(RemoteSettingsText.permission(permission))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(level, if (level == RemoteAccessLevel.CUSTOM) custom else emptySet()) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun TextEntryDialog(
    title: String,
    initial: String,
    validate: (String) -> String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    numeric: Boolean = false,
) {
    var text by remember { mutableStateOf(initial) }
    val problem = validate(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = if (numeric) it.filter { char -> char in '0'..'9' }.take(5) else it },
                singleLine = true,
                isError = problem != null,
                supportingText = { problem?.let { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = problem == null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// Shared bits.

@Composable
private fun DeviceRow(
    title: String,
    description: String,
    primaryLabel: String?,
    onPrimary: () -> Unit,
    onDetails: (() -> Unit)?,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (primaryLabel != null) OutlinedButton(onClick = onPrimary) { Text(primaryLabel) }
        if (onDetails != null) TextButton(onClick = onDetails) { Text("Details") }
    }
}

@Composable
private fun RemoteGroupTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun SubsectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun NotAvailable() = Hint(RemoteSettingsText.NOT_AVAILABLE)

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ErrorText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

private const val CLOCK_TICK_MS = 30_000L
