package com.tanos.inami.feature.shell.settings.equalizer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.EqualizerExportFormat
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.EqualizerPreset
import java.util.Locale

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

private fun Double.db(): String = String.format(Locale.US, "%.1f", this)

private val IMPORT_MIME_TYPES = arrayOf(
    "text/plain",
    "text/csv",
    "application/json",
    "application/xml",
    "text/xml",
    "application/octet-stream",
)
