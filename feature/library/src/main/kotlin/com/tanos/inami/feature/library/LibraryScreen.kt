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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.AlbumsScreen
import com.tanos.inami.feature.library.browse.ArtistsScreen
import com.tanos.inami.feature.library.browse.FoldersScreen
import com.tanos.inami.feature.library.browse.GenresScreen
import com.tanos.inami.feature.library.browse.LibrarySearchBar
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.TracksScreen
import com.tanos.inami.feature.library.playlist.PlaylistsScreen

@Composable
fun LibraryScreen(
    onSongClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onGenreClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    onOpenFolderPicker: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val tabs = LibraryTab.entries
    var selected by remember { mutableStateOf(LibraryTab.TRACKS) }

    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchActive by viewModel.searchActive.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = "Library",
                actions = {
                    IconButton(onClick = onOpenMostPlayed) {
                        Icon(Icons.Filled.QueryStats, contentDescription = "Most played")
                    }
                    IconButton(onClick = onOpenFolderPicker) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "Manage sources / scan")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            LibrarySearchBar(
                query = query,
                active = searchActive,
                results = searchResults,
                onQueryChange = viewModel::onSearchQueryChange,
                onActiveChange = viewModel::onSearchActiveChange,
                onSongClick = { song ->
                    viewModel.onSearchActiveChange(false)
                    onSongClick(song.id)
                },
            )

            AnimatedVisibility(visible = !searchActive) {
                Column {
                    PrimaryScrollableTabRow(selectedTabIndex = selected.ordinal) {
                        tabs.forEach { tab ->
                            Tab(
                                selected = selected == tab,
                                onClick = { selected = tab },
                                text = { Text(tab.title) },
                            )
                        }
                    }
                    when (selected) {
                        LibraryTab.TRACKS -> TracksScreen(onSongClick = onSongClick, viewModel = viewModel)
                        LibraryTab.ALBUMS -> AlbumsScreen(onAlbumClick = onAlbumClick, viewModel = viewModel)
                        LibraryTab.ARTISTS -> ArtistsScreen(onArtistClick = onArtistClick, viewModel = viewModel)
                        LibraryTab.GENRES -> GenresScreen(onGenreClick = onGenreClick, viewModel = viewModel)
                        LibraryTab.FOLDERS -> FoldersScreen(onFolderClick = onFolderClick, viewModel = viewModel)
                        LibraryTab.PLAYLISTS -> PlaylistsScreen(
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
