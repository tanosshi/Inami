package com.tanos.inami.remote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteDiagnosticsDto
import com.tanos.inami.remote.protocol.RemoteDownloadDto
import com.tanos.inami.remote.protocol.RemoteDownloadStatus
import com.tanos.inami.remote.protocol.RemoteProviderDto
import com.tanos.inami.remote.protocol.RemoteProviderKind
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
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
            content(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    } else {
        Dialog(onDismissRequest = onDismiss) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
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

@Composable
private fun RemoteDeviceDetailContent(
    detail: RemoteDeviceDetail,
    nowEpochMs: Long,
    error: String?,
    onDisconnect: () -> Unit,
    onClearCache: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    var confirm by remember { mutableStateOf<DetailConfirmation?>(null) }
    val device = detail.device
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(platformIcon(device.platform), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(device.displayName, style = MaterialTheme.typography.titleLarge)
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        Text(RemoteUiText.status(device.status), style = MaterialTheme.typography.bodyMedium)
        Text(RemoteUiText.platform(device.platform), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        detail.protocolVersion?.let {
            Text("Protocol v$it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        detail.access?.let {
            DetailSection("Access")
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }

        if (detail.providers.isNotEmpty()) {
            DetailSection("Online services")
            detail.providers.forEach { provider ->
                Text("${provider.name} (${providerKind(provider.kind)}): ${if (provider.enabled) "On" else "Off"}",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }

        detail.downloads?.let { items ->
            DetailSection("Downloads on ${device.displayName}")
            if (items.isEmpty()) Text("No downloads", style = MaterialTheme.typography.bodyMedium)
            items.take(MAX_SHOWN_DOWNLOADS).forEach { item ->
                Text("${item.title.ifBlank { "Song" }}: ${downloadStatus(item)}", style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2)
            }
        }

        detail.diagnostics?.let { report ->
            DetailSection("Diagnostics")
            val secondary = MaterialTheme.colorScheme.onSurfaceVariant
            Text("Inami ${report.serverVersion}", style = MaterialTheme.typography.bodyMedium, color = secondary)
            Text("Connected devices: ${report.connectedDevices}", style = MaterialTheme.typography.bodyMedium, color = secondary)
            Text("Songs being sent: ${report.activeTransfers}", style = MaterialTheme.typography.bodyMedium, color = secondary)
            val problem = report.lastErrorCode
            Text(
                if (problem == null) "No recent problems"
                else "Last problem: ${RemoteErrorMessages.forCode(problem, device.displayName)} (${problem.name}), " +
                    RemoteUiText.ago(report.lastErrorAtMs, nowEpochMs),
                style = MaterialTheme.typography.bodyMedium,
                color = secondary,
            )
        }

        DetailSection("Cache")
        if (detail.active) {
            Text("Last synced: ${RemoteUiText.ago(detail.lastSyncedEpochMs, nowEpochMs)}", style = MaterialTheme.typography.bodyMedium)
            detail.libraryRevision?.let {
                Text("Library revision: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Text("Last connected: ${RemoteUiText.ago(device.lastConnectedEpochMs, nowEpochMs)}", style = MaterialTheme.typography.bodyMedium)
        }

        DetailSection("Actions")
        if (detail.active) {
            DetailAction(Icons.Filled.LinkOff, "Disconnect", MaterialTheme.colorScheme.onSurface) {
                haptic.quickClick()
                onDisconnect()
            }
        }
        DetailAction(Icons.Filled.LayersClear, "Clear cached data", MaterialTheme.colorScheme.onSurface) {
            confirm = DetailConfirmation.CLEAR
        }
        DetailAction(Icons.Filled.DeleteForever, "Forget device", MaterialTheme.colorScheme.error) {
            confirm = DetailConfirmation.FORGET
        }
    }

    when (confirm) {
        DetailConfirmation.CLEAR -> ConfirmDialog(
            title = "Clear cached data?",
            text = "The library, artwork and lyrics saved from ${device.displayName} are removed from this device. " +
                "Pairing is kept, and the library downloads again next time you connect.",
            confirmLabel = "Clear",
            onConfirm = {
                confirm = null
                haptic.successPulse()
                onClearCache()
            },
            onDismiss = { confirm = null },
        )
        DetailConfirmation.FORGET -> ConfirmDialog(
            title = "Forget ${device.displayName}?",
            text = "This device forgets the pairing and everything saved from ${device.displayName}. " +
                "To control it again, you'll need to pair and allow this device on ${device.displayName}.",
            confirmLabel = "Forget",
            onConfirm = {
                confirm = null
                haptic.successPulse()
                onForget()
            },
            onDismiss = { confirm = null },
        )
        null -> Unit
    }
}

private enum class DetailConfirmation { CLEAR, FORGET }

internal fun downloadStatus(item: RemoteDownloadDto): String = when (item.status) {
    RemoteDownloadStatus.QUEUED -> "Waiting"
    RemoteDownloadStatus.RUNNING -> item.progress?.let { "${(it * 100).toInt()}%" } ?: "Downloading"
    RemoteDownloadStatus.WAITING -> "Needs attention on the other device"
    RemoteDownloadStatus.DONE -> "Done"
    RemoteDownloadStatus.FAILED -> "Failed"
    RemoteDownloadStatus.CANCELLED -> "Cancelled"
    RemoteDownloadStatus.UNKNOWN -> "Waiting"
}

private const val MAX_SHOWN_DOWNLOADS = 20

private fun providerKind(kind: RemoteProviderKind): String = when (kind) {
    RemoteProviderKind.STREAMING -> "streaming"
    RemoteProviderKind.LYRICS -> "lyrics"
    RemoteProviderKind.METADATA -> "song info"
    RemoteProviderKind.TRANSLATION -> "translation"
    RemoteProviderKind.SCROBBLING -> "scrobbling"
}

@Composable
private fun DetailSection(title: String) {
    HorizontalDivider(modifier = Modifier.padding(top = 10.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun DetailAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = color,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
    }
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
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
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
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
