package com.tanos.inami.feature.library.playlist

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.LibraryStateHost
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PlaylistsScreen(
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.playlists.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New playlist") },
            )
        },
    ) { innerPadding ->
        LibraryStateHost(
            state = state,
            emptyMessage = "No playlists yet",
            emptyHint = "Collect songs into playlists to find them faster.",
            emptyActionLabel = "Create new playlist",
            onEmptyAction = { showCreate = true },
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
        ) { playlists ->
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                items(playlists, key = { it.id }) { playlist ->
                    PlaylistRow(
                        playlist = playlist,
                        onClick = {
                            if (playlist.isSmart) onOpenSmartPlaylist(playlist.id) else onOpenPlaylist(playlist.id)
                        },
                    )
                }
            }
        }
    }

    if (showCreate) {
        CreatePlaylistDialog(
            onDismiss = { showCreate = false },
            onCreate = { name ->
                showCreate = false
                viewModel.createPlaylist(name) { id -> onOpenPlaylist(id) }
            },
            onImport = { name, sourceName, content ->
                showCreate = false
                viewModel.importPlaylist(name, sourceName, content)
            },
            onError = { message ->
                showCreate = false
                viewModel.reportImportError(message)
            },
        )
    }

    PlaylistImportStateDialog(
        state = importState,
        onDismiss = viewModel::clearImportState,
        onOpenPlaylist = onOpenPlaylist,
    )
}

@Composable
fun PlaylistImportStateDialog(
    state: PlaylistImportState,
    onDismiss: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
) {
    when (val current = state) {
        PlaylistImportState.Idle -> Unit
        PlaylistImportState.Importing -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Importing playlist") },
            text = { Row { CircularProgressIndicator(modifier = Modifier.size(24.dp)); Text("  Matching songs in your library…") } },
            confirmButton = {},
        )
        is PlaylistImportState.Complete -> PlaylistImportReportDialog(
            playlistName = current.playlistName,
            log = current.log,
            onDismiss = onDismiss,
            onOpenPlaylist = {
                onDismiss()
                onOpenPlaylist(current.playlistId)
            },
        )
        is PlaylistImportState.Error -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Import failed") },
            text = { Text(current.message) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
    }
}

@Composable
private fun PlaylistRow(playlist: Playlist, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text("${playlist.trackCount} ${if (playlist.trackCount == 1) "track" else "tracks"}")
        },
        leadingContent = {
            if (playlist.artworkUris.isNotEmpty()) {
                ArtworkImage(
                    model = playlist.artworkUris.first(),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(8.dp),
                )
            } else {
                Icon(
                    imageVector = if (playlist.isSmart) Icons.Filled.AutoMode else Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
            }
        },
        trailingContent = if (playlist.isSmart) {
            { Icon(Icons.Filled.AutoMode, contentDescription = "Smart playlist") }
        } else {
            null
        },
    )
}

@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    onImport: (name: String, sourceName: String, content: String) -> Unit,
    onError: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val sourceName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: "Imported playlist.m3u"
                    val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("The selected file could not be read")
                    Triple(name.ifBlank { sourceName.substringBeforeLast('.').ifBlank { "Imported playlist" } }, sourceName, content)
                }
            }.onSuccess { (playlistName, sourceName, content) ->
                onImport(playlistName, sourceName, content)
            }.onFailure { onError(it.message ?: "The selected file could not be read") }
        }
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { if (name.isNotBlank()) onCreate(name) },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { importer.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "text/plain", "*/*")) }) {
                    Text("Import")
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
fun PlaylistImportReportDialog(
    playlistName: String,
    log: PlaylistImportLog,
    onDismiss: () -> Unit,
    onOpenPlaylist: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import complete") },
        text = {
            LazyColumn {
                item {
                    Text("From ${log.sourceName}\n$playlistName: ${log.added.size} added, ${log.notFound.size} not found")
                }
                if (log.added.isNotEmpty()) {
                    item { Text("Added", style = androidx.compose.material3.MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp)) }
                    itemsIndexed(log.added, key = { index, _ -> "added_$index" }) { _, item ->
                        ListItem(
                            headlineContent = { Text(item.matchedTitle.orEmpty(), maxLines = 1) },
                            supportingContent = { Text(item.matchedArtist.orEmpty(), maxLines = 1) },
                        )
                    }
                }
                if (log.notFound.isNotEmpty()) {
                    item { Text("Not found", style = androidx.compose.material3.MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp)) }
                    itemsIndexed(log.notFound, key = { index, _ -> "missing_$index" }) { _, item ->
                        ListItem(headlineContent = { Text(item.sourceEntry.substringAfterLast('/').substringAfterLast('\\'), maxLines = 2) })
                    }
                }
            }
        },
        confirmButton = {
            if (onOpenPlaylist != null) TextButton(onClick = onOpenPlaylist) { Text("View playlist") }
            else TextButton(onClick = onDismiss) { Text("Done") }
        },
        dismissButton = if (onOpenPlaylist != null) {
            { TextButton(onClick = onDismiss) { Text("Done") } }
        } else null,
    )
}
