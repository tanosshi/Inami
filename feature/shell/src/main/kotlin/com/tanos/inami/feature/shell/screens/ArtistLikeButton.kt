package com.tanos.inami.feature.shell.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.data.favoriteArtistKey
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.playlist.CollectionLikeButton

/** Likes the artist itself. [names] are the spellings it goes by here; the library's own comes first. */
@Composable
internal fun ArtistLikeButton(
    names: List<String?>,
    imageUrl: String?,
    viewModel: FavouritesViewModel = hiltViewModel(),
) {
    // Another device's library shares no liked artists.
    if (LocalBackendUiPolicy.current.remote) return
    val likedArtists by viewModel.likedArtists.collectAsStateWithLifecycle()
    val known = remember(names) { names.filterNotNull().filter(String::isNotBlank) }
    val liked = remember(known, likedArtists) {
        val keys = known.map(::favoriteArtistKey)
        likedArtists.orEmpty().any { it.key in keys }
    }
    CollectionLikeButton(
        liked = liked,
        enabled = known.isNotEmpty() && likedArtists != null,
        subject = "artist",
        onToggle = { viewModel.toggleArtist(known, imageUrl) },
    )
}
