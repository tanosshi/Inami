package com.tanos.inami.feature.library.browse

import com.tanos.inami.common.userMessage

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.home.isExternalGenre
import com.tanos.inami.feature.library.lastfm.LastFmLaunchResult
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.Song
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private data class GenreKey(val id: Long, val name: String)

sealed interface GenreDetailEvent {
    data class PlayLocal(val songId: Long) : GenreDetailEvent
    data class Message(val text: String) : GenreDetailEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GenreDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    private val bridge: LastFmLibraryBridge,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val genre = MutableStateFlow<GenreKey?>(null)
    private val lastFmRepository =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }
    private val eventChannel = Channel<GenreDetailEvent>(Channel.BUFFERED)
    val events: Flow<GenreDetailEvent> = eventChannel.receiveAsFlow()
    val resolvingKey = MutableStateFlow<String?>(null)

    fun setGenre(id: Long, name: String) {
        genre.value = GenreKey(id, name)
    }

    val tracks: StateFlow<UiState<List<Song>>> =
        genre.filterNotNull()
            .flatMapLatest { key ->
                if (isExternalGenre(key.id)) {
                    flow { emit(UiState.Empty) }
                } else {
                    musicRepository.observeGenreTracks(key.id).map { it.toUiState() }
                }
            }
            .catch { emit(UiState.Error(it.userMessage ?: "Failed to load genre")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    /** Last.fm's most played tracks for a genre that is not in the library. */
    val lastFmTracks: StateFlow<UiState<List<LastFmTrackPlayCount>>> =
        genre.filterNotNull()
            .flatMapLatest { key ->
                if (!isExternalGenre(key.id)) {
                    flow { emit(UiState.Empty) }
                } else {
                    flow {
                        emit(UiState.Loading)
                        val repository = lastFmRepository.await()
                        val top = repository.tagTopTracks(key.name, LAST_FM_TAG_LIMIT)
                        if (top.isEmpty()) emit(UiState.Empty) else emitAll(repository.coveredTracks(top).map { it.toUiState() })
                    }
                }
            }
            .catch { emit(UiState.Error(it.userMessage ?: "Couldn't reach Last.fm")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun play(track: LastFmTrackPlayCount) {
        if (resolvingKey.value != null) return
        resolvingKey.value = track.key()
        viewModelScope.launch {
            try {
                when (val result = bridge.launch(track.name, track.artist)) {
                    is LastFmLaunchResult.Local -> eventChannel.send(GenreDetailEvent.PlayLocal(result.songId))
                    LastFmLaunchResult.Streaming -> Unit
                    LastFmLaunchResult.NotFound -> eventChannel.send(GenreDetailEvent.Message("Couldn't find \"${track.name}\" to play"))
                    LastFmLaunchResult.Failed -> eventChannel.send(GenreDetailEvent.Message("Couldn't start \"${track.name}\""))
                }
            } finally {
                resolvingKey.value = null
            }
        }
    }

    private companion object {
        const val LAST_FM_TAG_LIMIT = 50
    }
}

private fun LastFmTrackPlayCount.key() = "$artist|$name"

@Composable
fun GenreDetailScreen(
    genreId: Long,
    genreName: String,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: GenreDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(genreId, genreName) { viewModel.setGenre(genreId, genreName) }
    val context = LocalContext.current
    val currentOnSongClick by rememberUpdatedState(onSongClick)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is GenreDetailEvent.PlayLocal -> currentOnSongClick(event.songId)
                is GenreDetailEvent.Message -> Toast.makeText(context, event.text, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = genreName, onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        if (isExternalGenre(genreId)) {
            val state by viewModel.lastFmTracks.collectAsStateWithLifecycle()
            val resolving by viewModel.resolvingKey.collectAsStateWithLifecycle()
            LibraryStateHost(
                state = state,
                emptyMessage = "Nothing on Last.fm for $genreName",
                emptyHint = "Last.fm has no top tracks for this genre right now.",
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
            ) { tracks ->
                LastFmGenreTracks(tracks, resolving, viewModel::play, contentPadding)
            }
        } else {
            val state by viewModel.tracks.collectAsStateWithLifecycle()
            LibraryStateHost(
                state = state,
                emptyMessage = "No tracks in this genre",
                emptyHint = "Tracks appear here once tagged with this genre.",
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
            ) { songs ->
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                    item {
                        val haptic = LocalHapticController.current
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(onClick = {
                                haptic.successPulse()
                                onPlayAll()
                            }, modifier = Modifier.weight(1f),
                                shapes = ButtonDefaults.shapes(),) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Text("Play all", modifier = Modifier.padding(start = 8.dp))
                            }
                            OutlinedButton(onClick = {
                                haptic.successPulse()
                                onShuffle()
                            }, modifier = Modifier.weight(1f),
                                shapes = ButtonDefaults.shapes(),) {
                                Icon(Icons.Filled.Shuffle, contentDescription = null)
                                Text("Shuffle", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    items(songs, key = { it.id }) { song ->
                        SongRow(
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            artworkUri = song.artworkUri,
                            onClick = { onSongClick(song.id) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LastFmGenreTracks(
    tracks: List<LastFmTrackPlayCount>,
    resolvingKey: String?,
    onPlay: (LastFmTrackPlayCount) -> Unit,
    contentPadding: PaddingValues,
) {
    val haptic = LocalHapticController.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "lastfm-genre-note") {
            Text(
                text = "Not in your library yet. These are the most played tracks for this genre on Last.fm; tap one to play it online.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
        itemsIndexed(tracks, key = { index, track -> "${track.key()}#$index" }) { index, track ->
            val resolving = resolvingKey == track.key()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = resolvingKey == null) {
                        haptic.quickClick()
                        onPlay(track)
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (index < 3) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (index < 3) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    ArtworkImage(track.artworkUrl, null, Modifier.size(52.dp), InamiArtworkShapes.thumbnail)
                    if (resolving) LoadingIndicator(Modifier.size(40.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(track.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
