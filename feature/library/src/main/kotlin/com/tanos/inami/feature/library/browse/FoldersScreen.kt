package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.feature.library.taildrive.FolderSourceButton
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The phone's Folders destination (R06): the shared folder browser the desktop uses, over whichever library is
 * shown. Folders come from the library's own paged tree, never from the whole song list.
 */
@HiltViewModel
class FolderBrowserViewModel @Inject constructor(
    val music: MusicRepository,
    private val favorites: FavoritesRepository,
    private val player: PlayerController,
) : ViewModel() {
    val favoriteIds = favorites.observeFavorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun play(songId: Long, queue: List<Song>) {
        val songs = queue.ifEmpty { return }
        player.setQueue(songs.map { it.toSpec() }, songs.indexOfFirst { it.id == songId }.coerceAtLeast(0))
    }

    fun setFavorite(songId: Long, favorite: Boolean) {
        viewModelScope.launch { runCatching { favorites.setFavorite(songId, favorite) } }
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )
}

@Composable
fun FoldersScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    onOpenFolderPicker: () -> Unit = {},
    onOpenTaildrive: (() -> Unit)? = null,
    onOpenServers: (() -> Unit)? = null,
    viewModel: FolderBrowserViewModel = hiltViewModel(),
) {
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val remote = com.tanos.inami.app.LocalBackendUiPolicy.current.remote
    val request = remember { SongPagingRequest() }
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    androidx.compose.foundation.layout.Box(modifier.fillMaxSize()) {
        FolderBrowserContent(
            music = viewModel.music,
            request = request,
            favoriteIds = favoriteIds,
            selectedSongIds = emptySet(),
            onPlay = viewModel::play,
            onSongSelect = { song -> sheetSong = song },
            onSongOptions = { song, _ -> sheetSong = song },
            onFavoriteChange = viewModel::setFavorite,
            errorMessage = { failure -> com.tanos.inami.app.actionFailureText(failure, failure.userMessage ?: "Couldn't load these songs.") },
            contentPadding = contentPadding,
            emptyMessage = "No folders yet",
            emptyHint = if (remote) "Folders appear here once the other device's library syncs."
                else "Add music folders to browse them here. You can manage them in Settings › Library.",
            emptyActionLabel = if (remote) null else "Add folder",
            onEmptyAction = onOpenFolderPicker,
            rootAction = if (!remote && (onOpenTaildrive != null || onOpenServers != null)) {
                {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        onOpenServers?.let {
                            FolderSourceButton("Your servers", Icons.Rounded.Dns, "Open your Subsonic and Jellyfin servers", it)
                        }
                        onOpenTaildrive?.let {
                            FolderSourceButton("Taildrive", Icons.Rounded.FolderShared, "Open Taildrive, music shared over Tailscale", it)
                        }
                    }
                }
            } else {
                null
            },
        )
    }
    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
        )
    }
}
