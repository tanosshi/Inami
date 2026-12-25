package com.tanos.inami.feature.shell.settings.equalizer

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
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.equalizerAlbumAssignmentKey
import com.tanos.inami.data.equalizerArtistAssignmentKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.MorphingPlayPauseIcon
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.EqualizerExportFormat
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.ListeningLabSize
import com.tanos.inami.model.SpectrumPosition
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ListeningLabSection(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    var showSongPicker by rememberSaveable { mutableStateOf(false) }
    val song = state.playback.currentSong
    val size = state.settings.listeningLabSize
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = cardShapes.extraLarge,
        modifier = Modifier.animateContentSize(
            animationSpec = InamiMotion.current.spatial(),
        ),
    ) {
        RevealColumn(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            spacing = 10.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ArtworkImage(
                    model = song?.artworkUri,
                    contentDescription = null,
                    shape = if (state.playback.isPlaying) MaterialShapes.Cookie9Sided.toShape() else InamiArtworkShapes.tile,
                    requestSizePx = 192,
                    modifier = Modifier.size(if (size == ListeningLabSize.COLLAPSED) 48.dp else 64.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_listening_lab), style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        song?.title ?: stringResource(R.string.settings_no_song_selected),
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
                RevealColumn(spacing = 10.dp) {
                    Text(
                        song?.artist?.takeIf { it.isNotBlank() } ?: stringResource(R.string.settings_unknown_artist),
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
                            OutlinedButton(onClick = { haptic.quickClick(); showSongPicker = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_choose_song)) }
                            if (state.temporarySongActive) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.returnToPreviousSong() }, shapes = ButtonDefaults.shapes()) {
                                        Text(stringResource(R.string.settings_return_to_previous))
                                    }
                                    TextButton(onClick = { haptic.quickClick(); viewModel.keepListeningSong() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_keep_this_song)) }
                                }
                            }
                            HorizontalDivider()
                            Text(stringResource(R.string.settings_compare), style = MaterialTheme.typography.titleSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        shape = cardShapes.extraLargeIncreased,
                                        selected = state.listeningComparison == ListeningComparison.ORIGINAL,
                                        onClick = { haptic.quickClick(); viewModel.selectComparison(ListeningComparison.ORIGINAL) },
                                        label = { Text(stringResource(R.string.settings_original)) },
                                    )
                                }
                                item {
                                    FilterChip(
                                        shape = cardShapes.extraLargeIncreased,
                                        selected = state.listeningComparison == ListeningComparison.A,
                                        onClick = { haptic.quickClick(); viewModel.selectComparison(ListeningComparison.A) },
                                        label = { Text(stringResource(R.string.settings_current)) },
                                    )
                                }
                                item {
                                    FilterChip(
                                        shape = cardShapes.extraLargeIncreased,
                                        selected = state.listeningComparison == ListeningComparison.B,
                                        onClick = { haptic.quickClick(); viewModel.selectComparison(ListeningComparison.B) },
                                        label = { Text(stringResource(R.string.settings_saved)) },
                                    )
                                }
                            }
                            SettingSwitch(
                                stringResource(R.string.settings_volume_match),
                                state.settings.levelMatchEnabled,
                                viewModel::setLevelMatchEnabled,
                            )
                            SettingSwitch(stringResource(R.string.settings_loop_range), state.loopEnabled, viewModel::setLoopEnabled)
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
                                stringResource(R.string.settings_live_spectrum),
                                state.settings.analyzerEnabled,
                                viewModel::setAnalyzerEnabled,
                            )
                            if (state.settings.analyzerEnabled) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SpectrumPosition.entries.forEach { position ->
                                        FilterChip(
                                            shape = cardShapes.extraLargeIncreased,
                                            selected = state.settings.analyzerPosition == position,
                                            onClick = { haptic.quickClick(); viewModel.setSpectrumPosition(position) },
                                            label = {
                                                Text(if (position == SpectrumPosition.PRE_EQ) stringResource(R.string.settings_pre_eq) else stringResource(R.string.settings_post_eq))
                                            },
                                        )
                                    }
                                }
                            }
                            Text(
                                stringResource(R.string.settings_input_dbfs_output_dbfs_limiter_db_match, state.meters.inputPeak.amplitudeDb(), state.meters.outputPeak.amplitudeDb(), state.meters.limiterGainReductionDb.db(), state.meters.comparisonGainDb.db()),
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
    InamiTooltip(if (collapsed) stringResource(R.string.settings_expand_listening_lab) else stringResource(R.string.settings_collapse_listening_lab)) {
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
                contentDescription = if (collapsed) stringResource(R.string.settings_expand_listening_lab) else stringResource(R.string.settings_collapse_listening_lab),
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
        title = { Text(stringResource(R.string.settings_choose_listening_song)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.settings_search_library)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    if (matches.isEmpty()) {
                        item { InamiEmptyState(message = stringResource(R.string.settings_no_matching_songs), icon = Icons.Outlined.SearchOff, compact = true) }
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
        dismissButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_close)) } },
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
        shape = cardShapes.extraLarge,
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
                    Text(stringResource(R.string.settings_preset_assignments), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.settings_automatically_use_this_configuration_for),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (state.assignments.isEmpty()) stringResource(R.string.settings_no_assignments) else "${state.assignments.size} assignments",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(if (expanded) stringResource(R.string.shell_collapse) else stringResource(R.string.shell_expand))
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
                        stringResource(R.string.settings_automatic_assignment_selection),
                        state.settings.assignmentAutomationEnabled,
                        viewModel::setAssignmentAutomationEnabled,
                    )
                    Text(stringResource(R.string.settings_current_output, state.outputRoute.label), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.settings_target), style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EqualizerAssignmentTargetType.entries, key = { it.name }) { type ->
                            FilterChip(
                                shape = cardShapes.extraLargeIncreased,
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
                        label = { Text(stringResource(R.string.settings_target_key)) },
                        supportingText = { Text(stringResource(R.string.settings_current_output_artist_and_album_targets)) },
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
                    ) { Text(stringResource(R.string.settings_use_current_configuration)) }
                    if (state.assignments.isEmpty()) {
                        InamiEmptyState(message = stringResource(R.string.settings_no_saved_assignments), icon = Icons.Outlined.Tune, hint = stringResource(R.string.settings_save_the_current_sound_for_a_song), compact = true)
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
            title = { Text(stringResource(R.string.settings_use_unsaved_settings)) },
            text = { Text(stringResource(R.string.settings_this_assignment_will_use_your_current)) },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.quickClick()
                        viewModel.copyCurrentConfigurationToAssignment(pendingType, pendingKey)
                        pendingCopy = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_use_current_settings)) }
            },
            dismissButton = { TextButton(onClick = { haptic.quickClick(); pendingCopy = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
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
                    stringResource(R.string.settings_linked_preset, assignment.sourcePresetNameAtCopyTime ?: assignment.presetId)
                } else {
                    stringResource(R.string.settings_copied_from, assignment.sourcePresetNameAtCopyTime ?: snapshot.name)
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (assignment.copiedAtEpochMs > 0L) {
                Text(
                    stringResource(R.string.settings_updated, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(assignment.copiedAtEpochMs))),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { haptic.quickClick(); onUpdate() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_update_from_current)) }
                TextButton(onClick = { haptic.quickClick(); onRemove() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_remove)) }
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
        shape = cardShapes.extraLarge,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_import_export), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.settings_import_compatible_presets_or_export_the),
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
                ) { Text(stringResource(R.string.settings_import_preset)) }
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        viewModel.cancelExport()
                        exportSheetVisible = true
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_export)) }
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }

    state.importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportPreview,
            title = { Text(stringResource(R.string.shell_import, preview.formatName)) },
            text = {
                LazyColumn(
                    modifier = Modifier.height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { Text(stringResource(R.string.settings_preset_s, preview.fidelity.name.replace('_', ' '), preview.presets.size)) }
                    items(preview.presets, key = EqualizerPreset::id) { preset ->
                        Text(stringResource(R.string.settings_filters_db_preamp, preset.name, preset.bands.size, preset.preamp.userPreampDb.db()))
                    }
                    if (preview.unsupportedEffects.isNotEmpty()) {
                        item { Text(stringResource(R.string.settings_unsupported_effects), style = MaterialTheme.typography.titleSmall) }
                        items(preview.unsupportedEffects) { effect ->
                            Text("• ${effect.name}: ${effect.detail.orEmpty()}")
                        }
                    }
                    if (preview.warnings.isNotEmpty()) {
                        item { Text(stringResource(R.string.settings_warnings), style = MaterialTheme.typography.titleSmall) }
                        items(preview.warnings) { warning -> Text("• $warning") }
                    }
                }
            },
            confirmButton = {
                Button(enabled = preview.presets.isNotEmpty(), onClick = { haptic.successPulse(); viewModel.saveImport() }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.shell_save_presets))
                }
            },
            dismissButton = { TextButton(onClick = { haptic.quickClick(); viewModel.dismissImportPreview() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) } },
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
                        if (document == null) stringResource(R.string.settings_export_current_configuration) else document.displayName,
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
                    ) { Text(stringResource(R.string.shell_close)) }
                }
                if (state.isDirty) {
                    Text(
                        stringResource(R.string.settings_exporting_current_unsaved_configuration),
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
                        label = { Text(stringResource(R.string.settings_file_name)) },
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
                    ) { Text(stringResource(R.string.settings_create_file)) }
                    TextButton(onClick = { haptic.quickClick(); viewModel.cancelExport() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_choose_another_format)) }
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
