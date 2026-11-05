package com.tanos.inami.feature.library.home

import com.tanos.inami.designsystem.InamiMotion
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.browse.LibraryStateHost
import com.tanos.inami.feature.library.browse.SongRow
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal data class RecentlyAddedGroup(val label: String, val songs: List<Song>)

internal data class RecentlyAddedContent(
    val groups: List<RecentlyAddedGroup>,
    val songs: List<Song>,
    val capped: Boolean,
)

@HiltViewModel
class RecentlyAddedViewModel @Inject constructor(
    musicRepository: MusicRepository,
) : ViewModel() {
    internal val state: StateFlow<UiState<RecentlyAddedContent>> =
        musicRepository.observeRecentlyAddedSongs(RECENTLY_ADDED_LIMIT)
            .map { songs ->
                if (songs.isEmpty()) {
                    UiState.Empty
                } else {
                    val zone = ZoneId.systemDefault()
                    UiState.Content(
                        RecentlyAddedContent(
                            groups = groupRecentlyAdded(songs, LocalDate.now(zone), zone),
                            songs = songs,
                            capped = songs.size >= RECENTLY_ADDED_LIMIT,
                        ),
                    )
                }
            }
            .catch { emit(UiState.Error(it.message ?: "Couldn't load recently added songs")) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    private companion object {
        const val RECENTLY_ADDED_LIMIT = 300
    }
}

/** Buckets songs (already newest first) into Today, Yesterday, This week, This month, then calendar months. */
internal fun groupRecentlyAdded(songs: List<Song>, today: LocalDate, zone: ZoneId): List<RecentlyAddedGroup> {
    val groups = LinkedHashMap<String, MutableList<Song>>()
    for (song in songs) {
        groups.getOrPut(recentlyAddedLabel(song, today, zone)) { mutableListOf() } += song
    }
    return groups.map { (label, items) -> RecentlyAddedGroup(label, items) }
}

private fun recentlyAddedLabel(song: Song, today: LocalDate, zone: ZoneId): String {
    if (song.dateAddedSec <= 0L) return EARLIER_LABEL
    val added = Instant.ofEpochSecond(song.dateAddedSec).atZone(zone).toLocalDate()
    val daysAgo = ChronoUnit.DAYS.between(added, today)
    return when {
        daysAgo <= 0L -> "Today"
        daysAgo == 1L -> "Yesterday"
        daysAgo < 7L -> "This week"
        daysAgo < 30L -> "This month"
        else -> added.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    }
}

@Composable
fun RecentlyAddedScreen(
    onNavigateUp: () -> Unit,
    onPlayFrom: (songs: List<Song>, songId: Long?) -> Unit,
    onShuffle: (songs: List<Song>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: RecentlyAddedViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val content = (state as? UiState.Content)?.data
    HomeDetailScaffold(
        title = "Recently added",
        subtitle = content?.let { if (it.capped) "Newest ${it.songs.size} songs" else songCount(it.songs.size) },
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { scaffoldPadding ->
        LibraryStateHost(
            state = state.asListState(),
            emptyMessage = "No songs added yet",
            emptyHint = "Songs show up here as soon as your library finds them.",
            modifier = Modifier.padding(top = scaffoldPadding.calculateTopPadding()).fillMaxSize(),
        ) {
            if (content != null) {
                RecentlyAddedList(
                    content = content,
                    onPlayFrom = onPlayFrom,
                    onShuffle = onShuffle,
                    listPadding = PaddingValues(
                        bottom = detailListPadding(scaffoldPadding, contentPadding).calculateBottomPadding(),
                    ),
                )
            }
        }
    }
}

/** [LibraryStateHost] works on lists; expose the flat song list while keeping the grouped content for rendering. */
private fun UiState<RecentlyAddedContent>.asListState(): UiState<List<Song>> = when (this) {
    UiState.Loading -> UiState.Loading
    UiState.Empty -> UiState.Empty
    is UiState.Error -> this
    is UiState.Content -> UiState.Content(data.songs)
}

private fun songCount(count: Int): String = if (count == 1) "1 song" else "$count songs"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecentlyAddedList(
    content: RecentlyAddedContent,
    onPlayFrom: (List<Song>, Long?) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    listPadding: PaddingValues,
) {
    val haptic = LocalHapticController.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = listPadding) {
        item(key = "recently-added-actions") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        haptic.successPulse()
                        onPlayFrom(content.songs, null)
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
                        onShuffle(content.songs)
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Shuffle", Modifier.padding(start = 8.dp))
                }
            }
        }
        content.groups.forEach { group ->
            stickyHeader(key = "group-${group.label}") {
                HomeGroupHeader(label = group.label, trailing = songCount(group.songs.size))
            }
            itemsIndexed(group.songs, key = { _, song -> song.id }) { index, song ->
                val isFirst = index == 0
                Surface(
                    modifier = Modifier
                        .animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = segmentTopGap(isFirst)),
                    shape = segmentShape(isFirst, index == group.songs.lastIndex),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    SongRow(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        artworkUri = song.artworkUri,
                        onClick = { onPlayFrom(content.songs, song.id) },
                    )
                }
            }
        }
    }
}

private const val EARLIER_LABEL = "Earlier"
