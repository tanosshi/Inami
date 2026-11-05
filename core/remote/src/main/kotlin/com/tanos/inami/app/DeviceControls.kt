package com.tanos.inami.app

import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.remote.session.*
import com.tanos.inami.remote.ui.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController

val LocalDeviceControls = staticCompositionLocalOf<DeviceControls?> { null }
internal val LocalRemoteHostSettings =
    staticCompositionLocalOf<com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsController?> { null }

class DeviceControls(
    val client: RemoteClientSettingsController,
    val showSelector: () -> Unit,
    /**
     * Runs a handover in the root's scope, which outlives the backend the handover replaces, and shows why
     * it failed.
     */
    val handOver: (suspend RemoteHandover.() -> String?) -> Unit = {},
    val connect: (InamiDevice?) -> Unit,
)

@Stable
class DeviceSelectorState {
    var isOpen by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun open() {
        error = null
        isOpen = true
    }

    fun dismiss() {
        isOpen = false
        error = null
    }

    /** Closes on success; keeps the selector open with [failure] shown otherwise. */
    fun actionFinished(failure: String?) {
        error = failure
        if (failure == null) isOpen = false
    }
}

@Composable
fun DeviceTargetChip(modifier: Modifier = Modifier) {
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
    val controls = LocalDeviceControls.current ?: return
    val session by controls.client.sessionManager.activeSession.collectAsStateWithLifecycle()
    RemoteTargetLabel(session, controls.showSelector, modifier, controls.client.thisDeviceName)
}

/** The player overflow uses the same root-owned selector as the app bar. */
@Composable
fun DeviceControlOverflow() {
    val haptic = LocalHapticController.current
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
    val controls = LocalDeviceControls.current ?: return
    val playHere = LocalPlayHere.current
    val session by controls.client.sessionManager.activeSession.collectAsStateWithLifecycle()
    val remote = session as? InamiSession.Remote
    var expanded by remember { mutableStateOf(false) }
    var choosingSource by remember { mutableStateOf(false) }
    fun handOver(move: suspend RemoteHandover.() -> String?) {
        expanded = false
        controls.handOver(move)
    }
    Box {
        TextButton(onClick = { haptic.quickClick(); expanded = true }) { Text("More") }
        InamiDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false; choosingSource = false }) {
            if (playHere != null && choosingSource) {
                PlayFromItems(playHere, onDone = { expanded = false; choosingSource = false })
            } else {
                InamiDropdownMenuItem(text = "Control device", onClick = {
                    haptic.quickClick()
                    expanded = false
                    controls.showSelector()
                })
                if (playHere != null) {
                    InamiDropdownMenuItem(text = "Play from…", onClick = { haptic.quickClick(); choosingSource = true })
                }
                // The only actions that move the current song between devices (D1).
                if (remote != null && remote.allowsCommands) {
                    when (remote.mode) {
                        RemoteSessionMode.CONTROL -> InamiDropdownMenuItem(text = "Continue here",
                            onClick = { haptic.quickClick(); handOver { continueHere() } })
                        RemoteSessionMode.PLAY_HERE -> InamiDropdownMenuItem(text = "Continue on ${remote.device.displayName}",
                            onClick = { haptic.quickClick(); handOver { continueOn() } })
                    }
                }
            }
        }
    }
}
