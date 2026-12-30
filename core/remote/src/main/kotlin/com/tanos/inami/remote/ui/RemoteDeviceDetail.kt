package com.tanos.inami.remote.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.theme.cardShapes
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteDiagnosticsDto
import com.tanos.inami.remote.protocol.RemoteDownloadDto
import com.tanos.inami.remote.protocol.RemoteProviderDto
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.InamiSessionManager
import com.tanos.inami.remote.session.RemoteBackendServices
import com.tanos.inami.remote.sync.RemoteSyncCoordinator
import com.tanos.inami.remote.sync.RemoteSyncCollection
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** What the device detail shows (FOCUS §131). Cache fields are known only for the active device. */
data class RemoteDeviceDetail(
    val device: InamiDevice,
    val active: Boolean,
    val protocolVersion: Int?,
    val access: String?,
    val lastSyncedEpochMs: Long?,
    val libraryRevision: Long?,
    /** The host's own report (G12); only for devices it allows diagnostics. */
    val diagnostics: RemoteDiagnosticsDto? = null,
    /** The online services the host uses (G07); names only. */
    val providers: List<RemoteProviderDto> = emptyList(),
    /** The host's own downloads (G02), newest first; null when this device may not see them. */
    val downloads: List<RemoteDownloadDto>? = null,
)

/**
 * Device detail (FOCUS §131): status, platform, protocol, access, cache freshness and the
 * Disconnect / Clear cached data / Forget device actions. A sheet on compact layouts, a dialog
 * otherwise. Clearing and forgetting ask for confirmation first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteDeviceDetailSheet(
    detail: RemoteDeviceDetail,
    layoutMode: InamiLayoutMode,
    nowEpochMs: Long,
    onDisconnect: () -> Unit,
    onClearCache: () -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
) {
    val content: @Composable (Modifier) -> Unit = { modifier ->
        RemoteDeviceDetailContent(detail, nowEpochMs, error, onDisconnect, onClearCache, onForget, modifier)
    }
    if (layoutMode == InamiLayoutMode.Compact) {
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            content(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            )
        }
    } else {
        Dialog(onDismissRequest = onDismiss) {
            Surface(shape = cardShapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                content(
                    Modifier
                        .widthIn(min = 320.dp, max = 440.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                )
            }
        }
    }
}

/**
 * [RemoteDeviceDetailSheet] bound to the session manager. Access and cache freshness come from the
 * active device's services and cache; actions go through [InamiSessionManager].
 */
@Composable
fun RemoteDeviceDetailHost(
    sessionManager: InamiSessionManager,
    deviceId: String,
    layoutMode: InamiLayoutMode,
    onDismiss: () -> Unit,
) {
    val devices by sessionManager.knownDevices.collectAsStateWithLifecycle()
    val session by sessionManager.activeSession.collectAsStateWithLifecycle()
    val services by sessionManager.activeServices.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    // A failed call shows its text here and keeps the sheet open; only success closes it.
    fun perform(action: RemoteSessionAction, closeOnSuccess: Boolean, call: suspend () -> Unit) {
        error = null
        scope.launch {
            val failure = runSessionAction(action, call)
            error = failure
            if (failure == null && closeOnSuccess) onDismiss()
        }
    }
    val device = devices.firstOrNull { it.id == deviceId }
    if (device == null) {
        // Forgotten or no longer known: nothing left to show.
        LaunchedEffect(deviceId) { onDismiss() }
        return
    }
    val active = (session as? InamiSession.Remote)?.device?.id == deviceId
    val remote = (services as? RemoteBackendServices)?.takeIf { active && it.key.deviceId == deviceId }
    val capabilitiesFlow = remember(remote) { remote?.capabilities ?: flowOf(null) }
    val capabilities: RemoteCapabilities? by capabilitiesFlow.collectAsStateWithLifecycle(initialValue = remote?.capabilities?.value)
    val syncStatesFlow = remember(remote) { remote?.context?.dao?.syncStates(deviceId) ?: flowOf(emptyList()) }
    val connected = active && session is InamiSession.RemoteConnected
    // Asked again whenever the host changes what this device may see.
    val diagnostics by produceState<RemoteDiagnosticsDto?>(null, remote, connected, capabilities?.diagnostics) {
        value = if (remote != null && connected && capabilities?.diagnostics == true) {
            (remote.context.transport.diagnostics() as? RemoteResult.Success)?.value
        } else null
    }
    val providers by produceState(emptyList<RemoteProviderDto>(), remote, connected, capabilities?.metadata) {
        value = if (remote != null && connected && capabilities?.metadata == true) {
            (remote.context.transport.providers() as? RemoteResult.Success)?.value.orEmpty()
        } else emptyList()
    }
    val syncStates by syncStatesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    // Refreshed while the sheet is open, so progress moves.
    val downloads by produceState<List<RemoteDownloadDto>?>(null, remote, connected, capabilities?.downloads, capabilities?.metadata) {
        if (remote == null || !connected || capabilities?.downloads != true || capabilities?.metadata != true) {
            value = null
            return@produceState
        }
        while (true) {
            (remote.context.transport.downloads() as? RemoteResult.Success)?.let { value = it.value.items.asReversed() }
            delay(DOWNLOADS_REFRESH_MS)
        }
    }
    val now by produceState(Clock.System.now().toEpochMilliseconds()) {
        while (true) {
            delay(CLOCK_TICK_MS)
            value = Clock.System.now().toEpochMilliseconds()
        }
    }
    // The access row stores the grant fingerprint, not collection freshness.
    val cacheRows = syncStates.filter { it.collection != RemoteSyncCoordinator.ACCESS_STATE }
    val libraryRow = cacheRows.firstOrNull { it.collection == RemoteSyncCoordinator.LIBRARY }
        ?: cacheRows.firstOrNull { it.collection == RemoteSyncCollection.SONGS.cacheName }
    val detail = RemoteDeviceDetail(
        device = device.copy(status = (session as? InamiSession.Remote)?.takeIf { active }?.device?.status ?: device.status),
        active = active,
        // The host's version, not this device's (G12).
        protocolVersion = diagnostics?.protocolVersion ?: sessionManager.hostProtocolVersion(deviceId).takeIf { connected },
        access = capabilities?.let { RemoteUiText.access(it) },
        lastSyncedEpochMs = cacheRows.mapNotNull { it.lastSyncMs }.maxOrNull(),
        libraryRevision = libraryRow?.revision,
        diagnostics = diagnostics,
        providers = providers,
        downloads = downloads,
    )
    RemoteDeviceDetailSheet(
        detail = detail,
        layoutMode = layoutMode,
        nowEpochMs = now,
        onDisconnect = { perform(RemoteSessionAction.DISCONNECT, closeOnSuccess = true) { sessionManager.disconnectRemote() } },
        onClearCache = { perform(RemoteSessionAction.CLEAR_CACHE, closeOnSuccess = false) { sessionManager.clearCachedData(deviceId) } },
        onForget = { perform(RemoteSessionAction.FORGET, closeOnSuccess = true) { sessionManager.forgetDevice(deviceId) } },
        onDismiss = onDismiss,
        error = error,
    )
}

private const val CLOCK_TICK_MS = 30_000L
private const val DOWNLOADS_REFRESH_MS = 3_000L
