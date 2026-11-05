package com.tanos.inami.feature.shell.settings.remote

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tanos.inami.feature.shell.settings.SettingsSearchActionRow
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.remote.backend.playhere.MatchConfidence
import com.tanos.inami.remote.backend.playhere.PlayHereSettings
import com.tanos.inami.remote.backend.playhere.PlayHereSettingsController
import com.tanos.inami.remote.backend.playhere.PlaybackSource
import com.tanos.inami.remote.session.RemoteSessionMode
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController

/** "Playing other libraries here" (D13): how this device finds audio for another device's songs. */
@Composable
internal fun PlayHereSettingsSection(controller: PlayHereSettingsController) {
    val haptic = LocalHapticController.current
    val settings by controller.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var used by remember { mutableStateOf<Long?>(null) }
    var dialog by remember { mutableStateOf<PlayHereDialog?>(null) }
    LaunchedEffect(controller) { used = runCatching { controller.savedAudioBytes() }.getOrNull() }
    // Always edit the newest settings, not the ones this composition started with.
    fun update(transform: (PlayHereSettings) -> PlayHereSettings) = controller.update(transform(controller.settings.value))

    SubsectionTitle("Playing other libraries here")
    Text("Where songs come from, tried in this order:", style = MaterialTheme.typography.bodyMedium)
    val all = PlayHereSettingsText.sources(controller.supportsOnline)
    val on = settings.priority.distinct().filter { it in all }
    (on + (all - on.toSet())).forEach { source ->
        val index = on.indexOf(source)
        SourceRow(
            source = source,
            enabled = index >= 0,
            onEnabledChange = { enable -> update { it.copy(priority = if (enable) on + source else on - source) } },
            onUp = if (index > 0) ({ update { it.copy(priority = on.moved(index, index - 1)) } }) else null,
            onDown = if (index in 0 until on.lastIndex) ({ update { it.copy(priority = on.moved(index, index + 1)) } }) else null,
        )
    }
    if (on.isEmpty()) Hint("Turn on at least one source to play other devices' songs here.")
    SwitchRow(
        title = "Try the next source",
        subtitle = "Fall back when a source fails",
        checked = settings.fallback,
        onCheckedChange = { value -> update { it.copy(fallback = value) } },
    )
    SwitchRow(
        title = "Saved songs",
        subtitle = "Play and keep copies saved from other devices, even while they are away.",
        checked = settings.savedAudio,
        onCheckedChange = { value -> update { it.copy(savedAudio = value) } },
    )
    if (settings.savedAudio) {
        SettingsSearchActionRow(
            title = "Space for saved songs",
            description = PlayHereSettingsText.space(controller.savedAudioMaxBytes, used),
            actionLabel = "Change",
            onClick = { dialog = PlayHereDialog.Space },
        )
    }
    if ((used ?: 0L) > 0L) {
        OutlinedButton(onClick = { haptic.quickClick(); dialog = PlayHereDialog.Clear }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Clear saved songs") }
    }
    if (controller.supportsOnline) {
        SwitchRow(
            title = "Online matches",
            subtitle = "Play a matching song from this device's online providers.",
            checked = settings.onlineMatching,
            onCheckedChange = { value -> update { it.copy(onlineMatching = value) } },
        )
        if (settings.onlineMatching) {
            SettingsSearchActionRow(
                title = "Match certainty",
                description = PlayHereSettingsText.confidence(settings.minimumConfidence),
                actionLabel = "Change",
                onClick = { dialog = PlayHereDialog.Confidence },
            )
        }
    }
    SwitchRow(
        title = "Report plays",
        subtitle = "Add songs played here to the other device's history and statistics.",
        checked = settings.reportPlays,
        onCheckedChange = { value -> update { it.copy(reportPlays = value) } },
    )
    SettingsSearchActionRow(
        title = "When you choose a device",
        description = PlayHereSettingsText.tapAction(settings.tapAction),
        actionLabel = "Change",
        onClick = { dialog = PlayHereDialog.TapAction },
    )

    when (dialog) {
        null -> Unit
        PlayHereDialog.Space -> ChoiceDialog(
            title = "Space for saved songs",
            options = PlayHereSettingsText.SPACE_CHOICES,
            selected = controller.savedAudioMaxBytes,
            label = PlayHereSettingsText::size,
            onChoose = { bytes -> dialog = null; update { it.copy(savedAudioMaxBytes = bytes) } },
            onDismiss = { dialog = null },
        )
        PlayHereDialog.Confidence -> ChoiceDialog(
            title = "Match certainty",
            options = MatchConfidence.entries,
            selected = settings.minimumConfidence,
            label = PlayHereSettingsText::confidence,
            onChoose = { value -> dialog = null; update { it.copy(minimumConfidence = value) } },
            onDismiss = { dialog = null },
        )
        PlayHereDialog.TapAction -> ChoiceDialog(
            title = "When you choose a device",
            options = RemoteSessionMode.entries,
            selected = settings.tapAction,
            label = PlayHereSettingsText::tapAction,
            onChoose = { value -> dialog = null; update { it.copy(tapAction = value) } },
            onDismiss = { dialog = null },
        )
        PlayHereDialog.Clear -> ConfirmDialog(
            title = "Clear saved songs?",
            text = "Songs saved from other devices are removed from this device. The other devices keep theirs.",
            confirmLabel = "Clear",
            onConfirm = {
                dialog = null
                scope.launch {
                    runCatching { controller.clearSavedAudio() }
                    used = runCatching { controller.savedAudioBytes() }.getOrNull()
                }
            },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun SourceRow(
    source: PlaybackSource,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
) {
    val haptic = LocalHapticController.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = enabled, onCheckedChange = { haptic.toggleSwitch(); onEnabledChange(it) })
        Column(Modifier.weight(1f)) {
            Text(PlayHereSettingsText.name(source), style = MaterialTheme.typography.bodyLarge)
            Text(PlayHereSettingsText.description(source), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        InamiTooltip("Try ${PlayHereSettingsText.name(source)} earlier") {
            IconButton(onClick = { haptic.quickClick(); onUp?.invoke() }, enabled = onUp != null, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Try ${PlayHereSettingsText.name(source)} earlier")
            }
        }
        InamiTooltip("Try ${PlayHereSettingsText.name(source)} later") {
            IconButton(onClick = { haptic.quickClick(); onDown?.invoke() }, enabled = onDown != null, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Try ${PlayHereSettingsText.name(source)} later")
            }
        }
    }
}

private fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

private enum class PlayHereDialog { Space, Confidence, TapAction, Clear }

/** Labels for "Playing other libraries here". */
internal object PlayHereSettingsText {
    private const val GB = 1024L * 1024 * 1024
    val SPACE_CHOICES = listOf(1, 2, 5, 10, 20, 50).map { it * GB }

    fun sources(online: Boolean): List<PlaybackSource> =
        PlaybackSource.entries.filter { online || it != PlaybackSource.ONLINE }

    fun name(source: PlaybackSource) = when (source) {
        PlaybackSource.THIS_DEVICE_COPY -> "This device's copy"
        PlaybackSource.SAVED_COPY -> "Saved copy"
        PlaybackSource.STREAM_FROM_DEVICE -> "Stream from the device"
        PlaybackSource.SAVE_FROM_DEVICE -> "Save, then play"
        PlaybackSource.ONLINE -> "Online"
    }

    fun description(source: PlaybackSource) = when (source) {
        PlaybackSource.THIS_DEVICE_COPY -> "Your own copy of the song, when this device has one."
        PlaybackSource.SAVED_COPY -> "A copy saved from the other device earlier."
        PlaybackSource.STREAM_FROM_DEVICE -> "The other device's file, over your network."
        PlaybackSource.SAVE_FROM_DEVICE -> "Save the whole song first, then play the saved copy."
        PlaybackSource.ONLINE -> "A matching song from this device's online providers."
    }

    fun size(bytes: Long): String = "${bytes / GB} GB"

    fun space(maxBytes: Long, usedBytes: Long?): String =
        size(maxBytes) + (usedBytes?.let { " · ${usedSize(it)} used" } ?: "")

    fun usedSize(bytes: Long): String = when {
        bytes >= GB -> (bytes * 10 / GB).let { tenths -> "${tenths / 10}.${tenths % 10} GB" }
        else -> "${bytes / (1024 * 1024)} MB"
    }

    fun confidence(value: MatchConfidence) = when (value) {
        MatchConfidence.HIGH -> "Only close matches"
        MatchConfidence.MEDIUM -> "Close and likely matches"
    }

    fun tapAction(mode: RemoteSessionMode) = when (mode) {
        RemoteSessionMode.CONTROL -> "Control it"
        RemoteSessionMode.PLAY_HERE -> "Play its library here"
    }
}
