package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.isOnlineSongId
import java.time.LocalDate
import java.time.format.DateTimeFormatter

sealed interface QueueSaveState {
    data object Idle : QueueSaveState
    data object Saving : QueueSaveState

    data class Saved(val name: String, val queueIds: List<Long>) : QueueSaveState
    data object Failed : QueueSaveState
}

internal class QueueSavePlan(
    val localSongIds: List<Long>,
    val onlineTracks: List<RemoteTrack>,
    val skipped: Int,
) {
    val savable: Int get() = localSongIds.size + onlineTracks.size
}

private val YOUTUBE_ID_IN_URL = Regex("""(?:[?&]v=|/shorts/|youtu\.be/)([A-Za-z0-9_-]{11})""")

internal fun Song.youtubeVideoId(): String? {
    val url = streamSourceUrl ?: sourceUri
    YOUTUBE_ID_IN_URL.find(url)?.groupValues?.getOrNull(1)?.let { return it }
    return url.takeIf { value -> value.length == 11 && value.all { it.isLetterOrDigit() || it == '-' || it == '_' } }
}

internal fun planQueueSave(songs: List<Song>): QueueSavePlan {
    val local = LinkedHashSet<Long>()
    val online = LinkedHashMap<String, RemoteTrack>()
    var skipped = 0
    for (song in songs) {
        when {
            song.source == SongSource.LOCAL && !isOnlineSongId(song.id) -> local += song.id
            song.source == SongSource.STREAM -> {
                val videoId = song.youtubeVideoId()
                val sourceId = videoId ?: song.streamSourceUrl
                if (sourceId == null) {
                    skipped++
                    continue
                }
                online.getOrPut(sourceId) {
                    RemoteTrack(
                        sourceId = sourceId,
                        sourceUrl = song.streamSourceUrl ?: "https://www.youtube.com/watch?v=$videoId",
                        title = song.title,
                        artist = song.artist.takeIf { it.isNotBlank() },
                        durationMs = song.durationMs,
                        thumbnailUrl = song.artworkUri,
                        backend = song.streamSourceBackend ?: StreamSource.NEWPIPE,
                    )
                }
            }
            else -> skipped++
        }
    }
    return QueueSavePlan(local.toList(), online.values.toList(), skipped)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QueueSaveButton(
    saved: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    FilledTonalIconToggleButton(
        checked = saved,
        onCheckedChange = { haptic.quickClick(); onClick() },
        enabled = enabled,
        shapes = IconButtonDefaults.toggleableShapes(),
    ) {
        AnimatedContent(
            targetState = saved,
            transitionSpec = {
                (fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f)) togetherWith
                    fadeOut(motion.fastEffects())
            },
            label = "queueSaveIcon",
        ) { isSaved ->
            Icon(
                if (isSaved) Icons.AutoMirrored.Filled.PlaylistAddCheck else Icons.AutoMirrored.Outlined.PlaylistAdd,
                contentDescription = if (isSaved) "Queue saved as a playlist. Save again" else "Save queue as playlist",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QueueSaveDialog(
    plan: QueueSavePlan,
    saveState: QueueSaveState,
    onSave: (String) -> Unit,
    onNameEdited: () -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultName = remember { "Queue · " + LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM")) }
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(defaultName, TextRange(0, defaultName.length)))
    }
    var submitted by remember { mutableStateOf(false) }
    val saving = saveState == QueueSaveState.Saving
    val failed = saveState == QueueSaveState.Failed
    LaunchedEffect(saveState) {
        when (saveState) {
            is QueueSaveState.Saved -> if (submitted) onDismiss()
            QueueSaveState.Failed -> submitted = false
            else -> Unit
        }
    }
    val canSave = name.text.isNotBlank() && plan.savable > 0 && !saving && !submitted
    fun submit() {
        if (!canSave) return
        submitted = true
        onSave(name.text)
    }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    val motion = InamiMotion.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, contentDescription = null) },
        title = { Text("Save queue as playlist", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = queueSaveSummary(plan),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (failed) onNameEdited()
                    },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    enabled = !saving,
                    isError = failed,
                    supportingText = if (failed) {
                        { Text("Couldn't save the playlist. Try again.") }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
        },
        confirmButton = {
            Button(onClick = ::submit, enabled = canSave, shapes = ButtonDefaults.shapes()) {
                AnimatedContent(
                    targetState = saving || submitted,
                    transitionSpec = {
                        fadeIn(motion.fastEffects()) togetherWith fadeOut(motion.fastEffects()) using
                            SizeTransform { _, _ -> motion.fastSpatial() }
                    },
                    label = "queueSaveConfirm",
                ) { busy ->
                    if (busy) {
                        LoadingIndicator(Modifier.size(24.dp), color = LocalContentColor.current)
                    } else {
                        Text("Save")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

private fun queueSaveSummary(plan: QueueSavePlan): String {
    if (plan.savable == 0) return "Nothing in this queue can be saved to a playlist."
    val count = "${plan.savable} ${if (plan.savable == 1) "song" else "songs"}"
    val songs = if (plan.localSongIds.isEmpty() || plan.onlineTracks.isEmpty()) "$count, in the order they play." else "$count."
    if (plan.skipped == 0) return songs
    val left = "${plan.skipped} ${if (plan.skipped == 1) "song" else "songs"}"
    return "$songs $left from another device or outside your library will be left out."
}
