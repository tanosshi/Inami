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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.IndexState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.R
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
                    title = stringResource(R.string.settings_getting_ready),
                    subtitle = stringResource(R.string.settings_starts_in_a_moment_and_goes_on),
                    actionLabel = stringResource(R.string.settings_start),
                    onClick = onStart,
                    icon = Icons.Rounded.Lyrics,
                )
                is IndexState.Indexing -> {
                    SettingsActionRow(
                        title = stringResource(R.string.settings_reading_your_lyrics),
                        subtitle = readingLine(shown),
                        actionLabel = stringResource(R.string.settings_pause),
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
                        title = stringResource(R.string.settings_paused),
                        subtitle = stringResource(R.string.settings_of_songs, shown.indexedCount.grouped(), shown.totalCount.grouped()),
                        actionLabel = stringResource(R.string.settings_resume),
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
                    title = stringResource(R.string.shell_ready),
                    subtitle = stringResource(R.string.settings_songs_checked_new_ones_are_added_by, shown.indexedCount.grouped()),
                    actionLabel = stringResource(R.string.settings_redo),
                    onClick = onStart,
                    icon = Icons.Rounded.DoneAll,
                )
                is IndexState.Error -> SettingsActionRow(
                    title = stringResource(R.string.settings_that_didnt_work),
                    subtitle = shown.error,
                    subtitleColor = MaterialTheme.colorScheme.error,
                    actionLabel = stringResource(R.string.shell_try_again),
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
