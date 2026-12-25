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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.R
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
        title = stringResource(R.string.settings_remote_access),
        subtitle = if (settings.enabled) stringResource(R.string.settings_other_inami_devices_on_this_wi_fi) else stringResource(R.string.settings_off),
        checked = settings.enabled,
        onCheckedChange = { enabled -> update { it.copy(enabled = enabled) } },
        icon = Icons.Filled.WifiTethering,
    )
    if (!settings.enabled) {
        SettingsExplainer(
            stringResource(R.string.settings_turn_this_on_to_play_browse_and),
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

    SettingsSubheader(stringResource(R.string.settings_this_device))
    RemoteValueRow(
        title = stringResource(R.string.settings_device_name),
        value = settings.deviceName,
        icon = Icons.Filled.Badge,
        onClick = { dialog = HostDialog.DeviceName },
    )
    SwitchRow(
        title = stringResource(R.string.settings_require_approval_for_new_devices),
        subtitle = stringResource(R.string.settings_confirm_a_matching_code_on_both_devices),
        checked = settings.requirePairingApproval,
        onCheckedChange = { on ->
            if (on) update { it.copy(requirePairingApproval = true) } else dialog = HostDialog.StopApproval
        },
        optimistic = false,
        icon = Icons.Filled.VerifiedUser,
    )

    SettingsSubheader(stringResource(R.string.settings_paired_devices))
    if (state.pairedDevices.isEmpty()) {
        SettingsNote(stringResource(R.string.settings_no_devices_can_control_this_one_yet))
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

    SettingsSubheader(stringResource(R.string.settings_sharing))
    val sharing = settings.sharing
    SwitchRow(stringResource(R.string.settings_playback_control), stringResource(R.string.settings_play_pause_skip_and_change_the_queue), sharing.allowPlaybackControl, { on ->
        update { it.copy(sharing = it.sharing.copy(allowPlaybackControl = on)) }
    }, icon = Icons.Filled.PlayCircle)
    SwitchRow(stringResource(R.string.settings_full_library_access), stringResource(R.string.settings_browse_every_song_album_and_artist), sharing.fullLibraryAccess, { on ->
        update { it.copy(sharing = it.sharing.copy(fullLibraryAccess = on)) }
    }, icon = Icons.Filled.LibraryMusic)
    SwitchRow(stringResource(R.string.settings_playlist_access), stringResource(R.string.settings_see_and_edit_playlists), sharing.playlistAccess, { on ->
        update { it.copy(sharing = it.sharing.copy(playlistAccess = on)) }
    }, icon = Icons.AutoMirrored.Filled.QueueMusic)
    SwitchRow(stringResource(R.string.settings_send_metadata), stringResource(R.string.settings_album_genre_year_and_other_song_details), sharing.sendMetadata, { on ->
        update { it.copy(sharing = it.sharing.copy(sendMetadata = on)) }
    }, icon = Icons.Filled.Description)
    SwitchRow(stringResource(R.string.settings_lookup_details), stringResource(R.string.settings_let_them_find_these_songs_in_their), sharing.allowLookupIdentity, { on ->
        update { it.copy(sharing = it.sharing.copy(allowLookupIdentity = on)) }
    }, icon = Icons.Filled.TravelExplore)
    SwitchRow(stringResource(R.string.settings_send_artwork), stringResource(R.string.settings_album_and_artist_pictures), sharing.sendArtwork, { on ->
        update { it.copy(sharing = it.sharing.copy(sendArtwork = on)) }
    }, icon = Icons.Filled.Image)
    AnimatedVisibility(visible = sharing.sendArtwork) {
        SwitchRow(stringResource(R.string.settings_full_size_artwork), stringResource(R.string.settings_off_saves_data), sharing.fullSizeArtwork, { on ->
            update { it.copy(sharing = it.sharing.copy(fullSizeArtwork = on)) }
        }, icon = Icons.Filled.HighQuality)
    }
    SwitchRow(stringResource(R.string.settings_send_lyrics), stringResource(R.string.settings_lyrics_saved_on_this_device), sharing.sendLyrics, { on ->
        update { it.copy(sharing = it.sharing.copy(sendLyrics = on)) }
    }, icon = Icons.Filled.Lyrics)
    SwitchRow(stringResource(R.string.settings_send_listening_history), stringResource(R.string.settings_recently_played_songs), sharing.sendListeningHistory, { on ->
        update { it.copy(sharing = it.sharing.copy(sendListeningHistory = on)) }
    }, icon = Icons.Filled.History)
    SwitchRow(stringResource(R.string.settings_send_play_statistics), stringResource(R.string.settings_play_counts_and_most_played_songs), sharing.sendPlayStatistics, { on ->
        update { it.copy(sharing = it.sharing.copy(sendPlayStatistics = on)) }
    }, icon = Icons.Filled.BarChart)
    SettingsExplainer(stringResource(R.string.settings_these_limits_apply_to_every_paired_device))

    SettingsSubheader(stringResource(R.string.settings_audio))
    val audio = sharing.audio
    SwitchRow(stringResource(R.string.settings_allow_streaming), stringResource(R.string.settings_others_play_songs_from_here_on_their), audio.allowStreaming, { on ->
        update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(allowStreaming = on))) }
    }, icon = Icons.Filled.GraphicEq)
    SwitchRow(stringResource(R.string.settings_allow_saving), stringResource(R.string.settings_others_keep_their_own_copies_of_songs), audio.allowFullFileDownloads, { on ->
        update { it.copy(sharing = it.sharing.copy(audio = it.sharing.audio.copy(allowFullFileDownloads = on))) }
    }, icon = Icons.Filled.Download)
    AnimatedVisibility(visible = audio.allowStreaming || audio.allowFullFileDownloads) {
        RemoteCardBlock(
            title = stringResource(R.string.settings_simultaneous_transfers),
            subtitle = stringResource(R.string.settings_songs_other_devices_may_stream_or_save),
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
            title = stringResource(R.string.settings_show_on_the_local_network),
            subtitle = stringResource(R.string.settings_nearby_devices_find_this_one_without),
            checked = settings.discoveryEnabled,
            onCheckedChange = { on -> update { it.copy(discoveryEnabled = on) } },
            icon = Icons.Filled.Radar,
        )
        SwitchRow(
            title = stringResource(R.string.settings_start_automatically),
            subtitle = stringResource(R.string.settings_turn_remote_access_on_when_inami_starts),
            checked = settings.startAutomatically,
            onCheckedChange = { on -> update { it.copy(startAutomatically = on) } },
            icon = Icons.Filled.PowerSettingsNew,
        )
        if (state.supportsBackgroundAvailability) {
            SwitchRow(
                title = stringResource(R.string.settings_keep_available_in_background),
                subtitle = stringResource(R.string.settings_stay_reachable_while_inami_is_closed_uses),
                checked = settings.keepAvailableInBackground,
                onCheckedChange = { on -> update { it.copy(keepAvailableInBackground = on) } },
                icon = Icons.Filled.BatteryStd,
            )
        }
        RemoteValueRow(
            title = stringResource(R.string.settings_port),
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
                Text(stringResource(R.string.settings_reachable_at), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                SelectionContainer {
                    Text(
                        RemoteSettingsText.addresses(state.addresses, state.port) ?: "",
                        style = MaterialTheme.typography.headlineSmallEmphasized.tabularFigures(),
                        color = colors.primary,
                    )
                }
                Text(
                    RemoteSettingsText.connectedDevices(state.connectedDevices) +
                        stringResource(R.string.settings_type_this_on_the_other_device_if),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            state.error != null -> {
                Text(stringResource(R.string.settings_sharing_couldnt_start), style = MaterialTheme.typography.titleMedium, color = colors.error)
                Text(state.error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            state.supportsBackgroundAvailability -> {
                Text(stringResource(R.string.settings_paused), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.settings_not_running_while_inami_is_in_the),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
                Text(stringResource(R.string.settings_starting_2), style = MaterialTheme.typography.titleMedium)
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
            InamiTooltip(stringResource(R.string.settings_actions_for, device.name)) {
                IconButton(onClick = { haptic.quickClick(); menu = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.settings_actions_for, device.name))
                }
            }
            InamiDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                InamiDropdownMenuItem(text = stringResource(R.string.settings_rename), onClick = { menu = false; onRename() })
                if (!device.revoked) {
                    InamiDropdownMenuItem(text = stringResource(R.string.settings_change_access), onClick = { menu = false; onChangeAccess() })
                    InamiDropdownMenuItem(text = stringResource(R.string.settings_revoke), onClick = { menu = false; onRevoke() })
                }
                InamiDropdownMenuItem(text = stringResource(R.string.settings_forget), onClick = { menu = false; onForget() })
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
            title = stringResource(R.string.settings_device_name),
            initial = settings.deviceName,
            supporting = stringResource(R.string.settings_other_devices_see_this_name),
            validate = { RemoteSettingsText.deviceNameError(it) },
            onConfirm = { name -> update { it.copy(deviceName = name.trim()) } },
            onDismiss = onDismiss,
        )
        HostDialog.Port -> TextEntryDialog(
            title = stringResource(R.string.settings_port),
            initial = settings.port.toString(),
            supporting = stringResource(R.string.settings_only_change_this_if_another_app_already, settings.port),
            numeric = true,
            validate = { if (RemoteSettingsText.parsePort(it) == null) "Enter a port between 1 and 65535" else null },
            onConfirm = { text ->
                val port = RemoteSettingsText.parsePort(text)
                if (port != null) update { it.copy(port = port) } else onDismiss()
            },
            onDismiss = onDismiss,
        )
        is HostDialog.Rename -> TextEntryDialog(
            title = stringResource(R.string.settings_rename_device),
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
            title = stringResource(R.string.settings_revoke_2, dialog.device.name),
            text = stringResource(R.string.settings_can_no_longer_control_this_device_it, dialog.device.name),
            confirmLabel = stringResource(R.string.settings_revoke),
            onConfirm = { perform("Couldn't revoke this device. Try again") { host.revoke(dialog.device.id) } },
            onDismiss = onDismiss,
        )
        is HostDialog.Forget -> ConfirmDialog(
            title = stringResource(R.string.settings_forget_2, dialog.device.name),
            text = stringResource(R.string.settings_is_removed_from_this_list_and_can, dialog.device.name),
            confirmLabel = stringResource(R.string.settings_forget),
            onConfirm = { perform("Couldn't forget this device. Try again") { host.forget(dialog.device.id) } },
            onDismiss = onDismiss,
        )
        HostDialog.StopApproval -> ConfirmDialog(
            title = stringResource(R.string.settings_stop_asking_before_pairing),
            text = stringResource(R.string.settings_any_inami_device_on_this_network_can),
            confirmLabel = stringResource(R.string.settings_stop_asking),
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
