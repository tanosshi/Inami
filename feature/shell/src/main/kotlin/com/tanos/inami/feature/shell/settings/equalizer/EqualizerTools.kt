package com.tanos.inami.feature.shell.settings.equalizer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.EqualizerExportFormat
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.SpectrumPosition
import java.util.Locale

@Composable
internal fun EqualizerTools(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::previewImport)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) viewModel.cancelExport() else viewModel.writeExport(uri)
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ListeningLabCard(state, viewModel)
        AssignmentSection(state, viewModel)
        ImportExportSection(
            state = state,
            onImport = { importLauncher.launch(IMPORT_MIME_TYPES) },
            onExport = viewModel::prepareExport,
        )
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    }

    state.importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportPreview,
            title = { Text("Import ${preview.formatName}") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { Text("${preview.fidelity.name.replace('_', ' ')} · ${preview.presets.size} preset(s)") }
                    items(preview.presets, key = EqualizerPreset::id) { preset ->
                        Text("${preset.name} · ${preset.bands.size} filters · ${preset.preamp.userPreampDb.db()} dB preamp")
                    }
                    if (preview.unsupportedEffects.isNotEmpty()) {
                        item { Text("Unsupported effects", style = MaterialTheme.typography.titleSmall) }
                        items(preview.unsupportedEffects) { effect -> Text("• ${effect.name}: ${effect.detail.orEmpty()}") }
                    }
                    if (preview.warnings.isNotEmpty()) {
                        item { Text("Warnings", style = MaterialTheme.typography.titleSmall) }
                        items(preview.warnings) { warning -> Text("• $warning") }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = preview.presets.isNotEmpty(),
                    onClick = viewModel::saveImport,
                ) { Text("Save presets") }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissImportPreview) { Text("Cancel") } },
        )
    }

    state.pendingExport?.let { document ->
        AlertDialog(
            onDismissRequest = viewModel::cancelExport,
            title = { Text("Export ${document.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${document.fidelity.name.replace('_', ' ')} · ${document.fileName}")
                    document.warnings.forEach { warning -> Text("• $warning") }
                }
            },
            confirmButton = { Button(onClick = { exportLauncher.launch(document.fileName) }) { Text("Create file") } },
            dismissButton = { TextButton(onClick = viewModel::cancelExport) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ListeningLabCard(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    var showSongPicker by rememberSaveable { mutableStateOf(false) }
    val song = state.playback.currentSong
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Listening Lab", style = MaterialTheme.typography.titleLarge)
            Text(
                if (song == null) "Choose a song to start listening" else "${song.title} · ${song.artist}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::playPause, enabled = song != null) {
                    Text(if (state.playback.isPlaying) "Pause" else "Play")
                }
                OutlinedButton(onClick = { showSongPicker = true }) { Text("Choose song") }
            }
            if (song != null && state.playback.durationMs > 0L) {
                Slider(
                    value = state.playback.positionMs.coerceIn(0L, state.playback.durationMs).toFloat(),
                    onValueChange = { viewModel.seekTo(it.toLong()) },
                    valueRange = 0f..state.playback.durationMs.toFloat(),
                )
                Text("${state.playback.positionMs.duration()} / ${state.playback.durationMs.duration()}")
            }
            if (state.temporarySongActive) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = viewModel::returnToPreviousSong) { Text("Return to previous") }
                    TextButton(onClick = viewModel::keepListeningSong) { Text("Keep this song") }
                }
            }
            HorizontalDivider()
            Text("Original / Equalized / A-B", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = state.listeningComparison == ListeningComparison.ORIGINAL,
                        onClick = { viewModel.selectComparison(ListeningComparison.ORIGINAL) },
                        label = { Text("Original") },
                    )
                }
                item {
                    FilterChip(
                        selected = state.listeningComparison == ListeningComparison.A,
                        onClick = { viewModel.selectComparison(ListeningComparison.A) },
                        label = { Text("A · ${state.activePreset.name}") },
                    )
                }
                state.presets.forEach { preset ->
                    item(key = preset.id) {
                        FilterChip(
                            selected = state.listeningComparison == ListeningComparison.B && state.listeningPresetBId == preset.id,
                            onClick = { viewModel.setListeningPresetB(preset.id) },
                            label = { Text("B · ${preset.name}") },
                        )
                    }
                }
            }
            SettingSwitch("Volume match", state.settings.levelMatchEnabled, viewModel::setLevelMatchEnabled)
            SettingSwitch("Loop range", state.loopEnabled, viewModel::setLoopEnabled)
            if (state.loopEnabled && state.playback.durationMs >= 1_000L) {
                Text("${state.loopStartMs.duration()} – ${state.loopEndMs.duration()}")
                Slider(
                    value = state.loopStartMs.toFloat(),
                    onValueChange = { viewModel.setLoopRange(it.toLong(), state.loopEndMs) },
                    valueRange = 0f..(state.playback.durationMs - 1_000L).coerceAtLeast(1L).toFloat(),
                )
                Slider(
                    value = state.loopEndMs.toFloat(),
                    onValueChange = { viewModel.setLoopRange(state.loopStartMs, it.toLong()) },
                    valueRange = 1_000f..state.playback.durationMs.toFloat(),
                )
            }
            HorizontalDivider()
            SettingSwitch("Live spectrum", state.settings.analyzerEnabled, viewModel::setAnalyzerEnabled)
            if (state.settings.analyzerEnabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpectrumPosition.entries.forEach { position ->
                        FilterChip(
                            selected = state.settings.analyzerPosition == position,
                            onClick = { viewModel.setSpectrumPosition(position) },
                            label = { Text(if (position == SpectrumPosition.PRE_EQ) "Pre-EQ" else "Post-EQ") },
                        )
                    }
                }
            }
            Text(
                "Input ${state.meters.inputPeak.amplitudeDb()} dBFS · Output ${state.meters.outputPeak.amplitudeDb()} dBFS · " +
                    "Limiter ${state.meters.limiterGainReductionDb.db()} dB · Match ${state.meters.comparisonGainDb.db()} dB",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showSongPicker) {
        SongPickerDialog(
            songs = state.librarySongs,
            onDismiss = { showSongPicker = false },
            onSong = { songToPlay ->
                viewModel.chooseListeningSong(songToPlay)
                showSongPicker = false
            },
        )
    }
}

@Composable
private fun SongPickerDialog(
    songs: List<com.tanos.inami.model.Song>,
    onDismiss: () -> Unit,
    onSong: (com.tanos.inami.model.Song) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val visible = songs.asSequence().filter { song ->
        query.isBlank() || song.title.contains(query, true) || song.artist.contains(query, true)
    }.take(100).toList()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose listening song") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    items(visible, key = { it.id }) { song ->
                        TextButton(onClick = { onSong(song) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(song.title)
                                Text(song.artist, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun AssignmentSection(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    var targetTypeName by rememberSaveable { mutableStateOf(EqualizerAssignmentTargetType.OUTPUT_DEVICE.name) }
    var targetKey by rememberSaveable { mutableStateOf("") }
    var presetId by rememberSaveable(state.activePreset.id) { mutableStateOf(state.activePreset.id) }
    val targetType = EqualizerAssignmentTargetType.valueOf(targetTypeName)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Preset assignments", style = MaterialTheme.typography.titleLarge)
            SettingSwitch(
                "Automatic preset selection",
                state.settings.assignmentAutomationEnabled,
                viewModel::setAssignmentAutomationEnabled,
            )
            Text("Current output: ${state.outputRoute.label}", style = MaterialTheme.typography.bodySmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.presets, key = EqualizerPreset::id) { preset ->
                    FilterChip(
                        selected = presetId == preset.id,
                        onClick = { presetId = preset.id },
                        label = { Text(preset.name) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = state.outputRoute.assignmentKeys.isNotEmpty(),
                    onClick = { viewModel.assignCurrentOutput(presetId) },
                ) { Text("Current output") }
                OutlinedButton(
                    enabled = state.playback.currentSong != null,
                    onClick = { viewModel.assignCurrentAlbum(presetId) },
                ) { Text("Current album") }
                OutlinedButton(
                    enabled = state.playback.currentSong != null,
                    onClick = { viewModel.assignCurrentArtist(presetId) },
                ) { Text("Current artist") }
            }
            Text("Manual target", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqualizerAssignmentTargetType.entries, key = { it.name }) { type ->
                    FilterChip(
                        selected = targetType == type,
                        onClick = { targetTypeName = type.name },
                        label = { Text(type.name.replace('_', ' ')) },
                    )
                }
            }
            OutlinedTextField(
                value = targetKey,
                onValueChange = { targetKey = it },
                label = { Text("Stable target key") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = targetKey.isNotBlank(),
                onClick = { viewModel.assignPreset(targetType, targetKey, presetId) },
            ) { Text("Add assignment") }
            if (state.assignments.isEmpty()) {
                Text("No saved assignments", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                state.assignments.sortedWith(compareBy({ it.targetType.name }, { it.targetKey })).forEach { assignment ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(assignment.targetType.name.replace('_', ' '))
                            Text(
                                "${assignment.targetKey} · ${state.presets.firstOrNull { it.id == assignment.presetId }?.name ?: assignment.presetId}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Row {
                            Switch(
                                checked = assignment.enabled,
                                onCheckedChange = { viewModel.setAssignmentEnabled(assignment, it) },
                            )
                            TextButton(onClick = { viewModel.removeAssignment(assignment) }) { Text("Remove") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportExportSection(
    state: EqualizerUiState,
    onImport: () -> Unit,
    onExport: (EqualizerExportFormat) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Import / export", style = MaterialTheme.typography.titleLarge)
            Text(
                "Content signatures select format; unsupported schemas stay detect-only.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onImport) { Text("Choose preset file") }
            Text("Export ${state.activePreset.name}", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqualizerExportFormat.entries, key = { it.name }) { format ->
                    OutlinedButton(onClick = { onExport(format) }) {
                        Text(format.name.replace('_', ' '))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun Long.duration(): String {
    val totalSeconds = (this / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(Locale.US, totalSeconds / 60L, totalSeconds % 60L)
}

private fun Double.db(): String = String.format(Locale.US, "%.1f", this)

private fun Float.amplitudeDb(): String {
    val db = if (this <= 0f) -90.0 else 20.0 * kotlin.math.log10(toDouble())
    return String.format(Locale.US, "%.1f", db.coerceAtLeast(-90.0))
}

private fun Float.db(): String = String.format(Locale.US, "%.1f", this)

private val IMPORT_MIME_TYPES = arrayOf(
    "text/plain",
    "text/csv",
    "application/json",
    "application/xml",
    "text/xml",
    "application/octet-stream",
)
