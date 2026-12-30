package com.tanos.inami.feature.shell.settings.equalizer

import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiRowText
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.res.pluralStringResource
import com.tanos.inami.model.EqualizerImportFidelity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.tanos.inami.model.EqualizerExportFormat
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.ListeningLabSize
import com.tanos.inami.model.SpectrumPosition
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
        SongPickerSheet(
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
private fun SongPickerSheet(
    songs: List<com.tanos.inami.model.Song>,
    onDismiss: () -> Unit,
    onSong: (com.tanos.inami.model.Song) -> Unit,
) {
    val haptic = LocalHapticController.current
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(songs, query) {
        songs.asSequence()
            .filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) }
            .take(100)
            .toList()
    }
    InamiSheet(title = stringResource(R.string.settings_choose_listening_song), onDismiss = onDismiss, scrollable = false) {
        InamiSearchField(query, { query = it }, stringResource(R.string.settings_search_library))
        if (matches.isEmpty()) {
            InamiEmptyState(message = stringResource(R.string.settings_no_matching_songs), icon = Icons.Outlined.SearchOff, compact = true)
        } else {
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                itemsIndexed(matches, key = { _, song -> song.id }) { index, song ->
                    SegmentedListItem(
                        index = index,
                        count = matches.size,
                        onClick = { haptic.quickClick(); onSong(song) },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        ArtworkImage(song.artworkUri, contentDescription = null, modifier = Modifier.size(48.dp))
                        InamiRowText(song.title, song.artist)
                    }
                }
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
            Text(stringResource(R.string.settings_import_export), style = MaterialTheme.typography.titleLargeEmphasized)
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
            title = { Text(stringResource(R.string.shell_import, preview.formatName), style = MaterialTheme.typography.headlineSmallEmphasized) },
            text = {
                LazyColumn(
                    modifier = Modifier.height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { Text(pluralStringResource(R.plurals.eq_import_presets, preview.presets.size, stringResource(preview.fidelity.label()), preview.presets.size)) }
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
                        style = MaterialTheme.typography.headlineSmallEmphasized,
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
                    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                        EXPORT_FORMAT_OPTIONS.forEachIndexed { index, option ->
                            SegmentedListItem(
                                index = index,
                                count = EXPORT_FORMAT_OPTIONS.size,
                                onClick = { haptic.quickClick(); viewModel.prepareExport(option.format) },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                InamiRowText(option.name, option.description)
                                Text(
                                    option.compatibility,
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelLarge,
                                )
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
                    Text(stringResource(document.fidelity.label()))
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

private fun EqualizerImportFidelity.label(): Int = when (this) {
    EqualizerImportFidelity.LOSSLESS -> R.string.eq_fidelity_exact
    EqualizerImportFidelity.FUNCTIONALLY_EQUIVALENT -> R.string.eq_fidelity_same
    EqualizerImportFidelity.APPROXIMATED -> R.string.eq_fidelity_close
    EqualizerImportFidelity.PARTIAL -> R.string.eq_fidelity_partial
    EqualizerImportFidelity.DETECT_ONLY, EqualizerImportFidelity.UNSUPPORTED -> R.string.eq_fidelity_unsupported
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
