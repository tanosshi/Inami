package com.tanos.inami.feature.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.AppMessages
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiActionRow
import com.tanos.inami.designsystem.component.InamiFoldRow
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.model.PlaybackErrorSummary
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamFailure
import com.tanos.inami.network.StreamingRepairState
import kotlinx.coroutines.delay

/**
 * Explains a failed stream in a sheet instead of squeezing the raw error into the mini player. It opens once per
 * failure, however often the wording changes while sources give up; the raw details stay one tap away for bug reports.
 */
@Composable
internal fun PlaybackErrorHost(
    viewModel: PlayerBarViewModel,
    onPickAnother: (String) -> Unit,
    uploadersViewModel: SoulseekUploadersViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val repair by viewModel.repair.collectAsStateWithLifecycle()
    val failedUploader by uploadersViewModel.failedUploader.collectAsStateWithLifecycle()
    val error = state.playbackError
    val key = if (error == null) null else state.currentSong?.id?.toString().orEmpty()
    var dismissedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var heldBackKey by remember { mutableStateOf<String?>(null) }
    val haptic = LocalHapticController.current
    // A failed source is often replaced by the next one within a moment; only an error that outlives
    // the hold is worth interrupting the user for.
    LaunchedEffect(key) {
        heldBackKey = null
        if (key == null) dismissedKey = null
        if (key == null || key == dismissedKey) return@LaunchedEffect
        delay(ERROR_HOLD_MS)
        heldBackKey = key
        haptic.elasticBounce()
    }
    if (error == null || key == dismissedKey || key != heldBackKey) return
    val summary = remember(error) { PlaybackErrorSummary.from(error) }
    val uploader = failedUploader?.takeIf { error.startsWith(PlaybackErrorSummary.SOULSEEK_PREFIX) }
    PlaybackErrorSheet(
        song = state.currentSong,
        summary = summary,
        streamErrors = state.streamErrors,
        rawError = error,
        repair = repair,
        uploader = uploader,
        onIgnoreUploader = { name ->
            dismissedKey = key
            uploadersViewModel.ignoreForAnHour(name)
            AppMessages.show("$name is hidden from Soulseek results for 1 hour")
        },
        onBlockUploader = { name ->
            dismissedKey = key
            uploadersViewModel.block(name)
            AppMessages.show("$name is blocked. Unblock in Settings › Accounts & sources › Soulseek.")
        },
        onDismiss = { dismissedKey = key },
        onRetry = {
            dismissedKey = key
            viewModel.retryCurrent()
        },
        onSkip = {
            dismissedKey = key
            viewModel.skipNext()
        },
        onPickAnother = { words ->
            dismissedKey = key
            onPickAnother(words)
        },
    )
}

private const val ERROR_HOLD_MS = 1_000L

@Composable
private fun PlaybackErrorSheet(
    song: Song?,
    summary: PlaybackErrorSummary,
    streamErrors: List<StreamFailure>,
    rawError: String,
    repair: StreamingRepairState,
    uploader: String?,
    onIgnoreUploader: (String) -> Unit,
    onBlockUploader: (String) -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
    onPickAnother: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val searchWords = remember(song) { listOfNotNull(song?.title, song?.artist).filter(String::isNotBlank).joinToString(" ") }
    InamiSheet(
        title = song?.title?.takeIf(String::isNotBlank)?.let { "$it won't play" } ?: summary.title,
        onDismiss = onDismiss,
    ) {
        RevealColumn(spacing = 16.dp) {
            RepairCard(repair)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ArtworkImage(model = song?.artworkUri, contentDescription = null, modifier = Modifier.size(56.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(summary.title, style = MaterialTheme.typography.titleMediumEmphasized, color = colors.error)
                    Text(summary.message, style = MaterialTheme.typography.bodyMedium)
                    Text(summary.hint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (summary.canRetry) HeroButton("Try again", primary = !repair.step.running, modifier = Modifier.fillMaxWidth(), onClick = onRetry)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TonalAction("Skip song", Icons.Rounded.SkipNext, Modifier.weight(1f), onClick = onSkip)
                if (searchWords.isNotEmpty()) {
                    TonalAction("Pick another", Icons.Rounded.Search, Modifier.weight(1f)) { onPickAnother(searchWords) }
                }
            }
        }
        if (streamErrors.isNotEmpty()) TriedSources(streamErrors)
        MoreRows(rawError, streamErrors, uploader, onIgnoreUploader, onBlockUploader)
    }
}

@Composable
private fun TonalAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    FilledTonalButton(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        shapes = ButtonDefaults.shapes(),
        modifier = modifier,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = ButtonDefaults.IconSpacing).size(ButtonDefaults.IconSize))
        Text(label)
    }
}

@Composable
private fun TriedSources(failures: List<StreamFailure>) {
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListHeader("What was tried")
        failures.forEachIndexed { index, failure ->
            SegmentedListItem(index = index, count = failures.size, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                InamiRowText(title = failure.source, detail = failure.shortReason)
            }
        }
    }
}

@Composable
private fun MoreRows(
    rawError: String,
    streamErrors: List<StreamFailure>,
    uploader: String?,
    onIgnoreUploader: (String) -> Unit,
    onBlockUploader: (String) -> Unit,
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val fullError = remember(rawError, streamErrors) {
        (listOf(rawError) + streamErrors.map { "${it.source}: ${it.reason}" }).joinToString("\n\n")
    }
    val first = if (uploader == null) 0 else 2
    val count = first + if (showDetails) 2 else 1
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        SegmentedListHeader("More")
        if (uploader != null) {
            InamiActionRow(
                index = 0,
                count = count,
                title = "Avoid $uploader for an hour",
                detail = "Their files stay out of Soulseek results until then",
                icon = Icons.Rounded.Timer,
                onClick = { onIgnoreUploader(uploader) },
            )
            InamiActionRow(
                index = 1,
                count = count,
                title = "Always avoid $uploader",
                detail = "You can undo this in the Soulseek settings",
                icon = Icons.Rounded.Block,
                onClick = { onBlockUploader(uploader) },
            )
        }
        InamiFoldRow(
            index = first,
            count = count,
            title = "Technical details",
            icon = Icons.Rounded.Code,
            open = showDetails,
            onToggle = { showDetails = !showDetails },
        )
        if (showDetails) {
            SegmentedListItem(index = first + 1, count = count, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                SelectionContainer {
                    Text(fullError, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                }
            }
        }
    }
}
