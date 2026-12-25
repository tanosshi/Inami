package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsExplainer
import com.tanos.inami.feature.shell.settings.SettingsItemRole
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.settingsRole
import com.tanos.inami.model.RemoteSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** "Share this device": the LAN host, who may connect, and what they may see and do. */
@Composable
internal fun RemoteHostPane(host: RemoteHostSettingsController) {
    val state by host.state.collectAsStateWithLifecycle()
    val settings = state.settings
    val nowEpochMs = rememberMinuteClock()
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
    // While this pane is open it shows pairing requests itself, and the app-wide dialog stays hidden (I12).
    DisposableEffect(host) {
        val release = com.tanos.inami.remote.ui.RemotePairingPromptOwner.claim()
        onDispose { release() }
    }

    SwitchRow(
        title = "Remote access",
        subtitle = if (settings.enabled) "Other Inami devices on this Wi-Fi can find and connect to this one" else "Off",
        checked = settings.enabled,
        onCheckedChange = { enabled -> update { it.copy(enabled = enabled) } },
        icon = Icons.Filled.WifiTethering,
    )
    if (!settings.enabled) {
        SettingsExplainer(
            "Turn this on to play, browse and control this device's music from your other Inami devices. " +
                "Only devices you approve can connect, and only on your own network.",
        )
    }
    AnimatedVisibility(visible = state.pendingPairing != null, modifier = Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        state.pendingPairing?.let { request ->
            PairingRequestCard(
                request = request,
                onAllow = { perform("Couldn't allow this device. Try again") { check(host.approvePairing(request.requestId)) } },
                onDeny = { perform("Couldn't deny this request. Try again") { host.denyPairing(request.requestId) } },
            )
        }
    }
    if (settings.enabled) HostAddressCard(state)
    error?.let { SettingsNote(it, color = MaterialTheme.colorScheme.error) }

    SettingsSubheader("This device")
    RemoteValueRow(
        title = "Device name",
        value = settings.deviceName,
        icon = Icons.Filled.Badge,
        onClick = { dialog = HostDialog.DeviceName },
    )
    SwitchRow(
        title = "Require approval for new devices",
        subtitle = "Confirm a matching code on both devices",
        checked = settings.requirePairingApproval,
        onCheckedChange = { on ->
            if (on) update { it.copy(requirePairingApproval = true) } else dialog = HostDialog.StopApproval
        },
        optimistic = false,
        icon = Icons.Filled.VerifiedUser,
    )

    SettingsSubheader("Paired devices")
    if (state.pairedDevices.isEmpty()) {
        SettingsNote("No devices can control this one yet. Pair from the other device's Remote settings.")
    }
    state.pairedDevices.forEach { device ->
        key(device.id) {
            PairedDeviceRow(
                device = device,
                nowEpochMs = nowEpochMs,
                onRename = { dialog = HostDialog.Rename(device) },
                onChangeAccess = { dialog = HostDialog.Access(device) },
                onRevoke = { dialog = HostDialog.Revoke(device) },
                onForget = { dialog = HostDialog.Forget(device) },
            )
        }
    }

    SettingsSubheader("Sharing")
    val sharing = settings.sharing
    SwitchRow("Playback control", "Play, pause, skip and change the queue", sharing.allowPlaybackControl, { on ->
        update { it.copy(sharing = it.sharing.copy(allowPlaybackControl = on)) }
    }, icon = Icons.Filled.PlayCircle)
    SwitchRow("Full library access", "Browse every song, album and artist", sharing.fullLibraryAccess, { on ->
        update { it.copy(sharing = it.sharing.copy(fullLibraryAccess = on)) }
    }, icon = Icons.Filled.LibraryMusic)
    SwitchRow("Playlist access", "See and edit playlists", sharing.playlistAccess, { on ->
        update { it.copy(sharing = it.sharing.copy(playlistAccess = on)) }
    }, icon = Icons.AutoMirrored.Filled.QueueMusic)
    SwitchRow("Send metadata", "Album, genre, year and other song details", sharing.sendMetadata, { on ->
        update { it.copy(sharing = it.sharing.copy(sendMetadata = on)) }
    }, icon = Icons.Filled.Description)
    SwitchRow("Lookup details", "Let them find these songs in their own library or online", sharing.allowLookupIdentity, { on ->
        update { it.copy(sharing = it.sharing.copy(allowLookupIdentity = on)) }
    }, icon = Icons.Filled.TravelExplore)
    SwitchRow("Send artwork", "Album and artist pictures", sharing.sendArtwork, { on ->
        update { it.copy(sharing = it.sharing.copy(sendArtwork = on)) }
    }, icon = Icons.Filled.Image)
    AnimatedVisibility(visible = sharing.sendArtwork) {
        SwitchRow("Full-size artwork", "Off saves data", sharing.fullSizeArtwork, { on ->
            update { it.copy(sharing = it.sharing.copy(fullSizeArtwork = on)) }
        }, icon = Icons.Filled.HighQuality)
    }
    SwitchRow("Send lyrics", "Lyrics saved on this device", sharing.sendLyrics, { on ->
        update { it.copy(sharing = it.sharing.copy(sendLyrics = on)) }
    }, icon = Icons.Filled.Lyrics)
    SwitchRow("Send listening history", "Recently played songs", sharing.sendListeningHistory, { on ->
        update { it.copy(sharing = it.sharing.copy(sendListeningHistory = on)) }
    }, icon = Icons.Filled.History)
    SwitchRow("Send play statistics", "Play counts and most played songs", sharing.sendPlayStatistics, { on ->
        update { it.copy(sharing = it.sharing.copy(sendPlayStatistics = on)) }
    }, icon = Icons.Filled.BarChart)
    SettingsExplainer("These limits apply to every paired device, on top of the access you gave each one.")

    SettingsSubheader("Audio")
    val audio = sharing.audio
    SwitchRow("Allow streaming", "Others play songs from here on their own speakers", audio.allowStreaming, { on ->
        update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(allowStreaming = on))) }
    }, icon = Icons.Filled.GraphicEq)
    SwitchRow("Allow saving", "Others keep their own copies of songs from here", audio.allowFullFileDownloads, { on ->
        update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(allowFullFileDownloads = on))) }
    }, icon = Icons.Filled.Download)
    AnimatedVisibility(visible = audio.allowStreaming || audio.allowFullFileDownloads) {
        RemoteCardBlock(
            title = "Simultaneous transfers",
            subtitle = "Songs other devices may stream or save at once",
            icon = Icons.Filled.SwapVert,
        ) {
            InamiConnectedChoiceGroup(
                options = RemoteSettingsText.TRANSFER_CHOICES,
                selected = audio.maximumSimultaneousTransfers,
                onSelect = { count ->
                    update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(maximumSimultaneousTransfers = count))) }
                },
                label = { it.toString() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    SettingsAdvancedSection(stateKey = "remoteHost", titles = HostAdvancedTitles) {
        SwitchRow(
            title = "Show on the local network",
            subtitle = "Nearby devices find this one without typing an address",
            checked = settings.discoveryEnabled,
            onCheckedChange = { on -> update { it.copy(discoveryEnabled = on) } },
            icon = Icons.Filled.Radar,
        )
        SwitchRow(
            title = "Start automatically",
            subtitle = "Turn Remote access on when Inami starts",
            checked = settings.startAutomatically,
            onCheckedChange = { on -> update { it.copy(startAutomatically = on) } },
            icon = Icons.Filled.PowerSettingsNew,
        )
        if (state.supportsBackgroundAvailability) {
            SwitchRow(
                title = "Keep available in background",
                subtitle = "Stay reachable while Inami is closed. Uses more battery",
                checked = settings.keepAvailableInBackground,
                onCheckedChange = { on -> update { it.copy(keepAvailableInBackground = on) } },
                icon = Icons.Filled.BatteryStd,
            )
        }
        RemoteValueRow(
            title = "Port",
            value = settings.port.toString(),
            icon = Icons.Filled.Router,
            onClick = { dialog = HostDialog.Port },
        )
    }
    if (!state.supportsBackgroundAvailability) SettingsExplainer(RemoteSettingsText.AVAILABLE_WHILE_OPEN)

    HostDialogs(
        dialog = dialog,
        settings = settings,
        onDismiss = { dialog = null },
        update = { transform -> dialog = null; update(transform) },
        perform = { failure, action -> dialog = null; perform(failure, action) },
        host = host,
    )
}

private val HostAdvancedTitles = setOf("Show on the local network", "Start automatically", "Keep available in background", "Port")

/** Where other devices reach this one, or why they can't right now. */
@Composable
private fun HostAddressCard(state: RemoteHostSettingsUiState) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().settingsRole(SettingsItemRole.CARD),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when {
            state.running -> {
                Text("Reachable at", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                SelectionContainer {
                    Text(
                        RemoteSettingsText.addresses(state.addresses, state.port) ?: "",
                        style = MaterialTheme.typography.headlineSmallEmphasized.tabularFigures(),
                        color = colors.primary,
                    )
                }
                Text(
                    RemoteSettingsText.connectedDevices(state.connectedDevices) +
                        " · Type this on the other device if it doesn't find this one",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            state.error != null -> {
                Text("Sharing couldn't start", style = MaterialTheme.typography.titleMedium, color = colors.error)
                Text(state.error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            state.supportsBackgroundAvailability -> {
                Text("Paused", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Not running while Inami is in the background. Turn on Keep available in background below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
                Text("Starting…", style = MaterialTheme.typography.titleMedium)
            }
        }
        state.discoveryError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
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
    val haptic = LocalHapticController.current
    var menu by remember { mutableStateOf(false) }
    RemoteDeviceRow(
        name = device.name,
        platform = device.platform,
        status = RemoteSettingsText.pairedDeviceSummary(device, nowEpochMs),
        active = device.connected,
        statusColor = if (device.revoked) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified,
        dimmed = device.revoked,
        onClick = if (device.revoked) ({ menu = true }) else onChangeAccess,
    ) {
        Box {
            InamiTooltip("Actions for ${device.name}") {
                IconButton(onClick = { haptic.quickClick(); menu = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Actions for ${device.name}")
                }
            }
            InamiDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                InamiDropdownMenuItem(text = "Rename", onClick = { menu = false; onRename() })
                if (!device.revoked) {
                    InamiDropdownMenuItem(text = "Change access", onClick = { menu = false; onChangeAccess() })
                    InamiDropdownMenuItem(text = "Revoke", onClick = { menu = false; onRevoke() })
                }
                InamiDropdownMenuItem(text = "Forget", onClick = { menu = false; onForget() })
            }
        }
    }
}

@Composable
private fun HostDialogs(
    dialog: HostDialog?,
    settings: RemoteSettings,
    onDismiss: () -> Unit,
    update: ((RemoteSettings) -> RemoteSettings) -> Unit,
    perform: (String, suspend () -> Unit) -> Unit,
    host: RemoteHostSettingsController,
) {
    when (dialog) {
        null -> Unit
        HostDialog.DeviceName -> TextEntryDialog(
            title = "Device name",
            initial = settings.deviceName,
            supporting = "Other devices see this name",
            validate = { RemoteSettingsText.deviceNameError(it) },
            onConfirm = { name -> update { it.copy(deviceName = name.trim()) } },
            onDismiss = onDismiss,
        )
        HostDialog.Port -> TextEntryDialog(
            title = "Port",
            initial = settings.port.toString(),
            supporting = "Only change this if another app already uses ${settings.port}",
            numeric = true,
            validate = { if (RemoteSettingsText.parsePort(it) == null) "Enter a port between 1 and 65535" else null },
            onConfirm = { text ->
                val port = RemoteSettingsText.parsePort(text)
                if (port != null) update { it.copy(port = port) } else onDismiss()
            },
            onDismiss = onDismiss,
        )
        is HostDialog.Rename -> TextEntryDialog(
            title = "Rename device",
            initial = dialog.device.name,
            validate = { RemoteSettingsText.deviceNameError(it) },
            onConfirm = { name -> perform("Couldn't rename this device. Try again") { host.rename(dialog.device.id, name.trim()) } },
            onDismiss = onDismiss,
        )
        is HostDialog.Access -> AccessDialog(
            device = dialog.device,
            onConfirm = { level, permissions ->
                perform("Couldn't change access. Try again") { host.changeAccess(dialog.device.id, level, permissions) }
            },
            onDismiss = onDismiss,
        )
        is HostDialog.Revoke -> ConfirmDialog(
            title = "Revoke ${dialog.device.name}?",
            text = "${dialog.device.name} can no longer control this device. It stays in this list as revoked " +
                "until you forget it, and it must pair again to reconnect.",
            confirmLabel = "Revoke",
            onConfirm = { perform("Couldn't revoke this device. Try again") { host.revoke(dialog.device.id) } },
            onDismiss = onDismiss,
        )
        is HostDialog.Forget -> ConfirmDialog(
            title = "Forget ${dialog.device.name}?",
            text = "${dialog.device.name} is removed from this list and can no longer connect. " +
                "To control this device again it must pair from the start.",
            confirmLabel = "Forget",
            onConfirm = { perform("Couldn't forget this device. Try again") { host.forget(dialog.device.id) } },
            onDismiss = onDismiss,
        )
        HostDialog.StopApproval -> ConfirmDialog(
            title = "Stop asking before pairing?",
            text = "Any Inami device on this network can then pair without your approval. It gets playback, " +
                "library and playlist access; anything more still has to be allowed here. Only do this on a " +
                "network you trust.",
            confirmLabel = "Stop asking",
            onConfirm = { update { it.copy(requirePairingApproval = false) } },
            onDismiss = onDismiss,
        )
    }
}

private sealed interface HostDialog {
    data object DeviceName : HostDialog

    data object Port : HostDialog

    data class Rename(val device: RemotePairedDeviceUi) : HostDialog

    data class Access(val device: RemotePairedDeviceUi) : HostDialog

    data class Revoke(val device: RemotePairedDeviceUi) : HostDialog

    data class Forget(val device: RemotePairedDeviceUi) : HostDialog

    data object StopApproval : HostDialog
}
