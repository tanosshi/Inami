package com.tanos.inami.feature.library.playlist

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.tanos.inami.common.userMessage
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Playlist creation entry points behind one toggle FAB: new, import a playlist file, bulk links. */
@Composable
internal fun PlaylistCreateFabMenu(
    onNewPlaylist: () -> Unit,
    onImportFile: () -> Unit,
    onBulkImport: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = expanded) {
        haptic.sectionClose()
        expanded = false
    }
    fun pick(action: () -> Unit) {
        haptic.quickClick()
        expanded = false
        action()
    }
    FloatingActionButtonMenu(
        expanded = expanded,
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        button = {
            ToggleFloatingActionButton(
                checked = expanded,
                onCheckedChange = {
                    if (it) haptic.sectionOpen() else haptic.sectionClose()
                    expanded = it
                },
                modifier = Modifier.semantics {
                    contentDescription = "Create playlist"
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                },
            ) {
                val icon = if (checkedProgress > 0.5f) Icons.Filled.Close else Icons.Filled.Add
                Icon(
                    painter = rememberVectorPainter(icon),
                    contentDescription = null,
                    modifier = Modifier.animateIcon({ checkedProgress }),
                )
            }
        },
    ) {
        FloatingActionButtonMenuItem(
            onClick = { pick(onNewPlaylist) },
            text = { Text("New playlist") },
            icon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
        )
        FloatingActionButtonMenuItem(
            onClick = { pick(onImportFile) },
            text = { Text("Import playlist file") },
            icon = { Icon(Icons.Rounded.FileOpen, contentDescription = null) },
        )
        if (onBulkImport != null) {
            FloatingActionButtonMenuItem(
                onClick = { pick(onBulkImport) },
                text = { Text("Playlist or album links") },
                icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
            )
        }
    }
}

/**
 * Opens the system file picker for M3U, XSPF, PLS or WPL playlists and reads the chosen file off the main
 * thread. [name] is the user's typed name, if any; otherwise the file name is used.
 */
@Composable
internal fun rememberPlaylistFileImporter(
    onImport: (name: String, sourceName: String, content: String) -> Unit,
    onError: (String) -> Unit,
    name: () -> String = { "" },
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentImport by rememberUpdatedState(onImport)
    val currentError by rememberUpdatedState(onError)
    val currentName by rememberUpdatedState(name)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { readPlaylistFile(context, uri, currentName()) } }
                .onSuccess { (playlistName, sourceName, content) -> currentImport(playlistName, sourceName, content) }
                .onFailure { currentError(it.userMessage ?: "The selected file could not be read") }
        }
    }
    return remember(launcher) { { launcher.launch(PlaylistMimeTypes) } }
}

private fun readPlaylistFile(context: Context, uri: Uri, typedName: String): Triple<String, String, String> {
    val sourceName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        ?: "Imported playlist.m3u"
    val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        ?: error("The selected file could not be read")
    val playlistName = typedName.ifBlank { sourceName.substringBeforeLast('.').ifBlank { "Imported playlist" } }
    return Triple(playlistName, sourceName, content)
}

private val PlaylistMimeTypes = arrayOf(
    "audio/x-mpegurl",
    "audio/mpegurl",
    "application/vnd.apple.mpegurl",
    "text/plain",
    "*/*",
)
