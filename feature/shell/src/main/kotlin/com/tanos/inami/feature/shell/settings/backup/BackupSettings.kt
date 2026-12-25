package com.tanos.inami.feature.shell.settings.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.toggle
import com.tanos.inami.data.work.BackupReminder
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LoginTransferSettings
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsFeatureLine
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.songinfo.StateHeader
import com.tanos.inami.feature.shell.setup.ExportGuides
import com.tanos.inami.feature.shell.setup.ImportStepCard
import com.tanos.inami.feature.shell.setup.OuterCorners
import com.tanos.inami.feature.shell.setup.ReceiptRow
import com.tanos.inami.feature.shell.setup.SetupImportViewModel
import com.tanos.inami.model.FeatureId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** [atMs] is null while there was no backup from this phone yet. */
internal data class LastBackup(val atMs: Long?, val reminder: Boolean)

@HiltViewModel
internal class BackupSettingsViewModel @Inject constructor(
    phone: PhoneMemory,
    private val reminder: BackupReminder,
) : ViewModel() {
    /** Null until it was read. */
    val state: StateFlow<LastBackup?> = combine(phone.lastBackupAtMs, reminder.on, ::LastBackup)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun remind(on: Boolean) {
        viewModelScope.launch { reminder.turn(on) }
    }
}

/** Everything that brings a library to another phone or into Inami. */
@Composable
internal fun BackupSettings(
    settingsViewModel: SettingsViewModel,
    viewModel: BackupSettingsViewModel = hiltViewModel(),
    importer: SetupImportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sheetOpen by settingsViewModel.showBackupSheet.collectAsStateWithLifecycle()
    val sheet by settingsViewModel.backupUiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_TYPE)) { uri ->
        if (uri != null) settingsViewModel.exportBackup(uri.toString())
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) settingsViewModel.inspectBackup(uri.toString())
    }
    LaunchedEffect(sheetOpen) { if (sheetOpen) haptic.sectionOpen() }
    if (sheetOpen) {
        BackupSelectionSheet(
            state = sheet,
            onDismiss = settingsViewModel::dismissBackupSheet,
            onExport = { selection ->
                settingsViewModel.chooseBackupParts(selection)
                saver.launch("inami-backup.json")
            },
            onImport = settingsViewModel::importBackup,
        )
    }

    val importState by importer.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importer.inspect(uri)
    }
    val health = LocalFeatureHealth.current

    SettingsPlainItem {
        BackupCard(
            state = state,
            onBackUp = {
                haptic.quickClick()
                settingsViewModel.openBackupSheet()
            },
            onRestore = {
                haptic.quickClick()
                opener.launch(arrayOf(BACKUP_TYPE))
            },
        )
    }
    SwitchRow(
        title = stringResource(R.string.settings_remind_me_once_a_month),
        subtitle = stringResource(R.string.settings_a_notification_when_the_last_backup_gets),
        checked = state?.reminder == true,
        enabled = state != null,
        icon = Icons.Rounded.History,
        // Without permission nobody would see the reminder, so that is asked for first.
        optimistic = false,
        onCheckedChange = { on -> health.toggle(FeatureId.NOTIFICATIONS, on) { viewModel.remind(on) } },
    )
    if (state?.reminder == true) SettingsFeatureLine(FeatureId.NOTIFICATIONS)

    SettingsSubheader(stringResource(R.string.settings_from_another_app))
    SettingsPlainItem {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(searchTargetModifier(IMPORT_TITLE, MaterialTheme.shapes.extraLarge, onCard = true)) {
                ImportStepCard(
                    step = importState.step,
                    corners = OuterCorners.Alone,
                    onPick = { picker.launch(arrayOf("*/*")) },
                    onToggle = importer::toggle,
                    onToggleAll = importer::toggleAll,
                    onConfirm = importer::confirm,
                    onDismiss = importer::dismiss,
                    mainAction = false,
                )
            }
            importState.receipts.asReversed().forEachIndexed { index, receipt ->
                key(importState.receipts.size - index) { ReceiptRow(receipt) }
            }
        }
    }
    SettingsAdvancedSection(
        stateKey = "exportGuides",
        titles = emptySet(),
        title = stringResource(R.string.settings_get_the_file_from_your_old_app),
        subtitle = stringResource(R.string.settings_spotify_apple_music_poweramp_and_more),
        icon = Icons.Rounded.Inventory2,
    ) { SettingsPlainItem { ExportGuides() } }

    LoginTransferSettings()
}

@Composable
private fun BackupCard(state: LastBackup?, onBackUp: () -> Unit, onRestore: () -> Unit) {
    val atMs = state?.atMs
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(CREATE_BACKUP_TITLE, MaterialTheme.shapes.extraLarge, onCard = true))
            .then(searchTargetModifier(RESTORE_BACKUP_TITLE, MaterialTheme.shapes.extraLarge, onCard = true)),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            StateHeader(
                icon = if (state != null && atMs == null) Icons.Rounded.CloudOff else Icons.Rounded.Inventory2,
                title = when {
                    state == null -> stringResource(R.string.settings_backup)
                    atMs == null -> stringResource(R.string.settings_no_backup_yet)
                    else -> stringResource(R.string.settings_backed_up, timeAgo(atMs))
                },
                detail = stringResource(R.string.settings_settings_playlists_and_listening_stats_in),
            )
            BackupButtonGroup(onBackUp = onBackUp, onRestore = onRestore)
        }
    }
}

private const val BACKUP_TYPE = "application/json"
internal const val CREATE_BACKUP_TITLE = "Create a backup"
internal const val RESTORE_BACKUP_TITLE = "Restore a backup"
internal const val IMPORT_TITLE = "Import from another app"
