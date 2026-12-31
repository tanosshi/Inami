package com.tanos.inami.feature.shell.settings.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.countOf
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupResult
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.health.OpenNeeds
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.BackupUiState

@Composable
internal fun BackupSelectionSheet(
    state: BackupUiState,
    onDismiss: () -> Unit,
    onExport: (BackupExportSelection) -> Unit,
    onImport: (String, BackupImportSelection) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        when (state) {
            BackupUiState.Idle, BackupUiState.LoadingExport, BackupUiState.LoadingImport, BackupUiState.Restoring -> {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator()
                }
            }
            is BackupUiState.Export -> ExportBackupContent(state.catalog, onExport)
            is BackupUiState.Import -> ImportBackupContent(state.uri, state.preview, onImport)
            is BackupUiState.Restored -> RestoredBackupContent(state.result, onDismiss)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RestoredBackupContent(result: BackupResult, onDone: () -> Unit) {
    val haptic = LocalHapticController.current
    LaunchedEffect(result) { haptic.successPulse() }
    val restored = remember(result) {
        listOf(
            result.settingsGroupsRestored to "settings group",
            result.playlistsRestored to "playlist",
            result.statsRestored to "listening record",
            result.metadataRestored to "song detail",
        ).filter { (count, _) -> count > 0 }.joinToString(" · ") { (count, what) -> countOf(count, what) }
    }
    RevealColumn(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        spacing = 20.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.settings_backup_restored), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                restored.ifEmpty { stringResource(R.string.settings_nothing_new_was_in_the_parts_you) },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (result.songsNotFound > 0) {
                Text(
                    pluralStringResource(R.plurals.settings_backup_songs_not_found, result.songsNotFound, result.songsNotFound),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OpenNeeds(Modifier.fillMaxWidth())
        val height = ButtonDefaults.MediumContainerHeight
        Button(
            onClick = { haptic.quickClick(); onDone() },
            modifier = Modifier.fillMaxWidth().heightIn(min = height),
            shapes = buttonShapesFor(height),
        ) { Text(stringResource(R.string.shell_done), style = ButtonDefaults.textStyleFor(height)) }
    }
}
