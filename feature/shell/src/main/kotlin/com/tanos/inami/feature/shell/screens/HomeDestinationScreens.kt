package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.home.OnThisDayScreen
import com.tanos.inami.feature.library.home.RecentlyAddedScreen
import com.tanos.inami.feature.shell.LibraryHandoffViewModel

@Composable
fun RecentlyAddedRoute(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    RecentlyAddedScreen(
        onNavigateUp = onNavigateUp,
        onPlayFrom = { songs, songId -> handoff.playPlaylist(songs, songId) },
        onShuffle = handoff::shufflePlaylist,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    )
}

@Composable
fun OnThisDayRoute(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    OnThisDayScreen(
        onNavigateUp = onNavigateUp,
        onPlayFrom = { songs, songId -> handoff.playPlaylist(songs, songId) },
        onShuffle = handoff::shufflePlaylist,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PushedFavouritesScreen(
    onNavigateUp: () -> Unit,
    contentPadding: PaddingValues,
    onOpenAlbum: (Long) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenArtist: (ArtistDetail) -> Unit,
    onOpenPicker: () -> Unit,
) {
    PushedScreenScaffold(
        title = "Favourites",
        onNavigateUp = onNavigateUp,
        actions = {
            InamiTooltip("Add favourites") {
                IconButton(onClick = onOpenPicker, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add favourites")
                }
            }
        },
    ) { modifier ->
        FavouritesScreen(
            modifier = modifier,
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            onOpenAlbum = onOpenAlbum,
            onOpenPlaylist = onOpenPlaylist,
            onOpenArtist = onOpenArtist,
        )
    }
}

@Composable
fun PushedGenresScreen(
    onNavigateUp: () -> Unit,
    onGenreClick: (Long, String) -> Unit,
    contentPadding: PaddingValues,
) {
    PushedScreenScaffold(title = "Genres", onNavigateUp = onNavigateUp) { modifier ->
        GenresScreen(
            onGenreClick = onGenreClick,
            modifier = modifier,
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
        )
    }
}

@Composable
private fun PushedScreenScaffold(
    title: String,
    onNavigateUp: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { InamiTopBar(title = title, onNavigateUp = onNavigateUp, actions = actions) },
    ) { innerPadding ->
        content(Modifier.padding(top = innerPadding.calculateTopPadding()).fillMaxSize())
    }
}
