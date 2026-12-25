package com.tanos.inami.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.AlbumsScreen
import com.tanos.inami.feature.library.browse.ArtistsScreen
import com.tanos.inami.feature.library.browse.FoldersScreen
import com.tanos.inami.feature.library.browse.GenresScreen
import com.tanos.inami.feature.library.browse.LibrarySearchBar
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.TracksScreen
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistsScreen
import com.tanos.inami.model.Song

@Composable
fun LibraryScreen(
    onSongClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onGenreClick: (Long, String) -> Unit,
    onFolderClick: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    onOpenFolderPicker: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchActive by viewModel.searchActive.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current

    LibraryContent(
        searchQuery = query,
        searchActive = searchActive,
        searchResults = searchResults,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onSearchActiveChange = viewModel::onSearchActiveChange,
        onSongClick = { haptic.successPulse(); onSongClick(it) },
        onOpenPlaylist = { haptic.fadeIn(); onOpenPlaylist(it) },
        onOpenSmartPlaylist = { haptic.fadeIn(); onOpenSmartPlaylist(it) },
        onOpenFolderPicker = { haptic.fadeIn(); onOpenFolderPicker() },
        onOpenMostPlayed = { haptic.fadeIn(); onOpenMostPlayed() },
        onOpenSettings = { haptic.fadeIn(); onOpenSettings() },
        modifier = modifier,
        tracksTab = { TracksScreen(onSongClick = { haptic.successPulse(); onSongClick(it) }, viewModel = viewModel) },
        albumsTab = { AlbumsScreen(onAlbumClick = { haptic.fadeIn(); onAlbumClick(it) }, viewModel = viewModel) },
        artistsTab = { ArtistsScreen(onArtistClick = { haptic.fadeIn(); onArtistClick(it) }, viewModel = viewModel) },
        genresTab = { GenresScreen(onGenreClick = { id, name -> haptic.fadeIn(); onGenreClick(id, name) }) },
        foldersTab = { FoldersScreen() },
    )
}

@Composable
private fun LibraryContent(
    searchQuery: String,
    searchActive: Boolean,
    searchResults: UiState<List<Song>>,
    onSearchQueryChange: (String) -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onSongClick: (Long) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    onOpenFolderPicker: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenSettings: () -> Unit,
    tracksTab: @Composable () -> Unit,
    albumsTab: @Composable () -> Unit,
    artistsTab: @Composable () -> Unit,
    genresTab: @Composable () -> Unit,
    foldersTab: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = LibraryTab.entries
    var selected by remember { mutableStateOf(LibraryTab.TRACKS) }
    val haptic = LocalHapticController.current

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = "Library",
                actions = {
                    InamiTooltip("Most played") {
                        IconButton(onClick = onOpenMostPlayed, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.QueryStats, contentDescription = "Most played")
                        }
                    }
                    InamiTooltip("Manage sources / scan") {
                        IconButton(onClick = onOpenFolderPicker, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = "Manage sources / scan")
                        }
                    }
                    InamiTooltip("Settings") {
                        IconButton(onClick = onOpenSettings, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            LibrarySearchBar(
                query = searchQuery,
                active = searchActive,
                results = searchResults,
                onQueryChange = onSearchQueryChange,
                onActiveChange = onSearchActiveChange,
                onSongClick = { song ->
                    onSearchActiveChange(false)
                    onSongClick(song.id)
                },
            )

            AnimatedVisibility(visible = !searchActive) {
                Column {
                    PrimaryScrollableTabRow(selectedTabIndex = selected.ordinal) {
                        tabs.forEach { tab ->
                            Tab(
                                selected = selected == tab,
                                onClick = {
                                    if (selected != tab) haptic.dropletSplash()
                                    selected = tab
                                },
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = { Text(tab.title) },
                            )
                        }
                    }
                    when (selected) {
                        LibraryTab.TRACKS -> tracksTab()
                        LibraryTab.ALBUMS -> albumsTab()
                        LibraryTab.ARTISTS -> artistsTab()
                        LibraryTab.GENRES -> genresTab()
                        LibraryTab.FOLDERS -> foldersTab()
                        LibraryTab.PLAYLISTS -> PlaylistsScreen(
                            onOpenLikedSongs = null,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenSmartPlaylist = onOpenSmartPlaylist,
                            contentPadding = PaddingValues(),
                        )
                    }
                }
            }
        }
    }
}

enum class LibraryTab(val title: String) {
    TRACKS("Tracks"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    GENRES("Genres"),
    FOLDERS("Folders"),
    PLAYLISTS("Playlists"),
}

@Preview(showBackground = true)
@Composable
private fun LibraryContentPreview() {
    InamiTheme {
        LibraryContent(
            searchQuery = "",
            searchActive = false,
            searchResults = UiState.Empty,
            onSearchQueryChange = {},
            onSearchActiveChange = {},
            onSongClick = {},
            onOpenPlaylist = {},
            onOpenSmartPlaylist = {},
            onOpenFolderPicker = {},
            onOpenMostPlayed = {},
            onOpenSettings = {},
            tracksTab = { Text("Tracks content") },
            albumsTab = { Text("Albums content") },
            artistsTab = { Text("Artists content") },
            genresTab = { Text("Genres content") },
            foldersTab = { Text("Folders content") }
        )
    }
}
