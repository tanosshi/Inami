package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiNoticeDialog
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistImportStateDialog(
    state: PlaylistImportState,
    onDismiss: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onResolveNotFound: ((Long, PlaylistImportLog) -> Unit)? = null,
) {
    when (val current = state) {
        PlaylistImportState.Idle -> Unit
        PlaylistImportState.Importing -> AlertDialog(
            onDismissRequest = {},
            icon = { LoadingIndicator(Modifier.size(48.dp)) },
            title = { Text("Importing playlist", style = MaterialTheme.typography.headlineSmallEmphasized) },
            text = { Text("Looking for its songs in your library") },
            confirmButton = {},
        )
        is PlaylistImportState.Complete -> PlaylistImportReportSheet(
            playlistName = current.playlistName,
            log = current.log,
            onDismiss = onDismiss,
            onOpenPlaylist = {
                onDismiss()
                onOpenPlaylist(current.playlistId)
            },
            onResolveNotFound = if (onResolveNotFound != null && current.log.notFound.isNotEmpty()) {
                {
                    onResolveNotFound(current.playlistId, current.log)
                    onDismiss()
                }
            } else {
                null
            },
        )
        is PlaylistImportState.Error -> InamiNoticeDialog(
            title = current.title,
            text = current.message,
            onDismiss = onDismiss,
            icon = Icons.Rounded.ErrorOutline,
            isError = true,
        )
    }
}

@Composable
fun PlaylistImportReportSheet(
    playlistName: String,
    log: PlaylistImportLog,
    onDismiss: () -> Unit,
    onOpenPlaylist: (() -> Unit)? = null,
    onResolveNotFound: (() -> Unit)? = null,
) {
    InamiSheet(
        title = "“$playlistName” imported",
        subtitle = "From ${log.sourceName}",
        onDismiss = onDismiss,
        scrollable = false,
    ) {
        ImportReport(log, onOpenPlaylist, onResolveNotFound, Modifier.weight(1f, fill = false))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportReport(
    log: PlaylistImportLog,
    onOpenPlaylist: (() -> Unit)?,
    onResolveNotFound: (() -> Unit)?,
    listModifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val added = remember(log) { log.added }
    val missing = remember(log) { log.notFound }
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CountTile(added.size, "added", colors.primaryContainer, colors.onPrimaryContainer, Modifier.weight(1f))
        CountTile(missing.size, "not found", colors.surfaceContainerHighest, colors.onSurface, Modifier.weight(1f))
    }
    if (added.isNotEmpty() || missing.isNotEmpty()) {
        LazyColumn(listModifier, verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            if (missing.isNotEmpty()) {
                val offset = if (onResolveNotFound != null) 1 else 0
                item { SegmentedListHeader("Not found") }
                if (onResolveNotFound != null) {
                    item {
                        FindOnlineRow(missing.size + offset) {
                            haptic.quickClick()
                            onResolveNotFound()
                        }
                    }
                }
                entries("missing", missing, offset) { it.sourceEntry.substringAfterLast('/').substringAfterLast('\\') to null }
            }
            if (added.isNotEmpty()) {
                item { SegmentedListHeader("Added") }
                entries("added", added, offset = 0) { it.matchedTitle.orEmpty() to it.matchedArtist }
            }
        }
    }
    if (onOpenPlaylist != null) {
        Button(
            onClick = {
                haptic.quickClick()
                onOpenPlaylist()
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
            shapes = buttonShapesFor(ButtonDefaults.MediumContainerHeight),
        ) { Text("Open playlist", style = MaterialTheme.typography.titleMediumEmphasized) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CountTile(count: Int, label: String, container: Color, content: Color, modifier: Modifier) {
    Surface(modifier.semantics(mergeDescendants = true) {}, shape = cardShapes.largeIncreased, color = container, contentColor = content) {
        Column(Modifier.padding(16.dp)) {
            Text("%,d".format(count), style = MaterialTheme.typography.displaySmallEmphasized, maxLines = 1)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun FindOnlineRow(count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(index = 0, count = count, onClick = onClick, containerColor = colors.secondaryContainer) {
        InamiRowIcon(Icons.Rounded.TravelExplore, containerColor = colors.secondary, contentColor = colors.onSecondary)
        InamiRowText(
            title = "Find these online",
            detail = "Looks for the missing songs in your online sources",
            color = colors.onSecondaryContainer,
            detailColor = colors.onSecondaryContainer,
        )
    }
}

private fun LazyListScope.entries(
    key: String,
    items: List<PlaylistImportItem>,
    offset: Int,
    text: (PlaylistImportItem) -> Pair<String, String?>,
) = itemsIndexed(items, key = { index, _ -> "$key$index" }, contentType = { _, _ -> "entry" }) { index, item ->
    val (title, detail) = remember(item) { text(item) }
    SegmentedListItem(
        index = index + offset,
        count = items.size + offset,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) { InamiRowText(title, detail) }
}
