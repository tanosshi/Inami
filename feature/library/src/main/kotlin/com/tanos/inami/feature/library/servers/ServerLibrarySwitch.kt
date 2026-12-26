package com.tanos.inami.feature.library.servers

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.model.ServerLibraryMode
import com.tanos.inami.model.ServerLibraryStatus
import java.text.NumberFormat

/**
 * Brings the songs of [sourceId] into the library, as online songs or as files. It has no surface of its own;
 * [contentPadding] keeps the tap area as wide as the card around it.
 */
@Composable
fun ServerLibrarySwitch(
    sourceId: String,
    modifier: Modifier = Modifier,
    title: String = "In your library",
    icon: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: ServerLibraryViewModel = hiltViewModel(),
) {
    val status by remember(viewModel, sourceId) { viewModel.status(sourceId) }.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val granted = uri != null && runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        if (granted) viewModel.onDownloadFolderChosen(sourceId, uri.toString())
    }
    ServerLibraryControls(
        status = status,
        title = title,
        icon = icon,
        onMode = { viewModel.setMode(sourceId, it) },
        onUpdate = {
            haptic.quickClick()
            viewModel.syncNow(sourceId)
        },
        onChooseFolder = {
            haptic.quickClick()
            folderPicker.launch(downloadFolderPickerStart(viewModel.currentDownloadFolder.value))
        },
        contentPadding = contentPadding,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerLibraryControls(
    status: ServerLibraryStatus?,
    title: String,
    icon: (@Composable () -> Unit)?,
    onMode: (ServerLibraryMode) -> Unit,
    onUpdate: () -> Unit,
    onChooseFolder: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val enabled = status?.enabled == true
    val direction = LocalLayoutDirection.current
    val sides = PaddingValues(start = contentPadding.calculateStartPadding(direction), end = contentPadding.calculateEndPadding(direction))
    RevealColumn(modifier.fillMaxWidth(), spacing = 4.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = enabled, enabled = status != null, role = Role.Switch) { on ->
                    haptic.toggleSwitch()
                    onMode(if (on) ServerLibraryMode.STREAM else ServerLibraryMode.OFF)
                }
                .padding(contentPadding)
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.invoke() ?: Icon(
                Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    status?.summary().orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status?.failure != null && !status.busy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            InamiSwitch(checked = enabled, onCheckedChange = null, enabled = status != null)
        }
        // Without room of its own below the row, the choices would stick to it.
        if (contentPadding.calculateBottomPadding() < 12.dp) Reveal(enabled) { Spacer(Modifier.height(8.dp)) }
        Reveal(status?.running == true || status?.waiting == true) { UpdateProgress(status, Modifier.padding(sides)) }
        Reveal(enabled) { ModeChoice(status?.mode ?: ServerLibraryMode.STREAM, onMode, Modifier.padding(sides)) }
        Reveal(enabled && status?.needsDownloadFolder == true) {
            FolderNote(onChooseFolder, Modifier.padding(sides))
        }
        Reveal(enabled) {
            TextButton(
                onClick = onUpdate,
                enabled = status?.busy != true,
                shapes = ButtonDefaults.shapes(),
                // Lines the icon up with the text above.
                contentPadding = PaddingValues(horizontal = 0.dp),
                modifier = Modifier.padding(sides).padding(bottom = contentPadding.calculateBottomPadding()),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Update now")
            }
        }
    }
}

/** What switching off does, said once below all switches. */
@Composable
fun ServerLibraryNote(modifier: Modifier = Modifier) {
    Text(
        "Switched on, the songs appear with the rest of your music. Switching off takes them out again. " +
            "Songs in your playlists and saved files stay.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
private fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) { content() }
}

@Composable
private fun ModeChoice(mode: ServerLibraryMode, onMode: (ServerLibraryMode) -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InamiConnectedChoiceGroup(
            options = ACTIVE_MODES,
            // While the row folds away after switching off, the last choice stays on it.
            selected = if (mode == ServerLibraryMode.OFF) ServerLibraryMode.STREAM else mode,
            onSelect = onMode,
            label = { if (it == ServerLibraryMode.STREAM) "Stream" else "Download" },
            icon = { if (it == ServerLibraryMode.STREAM) Icons.Rounded.PlayArrow else Icons.Rounded.SaveAlt },
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        Text(
            if (mode == ServerLibraryMode.DOWNLOAD) {
                "Every song is also saved to your download folder. A big library needs a lot of space."
            } else {
                "The songs play from there and take no space on this device."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderNote(onChooseFolder: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "The songs only stream until you choose a download folder.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onChooseFolder, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Choose folder")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateProgress(status: ServerLibraryStatus?, modifier: Modifier) {
    // The indicator is thinner than the gaps between rows, which would then close around it.
    val bar = modifier.fillMaxWidth().padding(vertical = 4.dp)
    if (status == null || !status.running || status.total <= 0) {
        LinearWavyProgressIndicator(modifier = bar)
    } else {
        val progress by animateFloatAsState(
            targetValue = status.checked.toFloat() / status.total,
            animationSpec = InamiMotion.current.effects(),
            label = "serverLibraryProgress",
        )
        LinearWavyProgressIndicator(progress = { progress }, modifier = bar)
    }
}

private fun ServerLibraryStatus.summary(): String {
    val lastRun = lastRunAtMs
    return when {
        removing -> "Taking the songs out of your library"
        !enabled -> "Off"
        running && checked <= 0 -> "Reading the list of songs"
        running && total > 0 -> "${checked.grouped()} of ${total.grouped()}"
        running -> "${checked.grouped()} songs so far"
        waiting -> "Starting"
        failure != null -> "Couldn't update. $failure"
        lastRun == null -> "Not brought in yet"
        else -> "${if (songCount == 1) "1 song" else "${songCount.grouped()} songs"} · updated ${timeAgo(lastRun)}"
    }
}

private fun Int.grouped(): String = NumberFormat.getIntegerInstance().format(this)

private val ACTIVE_MODES = listOf(ServerLibraryMode.STREAM, ServerLibraryMode.DOWNLOAD)
