package com.tanos.inami.feature.shell.settings.lyrics

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.IndexState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.settings.SettingsActionRow
import com.tanos.inami.feature.shell.settings.songinfo.grouped

/** What the one-time preparation behind the fast lyrics search is doing right now. */
@Composable
internal fun LyricsSearchProgress(state: IndexState, onStart: () -> Unit, onPause: () -> Unit, onResume: () -> Unit) {
    AnimatedContent(
        targetState = state,
        contentKey = { it::class },
        transitionSpec = InamiMotion.current.crossfade(),
        modifier = Modifier.fillMaxWidth(),
        label = "lyricsSearchProgress",
    ) { shown ->
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (shown) {
                IndexState.Idle -> SettingsActionRow(
                    title = "Getting ready",
                    subtitle = "Starts in a moment and goes on in the background",
                    actionLabel = "Start",
                    onClick = onStart,
                    icon = Icons.Rounded.Lyrics,
                )
                is IndexState.Indexing -> {
                    SettingsActionRow(
                        title = "Reading your lyrics",
                        subtitle = readingLine(shown),
                        actionLabel = "Pause",
                        onClick = onPause,
                        icon = Icons.Rounded.Lyrics,
                    )
                    LinearWavyProgressIndicator(
                        progress = { shown.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is IndexState.Paused -> {
                    SettingsActionRow(
                        title = "Paused",
                        subtitle = "${shown.indexedCount.grouped()} of ${shown.totalCount.grouped()} songs",
                        actionLabel = "Resume",
                        onClick = onResume,
                        icon = Icons.Rounded.Pause,
                    )
                    LinearWavyProgressIndicator(
                        progress = { shown.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        amplitude = { 0f },
                    )
                }
                is IndexState.Completed -> SettingsActionRow(
                    title = "Ready",
                    subtitle = "${shown.indexedCount.grouped()} songs checked. New ones are added by themselves.",
                    actionLabel = "Redo",
                    onClick = onStart,
                    icon = Icons.Rounded.DoneAll,
                )
                is IndexState.Error -> SettingsActionRow(
                    title = "That didn't work",
                    subtitle = shown.error,
                    subtitleColor = MaterialTheme.colorScheme.error,
                    actionLabel = "Try again",
                    onClick = onStart,
                    icon = Icons.Rounded.PriorityHigh,
                )
            }
        }
    }
}

private fun readingLine(state: IndexState.Indexing): String {
    val minutes = state.estimatedTimeRemainingMs / 60_000
    val count = "${state.indexedCount.grouped()} of ${state.totalCount.grouped()} songs"
    return if (minutes < 1) count else "$count, about $minutes min left"
}
