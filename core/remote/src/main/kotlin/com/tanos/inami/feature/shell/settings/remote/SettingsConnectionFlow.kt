package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.tanos.inami.remote.session.*
import com.tanos.inami.remote.ui.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsConnectionFlow(
    sessionManager: InamiSessionManager,
    initialDevice: InamiDevice?,
    onDone: () -> Unit,
    modifier: Modifier,
    mode: RemoteSessionMode = RemoteSessionMode.CONTROL,
) {
    val scope = rememberCoroutineScope()
    val flow = remember(sessionManager, scope, mode) { RemoteConnectFlow(sessionManager, scope, mode) }
    val screen by flow.screen.collectAsStateWithLifecycle()
    val devices by sessionManager.knownDevices.collectAsStateWithLifecycle()
    val retryEnabled by sessionManager.reconnectAutomatically.collectAsStateWithLifecycle()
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
