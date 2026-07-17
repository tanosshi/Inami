package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.YouTubeMusicPlaylist

@Composable
fun BulkPlaylistImportScreen(
    onNavigateUp: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenYouTubeLogin: () -> Unit,
    onViewPlaylist: (YouTubeMusicPlaylist) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val items by viewModel.bulkImportItems.collectAsStateWithLifecycle()
    var urls by rememberSaveable { mutableStateOf("") }
    val haptic = LocalHapticController.current

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            InamiTopBar(
                title = "Import online playlists",
                onNavigateUp = onNavigateUp,
            )
            AnimatedContent(
                targetState = items.isNotEmpty(),
                transitionSpec = {
                    (fadeIn() + slideInHorizontally { it / 7 })
                        .togetherWith(fadeOut() + slideOutHorizontally { -it / 7 })
                },
                label = "bulk_playlist_import_stage",
                modifier = Modifier.weight(1f),
            ) { showResults ->
                if (showResults) {
                    BulkImportResults(
                        items = items,
                        onRetry = {
                            haptic.quickClick()
                            viewModel.retryBulkPlaylistImport(it)
                        },
                        onView = {
                            haptic.quickClick()
                            onViewPlaylist(it)
                        },
                        onImportMore = {
                            haptic.sectionOpen()
                            viewModel.clearBulkPlaylistImport()
                            urls = ""
                        },
                    )
                } else {
                    BulkImportInput(
                        urls = urls,
                        onUrlsChange = { urls = it },
                        engineEnabled = settings.streamingEnabled,
                        loggedIn = connection is YouTubeMusicConnection.Connected,
                        onOpenSettings = {
                            haptic.quickClick()
                            onOpenSettings()
                        },
                        onOpenYouTubeLogin = {
                            haptic.quickClick()
                            onOpenYouTubeLogin()
                        },
                        onImport = {
                            haptic.sectionOpen()
                            viewModel.startBulkPlaylistImport(urls)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BulkImportInput(
    urls: String,
    onUrlsChange: (String) -> Unit,
    engineEnabled: Boolean,
    loggedIn: Boolean,
    onOpenSettings: () -> Unit,
    onOpenYouTubeLogin: () -> Unit,
    onImport: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Add playlists without downloading",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Paste one public YouTube Music playlist URL per line. Songs stay online and appear in Playlists.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        )
                    }
                }

                if (!engineEnabled) {
                    RequirementCard(
                        message = "YouTube engine is not enabled, please enable it in settings to import YouTube playlists",
                        action = "Go to settings",
                        onAction = onOpenSettings,
                    )
                } else if (!loggedIn) {
                    RequirementCard(
                        message = "You are not logged in to YouTube, please log in to import YouTube playlists",
                        action = "Log in",
                        onAction = onOpenYouTubeLogin,
                    )
                    Text(
                        text = "Public playlist URLs can still be imported without signing in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                OutlinedTextField(
                    value = urls,
                    onValueChange = onUrlsChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Playlist URLs") },
                    placeholder = {
                        Text(
                            "https://music.youtube.com/playlist?list=…\nhttps://music.youtube.com/playlist?list=…",
                        )
                    },
                    supportingText = {
                        val count = urls.lineSequence().count { it.isNotBlank() }
                        Text(if (count == 0) "One URL per line" else "$count URL${if (count == 1) "" else "s"}")
                    },
                    minLines = 6,
                    maxLines = 12,
                    enabled = engineEnabled,
                )
                Button(
                    onClick = onImport,
                    enabled = engineEnabled && urls.lineSequence().any { it.isNotBlank() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Import")
                }
            }
        }
    }
}

@Composable
private fun RequirementCard(
    message: String,
    action: String,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.CloudOff, contentDescription = null)
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = onAction) {
                Text(action)
            }
        }
    }
}

@Composable
private fun BulkImportResults(
    items: List<BulkPlaylistImportItem>,
    onRetry: (String) -> Unit,
    onView: (YouTubeMusicPlaylist) -> Unit,
    onImportMore: () -> Unit,
) {
    val expandedErrors = androidx.compose.runtime.remember { mutableStateMapOf<String, Boolean>() }
    val active = items.count {
        it.status == BulkPlaylistImportStatus.PENDING ||
            it.status == BulkPlaylistImportStatus.IMPORTING
    }
    val succeeded = items.count { it.status == BulkPlaylistImportStatus.SUCCEEDED }
    val failed = items.count { it.status == BulkPlaylistImportStatus.FAILED }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (active > 0) "Importing playlists" else "Import complete",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "$succeeded imported · $failed failed${if (active > 0) " · $active remaining" else ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (active > 0) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        OutlinedButton(onClick = onImportMore) {
                            Text("Import more")
                        }
                    }
                }
            }
        }
        items(
            items = items,
            key = { it.request.key },
        ) { item ->
            BulkImportResultCard(
                item = item,
                expanded = expandedErrors[item.request.key] == true,
                onToggleExpanded = {
                    if (item.status == BulkPlaylistImportStatus.FAILED) {
                        expandedErrors[item.request.key] = expandedErrors[item.request.key] != true
                    }
                },
                onRetry = { onRetry(item.request.key) },
                onView = onView,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
            )
        }
    }
}

@Composable
private fun BulkImportResultCard(
    item: BulkPlaylistImportItem,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onRetry: () -> Unit,
    onView: (YouTubeMusicPlaylist) -> Unit,
    modifier: Modifier = Modifier,
) {
    val error = item.error.orEmpty()
    Surface(
        modifier = modifier
            .animateContentSize()
            .clickable(
                enabled = item.status == BulkPlaylistImportStatus.FAILED,
                onClick = onToggleExpanded,
            ),
        shape = RoundedCornerShape(22.dp),
        color = when (item.status) {
            BulkPlaylistImportStatus.SUCCEEDED -> MaterialTheme.colorScheme.primaryContainer
            BulkPlaylistImportStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (item.status) {
                    BulkPlaylistImportStatus.IMPORTING,
                    BulkPlaylistImportStatus.PENDING,
                    -> CircularProgressIndicator(modifier = Modifier.size(40.dp), strokeWidth = 3.dp)

                    BulkPlaylistImportStatus.SUCCEEDED -> {
                        val playlist = item.playlist
                        if (playlist?.thumbnailUrl != null) {
                            ArtworkImage(
                                model = playlist.thumbnailUrl,
                                contentDescription = null,
                                modifier = Modifier.size(52.dp),
                                shape = RoundedCornerShape(14.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }

                    BulkPlaylistImportStatus.FAILED -> Icon(
                        imageVector = Icons.Filled.Error,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.playlist?.title
                            ?: item.request.playlistId
                            ?: "Invalid playlist URL",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when (item.status) {
                            BulkPlaylistImportStatus.PENDING -> "Waiting"
                            BulkPlaylistImportStatus.IMPORTING -> "Loading playlist"
                            BulkPlaylistImportStatus.SUCCEEDED -> {
                                val count = item.playlist?.trackCount
                                if (count == null) "Imported as online playlist" else "$count songs · Online"
                            }
                            BulkPlaylistImportStatus.FAILED -> error
                                .lineSequence()
                                .firstOrNull()
                                .orEmpty()
                                .take(96)
                                .ifBlank { "Import failed" }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AnimatedVisibility(visible = expanded && error.isNotBlank()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            when (item.status) {
                BulkPlaylistImportStatus.SUCCEEDED -> item.playlist?.let { playlist ->
                    Button(
                        onClick = { onView(playlist) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("View")
                    }
                }

                BulkPlaylistImportStatus.FAILED -> {
                    OutlinedButton(
                        onClick = onRetry,
                        enabled = item.request.playlistId != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Retry")
                    }
                }

                else -> Unit
            }
        }
    }
}
