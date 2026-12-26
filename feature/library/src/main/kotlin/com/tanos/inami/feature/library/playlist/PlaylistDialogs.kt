package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.ResolveLogEntry
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.util.keyedUniquely

@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) = PlaylistNameDialog(title = "New playlist", action = "Create", name = "", onDismiss = onDismiss, onSubmit = onCreate)

@Composable
internal fun RenamePlaylistDialog(name: String, onRename: (String) -> Unit, onDismiss: () -> Unit) =
    PlaylistNameDialog(title = "Rename playlist", action = "Rename", name = name, onDismiss = onDismiss) { newName ->
        onRename(newName)
        onDismiss()
    }

/** Opens with the keyboard up and the old name selected, so typing replaces it. */
@Composable
private fun PlaylistNameDialog(
    title: String,
    action: String,
    name: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var field by rememberSaveable(name, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(name, TextRange(0, name.length)))
    }
    var submitted by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The dialog closes a frame after the tap; a second tap inside that frame would make a second playlist.
    fun submit() {
        if (submitted || field.text.isBlank()) return
        submitted = true
        onSubmit(field.text)
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
        },
        confirmButton = {
            TextButton(onClick = ::submit, enabled = field.text.isNotBlank() && !submitted, shapes = ButtonDefaults.shapes()) { Text(action) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
internal fun ChangeCoverDialog(
    detail: PlaylistDetailState,
    onSetCover: (String?) -> Unit,
    onPickImage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val coverChoices = (
        detail.tracks.mapNotNull { it.artworkUri } +
            detail.onlineTracks.mapNotNull { it.thumbnailUrl }
        ).distinct().take(12)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change cover") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (coverChoices.isNotEmpty()) {
                    Text("Pick a song cover", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(coverChoices, key = { it }) { uri ->
                            ArtworkImage(
                                model = uri,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clickable {
                                        onSetCover(uri)
                                        onDismiss()
                                    },
                                shape = InamiArtworkShapes.thumbnail,
                            )
                        }
                    }
                }
                TextButton(onClick = onPickImage, shapes = ButtonDefaults.shapes()) {
                    Text("Pick an image from this device")
                }
                if (detail.playlist?.customArtworkUri != null) {
                    TextButton(onClick = {
                        onSetCover(null)
                        onDismiss()
                    },
                        shapes = ButtonDefaults.shapes(),) { Text("Remove custom cover") }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
internal fun RemoveSongsDialog(text: String, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove selected songs?") },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onRemove, shapes = ButtonDefaults.shapes()) {
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
internal fun DeletePlaylistDialog(text: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete playlist?") },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onDelete()
            },
                shapes = ButtonDefaults.shapes(),) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
internal fun ResolveLogsDialog(resolveLogs: List<ResolveLogEntry>, onDismiss: () -> Unit) {
    val newestLogs = remember(resolveLogs) { resolveLogs.keyedUniquely(::resolveLogStableKey).asReversed() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Resolve logs") },
        text = {
            LazyColumn {
                items(newestLogs, key = { it.key }) { (_, entry) ->
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (entry.isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Done") } },
    )
}
