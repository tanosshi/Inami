package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.WorkflowSection
import com.tanos.inami.designsystem.component.WorkflowStatusCard
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.SyncProvider
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import java.text.DateFormat
import java.util.Date

@Composable
fun CrossSyncingScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Cross-syncing", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        CrossSyncingSettingsContent(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            viewModel = viewModel,
        )
    }
}

@Composable
fun CrossSyncingSettingsContent(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val syncState by viewModel.crossSyncState.collectAsStateWithLifecycle()
    val localPlaylists by viewModel.localPlaylists.collectAsStateWithLifecycle()
    val links by viewModel.crossSyncLinks.collectAsStateWithLifecycle()
    var selectedLocalId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedRemoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var linkDraft by remember { mutableStateOf<LinkDraft?>(null) }

    val connected = connection is YouTubeMusicConnection.Connected
    val providerSelected = SyncProvider.YOUTUBE_MUSIC in settings.crossSyncProviders
    val workflow = crossSyncWorkflow(
        enabled = settings.crossSyncEnabled,
        connected = connected,
        providerSelected = providerSelected,
        linkCount = links.size,
        syncState = syncState,
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
            WorkflowStatusCard(
                statusKey = workflow.key,
                icon = workflow.icon,
                title = workflow.title,
                supportingText = workflow.supportingText,
                animationSpeed = settings.animationSpeed,
                indeterminateProgress = syncState is CrossSyncUiState.Running,
            ) {
                if (settings.crossSyncEnabled && connected && providerSelected) {
                    Button(
                        onClick = viewModel::syncNow,
                        enabled = syncState !is CrossSyncUiState.Running,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        if (syncState is CrossSyncUiState.Running) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(end = 8.dp).size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(
                            if (syncState is CrossSyncUiState.Complete || syncState is CrossSyncUiState.Error) {
                                "Sync again"
                            } else {
                                "Sync now"
                            },
                        )
                    }
                }
            }

            WorkflowSection(
                title = "Provider",
                supportingText = "Connect and choose the source used for linked playlists.",
                animationSpeed = settings.animationSpeed,
            ) {
                SwitchRow(
                    title = "Enable cross-syncing",
                    subtitle = "Keep local and online playlists aligned.",
                    checked = settings.crossSyncEnabled,
                    onCheckedChange = viewModel::setCrossSyncEnabled,
                )
                if (settings.crossSyncEnabled) {
                    ChipRow {
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = providerSelected,
                            onClick = {
                                viewModel.setCrossSyncProviders(
                                    if (providerSelected) emptySet() else setOf(SyncProvider.YOUTUBE_MUSIC),
                                )
                            },
                            label = { Text("YouTube Music") },
                        )
                    }
                    if (!connected) {
                        Text(
                            "Connect YouTube Music in Settings before syncing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            if (settings.crossSyncEnabled) {
                val remotePlaylists =
                    (connection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
                val linkedLocalIds = links.mapTo(mutableSetOf()) { it.localPlaylistId }
                val linkedRemoteIds = links.mapTo(mutableSetOf()) { it.remotePlaylistId }
                val availableLocal = localPlaylists.filter { it.id !in linkedLocalIds }
                val availableRemote = remotePlaylists.filter { it.id !in linkedRemoteIds }

                WorkflowSection(
                    title = "Sync policy",
                    supportingText = "One source is primary. Missing tracks can stay online or download locally.",
                    animationSpeed = settings.animationSpeed,
                ) {
                if (links.isEmpty()) {
                    Text(
                        "Choose one playlist from each side. The first online load stamps every " +
                            "song in the linked playlist with the current added date.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    links.forEach { link ->
                        val localName = localPlaylists.firstOrNull { it.id == link.localPlaylistId }?.name
                            ?: "Local playlist ${link.localPlaylistId}"
                        val remoteName = remotePlaylists.firstOrNull { it.id == link.remotePlaylistId }?.title
                            ?: "YouTube Music playlist"
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("$localName ↔ $remoteName", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Primary: ${if (link.primary == CrossSyncPrimary.YOUTUBE_MUSIC) "YouTube Music" else "Local"} • " +
                                        if (link.missingTrackPolicy == CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD) {
                                            "Download missing"
                                        } else {
                                            "Show online"
                                        },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Last sync: ${formatLastSync(link.lastSyncedAtSec)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { linkDraft = LinkDraft.from(link) }, shapes = ButtonDefaults.shapes()) {
                                Text("Open")
                            }
                        }
                    }
                }

                }

                WorkflowSection(
                    title = "Playlist links",
                    supportingText = "Choose one unlinked playlist from each side.",
                    animationSpeed = settings.animationSpeed,
                ) {
                    Text("Local custom playlist", style = MaterialTheme.typography.titleSmall)
                if (availableLocal.isEmpty()) {
                    Text("No unlinked local playlists available.", style = MaterialTheme.typography.bodySmall)
                } else {
                    ChipRow {
                        availableLocal.forEach { playlist ->
                            FilterChip(
                                shape = RoundedCornerShape(32.dp),
                                selected = selectedLocalId == playlist.id,
                                onClick = { selectedLocalId = playlist.id },
                                label = { Text(playlist.name) },
                            )
                        }
                    }
                }

                    Text("YouTube Music playlist", style = MaterialTheme.typography.titleSmall)
                if (availableRemote.isEmpty()) {
                    Text("No unlinked online playlists available.", style = MaterialTheme.typography.bodySmall)
                } else {
                    ChipRow {
                        availableRemote.forEach { playlist ->
                            FilterChip(
                                shape = RoundedCornerShape(32.dp),
                                selected = selectedRemoteId == playlist.id,
                                onClick = { selectedRemoteId = playlist.id },
                                label = { Text(playlist.title) },
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        linkDraft = LinkDraft(
                            localPlaylistId = requireNotNull(selectedLocalId),
                            remotePlaylistId = requireNotNull(selectedRemoteId),
                        )
                    },
                    enabled = selectedLocalId != null && selectedRemoteId != null,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Link and sync")
                }


                }

                WorkflowSection(
                    title = "Schedule",
                    supportingText = "Choose when linked playlists update.",
                    animationSpeed = settings.animationSpeed,
                ) {
                ChipRow {
                    CrossSyncTrigger.entries.forEach { option ->
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = settings.crossSyncTrigger == option,
                            enabled = option != CrossSyncTrigger.PERIODIC,
                            onClick = { viewModel.setCrossSyncTrigger(option) },
                            label = { Text(triggerLabel(option)) },
                        )
                    }
                }
                }
            }
        }

    linkDraft?.let { draft ->
        val localName = localPlaylists.firstOrNull { it.id == draft.localPlaylistId }?.name
            ?: "Local playlist"
        val remoteName = (connection as? YouTubeMusicConnection.Connected)?.library?.playlists
            ?.firstOrNull { it.id == draft.remotePlaylistId }?.title
            ?: "YouTube Music playlist"
        AlertDialog(
            onDismissRequest = { linkDraft = null },
            title = { Text("Playlist sync policy") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("$localName ↔ $remoteName")
                    Text("Which playlist is primary?", style = MaterialTheme.typography.titleSmall)
                    ChipRow {
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = draft.primary == CrossSyncPrimary.YOUTUBE_MUSIC,
                            onClick = { linkDraft = draft.copy(primary = CrossSyncPrimary.YOUTUBE_MUSIC) },
                            label = { Text("YouTube Music") },
                        )
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = draft.primary == CrossSyncPrimary.LOCAL,
                            onClick = { linkDraft = draft.copy(primary = CrossSyncPrimary.LOCAL) },
                            label = { Text("Local playlist") },
                        )
                    }
                    Text(
                        if (draft.primary == CrossSyncPrimary.YOUTUBE_MUSIC) {
                            "The local playlist mirrors YouTube Music: missing online tracks are added and extra local songs are removed."
                        } else {
                            "The local playlist stays unchanged and is treated as the authoritative copy."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Missing online music", style = MaterialTheme.typography.titleSmall)
                    ChipRow {
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = draft.missingTrackPolicy == CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                            onClick = {
                                linkDraft = draft.copy(
                                    missingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                                )
                            },
                            label = { Text("Show online only") },
                        )
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = draft.missingTrackPolicy == CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD,
                            onClick = {
                                linkDraft = draft.copy(
                                    missingTrackPolicy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD,
                                )
                            },
                            label = { Text("Download and add") },
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.linkPlaylists(
                        draft.localPlaylistId,
                        draft.remotePlaylistId,
                        draft.primary,
                        draft.missingTrackPolicy,
                    )
                    selectedLocalId = null
                    selectedRemoteId = null
                    linkDraft = null
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Set primary and sync") }
            },
            dismissButton = {
                Row {
                    if (draft.existing) {
                        TextButton(onClick = {
                            viewModel.unlinkPlaylist(draft.localPlaylistId)
                            linkDraft = null
                        },
                            shapes = ButtonDefaults.shapes(),) { Text("Unlink") }
                    }
                    TextButton(onClick = { linkDraft = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                }
            },
        )
    }
}

private data class LinkDraft(
    val localPlaylistId: Long,
    val remotePlaylistId: String,
    val primary: CrossSyncPrimary = CrossSyncPrimary.YOUTUBE_MUSIC,
    val missingTrackPolicy: CrossSyncMissingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
    val existing: Boolean = false,
) {
    companion object {
        fun from(link: CrossSyncPlaylistLink) = LinkDraft(
            localPlaylistId = link.localPlaylistId,
            remotePlaylistId = link.remotePlaylistId,
            primary = link.primary,
            missingTrackPolicy = link.missingTrackPolicy,
            existing = true,
        )
    }
}

internal data class CrossSyncWorkflow(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val supportingText: String,
)

internal fun crossSyncWorkflow(
    enabled: Boolean,
    connected: Boolean,
    providerSelected: Boolean,
    linkCount: Int,
    syncState: CrossSyncUiState,
): CrossSyncWorkflow = when {
    !enabled -> CrossSyncWorkflow(
        key = "disabled",
        icon = Icons.Filled.Sync,
        title = "Cross-sync is disabled",
        supportingText = "Enable it to connect local and online playlists.",
    )
    !connected || !providerSelected -> CrossSyncWorkflow(
        key = "needs_connection",
        icon = Icons.Filled.Sync,
        title = "Needs connection",
        supportingText = if (!connected) {
            "Connect YouTube Music in Settings."
        } else {
            "Select YouTube Music as a provider."
        },
    )
    syncState is CrossSyncUiState.Running -> CrossSyncWorkflow(
        key = "running",
        icon = Icons.Filled.Sync,
        title = "Syncing playlists",
        supportingText = "Each linked playlist is processed independently.",
    )
    syncState is CrossSyncUiState.Complete -> CrossSyncWorkflow(
        key = "complete",
        icon = Icons.Filled.CheckCircle,
        title = "Sync complete",
        supportingText = syncState.report.playlistsSynced.toString() + " playlists • " +
            syncState.report.tracksMatched + " matched • " +
            syncState.report.tracksNotFound + " not found" +
            if (syncState.report.downloadsQueued > 0) {
                " • " + syncState.report.downloadsQueued + " downloads queued"
            } else {
                ""
            },
    )
    syncState is CrossSyncUiState.Error -> CrossSyncWorkflow(
        key = "error",
        icon = Icons.Filled.ErrorOutline,
        title = "Sync needs attention",
        supportingText = syncState.message,
    )
    else -> CrossSyncWorkflow(
        key = "ready",
        icon = Icons.Filled.Sync,
        title = "Ready to sync",
        supportingText = if (linkCount == 0) {
            "Link a local and YouTube Music playlist to begin."
        } else {
            linkCount.toString() + " linked " +
                if (linkCount == 1) "playlist ready." else "playlists ready."
        },
    )
}

private fun formatLastSync(epochSec: Long?): String = epochSec?.let {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it * 1_000))
} ?: "Never"

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

private fun triggerLabel(trigger: CrossSyncTrigger): String = when (trigger) {
    CrossSyncTrigger.MANUAL -> "Manual"
    CrossSyncTrigger.ON_LAUNCH -> "On launch"
    CrossSyncTrigger.PERIODIC -> "Periodic (soon)"
}
