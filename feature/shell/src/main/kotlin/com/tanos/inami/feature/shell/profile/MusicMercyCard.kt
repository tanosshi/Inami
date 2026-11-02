package com.tanos.inami.feature.shell.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.MusicMercyResult
import com.tanos.inami.designsystem.LocalHapticController

@Composable
internal fun MusicMercyCard(
    state: MusicMercyUiState,
    onPlay: (Long) -> Unit,
    onDismiss: (String) -> Unit,
    onHide: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onRepair: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Music Mercy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Songs you once played often but have not returned to in a while.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AnimatedContent(
                targetState = state.status,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "Music Mercy state",
            ) { status ->
                when (status) {
                    MusicMercyStatus.Loading -> MercyLoading()
                    MusicMercyStatus.LastFmNotConnected -> MercyMessage(
                        title = "Last.fm not connected",
                        detail = "Connect Last.fm to build Music Mercy from your listening history.",
                        action = "Open settings",
                        onAction = onOpenSettings,
                    )
                    MusicMercyStatus.HistoryNotDownloaded -> MercyMessage(
                        title = "History not downloaded",
                        detail = "Download your Last.fm history in Settings to find forgotten favorites.",
                        action = "Open settings",
                        onAction = onOpenSettings,
                    )
                    MusicMercyStatus.ImportInProgress -> MercyMessage(
                        title = "Import in progress",
                        detail = state.summary?.let { "${it.downloaded} scrobbles saved across ${it.chunks} chunks." }
                            ?: "Your saved history is still downloading.",
                    )
                    MusicMercyStatus.ImportPaused -> MercyMessage(
                        title = "Import paused",
                        detail = "Resume the history download when you are ready.",
                        action = "Manage import",
                        onAction = onOpenSettings,
                    )
                    MusicMercyStatus.Building -> MercyMessage(
                        title = "Building Music Mercy",
                        detail = "Calculating listening patterns from the downloaded history.",
                    )
                    MusicMercyStatus.NotEnoughHistory -> MercyMessage(
                        title = "Not enough history",
                        detail = "No eligible dormant tracks were found yet.",
                    )
                    MusicMercyStatus.RepairNeeded -> MercyMessage(
                        title = "History needs repair",
                        detail = "Some downloaded ranges are missing or damaged.",
                        action = "Repair",
                        onAction = onRepair,
                    )
                    MusicMercyStatus.Error -> MercyMessage(
                        title = "Music Mercy unavailable",
                        detail = state.message ?: "The calculation failed. Your downloaded history is unchanged.",
                        action = "Open settings",
                        onAction = onOpenSettings,
                    )
                    MusicMercyStatus.Ready -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.selection?.results?.take(6).orEmpty().forEachIndexed { index, result ->
                            if (index > 0) HorizontalDivider()
                            MercyResultRow(result, onPlay, onDismiss, onHide)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MercyLoading() {
    Row(
        Modifier.fillMaxWidth().semantics { stateDescription = "Calculating Music Mercy" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LoadingIndicator(Modifier.size(20.dp))
        Text("Calculating…", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MercyMessage(
    title: String,
    detail: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) FilledTonalButton(onClick = { haptic.quickClick(); onAction() }, shapes = ButtonDefaults.shapes()) { Text(action) }
    }
}

@Composable
private fun MercyResultRow(
    result: MusicMercyResult,
    onPlay: (Long) -> Unit,
    onDismiss: (String) -> Unit,
    onHide: (String) -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { contentDescription = "${result.title} by ${result.artist}" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(result.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(
                    result.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { haptic.quickClick(); result.localSongId?.let(onPlay) },
                enabled = result.localSongId != null && !result.localUnavailable,
                modifier = Modifier.semantics {
                    stateDescription = if (result.localSongId == null || result.localUnavailable) {
                        "Unavailable in local library"
                    } else {
                        "Available to play"
                    }
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (result.localSongId == null || result.localUnavailable) "Unavailable" else "Play")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { haptic.quickClick(); onDismiss(result.trackKey) }, shapes = ButtonDefaults.shapes()) { Text("Later") }
            OutlinedButton(onClick = { haptic.quickClick(); onHide(result.trackKey) }, shapes = ButtonDefaults.shapes()) { Text("Hide") }
        }
    }
}
