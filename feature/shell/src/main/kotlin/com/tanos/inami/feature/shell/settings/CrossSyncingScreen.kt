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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.SyncProvider
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncMissingTrackPolicy

@Composable
fun CrossSyncingScreen(
    onNavigateUp: () -> Unit,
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

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Cross-syncing", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SwitchRow(
                title = "Enable cross-syncing",
                subtitle = "Keep your library and your music account playlists in sync.",
                checked = settings.crossSyncEnabled,
                onCheckedChange = viewModel::setCrossSyncEnabled,
            )

            if (settings.crossSyncEnabled) {
                val providers = settings.crossSyncProviders

                SectionLabel("Providers")
                ChipRow {
                    FilterChip(
                        selected = SyncProvider.YOUTUBE_MUSIC in providers,
                        onClick = {
                            viewModel.setCrossSyncProviders(
                                if (SyncProvider.YOUTUBE_MUSIC in providers) {
                                    providers - SyncProvider.YOUTUBE_MUSIC
                                } else {
                                    providers + SyncProvider.YOUTUBE_MUSIC
                                },
                            )
                        },
                        label = { Text("YouTube Music") },
                    )
                    FilterChip(
                        selected = false,
                        enabled = false,
                        onClick = {},
                        label = { Text("Spotify (soon)") },
                    )
                }

                val remotePlaylists =
                    (connection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
                val linkedLocalIds = links.mapTo(mutableSetOf()) { it.localPlaylistId }
                val linkedRemoteIds = links.mapTo(mutableSetOf()) { it.remotePlaylistId }
                val availableLocal = localPlaylists.filter { it.id !in linkedLocalIds }
                val availableRemote = remotePlaylists.filter { it.id !in linkedRemoteIds }

                SectionLabel("Linked playlists")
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
                            }
                            TextButton(onClick = { linkDraft = LinkDraft.from(link) }) {
                                Text("Open")
                            }
                        }
                    }
                }

                SectionLabel("Local custom playlist")
                if (availableLocal.isEmpty()) {
                    Text("No unlinked local playlists available.", style = MaterialTheme.typography.bodySmall)
                } else {
                    ChipRow {
                        availableLocal.forEach { playlist ->
                            FilterChip(
                                selected = selectedLocalId == playlist.id,
                                onClick = { selectedLocalId = playlist.id },
                                label = { Text(playlist.name) },
                            )
                        }
                    }
                }

                SectionLabel("YouTube Music playlist")
                if (availableRemote.isEmpty()) {
                    Text("No unlinked online playlists available.", style = MaterialTheme.typography.bodySmall)
                } else {
                    ChipRow {
                        availableRemote.forEach { playlist ->
                            FilterChip(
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
                ) {
                    Text("Link and sync")
                }

                SectionLabel("Run sync")
                Text(
                    "YouTube Music playlists are matched to songs already in your on-device library. " +
                        "Running sync again updates the same playlists.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = viewModel::syncNow,
                    enabled = connection is YouTubeMusicConnection.Connected &&
                        SyncProvider.YOUTUBE_MUSIC in providers &&
                        syncState !is CrossSyncUiState.Running,
                ) {
                    if (syncState is CrossSyncUiState.Running) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 8.dp).size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    Text(if (syncState is CrossSyncUiState.Running) "Syncing…" else "Sync now")
                }
                when (val state = syncState) {
                    is CrossSyncUiState.Complete -> Text(
                        "Synced ${state.report.playlistsSynced} playlists: " +
                            "${state.report.tracksMatched} songs matched, " +
                            "${state.report.tracksNotFound} not found" +
                            if (state.report.playlistsFailed > 0) {
                                ", ${state.report.playlistsFailed} playlists failed."
                            } else if (state.report.downloadsQueued > 0) {
                                ", ${state.report.downloadsQueued} downloads queued."
                            } else {
                                "."
                            },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    is CrossSyncUiState.Error -> Text(
                        state.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    CrossSyncUiState.Idle, CrossSyncUiState.Running -> Unit
                }
                if (connection !is YouTubeMusicConnection.Connected) {
                    Text(
                        "Connect YouTube Music in Settings before syncing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                SectionLabel("When to sync")
                ChipRow {
                    CrossSyncTrigger.entries.forEach { option ->
                        FilterChip(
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
                            selected = draft.primary == CrossSyncPrimary.YOUTUBE_MUSIC,
                            onClick = { linkDraft = draft.copy(primary = CrossSyncPrimary.YOUTUBE_MUSIC) },
                            label = { Text("YouTube Music") },
                        )
                        FilterChip(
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
                            selected = draft.missingTrackPolicy == CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                            onClick = {
                                linkDraft = draft.copy(
                                    missingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                                )
                            },
                            label = { Text("Show online only") },
                        )
                        FilterChip(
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
                }) { Text("Set primary and sync") }
            },
            dismissButton = {
                Row {
                    if (draft.existing) {
                        TextButton(onClick = {
                            viewModel.unlinkPlaylist(draft.localPlaylistId)
                            linkDraft = null
                        }) { Text("Unlink") }
                    }
                    TextButton(onClick = { linkDraft = null }) { Text("Cancel") }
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

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
}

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
