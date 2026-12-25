package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.library.browse.LibraryStateHost
import com.tanos.inami.feature.library.browse.SongRow
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
import java.time.LocalDate

@Composable
fun OnThisDayScreen(
    onNavigateUp: () -> Unit,
    onPlayFrom: (songs: List<Song>, songId: Long?) -> Unit,
    onShuffle: (songs: List<Song>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: ListeningMemoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.onThisDay.collectAsStateWithLifecycle()
    val saving by viewModel.isSaving.collectAsStateWithLifecycle()
    val memory = (state as? UiState.Content)?.data
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is MemoriesEvent.Saved -> snackbarHostState.showSnackbar("Saved as “${event.playlistName}”")
                is MemoriesEvent.Failed -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }
    HomeDetailScaffold(
        title = if (memory?.widened == true) "Around this day" else "On this day",
        subtitle = memory?.let { "${it.date.format(DayMonth)} · ${onThisDaySummary(it)}" },
        onNavigateUp = onNavigateUp,
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { scaffoldPadding ->
        LibraryStateHost(
            state = state.asSongListState(),
            emptyMessage = "Nothing from this date yet",
            emptyHint = "Music you play today shows up here on ${LocalDate.now().format(DayMonth)} next year.",
            modifier = Modifier.padding(top = scaffoldPadding.calculateTopPadding()).fillMaxSize(),
        ) {
            if (memory != null) {
                OnThisDayList(
                    memory = memory,
                    saving = saving,
                    onPlayFrom = onPlayFrom,
                    onShuffle = onShuffle,
                    onSave = viewModel::saveOnThisDay,
                    listPadding = PaddingValues(bottom = detailListPadding(scaffoldPadding, contentPadding).calculateBottomPadding()),
                )
            }
        }
    }
}

private fun UiState<OnThisDayUi>.asSongListState(): UiState<List<Song>> = when (this) {
    UiState.Loading -> UiState.Loading
    UiState.Empty -> UiState.Empty
    is UiState.Error -> this
    is UiState.Content -> UiState.Content(data.songs)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnThisDayList(
    memory: OnThisDayUi,
    saving: Boolean,
    onPlayFrom: (List<Song>, Long?) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onSave: () -> Unit,
    listPadding: PaddingValues,
) {
    val haptic = LocalHapticController.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = listPadding) {
        item(key = "on-this-day-actions") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        haptic.successPulse()
                        onPlayFrom(memory.songs, null)
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Play all", Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(
                    onClick = {
                        haptic.successPulse()
                        onShuffle(memory.songs)
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Shuffle", Modifier.padding(start = 8.dp))
                }
                InamiTooltip("Save as playlist") {
                    FilledTonalIconButton(
                        onClick = {
                            haptic.quickClick()
                            onSave()
                        },
                        enabled = !saving,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(48.dp),
                    ) {
                        if (saving) {
                            LoadingIndicator(Modifier.size(24.dp))
                        } else {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Save as playlist")
                        }
                    }
                }
            }
        }
        if (memory.widened || memory.blendsLastFm) {
            item(key = "on-this-day-note") {
                Text(
                    text = listOfNotNull(
                        "Not much on the day itself, so this includes the days around it.".takeIf { memory.widened },
                        "Includes plays from your Last.fm history.".takeIf { memory.blendsLastFm },
                    ).joinToString(" "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }
        }
        memory.years.forEach { year ->
            val yearSongs = year.songs.map(MemorySong::song)
            stickyHeader(key = "year-${year.year}") {
                HomeGroupHeader(
                    label = yearLabel(year.year, memory.date),
                    trailing = if (year.plays == 1) "1 play" else "${year.plays} plays",
                )
            }
            itemsIndexed(year.songs, key = { _, entry -> "${year.year}-${entry.song.id}" }) { index, entry ->
                val isFirst = index == 0
                Surface(
                    modifier = Modifier
                        .animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = segmentTopGap(isFirst)),
                    shape = segmentShape(isFirst, index == year.songs.lastIndex),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    SongRow(
                        title = entry.song.title,
                        artist = entry.song.artist,
                        album = entry.song.album,
                        artworkUri = entry.song.artworkUri,
                        onClick = { onPlayFrom(yearSongs, entry.song.id) },
                        trailing = if (entry.plays > 1) {
                            {
                                Text(
                                    "×${entry.plays}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}
