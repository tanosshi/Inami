package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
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

@Composable
fun PushedFavouritesScreen(
    onNavigateUp: () -> Unit,
    contentPadding: PaddingValues,
    onOpenAlbum: (Long) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
) {
    PushedScreenScaffold(title = "Favourites", onNavigateUp = onNavigateUp) { modifier ->
        FavouritesScreen(
            modifier = modifier,
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            onOpenAlbum = onOpenAlbum,
            onOpenPlaylist = onOpenPlaylist,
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

/** Gives a tab-root screen a back bar so it can be pushed from Home without becoming a tab. */
@Composable
private fun PushedScreenScaffold(
    title: String,
    onNavigateUp: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { InamiTopBar(title = title, onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        content(Modifier.padding(innerPadding).fillMaxSize())
    }
}
