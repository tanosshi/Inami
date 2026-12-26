package com.tanos.inami.feature.shell

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.PlaybackErrorSummary
import com.tanos.inami.model.StreamFailure
import kotlinx.coroutines.delay

/**
 * Explains a failed stream in a dialog instead of squeezing the raw error into the mini player. It opens once per
 * failure, however often the wording changes while sources give up; the raw details stay one tap away for bug reports.
 */
@Composable
internal fun PlaybackErrorDialogHost(
    viewModel: PlayerBarViewModel,
    uploadersViewModel: SoulseekUploadersViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val failedUploader by uploadersViewModel.failedUploader.collectAsStateWithLifecycle()
    val context = LocalContext.current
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
    PlaybackErrorDialog(
        songTitle = state.currentSong?.title,
        summary = summary,
        streamErrors = state.streamErrors,
        rawError = error,
        uploader = uploader,
        onIgnoreUploader = { name ->
            dismissedKey = key
            uploadersViewModel.ignoreForAnHour(name)
            Toast.makeText(context, "$name is hidden from Soulseek results for 1 hour", Toast.LENGTH_SHORT).show()
        },
        onBlockUploader = { name ->
            dismissedKey = key
            uploadersViewModel.block(name)
            Toast.makeText(context, "$name is blocked. Unblock in Settings › Accounts & sources › Soulseek.", Toast.LENGTH_SHORT).show()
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
    )
}

private const val ERROR_HOLD_MS = 1_000L

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PlaybackErrorDialog(
    songTitle: String?,
    summary: PlaybackErrorSummary,
    streamErrors: List<StreamFailure>,
    rawError: String,
    uploader: String?,
    onIgnoreUploader: (String) -> Unit,
    onBlockUploader: (String) -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val fullError = remember(rawError, streamErrors) {
        (listOf(rawError) + streamErrors.map { "${it.source}: ${it.reason}" }).joinToString("\n\n")
    }
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(summary.title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            RevealColumn(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                spacing = 12.dp,
            ) {
                songTitle?.let {
                    Text("“$it”", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                }
                Text(summary.message, style = MaterialTheme.typography.bodyMedium)
                uploader?.let {
                    Text(
                        "Uploader: $it",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (streamErrors.isNotEmpty()) {
                    Text(
                        "Sources tried",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = cardShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            streamErrors.forEach { failure ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        failure.source,
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        failure.shortReason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                Surface(shape = cardShapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        summary.hint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
                TextButton(onClick = { showDetails = !showDetails }, shapes = ButtonDefaults.shapes()) {
                    Icon(
                        if (showDetails) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.ArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(if (showDetails) "Hide technical details" else "Technical details")
                }
                AnimatedVisibility(visible = showDetails) {
                    Surface(shape = cardShapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        SelectionContainer {
                            Text(
                                fullError,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onSkip, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Skip")
                }
                if (summary.canRetry) {
                    FilledTonalButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Try again")
                    }
                }
            }
        },
        dismissButton = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (uploader != null) {
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            onBlockUploader(uploader)
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Block uploader")
                    }
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            onIgnoreUploader(uploader)
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Ignore uploader for 1 hour")
                    }
                }
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Close") }
            }
        },
    )
}
