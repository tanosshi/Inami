package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.model.Album
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.SongListItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Composable
fun FavouritesScreen(
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onAlbumClick: (Long) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
) {
    val songs = libraryViewModel.favoriteTracks.collectAsLazyPagingItems()
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val playlistsState by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val favoriteAlbumIds by favouritesViewModel.favoriteAlbumIds.collectAsStateWithLifecycle()
    val favoritePlaylistIds by favouritesViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()

    val albums = remember(albumsState, favoriteAlbumIds) {
        (albumsState as? UiState.Content)?.data.orEmpty().filter { it.id in favoriteAlbumIds }
    }
    val playlists = remember(playlistsState, favoritePlaylistIds) {
        (playlistsState as? UiState.Content)?.data.orEmpty().filter { it.id in favoritePlaylistIds }
    }
    val loading = songs.loadState.refresh is LoadState.Loading ||
        albumsState is UiState.Loading ||
        playlistsState is UiState.Loading

    FavouritesContent(
        playlists = playlists,
        albums = albums,
        songs = songs,
        loading = loading,
        onSongClick = onSongClick,
        onAlbumClick = onAlbumClick,
        onPlaylistClick = onPlaylistClick,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
private fun FavouritesContent(
    playlists: List<Playlist>,
    albums: List<Album>,
    songs: LazyPagingItems<SongListItem>,
    loading: Boolean,
    onSongClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onPlaylistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    when {
        loading && playlists.isEmpty() && albums.isEmpty() && songs.itemCount == 0 -> LoadingState(modifier)
        songs.loadState.refresh is LoadState.Error &&
            playlists.isEmpty() && albums.isEmpty() && songs.itemCount == 0 -> EmptyState(
            message = "Couldn't load favourite songs",
            hint = "Your favourites are unchanged. Try loading them again.",
            actionLabel = "Retry",
            onAction = songs::retry,
            modifier = modifier,
        )
        playlists.isEmpty() && albums.isEmpty() && songs.itemCount == 0 -> EmptyState(
            message = "No favourites yet",
            hint = "Like a playlist, album, or song to collect it here.",
            modifier = modifier,
        )
        else -> LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
            if (playlists.isNotEmpty()) {
                item(key = "playlist_header", contentType = "header") { FavouriteSectionHeader("Playlists") }
                items(
                    items = playlists,
                    key = { "playlist_${it.id}" },
                    contentType = { "playlist" },
                ) { playlist ->
                    FavouriteEntityRow(
                        title = playlist.name,
                        subtitle = "${playlist.trackCount} songs",
                        artwork = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
                        onClick = { onPlaylistClick(playlist.id) },
                    )
                }
            }
            if (albums.isNotEmpty()) {
                item(key = "album_header", contentType = "header") { FavouriteSectionHeader("Albums") }
                items(
                    items = albums,
                    key = { "album_${it.id}" },
                    contentType = { "album" },
                ) { album ->
                    FavouriteEntityRow(
                        title = album.name,
                        subtitle = album.artistName,
                        artwork = album.artworkUri,
                        onClick = { onAlbumClick(album.id) },
                    )
                }
            }
            if (songs.itemCount > 0) {
                item(key = "song_header", contentType = "header") { FavouriteSectionHeader("Songs") }
                items(
                    count = songs.itemCount,
                    key = songs.itemKey { "song_${it.id}" },
                    contentType = songs.itemContentType { "song" },
                ) { index ->
                    val song = songs[index]
                    SongRow(
                        title = song?.title.orEmpty(),
                        artist = song?.artist.orEmpty(),
                        album = song?.album.orEmpty(),
                        artworkUri = song?.artworkUri,
                        onClick = { song?.id?.let(onSongClick) },
                        enabled = song != null,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavouriteSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun FavouriteEntityRow(
    title: String,
    subtitle: String,
    artwork: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            model = artwork,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            shape = RoundedCornerShape(12.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@HiltViewModel
class FavouritesViewModel @Inject constructor(
    private val favoritesRepository: FavoritesRepository,
) : ViewModel() {
    val favoriteIds: StateFlow<Set<Long>> = favoritesRepository.observeFavorites().asFavoriteState()
    val favoriteAlbumIds: StateFlow<Set<Long>> = favoritesRepository.observeFavoriteAlbums().asFavoriteState()
    val favoritePlaylistIds: StateFlow<Set<Long>> = favoritesRepository.observeFavoritePlaylists().asFavoriteState()

    fun toggleAlbum(albumId: Long) {
        viewModelScope.launch {
            favoritesRepository.setAlbumFavorite(albumId, albumId !in favoriteAlbumIds.value)
        }
    }

    fun togglePlaylist(playlistId: Long) {
        viewModelScope.launch {
            favoritesRepository.setPlaylistFavorite(playlistId, playlistId !in favoritePlaylistIds.value)
        }
    }

    private fun kotlinx.coroutines.flow.Flow<Set<Long>>.asFavoriteState(): StateFlow<Set<Long>> =
        stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet(),
        )
}
