package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.tanos.inami.designsystem.LocalHapticController

/**
 * The song list of Tracks, folders and search results for every backend. Rows come from indexed pages;
 * Play, Shuffle and a tap build the queue with [MusicRepository.queueSongs], in the order shown.
 * Actions the active device does not allow are shown disabled, never silently ignored.
 */
@Composable
fun PagedTracksContent(
    music: MusicRepository,
    request: SongPagingRequest,
    favoriteIds: Set<Long>,
    selectedSongIds: Set<Long>,
    onPlay: (songId: Long, queue: List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    errorMessage: (Throwable) -> String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    emptyMessage: String = "No tracks yet",
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: () -> Unit = {},
    header: (@Composable () -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val policy = LocalBackendUiPolicy.current
    val pages = remember(music, request) { music.pagedSongs(request) }.collectAsLazyPagingItems()
    val scope = rememberCoroutineScope()
    var error by remember(music, request) { mutableStateOf<String?>(null) }
    var building by remember(music, request) { mutableStateOf(false) }
    val canPlay = policy.playback && policy.queueEditing

    fun play(songId: Long?, shuffled: Boolean = false) {
        if (!canPlay || building) return
        scope.launch {
            building = true
            error = null
            try {
                val queue = music.queueSongs(request).let { if (shuffled) it.shuffled() else it }
                val start = songId?.takeIf { id -> queue.any { it.id == id } } ?: queue.firstOrNull()?.id
                if (start != null) onPlay(start, queue)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = errorMessage(failure)
            } finally {
                building = false
            }
        }
    }

    /** Actions on a selected row cover the whole selection, loaded as full songs. */
    fun openOptions(id: Long) {
        scope.launch {
            try {
                val song = music.getSong(id) ?: return@launch
                val area = if (id in selectedSongIds && selectedSongIds.size > 1) music.getSongs(selectedSongIds.toList()) else listOf(song)
                onSongOptions(song, area)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = errorMessage(failure)
            }
        }
    }

    /** The loaded rows, for shift-click ranges; rows not loaded yet cannot be part of a range. */

    Column(modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        header?.invoke()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(onClick = { haptic.raindropSplashClean(); play(null) }, enabled = canPlay && !building && pages.itemCount > 0, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Play")
            }
            OutlinedButton(onClick = { haptic.raindropSplashClean(); play(null, shuffled = true) }, enabled = canPlay && !building && pages.itemCount > 0, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Filled.Shuffle, contentDescription = null)
                Text("Shuffle")
            }
            if (!canPlay) {
                Text(
                    "Playing isn't allowed on this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        if (pages.loadState.refresh is LoadState.Loading || building) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        when {
            pages.loadState.refresh is LoadState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TextButton(onClick = { haptic.quickClick(); pages.retry() }, shapes = ButtonDefaults.shapes()) { Text("Couldn't load songs. Retry") }
            }
            pages.loadState.refresh is LoadState.NotLoading && pages.itemCount == 0 ->
                EmptyState(message = emptyMessage, hint = emptyHint, actionLabel = emptyActionLabel, onAction = onEmptyAction)
            else -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            ) {
                items(count = pages.itemCount, key = pages.itemKey { it.id }) { index ->
                    val song = pages[index] ?: return@items
                    val favorite = song.id in favoriteIds
                    SongRow(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        artworkUri = song.artworkUri,
                        searchQuery = request.query.orEmpty(),
                        selected = song.id in selectedSongIds,
                        enabled = canPlay || selectedSongIds.isNotEmpty(),
                        onClick = {
                            if (selectedSongIds.isNotEmpty()) onSongSelect(song.asSong()) else play(song.id)
                        },
                        onLongClick = { onSongSelect(song.asSong()) },
                        trailing = {
                            Row {
                                if (policy.favoritesEditing) {
                                    InamiTooltip(if (favorite) "Remove from favourites" else "Add to favourites") {
                                        IconButton(onClick = { haptic.raindropSplashClean(); onFavoriteChange(song.id, !favorite) }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(
                                                if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                                contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                                            )
                                        }
                                    }
                                }
                                InamiTooltip("Track actions") {
                                    IconButton(onClick = { haptic.accordionUnfold(); openOptions(song.id) }, shapes = IconButtonDefaults.shapes()) {
                                        Icon(Icons.Filled.MoreHoriz, contentDescription = "Track actions")
                                    }
                                }
                            }
                        },
                    )
                }
                if (pages.loadState.append is LoadState.Loading) item { LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                if (pages.loadState.append is LoadState.Error) item {
                    TextButton(onClick = { haptic.quickClick(); pages.retry() }, shapes = ButtonDefaults.shapes()) { Text("Couldn't load more songs. Retry") }
                }
            }
        }
    }
}

/** Enough of a song for selection and ranges; playing always loads full songs from the repository. */
private fun SongListItem.asSong(): Song = Song(
    id = id, title = title, artist = artist, album = album, durationMs = durationMs,
    artworkUri = artworkUri, sourceUri = "", year = year, trackNumber = trackNumber,
    sizeBytes = sizeBytes, dateAddedSec = dateAddedSec,
)
