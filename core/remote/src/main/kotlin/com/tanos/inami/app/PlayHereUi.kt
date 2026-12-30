package com.tanos.inami.app

import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiRowText
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.tanos.inami.remote.backend.playhere.OnlineMatchChoice
import com.tanos.inami.remote.backend.playhere.PlayHereControls
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController

/** Play here's player actions for the active backend; null outside Play here. */
val LocalPlayHere = staticCompositionLocalOf<PlayHereControls?> { null }

/** D6: online matches too uncertain to play automatically; the user picks one or streams instead. */
@Composable
internal fun OnlineMatchSheet(playHere: PlayHereControls, deviceName: String) {
    val haptic = LocalHapticController.current
    val choice by playHere.onlineChoice.collectAsStateWithLifecycle()
    val open: OnlineMatchChoice = choice ?: return
    InamiSheet(
        title = "Which one is it?",
        subtitle = "Nothing online is a sure match for “${open.title}” by ${open.artist}",
        onDismiss = playHere::dismissOnlineChoice,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            open.candidates.forEachIndexed { index, track ->
                SegmentedListItem(
                    index = index,
                    count = open.candidates.size,
                    onClick = { haptic.quickClick(); playHere.chooseOnline(track) },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    val details = listOfNotNull(track.artist?.takeIf { it.isNotBlank() }, track.durationMs.takeIf { it > 0 }?.let(::duration))
                    InamiRowText(track.title, details.joinToString(" · ").ifEmpty { null })
                }
            }
        }
        if (playHere.canStream) {
            FilledTonalButton(
                onClick = { haptic.quickClick(); playHere.streamInstead() },
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Stream from ${deviceName.ifBlank { "the device" }} instead") }
        }
    }
}

private fun duration(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
