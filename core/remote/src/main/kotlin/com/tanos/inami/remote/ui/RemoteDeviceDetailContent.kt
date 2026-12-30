package com.tanos.inami.remote.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiActionRow
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.InamiFoldRow
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.remote.protocol.RemoteDownloadDto
import com.tanos.inami.remote.protocol.RemoteDownloadStatus
import com.tanos.inami.remote.protocol.RemoteProviderDto
import com.tanos.inami.remote.protocol.RemoteProviderKind

private enum class DetailConfirmation { CLEAR, FORGET }

private const val MAX_SHOWN_DOWNLOADS = 20

@Composable
internal fun RemoteDeviceDetailContent(
    detail: RemoteDeviceDetail,
    nowEpochMs: Long,
    error: String?,
    onDisconnect: () -> Unit,
    onClearCache: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    var confirm by rememberSaveable { mutableStateOf<DetailConfirmation?>(null) }
    val name = detail.device.displayName
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DeviceHero(detail, nowEpochMs, onDisconnect)
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        detail.downloads?.let { DownloadRows(it) }
        if (detail.access != null || detail.providers.isNotEmpty()) UsableRows(detail.access, detail.providers)
        DeviceRows(
            detail = detail,
            nowEpochMs = nowEpochMs,
            onClear = { confirm = DetailConfirmation.CLEAR },
            onForget = { confirm = DetailConfirmation.FORGET },
        )
    }
    when (confirm) {
        DetailConfirmation.CLEAR -> InamiConfirmDialog(
            title = "Clear the saved copy?",
            text = "The library, artwork and lyrics saved from $name are removed from this device. " +
                "Pairing is kept, and the library downloads again next time you connect.",
            confirmLabel = "Clear",
            onConfirm = {
                confirm = null
                haptic.successPulse()
                onClearCache()
            },
            onDismiss = { confirm = null },
            icon = Icons.Rounded.LayersClear,
            destructive = true,
        )
        DetailConfirmation.FORGET -> InamiConfirmDialog(
            title = "Forget $name?",
            text = "This device forgets the pairing and everything saved from $name. " +
                "To control it again, you'll need to pair and allow this device on $name.",
            confirmLabel = "Forget",
            onConfirm = {
                confirm = null
                haptic.successPulse()
                onForget()
            },
            onDismiss = { confirm = null },
            icon = Icons.Rounded.LinkOff,
            destructive = true,
        )
        null -> Unit
    }
}

@Composable
private fun DeviceHero(detail: RemoteDeviceDetail, nowEpochMs: Long, onDisconnect: () -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val device = detail.device
    Surface(
        shape = cardShape(32.dp),
        color = if (detail.active) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (detail.active) colors.onPrimaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InamiRowIcon(platformIcon(device.platform), containerColor = colors.primary, contentColor = colors.onPrimary)
                Text(
                    device.displayName,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
            }
            Text(
                listOf(
                    RemoteUiText.status(device.status),
                    when {
                        !detail.active -> "last connected ${RemoteUiText.ago(device.lastConnectedEpochMs, nowEpochMs).lowercase()}"
                        detail.lastSyncedEpochMs == null -> "not synced yet"
                        else -> "synced ${RemoteUiText.ago(detail.lastSyncedEpochMs, nowEpochMs)}"
                    },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (detail.active) {
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onDisconnect()
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.Rounded.LinkOff,
                        contentDescription = null,
                        modifier = Modifier.padding(end = ButtonDefaults.IconSpacing).size(ButtonDefaults.IconSize),
                    )
                    Text("Disconnect")
                }
            }
        }
    }
}

@Composable
private fun Rows(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListHeader(title)
        content()
    }
}

@Composable
private fun InfoRow(index: Int, count: Int, content: @Composable RowScope.() -> Unit) {
    SegmentedListItem(index = index, count = count, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, content = content)
}

@Composable
private fun DownloadRows(downloads: List<RemoteDownloadDto>) = Rows("Downloading there") {
    if (downloads.isEmpty()) InfoRow(0, 1) { InamiRowText("No downloads", null) }
    val shown = downloads.take(MAX_SHOWN_DOWNLOADS)
    shown.forEachIndexed { index, item -> key(item.id) { InfoRow(index, shown.size) { DownloadRow(item) } } }
}

@Composable
private fun RowScope.DownloadRow(item: RemoteDownloadDto) {
    val title = item.title.ifBlank { "Song" }
    if (item.status != RemoteDownloadStatus.RUNNING) {
        val failed = item.status == RemoteDownloadStatus.FAILED
        InamiRowText(
            title = title,
            detail = downloadStatus(item),
            detailColor = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val progress = item.progress
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (progress == null) {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        } else {
            val shown by animateFloatAsState(progress, InamiMotion.current.slowEffects(), label = "remoteDownload")
            LinearProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (progress != null) Text(downloadStatus(item), style = MaterialTheme.typography.labelLarge.tabularFigures())
}

@Composable
private fun UsableRows(access: String?, providers: List<RemoteProviderDto>) = Rows("What you can use") {
    val first = if (access == null) 0 else 1
    val count = first + providers.size
    if (access != null) {
        InfoRow(0, count) {
            Icon(Icons.Rounded.LibraryMusic, contentDescription = null)
            InamiRowText(access, null)
        }
    }
    providers.forEachIndexed { index, provider ->
        InfoRow(first + index, count) {
            Icon(if (provider.enabled) Icons.Rounded.Cloud else Icons.Rounded.CloudOff, contentDescription = null)
            InamiRowText(provider.name, providerKind(provider.kind) + if (provider.enabled) "" else " · off there")
        }
    }
}

@Composable
private fun DeviceRows(detail: RemoteDeviceDetail, nowEpochMs: Long, onClear: () -> Unit, onForget: () -> Unit) = Rows("This device") {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val count = if (showDetails) 4 else 3
    InamiActionRow(
        index = 0,
        count = count,
        title = "Clear saved copy",
        detail = "Downloads again next time",
        icon = Icons.Rounded.LayersClear,
        onClick = onClear,
    )
    InamiFoldRow(
        index = 1,
        count = count,
        title = "Technical details",
        icon = Icons.Rounded.Info,
        open = showDetails,
        onToggle = { showDetails = !showDetails },
    )
    if (showDetails) {
        InfoRow(2, count) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                technicalLines(detail, nowEpochMs).forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    InamiActionRow(
        index = count - 1,
        count = count,
        title = "Forget ${detail.device.displayName}",
        icon = Icons.Rounded.DeleteForever,
        tint = MaterialTheme.colorScheme.error,
        onClick = onForget,
    )
}

internal fun technicalLines(detail: RemoteDeviceDetail, nowEpochMs: Long): List<String> = buildList {
    add(RemoteUiText.platform(detail.device.platform))
    detail.protocolVersion?.let { add("Protocol v$it") }
    if (detail.active) detail.libraryRevision?.let { add("Library revision: $it") }
    val report = detail.diagnostics ?: return@buildList
    add("Inami ${report.serverVersion}")
    add("Connected devices: ${report.connectedDevices}")
    add("Songs being sent: ${report.activeTransfers}")
    val problem = report.lastErrorCode
    add(
        if (problem == null) {
            "No recent problems"
        } else {
            "Last problem: ${RemoteErrorMessages.forCode(problem, detail.device.displayName)} (${problem.name}), " +
                RemoteUiText.ago(report.lastErrorAtMs, nowEpochMs)
        },
    )
}

internal fun downloadStatus(item: RemoteDownloadDto): String = when (item.status) {
    RemoteDownloadStatus.QUEUED -> "Waiting"
    RemoteDownloadStatus.RUNNING -> item.progress?.let { "${(it * 100).toInt()}%" } ?: "Downloading"
    RemoteDownloadStatus.WAITING -> "Needs attention on the other device"
    RemoteDownloadStatus.DONE -> "Done"
    RemoteDownloadStatus.FAILED -> "Failed"
    RemoteDownloadStatus.CANCELLED -> "Cancelled"
    RemoteDownloadStatus.UNKNOWN -> "Waiting"
}

private fun providerKind(kind: RemoteProviderKind): String = when (kind) {
    RemoteProviderKind.STREAMING -> "Streaming"
    RemoteProviderKind.LYRICS -> "Lyrics"
    RemoteProviderKind.METADATA -> "Song info"
    RemoteProviderKind.TRANSLATION -> "Translation"
    RemoteProviderKind.SCROBBLING -> "Scrobbling"
}
