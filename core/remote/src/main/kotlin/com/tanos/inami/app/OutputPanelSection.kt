package com.tanos.inami.app

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.remote.backend.playhere.PlaybackSource
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PhonelinkRing
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.remote.backend.playhere.PlayHereControls
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.RemoteHandover
import com.tanos.inami.remote.session.RemoteSessionMode
import com.tanos.inami.remote.ui.DeviceTile

/**
 * What the player's output chip adds on top of the device list: this phone's audio output, moving the
 * current song between devices, and where another device's song is played from. Nothing of this lives
 * in the player itself.
 */
@Composable
internal fun OutputPanelSection(
    session: InamiSession,
    playHere: PlayHereControls?,
    onOpenAudioOutput: (() -> Unit)?,
    onHandOver: (suspend RemoteHandover.() -> String?) -> Unit,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val remote = (session as? InamiSession.Remote)?.takeIf { it.allowsCommands }
    val current by (playHere?.current ?: kotlinx.coroutines.flow.flowOf(null)).collectAsStateWithLifecycle(null)
    val handover = remote?.let {
        when (it.mode) {
            RemoteSessionMode.CONTROL -> "Continue here" to "Move this song to this phone and keep playing"
            RemoteSessionMode.PLAY_HERE -> "Continue on ${it.device.displayName}" to "Hand this song back to ${it.device.displayName}"
        }
    }
    val rows = buildList<@Composable (Int, Int) -> Unit> {
        if (onOpenAudioOutput != null) add { index, count ->
            SegmentedListItem(index = index, count = count, onClick = { haptic.quickClick(); onDone(); onOpenAudioOutput() }) {
                DeviceTile(Icons.Filled.Headphones, active = false)
                RowText("Audio output", "Speaker, headphones or Bluetooth on this phone")
            }
        }
        if (handover != null) add { index, count ->
            SegmentedListItem(index = index, count = count, onClick = {
                haptic.quickClick()
                onDone()
                onHandOver { if (remote.mode == RemoteSessionMode.CONTROL) continueHere() else continueOn() }
            }) {
                DeviceTile(Icons.Filled.PhonelinkRing, active = false)
                RowText(handover.first, handover.second)
            }
        }
    }
    if (rows.isNotEmpty()) {
        SegmentedListHeader("Now playing")
        rows.forEachIndexed { index, row -> row(index, rows.size) }
    }

    val controls = playHere ?: return
    if (current == null) return
    val sources = controls.sources
    val total = sources.size + if (controls.canSave) 1 else 0
    if (total == 0) return
    SegmentedListHeader("Play from")
    sources.forEachIndexed { index, source ->
        val selected = current?.source == source
        SegmentedListItem(
            index = index,
            count = total,
            onClick = { haptic.quickClick(); onDone(); controls.playFrom(source) },
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ) {
            DeviceTile(sourceIcon(source), active = selected)
            RowText(controls.sourceName(source), null)
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Playing from here",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp).size(24.dp),
                )
            }
        }
    }
    if (controls.canSave) {
        SegmentedListItem(index = total - 1, count = total, onClick = { haptic.quickClick(); onDone(); controls.saveCurrent() }) {
            DeviceTile(Icons.Filled.SaveAlt, active = false)
            RowText("Save to this phone", "Keep a copy to play while the other device is away")
        }
    }
}

private fun sourceIcon(source: PlaybackSource): ImageVector = when (source) {
    PlaybackSource.THIS_DEVICE_COPY -> Icons.Filled.PhoneAndroid
    PlaybackSource.SAVED_COPY -> Icons.Filled.CloudDone
    PlaybackSource.STREAM_FROM_DEVICE -> Icons.Filled.Wifi
    PlaybackSource.SAVE_FROM_DEVICE -> Icons.Filled.Download
    PlaybackSource.ONLINE -> Icons.Filled.Public
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.RowText(title: String, subtitle: String?) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}
