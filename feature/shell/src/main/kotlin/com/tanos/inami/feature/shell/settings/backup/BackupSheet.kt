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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupResult
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.OpenNeeds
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
            result.settingsGroupsRestored to "settings groups",
            result.playlistsRestored to "playlists",
            result.statsRestored to "listening records",
            result.metadataRestored to "song details",
        ).filter { (count, _) -> count > 0 }.joinToString(" · ") { (count, what) -> "$count $what" }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Backup restored", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                restored.ifEmpty { "Nothing new was in the parts you picked" },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OpenNeeds(Modifier.fillMaxWidth())
        val height = ButtonDefaults.MediumContainerHeight
        Button(
            onClick = { haptic.quickClick(); onDone() },
            modifier = Modifier.fillMaxWidth().heightIn(min = height),
            shapes = ButtonDefaults.shapesFor(height),
        ) { Text("Done", style = ButtonDefaults.textStyleFor(height)) }
    }
}

@Composable
private fun ExportBackupContent(
    catalog: BackupCatalog,
    onExport: (BackupExportSelection) -> Unit,
    onDismiss: () -> Unit,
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
        title = "Create a backup",
        subtitle = "Pick exactly what travels with this file.",
        action = "Back up",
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
            title = "Settings",
            subtitle = "${settings.size} of ${availableSettings.size} groups",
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
            title = "Playlists",
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = catalog.playlists.size + catalog.smartPlaylists.size,
        ) {
            catalog.playlists.forEach { item -> BackupChoice(item.name, item.id in playlists) { haptic.microDialPrecision(); playlists = playlists.toggle(item.id) } }
            catalog.smartPlaylists.forEach { item -> BackupChoice("${item.name} • Smart", item.id in smartPlaylists) { haptic.microDialPrecision(); smartPlaylists = smartPlaylists.toggle(item.id) } }
            if (catalog.playlists.isEmpty() && catalog.smartPlaylists.isEmpty()) EmptyBackupGroup("No playlists yet")
        }
        BackupGroup(
            title = "Listening stats",
            subtitle = "${listOf(stats, telemetry).count { it }} of 2 selected",
            selectedCount = listOf(stats, telemetry).count { it },
            totalCount = 2,
        ) {
            BackupChoice("Play counts and listening history", stats) {
                haptic.microDialPrecision()
                stats = !stats
            }
            BackupChoice(
                "What you use in Inami",
                telemetry,
                supporting = "Counted on this phone. Only for backups you keep.",
            ) {
                haptic.microDialPrecision()
                telemetry = !telemetry
            }
        }
        BackupGroup(
            title = "Metadata cache",
            subtitle = "${metadata.size} of ${BackupMetadataField.entries.size} types",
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
        title = "Restore a backup",
        subtitle = "Turn off anything to keep as is",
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
            title = "Settings",
            subtitle = "${settings.size} selected",
            selectedCount = settings.size,
            totalCount = preview.settingsGroups.size,
        ) {
            preview.settingsGroups.forEach { item ->
                BackupChoice(item.label, item in settings, supporting = item.description) { haptic.microDialPrecision(); settings = settings.toggle(item) }
            }
        }
        if (preview.playlists.isNotEmpty() || preview.smartPlaylists.isNotEmpty()) BackupGroup(
            title = "Playlists",
            subtitle = "${playlists.size + smartPlaylists.size} selected",
            selectedCount = playlists.size + smartPlaylists.size,
            totalCount = preview.playlists.size + preview.smartPlaylists.size,
        ) {
            preview.playlists.forEachIndexed { i, name -> BackupChoice(name, i in playlists) { haptic.microDialPrecision(); playlists = playlists.toggle(i) } }
            preview.smartPlaylists.forEachIndexed { i, name -> BackupChoice("$name • Smart", i in smartPlaylists) { haptic.microDialPrecision(); smartPlaylists = smartPlaylists.toggle(i) } }
        }
        if (preview.hasStats) BackupGroup(
            title = "Listening stats",
            subtitle = if (stats) "Included" else "Not included",
            selectedCount = if (stats) 1 else 0,
            totalCount = 1,
        ) {
            BackupChoice("Play counts, listening history and what you use", stats) {
                haptic.microDialPrecision()
                stats = !stats
            }
        }
        if (preview.metadataFields.isNotEmpty()) BackupGroup(
            title = "Metadata cache",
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
            Text(title, style = MaterialTheme.typography.titleLarge)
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
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            Button(onClick = onAction, enabled = actionEnabled, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(action) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun BackupAllControls(onAll: () -> Unit, onNone: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onNone, shapes = ButtonDefaults.shapes()) { Text("Clear") }
        TextButton(onClick = onAll, shapes = ButtonDefaults.shapes()) { Text("Select all") }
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
        shape = MaterialTheme.shapes.large,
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
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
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
