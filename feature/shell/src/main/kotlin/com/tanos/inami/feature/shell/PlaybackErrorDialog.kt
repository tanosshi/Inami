package com.tanos.inami.feature.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.PlaybackErrorSummary

/**
 * Explains a failed stream in a dialog instead of squeezing the raw error into the mini player. Each failure is
 * shown once per song; the raw details stay one tap away for bug reports.
 */
@Composable
internal fun PlaybackErrorDialogHost(viewModel: PlayerBarViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val error = state.playbackError
    val key = error?.let { "${state.currentSong?.id}|$it" }
    var dismissedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val haptic = LocalHapticController.current
    LaunchedEffect(key) {
        if (key != null && key != dismissedKey) haptic.elasticBounce()
    }
    if (error == null || key == dismissedKey) return
    val summary = remember(error) { PlaybackErrorSummary.from(error) }
    PlaybackErrorDialog(
        songTitle = state.currentSong?.title,
        summary = summary,
        rawError = error,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaybackErrorDialog(
    songTitle: String?,
    summary: PlaybackErrorSummary,
    rawError: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(summary.title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                songTitle?.let {
                    Text("“$it”", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                }
                Text(summary.message, style = MaterialTheme.typography.bodyMedium)
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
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
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        SelectionContainer {
                            Text(
                                rawError,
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
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Close") }
        },
    )
}
