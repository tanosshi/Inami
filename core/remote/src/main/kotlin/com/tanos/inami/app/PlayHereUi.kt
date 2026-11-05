package com.tanos.inami.app

import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.remote.backend.playhere.OnlineMatchChoice
import com.tanos.inami.remote.backend.playhere.PlayHereControls
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController

/** Play here's player actions for the active backend; null outside Play here. */
val LocalPlayHere = staticCompositionLocalOf<PlayHereControls?> { null }

/** Where the current song's audio comes from ("Streaming from Galaxy · FLAC"); opens "Play from…". */
@Composable
fun PlayHereSourceBadge(modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
    val playHere = LocalPlayHere.current ?: return
    val current by playHere.current.collectAsStateWithLifecycle(null)
    val state = current ?: return
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { haptic.quickClick(); expanded = true }, shapes = ButtonDefaults.shapes()) {
            Text(state.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        InamiDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PlayFromItems(playHere, onDone = { expanded = false })
        }
    }
}

/** "Play from…" choices for the current song, then "Save to this device". */
@Composable
internal fun PlayFromItems(playHere: PlayHereControls, onDone: () -> Unit) {
    val haptic = LocalHapticController.current
    val current by playHere.current.collectAsStateWithLifecycle(null)
    playHere.sources.forEach { source ->
        InamiDropdownMenuItem(
            text = playHere.sourceName(source),
            leadingIcon = { if (current?.source == source) Icon(Icons.Filled.Check, contentDescription = "Playing from here") },
            onClick = {
                haptic.quickClick()
                onDone()
                playHere.playFrom(source)
            },
        )
    }
    if (playHere.canSave) {
        HorizontalDivider()
        InamiDropdownMenuItem(text = "Save to this device", onClick = {
            haptic.quickClick()
            onDone()
            playHere.saveCurrent()
        })
    }
}

/** D6: online matches too uncertain to play automatically; the user picks one or streams instead. */
@Composable
internal fun OnlineMatchDialog(playHere: PlayHereControls, deviceName: String) {
    if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
    val choice by playHere.onlineChoice.collectAsStateWithLifecycle()
    val open: OnlineMatchChoice = choice ?: return
    AlertDialog(
        onDismissRequest = playHere::dismissOnlineChoice,
        title = { Text("Choose an online match") },
        text = {
            Column {
                Text("No online match for ${open.title} · ${open.artist} was certain. Pick one to play:",
                    style = MaterialTheme.typography.bodyMedium)
                open.candidates.forEach { track ->
                    CandidateRow(track) { playHere.chooseOnline(track) }
                }
            }
        },
        confirmButton = {
            if (playHere.canStream) {
                TextButton(onClick = playHere::streamInstead, shapes = ButtonDefaults.shapes()) { Text("Stream from ${deviceName.ifBlank { "the device" }} instead") }
            }
        },
        dismissButton = { TextButton(onClick = playHere::dismissOnlineChoice, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
private fun CandidateRow(track: RemoteTrack, onChoose: () -> Unit) {
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxWidth().clickable(onClick = { haptic.quickClick(); onChoose() }).padding(vertical = 8.dp)) {
        Text(track.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val details = listOfNotNull(track.artist?.takeIf { it.isNotBlank() }, track.durationMs.takeIf { it > 0 }?.let(::duration))
        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun duration(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
