package com.tanos.inami.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.feature.library.browse.SongRow
import com.tanos.inami.model.Song
import com.tanos.inami.remote.backend.RemoteMusicRepository
import com.tanos.inami.remote.backend.RemoteBackendException
import com.tanos.inami.remote.ui.RemoteErrorMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The normal song rows, backed by indexed pages instead of a bounded whole-library flow. */
@Composable
internal fun InamiPagedTracksContent(
    repository: RemoteMusicRepository,
    request: SongPagingRequest,
    title: String,
    favoriteIds: Set<Long>,
    selectedSongIds: Set<Long>,
    onSongClick: (Long, List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    onBack: (() -> Unit)? = null,
) {
    val policy = LocalBackendUiPolicy.current
    val pages = remember(repository, request) { repository.pagedSongs(request) }.collectAsLazyPagingItems()
    val scope = rememberCoroutineScope()
    var error by remember(repository, request) { mutableStateOf<String?>(null) }
    var building by remember(repository, request) { mutableStateOf(false) }
    fun play(id: Long? = null, shuffled: Boolean = false) {
        if (!policy.playback || !policy.queueEditing || building) return
        scope.launch {
            building = true
            error = null
            try {
                val songs = repository.queueSongs(request).let { if (shuffled) it.shuffled() else it }
                val selected = id ?: songs.firstOrNull()?.id
                if (selected != null && songs.any { it.id == selected }) onSongClick(selected, songs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = if (failure is IllegalArgumentException) "Choose up to 10,000 songs to play."
                    else "Couldn't build this queue. Try again after the device syncs."
            } finally { building = false }
        }
    }
    fun withSong(id: Long, action: (Song) -> Unit) {
        scope.launch { repository.getSong(id)?.let(action) }
    }
    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onBack != null) TextButton(onClick = onBack) { Text("Back") }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            TextButton(onClick = { play() }, enabled = policy.playback && policy.queueEditing && !building) { Text("Play") }
            TextButton(onClick = { play(shuffled = true) }, enabled = policy.playback && policy.queueEditing && !building) { Text("Shuffle") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
        if (pages.loadState.refresh is LoadState.Loading || building) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (pages.loadState.refresh is LoadState.Error) {
            TextButton(onClick = pages::retry) { Text("Couldn't load songs. Retry") }
        }
        if (pages.loadState.refresh is LoadState.NotLoading && pages.itemCount == 0) {
            Text("No songs", modifier = Modifier.padding(20.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(count = pages.itemCount, key = pages.itemKey { it.id }) { index ->
                pages[index]?.let { song ->
                    SongRow(
                        title = song.title, artist = song.artist, album = song.album,
                        artworkUri = song.artworkUri,
                        searchQuery = request.query.orEmpty(),
                        selected = song.id in selectedSongIds,
                        onClick = { play(song.id) },
                        onLongClick = { withSong(song.id, onSongSelect) },
                        onSecondaryClick = { withSong(song.id) { onSongOptions(it, listOf(it)) } },
                        trailing = {
                            Row {
                                if (policy.favoritesEditing) TextButton(onClick = {
                                    onFavoriteChange(song.id, song.id !in favoriteIds)
                                }) { Text(if (song.id in favoriteIds) "Unlike" else "Like") }
                                TextButton(onClick = { withSong(song.id) { onSongOptions(it, listOf(it)) } }) { Text("More") }
                            }
                        },
                    )
                }
            }
            if (pages.loadState.append is LoadState.Loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (pages.loadState.append is LoadState.Error) item {
                TextButton(onClick = pages::retry) { Text("Load more: retry") }
            }
        }
    }
}
