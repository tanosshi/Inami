package com.tanos.inami.feature.shell.settings.backup

import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.timeAgo
import com.tanos.inami.common.countOf
import com.tanos.inami.data.HistoryExporter
import com.tanos.inami.data.OnlineCopy
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.toggle
import com.tanos.inami.data.work.BackupReminder
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.joined
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LoginTransferSettings
import com.tanos.inami.feature.shell.settings.SettingsFeatureLine
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsRowChevron
import com.tanos.inami.feature.shell.settings.settingsIconFor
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
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

internal sealed interface HistoryExportStep {
    data object Idle : HistoryExportStep
    data object Writing : HistoryExportStep
    data class Done(val listens: Int) : HistoryExportStep
    data object Failed : HistoryExportStep
}

@HiltViewModel
internal class HistoryExportViewModel @Inject constructor(private val exporter: HistoryExporter) : ViewModel() {
    private val _step = MutableStateFlow<HistoryExportStep>(HistoryExportStep.Idle)
    val step: StateFlow<HistoryExportStep> = _step.asStateFlow()

    fun export(uri: String) {
        if (_step.value == HistoryExportStep.Writing) return
        _step.value = HistoryExportStep.Writing
        viewModelScope.launch {
            _step.value = exporter.export(uri).fold({ HistoryExportStep.Done(it) }, { HistoryExportStep.Failed })
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryExportRow(viewModel: HistoryExportViewModel = hiltViewModel()) {
    val step by viewModel.step.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(HISTORY_TYPE)) { uri ->
        if (uri != null) viewModel.export(uri.toString())
    }
    LaunchedEffect(step) { if (step is HistoryExportStep.Done) haptic.successPulse() }
    val title = stringResource(R.string.settings_export_history)
    SettingsNavigationRow(
        icon = settingsIconFor(title),
        title = title,
        subtitle = when (val now = step) {
            HistoryExportStep.Idle -> stringResource(R.string.settings_export_history_help)
            HistoryExportStep.Writing -> stringResource(R.string.settings_export_history_writing)
            is HistoryExportStep.Done -> stringResource(R.string.settings_export_history_done, countOf(now.listens, "listen"))
            HistoryExportStep.Failed -> stringResource(R.string.settings_export_history_failed)
        },
        subtitleColor = if (step == HistoryExportStep.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        enabled = step != HistoryExportStep.Writing,
        onClick = { saver.launch("inami-history.csv") },
        trailing = {
            if (step == HistoryExportStep.Writing) LoadingIndicator(Modifier.size(32.dp)) else SettingsRowChevron()
        },
    )
}

/** Everything that brings a library to another phone or into Inami. */
@Composable
internal fun BackupSettings(
    settingsViewModel: SettingsViewModel,
    viewModel: BackupSettingsViewModel = hiltViewModel(),
    importer: SetupImportViewModel = hiltViewModel(),
    online: OnlineCopyViewModel = hiltViewModel(),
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

    val onlineStep by online.step.collectAsStateWithLifecycle()
    val onlineCopy by online.sent.collectAsStateWithLifecycle()
    var restoringOnlineCopy by rememberSaveable { mutableStateOf(false) }
    onlineStep?.let { step ->
        LaunchedEffect(Unit) { haptic.sectionOpen() }
        OnlineCopySheet(
            step = step,
            password = online.password,
            link = online.link,
            onDismiss = online::close,
            onChoose = online::choose,
            onKeepFor = online::keepFor,
            onMakePassword = online::makePassword,
            onSend = online::send,
            onReceive = online::receive,
        )
    }
    LaunchedEffect(onlineStep) {
        val received = onlineStep as? OnlineCopyStep.Received ?: return@LaunchedEffect
        settingsViewModel.inspectBackup(received.uri)
        restoringOnlineCopy = true
        online.close()
    }
    // The unlocked copy is only needed until it was restored or put aside.
    LaunchedEffect(restoringOnlineCopy) {
        if (!restoringOnlineCopy) return@LaunchedEffect
        // Asked of the view model itself: the state above can still be one frame behind, with the sheet closed.
        settingsViewModel.showBackupSheet.first { open -> !open }
        online.discardReceived()
        restoringOnlineCopy = false
    }

    val importState by importer.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importer.inspect(uri)
    }
    val health = LocalFeatureHealth.current

    SettingsPlainItem {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BackupCard(
                state = state,
                onBackUp = settingsViewModel::openBackupSheet,
                onRestore = { opener.launch(arrayOf(BACKUP_TYPE)) },
            )
            MoveDataCard(copy = onlineCopy, onSend = online::startSending, onReceive = online::startReceiving)
        }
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
    HistoryExportRow()

    SettingsSubheader(stringResource(R.string.settings_from_another_app))
    SettingsPlainItem {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(searchTargetModifier(IMPORT_TITLE, cardShapes.extraLarge, onCard = true)) {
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

    LoginTransferSettings()

    SettingsSubheader(stringResource(R.string.settings_get_the_file_from_your_old_app))
    SettingsPlainItem { ExportGuides() }
}

@Composable
private fun BackupCard(state: LastBackup?, onBackUp: () -> Unit, onRestore: () -> Unit) {
    val atMs = state?.atMs
    val shape = cardShapes.extraLarge.joined(below = true)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(CREATE_BACKUP_TITLE, shape, onCard = true))
            .then(searchTargetModifier(RESTORE_BACKUP_TITLE, shape, onCard = true)),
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
            BackupButtonGroup(
                first = CardAction(stringResource(R.string.settings_back_up), Icons.Filled.FileUpload, onBackUp),
                second = CardAction(stringResource(R.string.settings_restore), Icons.Filled.FileDownload, onRestore),
            )
        }
    }
}

/** The online way to another phone, joined to the card for backup files. */
@Composable
private fun MoveDataCard(copy: OnlineCopy?, onSend: () -> Unit, onReceive: () -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val shown = rememberLastShown(copy)
    val shape = cardShapes.extraLarge.joined(above = true)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(MOVE_DATA_TITLE, shape, onCard = true)),
    ) {
        RevealColumn(Modifier.padding(20.dp), spacing = 20.dp) {
            StateHeader(
                icon = if (copy == null) Icons.Rounded.CloudSync else Icons.Rounded.CloudDone,
                title = stringResource(R.string.settings_move_my_data),
                detail = if (copy == null) {
                    stringResource(R.string.settings_move_this_one_goes_online)
                } else {
                    stringResource(R.string.settings_move_your_copy_is_online_until, expiryText(copy.expiresAtMs))
                },
            )
            BackupButtonGroup(
                first = CardAction(stringResource(R.string.settings_move_send), Icons.AutoMirrored.Rounded.Send, onSend),
                second = CardAction(stringResource(R.string.settings_move_receive), Icons.Rounded.MoveToInbox, onReceive),
                quiet = true,
            )
            AnimatedVisibility(
                visible = copy != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                val label = stringResource(R.string.settings_move_copy_link_again)
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        shown?.let { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, it.link))) } }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(label, Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
        }
    }
}

private const val BACKUP_TYPE = "application/json"
private const val HISTORY_TYPE = "text/csv"
internal const val CREATE_BACKUP_TITLE = "Create a backup"
internal const val RESTORE_BACKUP_TITLE = "Restore a backup"
internal const val MOVE_DATA_TITLE = "Move my data"
internal const val IMPORT_TITLE = "Import from another app"
