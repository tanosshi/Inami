package com.tanos.inami.feature.library.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.DefaultArtworkFallback
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerSong

/** An artist on a server: picture, everything to play at once, albums, and all songs, also those without an album. */
@Composable
internal fun ServerArtistContent(place: ServerPlace.Detail, list: ServerListState, state: MusicServersUiState, actions: ServerActions) {
    val songs = remember(list.entries) { list.songs }
    val albums = remember(list.entries) { list.entries.mapNotNull { (it as? ServerEntry.Album)?.album } }
    CenteredList {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = ContentMaxWidth),
            contentPadding = ListPadding,
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            item(key = "header", contentType = "header") { ArtistHeader(place, albums.size, songs, actions) }
            coverShelf("Albums", albums, ServerAlbum::id) { AlbumCover(it, actions, Modifier.width(136.dp)) }
            if (songs.isNotEmpty()) {
                item(key = "songs-title", contentType = "title") { SegmentedListHeader("Songs") }
                itemsIndexed(songs, key = { index, song -> "song:$index:${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                    SongRow(song, index, songs.size, state, { actions.onPlay(songs, index) }, actions.onSongMore)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArtistHeader(place: ServerPlace.Detail, albumCount: Int, songs: List<ServerSong>, actions: ServerActions) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                model = place.coverUri,
                contentDescription = null,
                shape = CircleShape,
                modifier = Modifier.size(128.dp),
                fallbackIcon = { DefaultArtworkFallback(icon = Icons.Rounded.Person, iconSize = 56.dp) },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (songs.isEmpty()) albumCount(albumCount) else songCount(songs.size),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
                if (songs.isNotEmpty()) {
                    Text(
                        remember(songs, albumCount) {
                            listOfNotNull(albumCount(albumCount).takeIf { albumCount > 0 }, playingTime(songs)).joinToString(" · ")
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (songs.isNotEmpty()) CollectionButtons(songs, actions)
    }
}

private fun albumCount(count: Int): String = if (count == 1) "1 album" else "$count albums"
