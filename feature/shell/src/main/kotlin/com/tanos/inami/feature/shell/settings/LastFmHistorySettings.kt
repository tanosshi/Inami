package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmImportFailure
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.BuildConfig
import com.tanos.inami.feature.shell.R
import java.text.NumberFormat

private enum class HistoryTone { NEUTRAL, ACTIVE, SUCCESS, WARNING, ERROR }

private class HistoryStatus(
    val tone: HistoryTone,
    val icon: ImageVector,
    val title: String,
    val detail: String,
    val progress: Float? = null,
    val indeterminate: Boolean = false,
)

private sealed interface HistoryAction {
    data object Download : HistoryAction
    data object Pause : HistoryAction
    data object Resume : HistoryAction
    data object Cancel : HistoryAction
    data object Update : HistoryAction
    data object Repair : HistoryAction
    data object Restart : HistoryAction
    data object Delete : HistoryAction
    data object UseOwnKey : HistoryAction
    data object ChangeKey : HistoryAction
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmHistorySettings(
    username: String?,
    connected: Boolean,
    needsPro: Boolean,
    usingOwnKey: Boolean,
    onAddKey: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LastFmHistorySettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeleteConfirmation by rememberSaveable { mutableStateOf(false) }
    var showRestartConfirmation by rememberSaveable { mutableStateOf(false) }
    var showMercyDebug by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    LaunchedEffect(username) { viewModel.load(username) }

    val run: (HistoryAction) -> Unit = { action ->
        haptic.quickClick()
        val user = username
        if (user != null) {
            when (action) {
                HistoryAction.Download -> viewModel.prepare(user)
                HistoryAction.Pause -> viewModel.pause(user)
                HistoryAction.Resume -> viewModel.resume(user)
                HistoryAction.Cancel -> viewModel.cancel(user)
                HistoryAction.Update, HistoryAction.Repair -> viewModel.repair(user)
                HistoryAction.Restart -> showRestartConfirmation = true
                HistoryAction.Delete -> showDeleteConfirmation = true
                HistoryAction.UseOwnKey, HistoryAction.ChangeKey -> onAddKey()
            }
        }
    }

    val shownError = rememberLastShown(state.errorMessage)
    RevealColumn(modifier, spacing = 12.dp) {
        val motion = InamiMotion.current
        AnimatedContent(
            targetState = historyStatus(state.importState, connected, needsPro, state.preparing),
            contentKey = { it.title },
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.effects()) using SizeTransform(clip = false) { _, _ -> motion.spatial() } },
            label = "lastFmHistoryStatus",
        ) { status -> HistoryStatusCard(status) }

        HistoryActions(
            state = state.importState,
            connected = connected && username != null,
            keyAction = when {
                !needsPro -> null
                usingOwnKey -> HistoryAction.ChangeKey
                else -> HistoryAction.UseOwnKey
            },
            preparing = state.preparing,
            onAction = run,
        )

        Text(
            text = if (connected) {
                stringResource(R.string.settings_keep_your_full_history_on_this_device)
            } else {
                stringResource(R.string.settings_connect_last_fm_before_downloading_your)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        AnimatedVisibility(visible = state.errorMessage != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = cardShapes.large,
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(shownError.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = viewModel::clearError, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_dismiss)) }
                }
            }
        }

        if (BuildConfig.DEBUG || TestersBuild.enabled) {
            TextButton(
                onClick = { showMercyDebug = true },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.End),
            ) { Text(stringResource(R.string.settings_music_mercy_debug)) }
        }
    }

    if (state.confirmationVisible && username != null) {
        DownloadConfirmationSheet(
            username = username,
            state = state,
            onDismiss = viewModel::dismissConfirmation,
            onDownloadNow = { viewModel.start(username, LastFmImportNetworkPolicy.ANY) },
            onWaitForWifi = { viewModel.start(username, LastFmImportNetworkPolicy.UNMETERED) },
        )
    }
    if (showDeleteConfirmation && username != null) {
        DestructiveHistorySheet(
            title = stringResource(R.string.settings_delete_downloaded_history),
            body = stringResource(R.string.settings_s_downloaded_history_and_music_mercy, username),
            actionLabel = stringResource(R.string.settings_delete_history),
            onDismiss = { showDeleteConfirmation = false },
            onConfirm = {
                showDeleteConfirmation = false
                viewModel.delete(username)
            },
        )
    }
    if (showRestartConfirmation && username != null) {
        DestructiveHistorySheet(
            title = stringResource(R.string.settings_restart_history_download),
            body = stringResource(R.string.settings_s_history_is_removed_and_downloaded_again, username),
            actionLabel = stringResource(R.string.settings_restart_download),
            onDismiss = { showRestartConfirmation = false },
            onConfirm = {
                showRestartConfirmation = false
                viewModel.restart(username, LastFmImportNetworkPolicy.ANY)
            },
        )
    }
    if (showMercyDebug) {
        MusicMercyDebugDialog(
            username = username,
            connected = connected,
            onDismiss = { showMercyDebug = false },
        )
    }
}

private fun historyStatus(state: LastFmHistoryImportState, connected: Boolean, needsPro: Boolean, preparing: Boolean): HistoryStatus = when {
    !connected -> HistoryStatus(HistoryTone.NEUTRAL, Icons.Rounded.CloudOff, "Not connected", "Connect your Last.fm account first.")
    preparing -> HistoryStatus(HistoryTone.ACTIVE, Icons.Rounded.HourglassTop, "Checking your account", "Counting scrobbles to estimate the download.", indeterminate = true)
    needsPro && state == LastFmHistoryImportState.NotDownloaded -> HistoryStatus(
        HistoryTone.NEUTRAL, Icons.Rounded.Key, "Needs Last.fm Pro", "Last.fm shares your history only with API keys that have Last.fm Pro.",
    )
    else -> when (state) {
        LastFmHistoryImportState.NotDownloaded -> HistoryStatus(
            HistoryTone.NEUTRAL, Icons.Rounded.CloudDownload, "Not downloaded yet", "Your history stays on Last.fm until you download it.",
        )
        is LastFmHistoryImportState.Preparing -> HistoryStatus(
            HistoryTone.ACTIVE, Icons.Rounded.HourglassTop, "Getting ready", "Starting the download in the background.", indeterminate = true,
        )
        is LastFmHistoryImportState.WaitingForNetwork -> HistoryStatus(
            HistoryTone.WARNING, Icons.Rounded.CloudOff,
            if (state.requiresUnmetered) "Waiting for Wi-Fi" else "Waiting for a connection",
            "Progress is saved. The download continues as soon as the network allows.",
        )
        is LastFmHistoryImportState.Downloading -> HistoryStatus(
            HistoryTone.ACTIVE, Icons.Rounded.Download,
            "Downloading ${formatCount(state.downloaded)}" + (state.expectedTotal?.let { " of ${formatCount(it)}" } ?: " scrobbles"),
            "${state.completedChunks} chunks saved · ${state.connectionLabel}",
            progress = state.expectedTotal?.takeIf { it > 0 }?.let { (state.downloaded.toFloat() / it).coerceIn(0f, 1f) },
            indeterminate = state.expectedTotal == null,
        )
        is LastFmHistoryImportState.Building -> HistoryStatus(
            HistoryTone.ACTIVE, Icons.Rounded.Sync, "Building Music Mercy",
            "Summarising ${formatCount(state.downloaded)} scrobbles across ${state.completedChunks} chunks.", indeterminate = true,
        )
        is LastFmHistoryImportState.Paused -> HistoryStatus(
            HistoryTone.WARNING, Icons.Rounded.Pause, "Paused",
            formatCount(state.downloaded) + (state.expectedTotal?.let { " of ${formatCount(it)} scrobbles saved" } ?: " scrobbles saved"),
            progress = state.expectedTotal?.takeIf { it > 0 }?.let { (state.downloaded.toFloat() / it).coerceIn(0f, 1f) },
        )
        is LastFmHistoryImportState.Retrying -> HistoryStatus(
            HistoryTone.WARNING, Icons.Rounded.Refresh, "Retrying soon",
            "${state.reason.summary()} Saved progress is safe.", indeterminate = true,
        )
        is LastFmHistoryImportState.Partial -> HistoryStatus(
            HistoryTone.WARNING, Icons.Rounded.Warning, "Some scrobbles are missing",
            "${formatCount(state.downloaded)} scrobbles saved" +
                (state.expectedTotal?.let { " of ${formatCount(it)}" } ?: "") +
                if (needsPro) ". The rest needs an API key with Last.fm Pro." else ". Download missing data to fill the gaps.",
            progress = state.expectedTotal?.takeIf { it > 0 }?.let { (state.downloaded.toFloat() / it).coerceIn(0f, 1f) },
        )
        is LastFmHistoryImportState.Completed -> HistoryStatus(
            HistoryTone.SUCCESS, Icons.Rounded.CheckCircle, "History is on this device",
            "${formatCount(state.downloaded)} scrobbles · ${formatBytes(state.storedBytes)}",
        )
        is LastFmHistoryImportState.Failed -> HistoryStatus(
            if (state.failure == LastFmImportFailure.CANCELLED) HistoryTone.NEUTRAL else HistoryTone.ERROR,
            Icons.Rounded.Warning,
            if (state.failure == LastFmImportFailure.CANCELLED) "Download cancelled" else "Download stopped",
            "${state.failure.summary()} Saved chunks were kept.",
        )
    }
}

private fun LastFmImportFailure.summary(): String = when (this) {
    LastFmImportFailure.OFFLINE -> "You're offline."
    LastFmImportFailure.TIMEOUT -> "Last.fm took too long to answer."
    LastFmImportFailure.RATE_LIMITED -> "Last.fm asked Inami to slow down."
    LastFmImportFailure.INVALID_API_KEY -> "The Last.fm API key was rejected."
    LastFmImportFailure.SUSPENDED_API_KEY -> "The Last.fm API key is suspended."
    LastFmImportFailure.PRO_REQUIRED -> "Last.fm shares history only with API keys that have Last.fm Pro."
    LastFmImportFailure.ACCOUNT_NOT_FOUND -> "Last.fm couldn't find this account."
    LastFmImportFailure.ACCOUNT_CHANGED -> "The connected account changed during the download."
    LastFmImportFailure.STORAGE_LOW -> "The device is low on storage."
    LastFmImportFailure.STORAGE_CAP_REACHED -> "The history storage limit was reached."
    LastFmImportFailure.CORRUPT_RESPONSE -> "Last.fm sent data Inami couldn't read."
    LastFmImportFailure.CORRUPT_CHECKPOINT -> "Saved progress was damaged."
    LastFmImportFailure.PERMISSION_OR_FILE_FAILURE -> "History files couldn't be written."
    LastFmImportFailure.CANCELLED -> "You cancelled the download."
    LastFmImportFailure.UNKNOWN_RECOVERABLE -> "Last.fm had a temporary problem."
    LastFmImportFailure.UNKNOWN_PERMANENT -> "Something unexpected went wrong."
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryStatusCard(status: HistoryStatus) {
    val colors = MaterialTheme.colorScheme
    val (container, content, accent) = when (status.tone) {
        HistoryTone.NEUTRAL -> Triple(colors.surfaceContainerHigh, colors.onSurface, colors.secondaryContainer)
        HistoryTone.ACTIVE -> Triple(colors.primaryContainer, colors.onPrimaryContainer, colors.primary)
        HistoryTone.SUCCESS -> Triple(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary)
        HistoryTone.WARNING -> Triple(colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary)
        HistoryTone.ERROR -> Triple(colors.errorContainer, colors.onErrorContainer, colors.error)
    }
    val onAccent = when (status.tone) {
        HistoryTone.NEUTRAL -> colors.onSecondaryContainer
        HistoryTone.ACTIVE -> colors.onPrimary
        HistoryTone.SUCCESS -> colors.onSecondary
        HistoryTone.WARNING -> colors.onTertiary
        HistoryTone.ERROR -> colors.onError
    }
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = cardShapes.extraLarge,
        color = container,
        contentColor = content,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier.size(52.dp).background(accent, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    if (status.indeterminate && status.progress == null) {
                        LoadingIndicator(Modifier.size(36.dp), color = onAccent)
                    } else {
                        Icon(status.icon, contentDescription = null, tint = onAccent)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(status.title, style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(status.detail, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.85f))
                }
            }
            when {
                status.progress != null -> LinearWavyProgressIndicator(
                    progress = { status.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.24f),
                )
                status.indeterminate -> LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.24f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryActions(
    state: LastFmHistoryImportState,
    connected: Boolean,
    keyAction: HistoryAction?,
    preparing: Boolean,
    onAction: (HistoryAction) -> Unit,
) {
    val (wanted, others) = when (state) {
        LastFmHistoryImportState.NotDownloaded -> Pair(HistoryAction.Download, emptyList())
        is LastFmHistoryImportState.Preparing, is LastFmHistoryImportState.WaitingForNetwork ->
            Pair(null, listOf(HistoryAction.Cancel))
        is LastFmHistoryImportState.Downloading, is LastFmHistoryImportState.Building, is LastFmHistoryImportState.Retrying ->
            Pair(HistoryAction.Pause, listOf(HistoryAction.Cancel))
        is LastFmHistoryImportState.Paused -> Pair(HistoryAction.Resume, listOf(HistoryAction.Cancel))
        is LastFmHistoryImportState.Partial -> Pair(HistoryAction.Repair, listOf(HistoryAction.Restart, HistoryAction.Delete))
        is LastFmHistoryImportState.Completed -> Pair(HistoryAction.Update, listOf(HistoryAction.Restart, HistoryAction.Delete))
        is LastFmHistoryImportState.Failed ->
            Pair(if (state.canResume) HistoryAction.Resume else HistoryAction.Restart, listOf(HistoryAction.Delete))
    }
    // Without Last.fm Pro nothing can be downloaded, and starting over would delete what is already here first.
    val primary = if (keyAction != null && wanted != null && wanted != HistoryAction.Pause) keyAction else wanted
    val secondary = if (keyAction != null) others - HistoryAction.Restart else others
    val enabled = connected && !preparing
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        primary?.let { action ->
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = { onAction(action) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().height(height),
                shapes = buttonShapesFor(height),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
            ) {
                Icon(action.icon(), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                Text(action.label(), style = ButtonDefaults.textStyleFor(height))
            }
        }
        if (secondary.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                secondary.forEach { action ->
                    val destructive = action == HistoryAction.Delete
                    if (destructive) {
                        OutlinedButton(
                            onClick = { onAction(action) },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(action.icon(), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(action.label())
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { onAction(action) },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(action.icon(), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(action.label())
                        }
                    }
                }
            }
        }
    }
}

private fun HistoryAction.label(): String = when (this) {
    HistoryAction.Download -> "Download history"
    HistoryAction.Pause -> "Pause"
    HistoryAction.Resume -> "Resume"
    HistoryAction.Cancel -> "Cancel"
    HistoryAction.Update -> "Check for new scrobbles"
    HistoryAction.Repair -> "Download missing data"
    HistoryAction.Restart -> "Start over"
    HistoryAction.Delete -> "Delete"
    HistoryAction.UseOwnKey -> "Use my own key"
    HistoryAction.ChangeKey -> "Change key"
}

private fun HistoryAction.icon(): ImageVector = when (this) {
    HistoryAction.Download -> Icons.Rounded.CloudDownload
    HistoryAction.Pause -> Icons.Rounded.Pause
    HistoryAction.Resume -> Icons.Rounded.PlayArrow
    HistoryAction.Cancel -> Icons.Rounded.CloudOff
    HistoryAction.Update -> Icons.Rounded.Sync
    HistoryAction.Repair -> Icons.Rounded.Download
    HistoryAction.Restart -> Icons.Rounded.Refresh
    HistoryAction.Delete -> Icons.Rounded.Delete
    HistoryAction.UseOwnKey, HistoryAction.ChangeKey -> Icons.Rounded.Key
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadConfirmationSheet(
    username: String,
    state: LastFmHistorySettingsUiState,
    onDismiss: () -> Unit,
    onDownloadNow: () -> Unit,
    onWaitForWifi: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_download_your_last_fm_history), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                if (state.metered) {
                    stringResource(R.string.settings_youre_on_metered_data_a_full_history)
                } else {
                    stringResource(R.string.settings_downloads_every_scrobble_for_in_the, username)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(shape = cardShapes.largeIncreased, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EstimateRow(stringResource(R.string.settings_account), username)
                    EstimateRow(stringResource(R.string.settings_scrobbles), state.estimate?.reportedScrobbles?.let(::formatCount) ?: stringResource(R.string.shell_unknown))
                    EstimateRow(stringResource(R.string.settings_requests), state.estimate?.estimatedRequests?.let { stringResource(R.string.settings_about, it) } ?: stringResource(R.string.shell_unknown))
                    EstimateRow(stringResource(R.string.shell_storage), state.estimate?.estimatedStoredBytes?.let { stringResource(R.string.settings_about, formatBytes(it)) } ?: stringResource(R.string.shell_unknown))
                    EstimateRow(stringResource(R.string.settings_connection), state.connectionLabel)
                }
            }
            Spacer(Modifier.height(4.dp))
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = onDownloadNow,
                modifier = Modifier.fillMaxWidth().height(height),
                shapes = buttonShapesFor(height),
            ) { Text(stringResource(R.string.settings_download_now), style = ButtonDefaults.textStyleFor(height)) }
            OutlinedButton(onClick = onWaitForWifi, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_wait_for_wi_fi)) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_not_now)) }
        }
    }
}

@Composable
private fun EstimateRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DestructiveHistorySheet(
    title: String,
    body: String,
    actionLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(actionLabel) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
        }
    }
}

private fun formatCount(value: Long): String = NumberFormat.getIntegerInstance().format(value)

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "%.1f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}
