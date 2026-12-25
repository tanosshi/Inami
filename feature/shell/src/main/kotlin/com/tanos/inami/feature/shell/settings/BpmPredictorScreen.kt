package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.data.analysis.BpmAnalyzer
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R

@Composable
fun BpmPredictorRoute(
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: BpmPredictorViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (val current = state) {
            BpmUiState.Picker -> {
                Text(
                    stringResource(R.string.settings_pick_a_local_song_to_estimate_its),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { viewModel.searchQuery.value = it },
                    placeholder = { Text(stringResource(R.string.settings_search_songs)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val songListState = rememberLazyListState()
                LazyColumn(
                    modifier = Modifier.weight(1f).scrollTopFade(songListState),
                    state = songListState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(songs, key = { it.id }) { song ->
                        ListItem(
                            headlineContent = {
                                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                OutlinedButton(onClick = { haptic.quickClick(); viewModel.analyze(song) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_analyze)) }
                            },
                        )
                    }
                }
            }

            is BpmUiState.Analyzing -> {
                Text(
                    stringResource(R.string.settings_analyzing, current.song.title),
                    style = MaterialTheme.typography.titleMedium,
                )
                LinearWavyProgressIndicator(
                    progress = { current.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                HowItWorksCard()
            }

            is BpmUiState.Ready -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(0.dp).padding(4.dp))
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(
                            stringResource(R.string.settings_bpm, "%.1f".format(current.result.dominantBpm)),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            stringResource(R.string.settings_analyzed_in_s, current.song.title, current.result.analysisTimeMs / 1000f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { haptic.quickClick(); viewModel.toggleMetronome() }, shapes = ButtonDefaults.shapes()) {
                        Icon(
                            if (current.metronomeOn) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = null,
                        )
                        Text(
                            if (current.metronomeOn) stringResource(R.string.settings_stop_metronome) else stringResource(R.string.settings_play_with_metronome),
                        )
                    }
                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.reset() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_another_song)) }
                }
                Text(
                    stringResource(R.string.settings_the_metronome_plays_a_soft_tick_and),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val windowListState = rememberLazyListState()
                LazyColumn(
                    modifier = Modifier.weight(1f).scrollTopFade(windowListState),
                    state = windowListState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(current.result.windows.size) { index ->
                        WindowRow(
                            window = current.result.windows[index],
                            active = index == current.activeWindowIndex && current.metronomeOn,
                        )
                    }
                    item { HowItWorksCard() }
                }
            }

            is BpmUiState.Failed -> {
                Text(
                    stringResource(R.string.settings_couldnt_analyze, current.song.title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    current.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { haptic.quickClick(); viewModel.reset() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_pick_another_song)) }
            }
        }
    }
}

@Composable
private fun WindowRow(window: BpmAnalyzer.WindowBpm, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${formatWindowMs(window.startMs)}–${formatWindowMs(window.endMs)}",
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.settings_1f_bpm_conf_2f).format(window.bpm, window.confidence),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HowItWorksCard() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(R.string.settings_how_this_works), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.settings_1_the_file_is_decoded_to_raw),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatWindowMs(ms: Long): String {
    val totalSeconds = ms / 1_000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
