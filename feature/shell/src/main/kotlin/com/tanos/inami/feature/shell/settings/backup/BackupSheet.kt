package com.tanos.inami.feature.shell.settings.backup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.countOf
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupResult
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.health.OpenNeeds
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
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
            is BackupUiState.Export -> ExportBackupContent(state.catalog, onExport, onDismiss)
            is BackupUiState.Import -> ImportBackupContent(state.uri, state.preview, onImport, onDismiss)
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

@Composable
internal fun ExportBackupContent(
    catalog: BackupCatalog,
    onExport: (BackupExportSelection) -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.settings_create_a_backup),
    subtitle: String = stringResource(R.string.settings_pick_exactly_what_travels_with_this_file),
    action: String = stringResource(R.string.settings_back_up),
) {
    val haptic = LocalHapticController.current
    val availableSettings = remember(catalog) {
        BackupSettingsGroup.entries.filterNot {
            it == BackupSettingsGroup.CUSTOM_PROVIDERS && !catalog.hasCustomProviders
        }
    }
    var settings by remember(catalog) { mutableStateOf(availableSettings.toSet()) }
    var playlists by remember(catalog) { mutableStateOf(catalog.playlists.map { it.id }.toSet()) }
    var smartPlaylists by remember(catalog) { mutableStateOf(catalog.smartPlaylists.map { it.id }.toSet()) }
    var stats by remember(catalog) { mutableStateOf(true) }
    var telemetry by remember(catalog) { mutableStateOf(false) }
    var metadata by remember(catalog) { mutableStateOf(emptySet<BackupMetadataField>()) }
    val any = settings.isNotEmpty() || playlists.isNotEmpty() || smartPlaylists.isNotEmpty() || stats || telemetry ||
        metadata.isNotEmpty()

    BackupSheetFrame(
        icon = Icons.Filled.Backup,
        title = title,
        subtitle = subtitle,
        action = action,
        actionEnabled = any,
        onAction = {
            haptic.quickClick()
            onExport(BackupExportSelection(settings, playlists, smartPlaylists, stats, metadata, includeTelemetry = telemetry))
        },
        onDismiss = onDismiss,
    ) {
        BackupAllControls(
            onAll = {
                haptic.quickClick()
                settings = availableSettings.toSet()
                playlists = catalog.playlists.map { it.id }.toSet()
                smartPlaylists = catalog.smartPlaylists.map { it.id }.toSet()
                stats = true
                telemetry = true
                metadata = BackupMetadataField.entries.toSet()
            },
            onNone = {
                haptic.quickClick()
                settings = emptySet(); playlists = emptySet(); smartPlaylists = emptySet(); stats = false; telemetry = false
                metadata = emptySet()
            },
        )
        BackupGroup(
            title = stringResource(R.string.settings_settings),
            subtitle = stringResource(R.string.settings_of_groups, settings.size, availableSettings.size),
            selectedCount = settings.size,
            totalCount = availableSettings.size,
        ) {
            availableSettings.forEach { item ->
                BackupChoice(item.label, item in settings, supporting = item.description) { 
                    haptic.microDialPrecision()
                    settings = settings.toggle(item) 
                }
            }
        }
        BackupGroup(
            title = stringResource(R.string.settings_playlists),
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = catalog.playlists.size + catalog.smartPlaylists.size,
        ) {
            catalog.playlists.forEach { item -> BackupChoice(item.name, item.id in playlists) { haptic.microDialPrecision(); playlists = playlists.toggle(item.id) } }
            catalog.smartPlaylists.forEach { item -> BackupChoice(stringResource(R.string.settings_smart, item.name), item.id in smartPlaylists) { haptic.microDialPrecision(); smartPlaylists = smartPlaylists.toggle(item.id) } }
            if (catalog.playlists.isEmpty() && catalog.smartPlaylists.isEmpty()) EmptyBackupGroup(stringResource(R.string.settings_no_playlists_yet))
        }
        BackupGroup(
            title = stringResource(R.string.shell_listening_stats),
            subtitle = stringResource(R.string.settings_of_2_selected, listOf(stats, telemetry).count { it }),
            selectedCount = listOf(stats, telemetry).count { it },
            totalCount = 2,
        ) {
            BackupChoice(stringResource(R.string.settings_play_counts_and_listening_history), stats) {
                haptic.microDialPrecision()
                stats = !stats
            }
            BackupChoice(
                stringResource(R.string.settings_what_you_use_in_inami),
                telemetry,
                supporting = stringResource(R.string.settings_counted_on_this_phone_only_for_backups),
            ) {
                haptic.microDialPrecision()
                telemetry = !telemetry
            }
        }
        BackupGroup(
            title = stringResource(R.string.settings_metadata_cache),
            subtitle = stringResource(R.string.settings_of_types, metadata.size, BackupMetadataField.entries.size),
            selectedCount = metadata.size,
            totalCount = BackupMetadataField.entries.size,
        ) {
            BackupMetadataField.entries.forEach { item -> BackupChoice(item.label, item in metadata) { haptic.microDialPrecision(); metadata = metadata.toggle(item) } }
        }
    }
}

@Composable
private fun ImportBackupContent(
    uri: String,
    preview: BackupPreview,
    onImport: (String, BackupImportSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var settings by remember(preview) { mutableStateOf(preview.settingsGroups) }
    var playlists by remember(preview) { mutableStateOf(preview.playlists.indices.toSet()) }
    var smartPlaylists by remember(preview) { mutableStateOf(preview.smartPlaylists.indices.toSet()) }
    var stats by remember(preview) { mutableStateOf(preview.hasStats) }
    var metadata by remember(preview) { mutableStateOf(preview.metadataFields) }
    val any = settings.isNotEmpty() || playlists.isNotEmpty() || smartPlaylists.isNotEmpty() || stats || metadata.isNotEmpty()

    BackupSheetFrame(
        icon = Icons.Filled.Restore,
        title = stringResource(R.string.settings_restore_a_backup),
        subtitle = stringResource(R.string.settings_turn_off_anything_to_keep_as_is),
        action = "Restore selected",
        actionEnabled = any,
        onAction = { 
            haptic.quickClick()
            onImport(uri, BackupImportSelection(settings, playlists, smartPlaylists, stats, metadata)) 
        },
        onDismiss = onDismiss,
    ) {
        BackupAllControls(
            onAll = {
                haptic.quickClick()
                settings = preview.settingsGroups
                playlists = preview.playlists.indices.toSet()
                smartPlaylists = preview.smartPlaylists.indices.toSet()
                stats = preview.hasStats
                metadata = preview.metadataFields
            },
            onNone = { 
                haptic.quickClick()
                settings = emptySet(); playlists = emptySet(); smartPlaylists = emptySet(); stats = false; metadata = emptySet() 
            },
        )
        if (preview.settingsGroups.isNotEmpty()) BackupGroup(
            title = stringResource(R.string.settings_settings),
            subtitle = "${settings.size} selected",
            selectedCount = settings.size,
            totalCount = preview.settingsGroups.size,
        ) {
            preview.settingsGroups.forEach { item ->
                BackupChoice(item.label, item in settings, supporting = item.description) { haptic.microDialPrecision(); settings = settings.toggle(item) }
            }
        }
        if (preview.playlists.isNotEmpty() || preview.smartPlaylists.isNotEmpty()) BackupGroup(
            title = stringResource(R.string.settings_playlists),
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = preview.playlists.size + preview.smartPlaylists.size,
        ) {
            preview.playlists.forEachIndexed { i, name -> BackupChoice(name, i in playlists) { haptic.microDialPrecision(); playlists = playlists.toggle(i) } }
            preview.smartPlaylists.forEachIndexed { i, name -> BackupChoice(stringResource(R.string.settings_smart, name), i in smartPlaylists) { haptic.microDialPrecision(); smartPlaylists = smartPlaylists.toggle(i) } }
        }
        if (preview.hasStats) BackupGroup(
            title = stringResource(R.string.shell_listening_stats),
            subtitle = if (stats) stringResource(R.string.settings_included) else stringResource(R.string.settings_not_included),
            selectedCount = if (stats) 1 else 0,
            totalCount = 1,
        ) {
            BackupChoice(stringResource(R.string.settings_play_counts_listening_history_and_what), stats) {
                haptic.microDialPrecision()
                stats = !stats
            }
        }
        if (preview.metadataFields.isNotEmpty()) BackupGroup(
            title = stringResource(R.string.settings_metadata_cache),
            subtitle = "${metadata.size} selected",
            selectedCount = metadata.size,
            totalCount = preview.metadataFields.size,
        ) {
            preview.metadataFields.forEach { item -> BackupChoice(item.label, item in metadata) { haptic.microDialPrecision(); metadata = metadata.toggle(item) } }
        }
    }
}

@Composable
private fun BackupSheetFrame(
    icon: ImageVector,
    title: String,
    subtitle: String,
    action: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
        }
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
            Button(onClick = onAction, enabled = actionEnabled, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(action) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun BackupAllControls(onAll: () -> Unit, onNone: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onNone, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_clear)) }
        TextButton(onClick = onAll, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_select_all)) }
    }
}

@Composable
private fun BackupGroup(
    title: String,
    subtitle: String,
    selectedCount: Int,
    totalCount: Int,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    Surface(
        shape = cardShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { 
                    if (expanded) haptic.sectionClose() else haptic.sectionOpen()
                    expanded = !expanded 
                }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TriStateCheckbox(
                    state = when {
                        totalCount == 0 || selectedCount == 0 -> ToggleableState.Off
                        selectedCount >= totalCount -> ToggleableState.On
                        else -> ToggleableState.Indeterminate
                    },
                    onClick = null,
                )
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Filled.ExpandMore, null, Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f })
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                    Spacer(Modifier.height(6.dp))
                    content()
                }
            }
        }
    }
}


@Composable
private fun BackupChoice(label: String, checked: Boolean, supporting: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(cardShapes.medium).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = { onClick() })
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EmptyBackupGroup(text: String) { Text(text, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value
