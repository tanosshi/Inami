package com.tanos.inami.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsController
import com.tanos.inami.feature.shell.settings.remote.SettingsConnectionFlow
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.remote.session.*
import com.tanos.inami.remote.ui.*
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Plays [device]'s library on this device; the failure message, or null. */
internal suspend fun playHere(manager: InamiSessionManager, device: InamiDevice): String? =
    runSessionAction(RemoteSessionAction.CONNECT) { manager.connect(device.id, RemoteSessionMode.PLAY_HERE) }

/**
 * What Remote adds around a platform's own screens (D12): the device controls behind the chip, the device
 * selector as a sheet, connecting and pairing, device details, Play here's notices and dialogs, and pairing
 * requests from other devices. The shared player, chip and overflow read what this provides.
 */
@Composable
fun RemoteChrome(
    remoteClientSettings: RemoteClientSettingsController?,
    services: InamiBackendServices,
    windowClass: InamiLayoutMode,
    modifier: Modifier = Modifier,
    remoteHostSettings: RemoteHostSettingsController? = null,
    content: @Composable () -> Unit,
) {
    val manager = remoteClientSettings?.sessionManager
    val session = manager?.activeSession?.collectAsStateWithLifecycle()?.value
    val selector = remember { DeviceSelectorState() }
    var connecting by remember { mutableStateOf(false) }
    var initialDevice by remember { mutableStateOf<InamiDevice?>(null) }
    var details by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val controls = remoteClientSettings?.let { client ->
        remember(client) {
            val handover = RemoteHandover(client.sessionManager)
            DeviceControls(
                client,
                showSelector = { selector.open() },
                handOver = { move -> scope.launch { handover.move()?.let { snackbar.showSnackbar(it) } } },
                showOutputPanel = { openAudioOutput -> selector.open(openAudioOutput) },
            ) { device ->
                initialDevice = device
                selector.dismiss()
                connecting = true
            }
        }
    }
    val remote = services as? RemoteBackendServices
    val playHere = remote?.playHere
    val remotePlayer = remote?.remotePlayer
    val deviceName by rememberUpdatedState((session as? InamiSession.Remote)?.device?.displayName.orEmpty())
    val capabilities by services.capabilities.collectAsStateWithLifecycle()
    // What the screens may offer for this library, as on desktop.
    val policy = BackendUiPolicy(services.key is BackendKey.Remote, capabilities,
        session?.let { it.backendKey == services.key && it.allowsCommands } ?: true, capabilities.artwork)
    CompositionLocalProvider(
        LocalBackendUiPolicy provides policy,
        LocalDeviceControls provides controls,
        LocalPlayHere provides playHere,
        LocalRemoteLibrary provides rememberRemoteLibrary(remote, session),
        LocalRemoteHostSettings provides remoteHostSettings,
    ) {
        LaunchedEffect(remotePlayer) {
            remotePlayer?.errors?.collect { error -> snackbar.showSnackbar(RemoteErrorMessages.forPlayer(error, deviceName)) }
        }
        LaunchedEffect(playHere) {
            playHere?.messages?.collect { snackbar.showSnackbar(it) }
        }
        Box(modifier) {
            content()
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
        }
        playHere?.let { OnlineMatchDialog(it, deviceName) }
        remoteHostSettings?.let { HostPairingDialog(it) }
        if (controls != null && manager != null && session != null && selector.isOpen) {
            val devices by manager.knownDevices.collectAsStateWithLifecycle()
            val localPlaying = (manager as? DefaultInamiSessionManager)?.localPlaying?.collectAsStateWithLifecycle()?.value == true
            DisposableEffect(controls.client) {
                controls.client.setDiscoveryActive(true)
                onDispose { controls.client.setDiscoveryActive(false) }
            }
            DeviceSelector(
                model = deviceSelectorModel(controls.client.thisDeviceName, session, devices, localPlaying),
                // A sheet, since there is no chip row to anchor a menu to.
                layoutMode = InamiLayoutMode.Compact,
                onSelectThisDevice = {
                    scope.launch { selector.actionFinished(runSessionAction(RemoteSessionAction.USE_THIS_DEVICE) { manager.useLocalDevice() }) }
                },
                onSelectDevice = { device ->
                    if (controls.client.playHere?.settings?.value?.tapAction == RemoteSessionMode.PLAY_HERE) {
                        scope.launch { selector.actionFinished(playHere(manager, device)) }
                    } else controls.connect(device)
                },
                onPlayHere = { device -> scope.launch { selector.actionFinished(playHere(manager, device)) } },
                onDeviceDetails = { selector.dismiss(); details = it.id },
                onConnectManually = { controls.connect(null) },
                onDismiss = selector::dismiss,
                error = selector.error,
                header = {
                    OutputPanelSection(
                        session = session,
                        playHere = playHere,
                        onOpenAudioOutput = selector.audioOutput,
                        onHandOver = controls.handOver,
                        onDone = selector::dismiss,
                    )
                },
            )
        }
        if (manager != null) {
            details?.let { id -> RemoteDeviceDetailHost(manager, id, windowClass, onDismiss = { details = null }) }
            if (connecting) {
                Dialog(onDismissRequest = { connecting = false }) {
                    Surface(shape = MaterialTheme.shapes.extraLarge) {
                        SettingsConnectionFlow(
                            sessionManager = manager, initialDevice = initialDevice,
                            onDone = { connecting = false },
                            modifier = Modifier.widthIn(min = 320.dp, max = 460.dp)
                                .verticalScroll(rememberScrollState()).padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}
