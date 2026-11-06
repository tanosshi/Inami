package com.tanos.inami.feature.shell.settings.equalizer

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.SearchOff
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.InamiMotion
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.equalizerAlbumAssignmentKey
import com.tanos.inami.data.equalizerArtistAssignmentKey
import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.EqualizerExportFormat
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.ListeningLabSize
import com.tanos.inami.model.SpectrumPosition
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.MorphingPlayPauseIcon
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.ui.text.style.TextOverflow
import com.tanos.inami.designsystem.rememberSliderDetentHaptics

@Composable
internal fun ListeningLabSection(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    var showSongPicker by rememberSaveable { mutableStateOf(false) }
    val song = state.playback.currentSong
    val size = state.settings.listeningLabSize
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.animateContentSize(
            animationSpec = InamiMotion.current.spatial(),
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ArtworkImage(
                    model = song?.artworkUri,
                    contentDescription = null,
                    shape = if (state.playback.isPlaying) MaterialShapes.Cookie9Sided.toShape() else MaterialTheme.shapes.large,
                    requestSizePx = 192,
                    modifier = Modifier.size(if (size == ListeningLabSize.COLLAPSED) 48.dp else 64.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text("Listening Lab", style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        song?.title ?: "No song selected",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledIconToggleButton(
                    checked = state.playback.isPlaying,
                    enabled = song != null,
                    onCheckedChange = { haptic.raindropSplashClean(); viewModel.playPause() },
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) {
                    MorphingPlayPauseIcon(isPlaying = state.playback.isPlaying, modifier = Modifier.size(24.dp))
                }
                ListeningLabSizeControls(size, viewModel::setListeningLabSize)
            }
            AnimatedVisibility(
                visible = size != ListeningLabSize.COLLAPSED,
                enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        song?.artist?.takeIf { it.isNotBlank() } ?: "Unknown artist",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (song != null && state.playback.durationMs > 0L) {
                        val seekTicks = rememberSliderDetentHaptics(0f..state.playback.durationMs.toFloat())
                        Slider(
                            value = state.playback.positionMs.coerceIn(0L, state.playback.durationMs).toFloat(),
                            onValueChange = { seekTicks(it); viewModel.seekTo(it.toLong()) },
                            valueRange = 0f..state.playback.durationMs.toFloat(),
                        )
                        Text("${state.playback.positionMs.duration()} / ${state.playback.durationMs.duration()}")
                    }
                    AnimatedVisibility(
                        visible = size != ListeningLabSize.COLLAPSED,
                        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                        exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { haptic.quickClick(); showSongPicker = true }, shapes = ButtonDefaults.shapes()) { Text("Choose song") }
                            if (state.temporarySongActive) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.returnToPreviousSong() }, shapes = ButtonDefaults.shapes()) {
                                        Text("Return to previous")
                                    }
                                    TextButton(onClick = { haptic.quickClick(); viewModel.keepListeningSong() }, shapes = ButtonDefaults.shapes()) { Text("Keep this song") }
                                }
                            }
                            HorizontalDivider()
                            Text("Compare", style = MaterialTheme.typography.titleSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        shape = MaterialTheme.shapes.extraLargeIncreased,
                                        selected = state.listeningComparison == ListeningComparison.ORIGINAL,
                                        onClick = { haptic.quickClick(); viewModel.selectComparison(ListeningComparison.ORIGINAL) },
                                        label = { Text("Original") },
                                    )
                                }
                                item {
                                    FilterChip(
                                        shape = MaterialTheme.shapes.extraLargeIncreased,
                                        selected = state.listeningComparison == ListeningComparison.A,
                                        onClick = { haptic.quickClick(); viewModel.selectComparison(ListeningComparison.A) },
                                        label = { Text("Current") },
                                    )
                                }
                                item {
                                    FilterChip(
                                        shape = MaterialTheme.shapes.extraLargeIncreased,
                                        selected = state.listeningComparison == ListeningComparison.B,
                                        onClick = { haptic.quickClick(); viewModel.selectComparison(ListeningComparison.B) },
                                        label = { Text("Saved") },
                                    )
                                }
                            }
                            SettingSwitch(
                                "Volume match",
                                state.settings.levelMatchEnabled,
                                viewModel::setLevelMatchEnabled,
                            )
                            SettingSwitch("Loop range", state.loopEnabled, viewModel::setLoopEnabled)
                            if (state.loopEnabled && state.playback.durationMs >= 1_000L) {
                                Text("${state.loopStartMs.duration()} – ${state.loopEndMs.duration()}")
                                val loopStartTicks = rememberSliderDetentHaptics(0f..(state.playback.durationMs - 1_000L).coerceAtLeast(1L).toFloat())
                                val loopEndTicks = rememberSliderDetentHaptics(1_000f..state.playback.durationMs.toFloat())
                                Slider(
                                    value = state.loopStartMs.toFloat(),
                                    onValueChange = { loopStartTicks(it); viewModel.setLoopRange(it.toLong(), state.loopEndMs) },
                                    valueRange = 0f..(state.playback.durationMs - 1_000L).coerceAtLeast(1L).toFloat(),
                                )
                                Slider(
                                    value = state.loopEndMs.toFloat(),
                                    onValueChange = { loopEndTicks(it); viewModel.setLoopRange(state.loopStartMs, it.toLong()) },
                                    valueRange = 1_000f..state.playback.durationMs.toFloat(),
                                )
                            }
                            HorizontalDivider()
                            SettingSwitch(
                                "Live spectrum",
                                state.settings.analyzerEnabled,
                                viewModel::setAnalyzerEnabled,
                            )
                            if (state.settings.analyzerEnabled) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SpectrumPosition.entries.forEach { position ->
                                        FilterChip(
                                            shape = MaterialTheme.shapes.extraLargeIncreased,
                                            selected = state.settings.analyzerPosition == position,
                                            onClick = { haptic.quickClick(); viewModel.setSpectrumPosition(position) },
                                            label = {
                                                Text(if (position == SpectrumPosition.PRE_EQ) "Pre-EQ" else "Post-EQ")
                                            },
                                        )
                                    }
                                }
                            }
                            Text(
                                "Input ${state.meters.inputPeak.amplitudeDb()} dBFS · " +
                                    "Output ${state.meters.outputPeak.amplitudeDb()} dBFS · " +
                                    "Limiter ${state.meters.limiterGainReductionDb.db()} dB · " +
                                    "Match ${state.meters.comparisonGainDb.db()} dB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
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
private fun ListeningLabSizeControls(
    size: ListeningLabSize,
    onSize: (ListeningLabSize) -> Unit,
) {
    val haptic = LocalHapticController.current
    val collapsed = size == ListeningLabSize.COLLAPSED
    InamiTooltip(if (collapsed) "Expand Listening Lab" else "Collapse Listening Lab") {
        IconButton(
            onClick = {
                haptic.quickClick()
                onSize(
                    if (collapsed) ListeningLabSize.EXPANDED else ListeningLabSize.COLLAPSED,
                )
            },
            modifier = Modifier.semantics {
                stateDescription = if (collapsed) "Collapsed" else "Expanded"
            },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                imageVector = if (collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                contentDescription = if (collapsed) "Expand Listening Lab" else "Collapse Listening Lab",
            )
        }
    }
}

@Composable
private fun SongPickerDialog(
    songs: List<com.tanos.inami.model.Song>,
    onDismiss: () -> Unit,
    onSong: (com.tanos.inami.model.Song) -> Unit,
) {
    val haptic = LocalHapticController.current
    var query by rememberSaveable { mutableStateOf("") }
    val matches = songs.asSequence()
        .filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) }
        .take(100)
        .toList()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose listening song") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search library") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    if (matches.isEmpty()) {
                        item { InamiEmptyState(message = "No matching songs", icon = Icons.Outlined.SearchOff, compact = true) }
                    }
                    items(matches, key = { it.id }) { song ->
                        TextButton(
                            onClick = { haptic.quickClick(); onSong(song) },
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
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
        dismissButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Close") } },
    )
}

@Composable
internal fun AssignmentSection(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var targetTypeName by rememberSaveable { mutableStateOf(EqualizerAssignmentTargetType.OUTPUT_DEVICE.name) }
    var targetKey by rememberSaveable { mutableStateOf("") }
    var pendingCopy by rememberSaveable { mutableStateOf<String?>(null) }
    val targetType = EqualizerAssignmentTargetType.valueOf(targetTypeName)
    val pendingType = pendingCopy?.substringBefore('|')?.let(EqualizerAssignmentTargetType::valueOf)
    val pendingKey = pendingCopy?.substringAfter('|', missingDelimiterValue = "").orEmpty()
    LaunchedEffect(targetType, state.outputRoute.assignmentKeys, state.playback.currentSong?.id) {
        if (targetKey.isBlank()) targetKey = suggestedTargetKey(targetType, state).orEmpty()
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { haptic.quickClick(); expanded = !expanded }
                    .semantics {
                        role = Role.Button
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Preset assignments", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Automatically use this configuration for selected music or outputs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (state.assignments.isEmpty()) "No assignments" else "${state.assignments.size} assignments",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(if (expanded) "Collapse" else "Expand")
            }
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SettingSwitch(
                        "Automatic assignment selection",
                        state.settings.assignmentAutomationEnabled,
                        viewModel::setAssignmentAutomationEnabled,
                    )
                    Text("Current output: ${state.outputRoute.label}", style = MaterialTheme.typography.bodySmall)
                    Text("Target", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EqualizerAssignmentTargetType.entries, key = { it.name }) { type ->
                            FilterChip(
                                shape = MaterialTheme.shapes.extraLargeIncreased,
                                selected = targetType == type,
                                onClick = {
                                    haptic.quickClick()
                                    targetTypeName = type.name
                                    targetKey = suggestedTargetKey(type, state).orEmpty()
                                },
                                label = { Text(type.name.replace('_', ' ')) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = targetKey,
                        onValueChange = { targetKey = it },
                        label = { Text("Target key") },
                        supportingText = { Text("Current output, artist, and album targets are filled automatically.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = targetKey.isNotBlank(),
                        onClick = {
                            haptic.quickClick()
                            if (state.isDirty) {
                                pendingCopy = "${targetType.name}|$targetKey"
                            } else {
                                viewModel.copyCurrentConfigurationToAssignment(targetType, targetKey)
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Use current configuration") }
                    if (state.assignments.isEmpty()) {
                        InamiEmptyState(message = "No saved assignments", icon = Icons.Outlined.Tune, hint = "Save the current sound for a song, album or output.", compact = true)
                    } else {
                        state.assignments
                            .sortedWith(compareBy({ it.targetType.name }, { it.targetKey }))
                            .forEach { assignment ->
                                AssignmentCard(
                                    assignment = assignment,
                                    onEnabled = { viewModel.setAssignmentEnabled(assignment, it) },
                                    onUpdate = {
                                        if (state.isDirty) {
                                            pendingCopy = "${assignment.targetType.name}|${assignment.targetKey}"
                                        } else {
                                            viewModel.copyCurrentConfigurationToAssignment(
                                                assignment.targetType,
                                                assignment.targetKey,
                                            )
                                        }
                                    },
                                    onRemove = { viewModel.removeAssignment(assignment) },
                                )
                            }
                    }
                }
            }
        }
    }
    if (pendingType != null && pendingKey.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { pendingCopy = null },
            title = { Text("Use unsaved settings?") },
            text = { Text("This assignment will use your current unsaved settings.") },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.quickClick()
                        viewModel.copyCurrentConfigurationToAssignment(pendingType, pendingKey)
                        pendingCopy = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Use current settings") }
            },
            dismissButton = { TextButton(onClick = { haptic.quickClick(); pendingCopy = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AssignmentCard(
    assignment: EqualizerAssignment,
    onEnabled: (Boolean) -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(assignment.targetType.name.replace('_', ' '), style = MaterialTheme.typography.titleSmall)
                    Text(assignment.targetKey, style = MaterialTheme.typography.bodySmall)
                }
                InamiSwitch(checked = assignment.enabled, onCheckedChange = { haptic.toggleSwitch(); onEnabled(it) })
            }
            val snapshot = assignment.configurationSnapshot
            Text(
                if (snapshot == null) {
                    "Linked preset: ${assignment.sourcePresetNameAtCopyTime ?: assignment.presetId}"
                } else {
                    "Copied from: ${assignment.sourcePresetNameAtCopyTime ?: snapshot.name}"
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (assignment.copiedAtEpochMs > 0L) {
                Text(
                    "Updated: ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(assignment.copiedAtEpochMs))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { haptic.quickClick(); onUpdate() }, shapes = ButtonDefaults.shapes()) { Text("Update from current") }
                TextButton(onClick = { haptic.quickClick(); onRemove() }, shapes = ButtonDefaults.shapes()) { Text("Remove") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportExportSection(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    var exportSheetVisible by rememberSaveable { mutableStateOf(false) }
    var exportFileName by rememberSaveable { mutableStateOf("") }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::previewImport)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) viewModel.cancelExport() else viewModel.writeExport(uri)
        exportSheetVisible = false
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Import / export", style = MaterialTheme.typography.titleLarge)
            Text(
                "Import compatible presets or export the current visible configuration.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { haptic.quickClick(); importLauncher.launch(IMPORT_MIME_TYPES) },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Import preset") }
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        viewModel.cancelExport()
                        exportSheetVisible = true
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Export") }
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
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
                        items(preview.unsupportedEffects) { effect ->
                            Text("• ${effect.name}: ${effect.detail.orEmpty()}")
                        }
                    }
                    if (preview.warnings.isNotEmpty()) {
                        item { Text("Warnings", style = MaterialTheme.typography.titleSmall) }
                        items(preview.warnings) { warning -> Text("• $warning") }
                    }
                }
            },
            confirmButton = {
                Button(enabled = preview.presets.isNotEmpty(), onClick = { haptic.successPulse(); viewModel.saveImport() }, shapes = ButtonDefaults.shapes()) {
                    Text("Save presets")
                }
            },
            dismissButton = { TextButton(onClick = { haptic.quickClick(); viewModel.dismissImportPreview() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
        )
    }

    if (exportSheetVisible) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val document = state.pendingExport
        LaunchedEffect(document?.fileName) {
            if (document != null) exportFileName = document.fileName
        }
        ModalBottomSheet(
            onDismissRequest = {
                exportSheetVisible = false
                viewModel.cancelExport()
            },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (document == null) "Export current configuration" else document.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            exportSheetVisible = false
                            viewModel.cancelExport()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Close") }
                }
                if (state.isDirty) {
                    Text(
                        "Exporting current unsaved configuration",
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (document == null) {
                    EXPORT_FORMAT_OPTIONS.forEach { option ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { haptic.quickClick(); viewModel.prepareExport(option.format) },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(option.name, style = MaterialTheme.typography.titleMedium)
                                    Text(option.description, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        option.compatibility,
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                                Text("›", style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = exportFileName,
                        onValueChange = { exportFileName = it },
                        label = { Text("File name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(document.fidelity.name.replace('_', ' '))
                    document.warnings.forEach { warning -> Text("• $warning") }
                    Button(
                        enabled = exportFileName.isNotBlank(),
                        onClick = { haptic.quickClick(); exportLauncher.launch(exportFileName) },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Create file") }
                    TextButton(onClick = { haptic.quickClick(); viewModel.cancelExport() }, shapes = ButtonDefaults.shapes()) { Text("Choose another format") }
                }
            }
        }
    }
}

private data class ExportFormatOption(
    val format: EqualizerExportFormat,
    val name: String,
    val description: String,
    val compatibility: String,
)

private val EXPORT_FORMAT_OPTIONS = listOf(
    ExportFormatOption(
        EqualizerExportFormat.INAMI_JSON,
        "JSON",
        "Full-fidelity Inami preset",
        "Exact",
    ),
    ExportFormatOption(
        EqualizerExportFormat.EQUALIZER_APO,
        "Equalizer APO",
        "Parametric filters for Equalizer APO and Peace",
        "Compatible",
    ),
    ExportFormatOption(
        EqualizerExportFormat.WAVELET,
        "Wavelet",
        "Fixed-grid GraphicEQ profile",
        "Converted",
    ),
    ExportFormatOption(
        EqualizerExportFormat.GENERIC_CSV,
        "CSV",
        "Generic parametric filter table",
        "Converted",
    ),
)

private fun suggestedTargetKey(
    type: EqualizerAssignmentTargetType,
    state: EqualizerUiState,
): String? = when (type) {
    EqualizerAssignmentTargetType.ALBUM ->
        state.playback.currentSong?.album?.takeIf(String::isNotBlank)?.let(::equalizerAlbumAssignmentKey)
    EqualizerAssignmentTargetType.ARTIST ->
        state.playback.currentSong?.artist?.takeIf(String::isNotBlank)?.let(::equalizerArtistAssignmentKey)
    else -> state.outputRoute.assignmentKeys.firstOrNull { it.first == type }?.second
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        InamiSwitch(checked = checked, onCheckedChange = { haptic.toggleSwitch(); onCheckedChange(it) })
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
