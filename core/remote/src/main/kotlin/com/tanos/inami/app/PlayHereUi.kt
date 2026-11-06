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

/** D6: online matches too uncertain to play automatically; the user picks one or streams instead. */
@Composable
internal fun OnlineMatchDialog(playHere: PlayHereControls, deviceName: String) {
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
