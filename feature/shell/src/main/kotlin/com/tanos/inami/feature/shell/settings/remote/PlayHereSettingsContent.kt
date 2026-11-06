package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LowPriority
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.feature.shell.settings.SettingsExplainer
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.remote.backend.playhere.MatchConfidence
import com.tanos.inami.remote.backend.playhere.PlayHereSettings
import com.tanos.inami.remote.backend.playhere.PlayHereSettingsController
import com.tanos.inami.remote.backend.playhere.PlaybackSource
import com.tanos.inami.remote.session.RemoteSessionMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** "Playing other libraries here" (D13): how this device finds audio for another device's songs. */
@Composable
internal fun PlayHereSettingsSection(controller: PlayHereSettingsController) {
    val haptic = LocalHapticController.current
    val settings by controller.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var used by remember { mutableStateOf<Long?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<PlayHereDialog?>(null) }
    LaunchedEffect(controller) { used = savedBytes(controller) }
    // Always edit the newest settings, not the ones this composition started with.
    fun update(transform: (PlayHereSettings) -> PlayHereSettings) = controller.update(transform(controller.settings.value))

    SettingsSubheader("When you pick a device")
    RemoteCardBlock(
        title = "Tapping a device",
        subtitle = "Control it, or play its library on this device",
        icon = Icons.Filled.TouchApp,
    ) {
        InamiConnectedChoiceGroup(
            options = RemoteSessionMode.entries,
            selected = settings.tapAction,
            onSelect = { value -> update { it.copy(tapAction = value) } },
            label = PlayHereSettingsText::tapAction,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    SettingsSubheader("Playing other libraries here")
    val all = PlayHereSettingsText.sources(controller.supportsOnline)
    val on = settings.priority.distinct().filter { it in all }
    (on + (all - on.toSet())).forEach { source ->
        key(source) {
            val index = on.indexOf(source)
            SourceRow(
                source = source,
                position = index.takeIf { it >= 0 }?.plus(1),
                onEnabledChange = { enable -> update { it.copy(priority = if (enable) on + source else on - source) } },
                onUp = if (index > 0) ({ update { it.copy(priority = on.moved(index, index - 1)) } }) else null,
                onDown = if (index in 0 until on.lastIndex) ({ update { it.copy(priority = on.moved(index, index + 1)) } }) else null,
            )
        }
    }
    if (on.isEmpty()) {
        SettingsNote("Turn on at least one source to play other devices' songs here.", color = MaterialTheme.colorScheme.error)
    } else {
        SettingsExplainer("Inami tries these in order and moves to the next one if a source can't play the song.")
    }
    SwitchRow(
        title = "Try the next source",
        subtitle = if (settings.fallback) "Switch when a source fails, and tell you" else "Stop at the first source and show why",
        checked = settings.fallback,
        onCheckedChange = { value -> update { it.copy(fallback = value) } },
        icon = Icons.Filled.LowPriority,
    )
    SwitchRow(
        title = "Report plays",
        subtitle = "Count songs played here in the other device's history",
        checked = settings.reportPlays,
        onCheckedChange = { value -> update { it.copy(reportPlays = value) } },
        icon = Icons.Filled.Insights,
    )

    SettingsSubheader("Saved songs")
    SwitchRow(
        title = "Saved songs",
        subtitle = "Keep copies from other devices to play while they're away",
        checked = settings.savedAudio,
        onCheckedChange = { value -> update { it.copy(savedAudio = value) } },
        icon = Icons.Filled.OfflinePin,
    )
    val showSpace = settings.savedAudio || (used ?: 0L) > 0L
    AnimatedVisibility(visible = showSpace) {
        RemoteCardBlock(
            title = "Space for saved songs",
            subtitle = PlayHereSettingsText.space(controller.savedAudioMaxBytes, used),
            icon = Icons.Filled.Storage,
        ) {
            val target = used?.let { bytes ->
                (bytes.toFloat() / controller.savedAudioMaxBytes.coerceAtLeast(1L)).coerceIn(0f, 1f)
            } ?: 0f
            val fraction by animateFloatAsState(target, InamiMotion.current.spatial(), label = "savedSongsSpace")
            LinearWavyProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { haptic.quickClick(); dialog = PlayHereDialog.Space },
                    enabled = settings.savedAudio,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Change limit") }
                if ((used ?: 0L) > 0L) {
                    TextButton(
                        onClick = { haptic.quickClick(); dialog = PlayHereDialog.Clear },
                        enabled = !clearing,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(if (clearing) "Clearing…" else "Clear") }
                }
            }
        }
    }

    if (controller.supportsOnline) {
        SettingsSubheader("Online")
        SwitchRow(
            title = "Online matches",
            subtitle = "Play a matching song from this device's online providers",
            checked = settings.onlineMatching,
            onCheckedChange = { value -> update { it.copy(onlineMatching = value) } },
            icon = Icons.Filled.TravelExplore,
        )
        AnimatedVisibility(visible = settings.onlineMatching) {
            RemoteCardBlock(
                title = "Match certainty",
                subtitle = "Below this, Inami asks you to pick the right song",
                icon = Icons.Filled.Verified,
            ) {
                InamiConnectedChoiceGroup(
                    options = MatchConfidence.entries,
                    selected = settings.minimumConfidence,
                    onSelect = { value -> update { it.copy(minimumConfidence = value) } },
                    label = PlayHereSettingsText::confidenceShort,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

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
        PlayHereDialog.Clear -> ConfirmDialog(
            title = "Clear saved songs?",
            text = "Songs saved from other devices are removed from this device. The other devices keep theirs.",
            confirmLabel = "Clear",
            onConfirm = {
                dialog = null
                if (clearing) return@ConfirmDialog
                clearing = true
                scope.launch {
                    try {
                        controller.clearSavedAudio()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                    } finally {
                        used = savedBytes(controller)
                        clearing = false
                    }
                }
            },
            onDismiss = { dialog = null },
        )
    }
}

private suspend fun savedBytes(controller: PlayHereSettingsController): Long? = try {
    controller.savedAudioBytes()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

/** One source: its place in the order (or off), what it is, and buttons to move it. */
@Composable
private fun SourceRow(
    source: PlaybackSource,
    position: Int?,
    onEnabledChange: (Boolean) -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val enabled = position != null
    val surface = rememberSettingsCardSurface()
    val tile by animateColorAsState(if (enabled) colors.primaryContainer else colors.surfaceContainerHighest, motion.effects(), label = "sourceTile")
    val tileContent by animateColorAsState(if (enabled) colors.onPrimaryContainer else colors.onSurfaceVariant, motion.effects(), label = "sourceTileContent")
    val name = PlayHereSettingsText.name(source)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainer, RectangleShape)
            .toggleable(
                value = enabled,
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                role = Role.Checkbox,
            ) { on ->
                haptic.toggleSwitch()
                onEnabledChange(on)
            }
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.large).drawBehind { drawRect(tile) },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = position,
                transitionSpec = { (scaleIn(motion.fastSpatial()) + fadeIn(motion.fastEffects())).togetherWith(scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects())) },
                label = "sourcePosition",
            ) { shown ->
                if (shown != null) {
                    Text(shown.toString(), style = MaterialTheme.typography.titleLargeEmphasized, color = tileContent)
                } else {
                    Icon(PlayHereSettingsText.icon(source), contentDescription = null, tint = tileContent)
                }
            }
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
            Text(
                if (enabled) PlayHereSettingsText.description(source) else "Off · tap to use",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        if (enabled) {
            MoveButton("Try $name earlier", Icons.Filled.KeyboardArrowUp, onUp)
            MoveButton("Try $name later", Icons.Filled.KeyboardArrowDown, onDown)
        }
    }
}

@Composable
private fun MoveButton(label: String, icon: ImageVector, onClick: (() -> Unit)?) {
    val haptic = LocalHapticController.current
    InamiTooltip(label) {
        IconButton(onClick = { haptic.quickClick(); onClick?.invoke() }, enabled = onClick != null, shapes = IconButtonDefaults.shapes()) {
            Icon(icon, contentDescription = label)
        }
    }
}

private fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

private enum class PlayHereDialog { Space, Clear }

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
        PlaybackSource.THIS_DEVICE_COPY -> "Your own copy, when this device has the song"
        PlaybackSource.SAVED_COPY -> "A copy saved from the other device earlier"
        PlaybackSource.STREAM_FROM_DEVICE -> "The other device's file, over your Wi-Fi"
        PlaybackSource.SAVE_FROM_DEVICE -> "Save the whole song first, then play it"
        PlaybackSource.ONLINE -> "A matching song from your online providers"
    }

    fun icon(source: PlaybackSource): ImageVector = when (source) {
        PlaybackSource.THIS_DEVICE_COPY -> Icons.Filled.PhoneAndroid
        PlaybackSource.SAVED_COPY -> Icons.Filled.CloudDone
        PlaybackSource.STREAM_FROM_DEVICE -> Icons.Filled.Wifi
        PlaybackSource.SAVE_FROM_DEVICE -> Icons.Filled.Download
        PlaybackSource.ONLINE -> Icons.Filled.Public
    }

    fun size(bytes: Long): String = "${bytes / GB} GB"

    fun space(maxBytes: Long, usedBytes: Long?): String =
        usedBytes?.let { "${usedSize(it)} of ${size(maxBytes)} used" } ?: "Up to ${size(maxBytes)}"

    fun usedSize(bytes: Long): String = when {
        bytes >= GB -> (bytes * 10 / GB).let { tenths -> "${tenths / 10}.${tenths % 10} GB" }
        else -> "${bytes / (1024 * 1024)} MB"
    }

    fun confidence(value: MatchConfidence) = when (value) {
        MatchConfidence.HIGH -> "Only close matches"
        MatchConfidence.MEDIUM -> "Close and likely matches"
    }

    fun confidenceShort(value: MatchConfidence) = when (value) {
        MatchConfidence.HIGH -> "Close only"
        MatchConfidence.MEDIUM -> "Close & likely"
    }

    fun tapAction(mode: RemoteSessionMode) = when (mode) {
        RemoteSessionMode.CONTROL -> "Control it"
        RemoteSessionMode.PLAY_HERE -> "Play here"
    }
}
