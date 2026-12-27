package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.SpotifyCollection
import com.tanos.inami.model.YouTubeMusicPlaylist

@Composable
fun BulkPlaylistImportScreen(
    onNavigateUp: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenYouTubeLogin: () -> Unit,
    onViewPlaylist: (YouTubeMusicPlaylist) -> Unit,
    onViewLocalPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val loggedIn by viewModel.youtubeMusicLoggedIn.collectAsStateWithLifecycle()
    val items by viewModel.bulkImportItems.collectAsStateWithLifecycle()
    var urls by rememberSaveable { mutableStateOf("") }
    val haptic = LocalHapticController.current

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            InamiTopBar(
                title = "Import playlists",
                onNavigateUp = onNavigateUp,
            )
            val motion = InamiMotion.current
            AnimatedContent(
                targetState = items.isNotEmpty(),
                transitionSpec = {
                    (fadeIn(motion.effects()) + slideInHorizontally(motion.spatial()) { it / 8 })
                        .togetherWith(fadeOut(motion.effects()) + slideOutHorizontally(motion.spatial()) { -it / 8 })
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
                        onViewLocal = {
                            haptic.quickClick()
                            onViewLocalPlaylist(it)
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
                        loggedIn = loggedIn,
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
    val lineCount = urls.lineSequence().count { it.isNotBlank() }
    val requests = remember(urls) { parseBulkPlaylistRequests(urls) }
    val validCount = requests.count { it.validationError == null }
    val invalidCount = requests.count { it.validationError != null }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1080.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ImportAccessCard(
                        engineEnabled = engineEnabled,
                        loggedIn = loggedIn,
                        onOpenSettings = onOpenSettings,
                        onOpenYouTubeLogin = onOpenYouTubeLogin,
                    )
                    UrlEditorCard(
                        urls = urls,
                        onUrlsChange = onUrlsChange,
                        lineCount = lineCount,
                        validCount = validCount,
                        invalidCount = invalidCount,
                        engineEnabled = engineEnabled,
                        onImport = onImport,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportAccessCard(
    engineEnabled: Boolean,
    loggedIn: Boolean,
    onOpenSettings: () -> Unit,
    onOpenYouTubeLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val blocked = !engineEnabled
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShapes.largeIncreased,
        color = if (blocked) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = if (blocked) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = badgeShape,
                color = if (blocked) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (blocked) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
            ) {
                Icon(
                    imageVector = if (blocked) Icons.Filled.CloudOff else Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.padding(9.dp).size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = when {
                        blocked -> "Streaming is off"
                        loggedIn -> "YouTube connected"
                        else -> "Public imports are ready"
                    },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                Text(
                    text = when {
                        blocked -> "Enable streaming before importing links."
                        loggedIn -> "Public and account-accessible playlists can be resolved."
                        else -> "Signed out is fine for public links. Sign in for restricted playlists."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                blocked -> TextButton(onClick = onOpenSettings, shapes = ButtonDefaults.shapes()) { Text("Settings") }
                !loggedIn -> TextButton(onClick = onOpenYouTubeLogin, shapes = ButtonDefaults.shapes()) { Text("Sign in") }
            }
        }
    }
}

@Composable
private fun UrlEditorCard(
    urls: String,
    onUrlsChange: (String) -> Unit,
    lineCount: Int,
    validCount: Int,
    invalidCount: Int,
    engineEnabled: Boolean,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Playlist links",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        text = "One URL per line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = badgeShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = if (lineCount == 0) "EMPTY" else "$lineCount FOUND",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                }
            }
            OutlinedTextField(
                value = urls,
                onValueChange = onUrlsChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 190.dp),
                label = { Text("Playlist or album links") },
                placeholder = {
                    Text(
                        "https://music.youtube.com/playlist?list=…\n" +
                            "https://open.spotify.com/playlist/…\n" +
                            "https://open.spotify.com/album/…\n" +
                            "https://youtube.com/playlist?list=…",
                    )
                },
                supportingText = {
                    Text(
                        when {
                            lineCount == 0 -> "Paste links here to begin"
                            invalidCount > 0 -> "$validCount ready · $invalidCount invalid"
                            else -> "$validCount ready to import"
                        },
                    )
                },
                minLines = 5,
                maxLines = 10,
                enabled = engineEnabled,
                shape = cardShapes.largeIncreased,
            )
            Text(
                text = "Spotify songs are matched to YouTube Music so they can play. " +
                    "Duplicate links in this list are combined automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onImport,
                enabled = engineEnabled && lineCount > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
                shape = cardShapes.largeIncreased,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text(
                    text = if (lineCount == 0) {
                        "Import"
                    } else {
                        "Import $lineCount link${if (lineCount == 1) "" else "s"}"
                    },
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}

@Composable
private fun BulkImportResults(
    items: List<BulkPlaylistImportItem>,
    onRetry: (String) -> Unit,
    onView: (YouTubeMusicPlaylist) -> Unit,
    onViewLocal: (Long) -> Unit,
    onImportMore: () -> Unit,
) {
    val expandedErrors = remember { mutableStateMapOf<String, Boolean>() }
    val active = items.count {
        it.status == BulkPlaylistImportStatus.PENDING ||
            it.status == BulkPlaylistImportStatus.IMPORTING
    }
    val succeeded = items.count { it.status == BulkPlaylistImportStatus.SUCCEEDED }
    val failed = items.count { it.status == BulkPlaylistImportStatus.FAILED }
    val finished = succeeded + failed
    val progress = if (items.isEmpty()) 0f else finished.toFloat() / items.size

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 360.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1120.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ImportSummaryCard(
                    total = items.size,
                    active = active,
                    succeeded = succeeded,
                    failed = failed,
                    progress = progress,
                    onImportMore = onImportMore,
                )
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
                    onViewLocal = onViewLocal,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ImportSummaryCard(
    total: Int,
    active: Int,
    succeeded: Int,
    failed: Int,
    progress: Float,
    onImportMore: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Box(
            modifier = Modifier.background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ),
            ),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = badgeShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Icon(
                            imageVector = if (active > 0) Icons.Filled.Refresh else Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.padding(10.dp).size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (active > 0) "Importing playlists" else "Import complete",
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = if (active > 0) {
                                "$active of $total still in progress"
                            } else {
                                "$succeeded added${if (failed > 0) " · $failed need attention" else ""}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f),
                        )
                    }
                    FilledTonalButton(onClick = onImportMore, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("More", modifier = Modifier.padding(start = 6.dp))
                    }
                }
                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.48f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SummaryStat("TOTAL", total, Modifier.weight(1f))
                    SummaryStat("ADDED", succeeded, Modifier.weight(1f))
                    SummaryStat("FAILED", failed, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = cardShapes.large,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.58f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    onViewLocal: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val error = item.error.orEmpty()
    val failed = item.status == BulkPlaylistImportStatus.FAILED
    Surface(
        modifier = modifier
            .animateContentSize(InamiMotion.current.spatial())
            .clickable(enabled = failed, onClick = onToggleExpanded),
        shape = cardShapes.extraLarge,
        color = if (failed) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (failed) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    ) {
        RevealColumn(
            modifier = Modifier.padding(16.dp),
            spacing = 14.dp,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ResultArtwork(item)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ResultStatusLabel(item.status)
                    Text(
                        text = item.playlist?.title
                            ?: item.request.playlistId
                            ?: "Invalid playlist URL",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = resultSubtitle(item, error),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) {
                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.78f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AnimatedVisibility(visible = failed && expanded && error.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = cardShapes.large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            when (item.status) {
                BulkPlaylistImportStatus.SUCCEEDED -> {
                    val localId = item.localPlaylistId
                    val playlist = item.playlist
                    if (localId != null || playlist != null) {
                        Button(
                            onClick = { if (localId != null) onViewLocal(localId) else playlist?.let(onView) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = cardShapes.large,
                        ) {
                            Text("Open playlist", modifier = Modifier.weight(1f))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                        }
                    }
                }

                BulkPlaylistImportStatus.FAILED -> {
                    OutlinedButton(
                        onClick = onRetry,
                        enabled = item.request.playlistId != null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = cardShapes.large,
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Text("Retry", modifier = Modifier.padding(start = 8.dp))
                    }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun ResultArtwork(item: BulkPlaylistImportItem) {
    val playlist = item.playlist
    if (item.status == BulkPlaylistImportStatus.SUCCEEDED && playlist?.thumbnailUrl != null) {
        ArtworkImage(
            model = playlist.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.size(58.dp),
            shape = partShape(CornerPart.LIST_COVER, 32.dp),
        )
        return
    }

    val icon: ImageVector = when (item.status) {
        BulkPlaylistImportStatus.PENDING -> Icons.Filled.MusicNote
        BulkPlaylistImportStatus.IMPORTING -> Icons.Filled.Refresh
        BulkPlaylistImportStatus.SUCCEEDED -> Icons.Filled.CheckCircle
        BulkPlaylistImportStatus.FAILED -> Icons.Filled.Error
    }
    Surface(
        shape = cardShapes.largeIncreased,
        color = when (item.status) {
            BulkPlaylistImportStatus.FAILED -> MaterialTheme.colorScheme.error
            BulkPlaylistImportStatus.SUCCEEDED -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.secondaryContainer
        },
        contentColor = when (item.status) {
            BulkPlaylistImportStatus.FAILED -> MaterialTheme.colorScheme.onError
            BulkPlaylistImportStatus.SUCCEEDED -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSecondaryContainer
        },
    ) {
        Box(
            modifier = Modifier.size(58.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (item.status == BulkPlaylistImportStatus.IMPORTING) {
                LoadingIndicator(modifier = Modifier.size(28.dp))
            } else {
                Icon(icon, contentDescription = null, modifier = Modifier.size(27.dp))
            }
        }
    }
}

@Composable
private fun ResultStatusLabel(status: BulkPlaylistImportStatus) {
    val text = when (status) {
        BulkPlaylistImportStatus.PENDING -> "WAITING"
        BulkPlaylistImportStatus.IMPORTING -> "IMPORTING"
        BulkPlaylistImportStatus.SUCCEEDED -> "ADDED"
        BulkPlaylistImportStatus.FAILED -> "FAILED"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmallEmphasized,
        color = when (status) {
            BulkPlaylistImportStatus.FAILED -> MaterialTheme.colorScheme.error
            BulkPlaylistImportStatus.SUCCEEDED -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.secondary
        },
    )
}

private fun resultSubtitle(
    item: BulkPlaylistImportItem,
    error: String,
): String = when (item.status) {
    BulkPlaylistImportStatus.PENDING -> "Queued for import"
    BulkPlaylistImportStatus.IMPORTING -> if (item.request.source == BulkPlaylistSource.SPOTIFY) {
        "Matching songs on YouTube Music"
    } else {
        "Reading the playlist"
    }
    BulkPlaylistImportStatus.SUCCEEDED -> {
        val count = item.playlist?.trackCount
        val base = when {
            item.request.source == BulkPlaylistSource.SPOTIFY && count != null -> "${countOf(count, "song")} · Spotify ${SpotifyCollection.ofKey(item.request.playlistId.orEmpty())?.kind ?: "playlist"}"
            count == null -> "Added as an online playlist"
            else -> "${countOf(count, "song")} · Online playlist"
        }
        item.note?.let { "$base · $it" } ?: base
    }
    BulkPlaylistImportStatus.FAILED -> error
        .lineSequence()
        .firstOrNull()
        .orEmpty()
        .take(120)
        .ifBlank { "Import failed" }
}
