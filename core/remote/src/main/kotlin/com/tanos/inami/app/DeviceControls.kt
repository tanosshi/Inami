package com.tanos.inami.app

import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.filled.Speaker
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
    /** Opens the selector from the player's output chip, with a row for this phone's own audio output. */
    val showOutputPanel: (onOpenAudioOutput: () -> Unit) -> Unit = { showSelector() },
    val connect: (InamiDevice?) -> Unit,
)

@Stable
class DeviceSelectorState {
    var isOpen by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Set while opened from the player's output chip: opens the system's audio output switcher. */
    var audioOutput by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun open(audioOutput: (() -> Unit)? = null) {
        error = null
        this.audioOutput = audioOutput
        isOpen = true
    }

    fun dismiss() {
        isOpen = false
        error = null
        audioOutput = null
    }

    /** Closes on success; keeps the selector open with [failure] shown otherwise. */
    fun actionFinished(failure: String?) {
        error = failure
        if (failure == null) isOpen = false
    }
}

@Composable
fun DeviceTargetChip(modifier: Modifier = Modifier, available: Boolean = rememberOtherDevicesAvailable()) {
    val controls = LocalDeviceControls.current ?: return
    if (!available) return
    val session by controls.client.sessionManager.activeSession.collectAsStateWithLifecycle()
    RemoteTargetLabel(session, controls.showSelector, modifier, controls.client.thisDeviceName)
}

/**
 * Whether there is anything to pick besides this device: a device in use, or another one answering on
 * this network. Nearby discovery runs while the caller is at least started, and stops with it.
 */
@Composable
fun rememberOtherDevicesAvailable(): Boolean {
    val controls = LocalDeviceControls.current ?: return false
    val client = controls.client
    androidx.lifecycle.compose.LifecycleStartEffect(client) {
        client.setDiscoveryActive(true)
        onStopOrDispose { client.setDiscoveryActive(false) }
    }
    val session by client.sessionManager.activeSession.collectAsStateWithLifecycle()
    val devices by client.sessionManager.knownDevices.collectAsStateWithLifecycle()
    return remember(session, devices) {
        session is InamiSession.Remote || devices.any { it.status !in UNREACHABLE }
    }
}

/** What the player's output chip shows and does while Remote is part of the app. */
@Immutable
class RemoteOutputChip(
    /** Another device is in use or reachable, so the chip opens the device panel instead of the system switcher. */
    val available: Boolean,
    /** The device whose music is playing, while one is; the chip then shows only its name. */
    val deviceName: String?,
    val icon: androidx.compose.ui.graphics.vector.ImageVector?,
    val open: (onOpenAudioOutput: () -> Unit) -> Unit,
)

@Composable
fun rememberRemoteOutputChip(): RemoteOutputChip? {
    val controls = LocalDeviceControls.current ?: return null
    val available = rememberOtherDevicesAvailable()
    val session by controls.client.sessionManager.activeSession.collectAsStateWithLifecycle()
    val remote = session as? InamiSession.Remote
    val name = remote?.device?.displayName
    val platform = remote?.device?.platform
    val mode = remote?.mode
    return remember(controls, available, name, platform, mode) {
        RemoteOutputChip(
            available = available,
            deviceName = name,
            icon = when {
                mode == RemoteSessionMode.PLAY_HERE -> androidx.compose.material.icons.Icons.Filled.Speaker
                platform != null -> com.tanos.inami.remote.ui.platformIcon(platform)
                else -> null
            },
            open = controls.showOutputPanel,
        )
    }
}

private val UNREACHABLE = setOf(InamiDeviceStatus.THIS_DEVICE, InamiDeviceStatus.OFFLINE, InamiDeviceStatus.REVOKED)
