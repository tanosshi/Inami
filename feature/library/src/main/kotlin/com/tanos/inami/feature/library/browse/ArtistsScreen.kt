package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.model.Album
import com.tanos.inami.model.ArtistGridShape
import com.tanos.inami.model.Artist
import com.tanos.inami.model.CollectionLayout
import java.util.Locale

@Composable
fun ArtistsScreen(
    onArtistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.artistsWithArtwork.collectAsStateWithLifecycle()
    val sortFilter by viewModel.sortFilterState.collectAsStateWithLifecycle()
    val display by viewModel.libraryDisplay.collectAsStateWithLifecycle()
    var selectedArtist by remember { mutableStateOf<Artist?>(null) }
    InamiArtistsContent(
        state = state,
        onArtistClick = onArtistClick,
        onArtistLongClick = { selectedArtist = it },
        sortField = sortFilter.field,
        sortKey = sortFilter,
        layout = display?.artistsLayout ?: CollectionLayout.LIST,
        gridShape = display?.artistGridShape ?: ArtistGridShape.CIRCLE,
        modifier = modifier,
        contentPadding = contentPadding,
    )
    selectedArtist?.let { artist ->
        ArtistActionsSheet(artist = artist, onDismiss = { selectedArtist = null })
    }
}

internal fun applyArtistAlbumArtworkFallbacks(
    artists: List<Artist>,
    albums: List<Album>,
): List<Artist> {
    val usableAlbums = albums.filter { !it.artworkUri.isNullOrBlank() }
    val artworkByArtistId = usableAlbums.filter { it.artistId != null }.groupBy { it.artistId }
    val artworkByArtistName = usableAlbums.filter { it.artistId == null }
        .groupBy { it.artistName.trim().lowercase(Locale.ROOT) }

    return artists.map { artist ->
        if (!artist.imageUri.isNullOrBlank()) {
            artist
        } else {
            val candidates = (
                artworkByArtistId[artist.id].orEmpty() +
                    artworkByArtistName[artist.name.trim().lowercase(Locale.ROOT)].orEmpty()
            ).distinctBy { it.artworkUri }.sortedBy(Album::id)
            if (candidates.isEmpty()) {
                artist.copy(imageUri = null)
            } else {
                val seed = artist.id.hashCode() xor artist.name.hashCode()
                artist.copy(imageUri = candidates[Math.floorMod(seed, candidates.size)].artworkUri)
            }
        }
    }
}
