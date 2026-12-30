package com.tanos.inami.app

import androidx.compose.material3.Button
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.Song
import com.tanos.inami.remote.backend.RemoteBackendException
import com.tanos.inami.remote.backend.RemoteDownloadsRepository
import com.tanos.inami.remote.backend.RemoteMetadataRepository
import com.tanos.inami.remote.protocol.RemoteDownloadStartResult
import com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome
import com.tanos.inami.remote.protocol.RemoteMetadataEditRequest
import com.tanos.inami.remote.ui.RemoteErrorMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.tanos.inami.designsystem.LocalHapticController

/** What can be done to another device's songs by that device itself (G11, G02). Null for this device's library. */
class RemoteLibraryActions(
    val deviceName: String,
    val metadata: RemoteMetadataRepository,
    val downloads: RemoteDownloadsRepository,
) {
    /** Plain text for a refusal from the other device. */
    fun failureText(failure: Throwable, fallback: String): String =
        (failure as? RemoteBackendException)?.let { RemoteErrorMessages.forCode(it.code, deviceName) } ?: fallback
}

val LocalRemoteLibrary = staticCompositionLocalOf<RemoteLibraryActions?> { null }

@Composable
internal fun rememberRemoteLibrary(
    services: com.tanos.inami.remote.session.RemoteBackendServices?,
    session: com.tanos.inami.remote.session.InamiSession?,
): RemoteLibraryActions? {
    val deviceName = (session as? com.tanos.inami.remote.session.InamiSession.Remote)?.device?.displayName
        ?.takeIf(String::isNotBlank) ?: "the other device"
    return remember(services, deviceName) { services?.let { RemoteLibraryActions(deviceName, it.metadata, it.downloads) } }
}

/** Song info as typed in the editor. */
internal data class SongInfoDraft(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val year: String = "",
    val trackNumber: String = "",
) {
    /** Why this draft can't be saved, or null. */
    val problem: String?
        get() = when {
            listOf(title, artist, album, genre).any { it.trim().length > RemoteMetadataEditRequest.MAX_TEXT } -> "Keep each field under 256 characters."
            year.isNotBlank() && year.trim().toIntOrNull()?.takeIf { it in 1..9999 } == null -> "Enter a year from 1 to 9999."
            trackNumber.isNotBlank() && trackNumber.trim().toIntOrNull()?.takeIf { it in 1..9999 } == null -> "Enter a track number from 1 to 9999."
            else -> null
        }

    /** Only fields that changed are sent. A cleared field is left as it is, since tags can't be emptied remotely. */
    fun request(original: SongInfoDraft): RemoteMetadataEditRequest? {
        if (problem != null) return null
        fun text(new: String, old: String) = new.trim().takeIf { it != old.trim() && RemoteMetadataEditRequest.isValidText(it) }
        fun number(new: String, old: String) = new.trim().takeIf { it != old.trim() }?.toIntOrNull()?.takeIf { it in 1..9999 }
        val changes = listOf(text(title, original.title), text(artist, original.artist), text(album, original.album),
            text(genre, original.genre))
        val year = number(year, original.year)
        val track = number(trackNumber, original.trackNumber)
        if (changes.all { it == null } && year == null && track == null) return null
        return RemoteMetadataEditRequest(changes[0], changes[1], changes[2], changes[3], year, track)
    }

    companion object {
        fun of(song: Song) = SongInfoDraft(
            title = song.title,
            artist = song.artist,
            album = song.album,
            genre = song.genres.firstOrNull().orEmpty(),
            year = song.year.takeIf { it > 0 }?.toString().orEmpty(),
            trackNumber = song.trackNumber.takeIf { it > 0 }?.toString().orEmpty(),
        )
    }
}

internal fun metadataOutcomeText(outcome: RemoteMetadataEditOutcome, deviceName: String): String? = when (outcome) {
    RemoteMetadataEditOutcome.SAVED -> null
    RemoteMetadataEditOutcome.NEEDS_HOST_ACCESS ->
        "Inami on $deviceName needs permission to change this song's file. Allow it there, then try again."
    RemoteMetadataEditOutcome.FAILED -> "$deviceName couldn't save the new song info."
}

internal fun downloadStartText(result: RemoteDownloadStartResult, requested: Int, deviceName: String): String = when {
    result.destinationMissing -> "Choose a download folder on $deviceName first."
    result.songIds.isEmpty() -> if (requested == 1) "This song is already on $deviceName." else "These songs are already on $deviceName."
    result.songIds.size == 1 -> "Downloading on $deviceName."
    else -> "Downloading ${result.songIds.size} songs on $deviceName."
}

/** Edits another device's song info; that device's tag editor writes it (G11). */
@Composable
fun RemoteSongInfoEditor(song: Song, actions: RemoteLibraryActions, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val haptic = LocalHapticController.current
    val original = remember(song.id) { SongInfoDraft.of(song) }
    var draft by remember(song.id) { mutableStateOf(original) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val request = draft.request(original)
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Edit song info", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saved on ${actions.deviceName}.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                SongInfoField("Title", draft.title, !saving) { draft = draft.copy(title = it) }
                SongInfoField("Artist", draft.artist, !saving) { draft = draft.copy(artist = it) }
                SongInfoField("Album", draft.album, !saving) { draft = draft.copy(album = it) }
                SongInfoField("Genre", draft.genre, !saving) { draft = draft.copy(genre = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SongInfoField("Year", draft.year, !saving, number = true, modifier = Modifier.weight(1f)) {
                        draft = draft.copy(year = it)
                    }
                    SongInfoField("Track", draft.trackNumber, !saving, number = true, modifier = Modifier.weight(1f)) {
                        draft = draft.copy(trackNumber = it)
                    }
                }
                if (saving) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                (error ?: draft.problem)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(enabled = request != null && !saving, onClick = {
                haptic.quickClick()
                val changes = request ?: return@Button
                saving = true
                error = null
                scope.launch {
                    try {
                        val problem = metadataOutcomeText(actions.metadata.edit(song.id, changes), actions.deviceName)
                        if (problem == null) onSaved() else error = problem
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = actions.failureText(failure, "Couldn't save the new song info.")
                    } finally {
                        saving = false
                    }
                }
            },
                shapes = ButtonDefaults.shapes(),) { Text("Save") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
private fun SongInfoField(
    label: String,
    value: String,
    enabled: Boolean,
    number: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onChange: (String) -> Unit,
) = OutlinedTextField(
    value = value,
    onValueChange = { onChange(if (number) it.filter(Char::isDigit).take(4) else it) },
    label = { Text(label) },
    singleLine = true,
    enabled = enabled,
    keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
    modifier = modifier,
)

/** Asks another device to download songs itself, then says how it went (FOCUS §50). */
@Composable
fun RemoteDownloadNotice(songIds: List<Long>, actions: RemoteLibraryActions, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    var text by remember(songIds) { mutableStateOf<String?>(null) }
    var failed by remember(songIds) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(songIds) {
        text = try {
            downloadStartText(actions.downloads.download(songIds), songIds.distinct().size, actions.deviceName)
                .also { haptic.successPulse() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failed = true
            actions.failureText(failure, "Couldn't start downloading on ${actions.deviceName}.")
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download on ${actions.deviceName}", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            androidx.compose.animation.AnimatedContent(
                targetState = text,
                transitionSpec = com.tanos.inami.designsystem.InamiMotion.current.crossfade(),
                label = "remoteDownloadStatus",
            ) { message ->
                if (message == null) {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = if (failed) {
                                androidx.compose.material.icons.Icons.Outlined.ErrorOutline
                            } else {
                                androidx.compose.material.icons.Icons.Outlined.CheckCircle
                            },
                            contentDescription = null,
                            tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                        Text(message)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("OK") } },
    )
}
