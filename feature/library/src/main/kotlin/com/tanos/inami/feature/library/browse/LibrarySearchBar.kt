package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.SongSource
import com.tanos.inami.designsystem.LocalHapticController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySearchBar(
    query: String,
    active: Boolean,
    results: UiState<List<Song>>,
    onQueryChange: (String) -> Unit,
    onActiveChange: (Boolean) -> Unit,
    onSongClick: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    SearchBar(
        modifier = modifier.fillMaxWidth(),
        inputField = {
            SearchBarDefaults.InputField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = { onActiveChange(false) },
                expanded = active,
                onExpandedChange = onActiveChange,
                placeholder = { Text("Search tracks, artists, albums") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        InamiTooltip("Clear search") {
                            IconButton(onClick = { haptic.quickClick(); onQueryChange("") }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    }
                },
            )
        },
        expanded = active,
        onExpandedChange = onActiveChange,
    ) {
        when {
            query.isBlank() -> EmptyState(
                message = "Start typing to search",
                hint = "Full-text search runs over your indexed library.",
            )

            else -> LibraryStateHost(
                state = results,
                emptyMessage = "No matches for \"$query\"",
            ) { songs ->
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(songs, key = { it.id }) { song ->
                        SongRow(
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            artworkUri = song.artworkUri,
                            modifier = Modifier.padding(horizontal = 4.dp),
                            onClick = { onSongClick(song) },
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LibrarySearchBarEmptyPreview() {
    InamiTheme {
        LibrarySearchBar(
            query = "",
            active = true,
            results = UiState.Empty,
            onQueryChange = {},
            onActiveChange = {},
            onSongClick = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibrarySearchBarResultsPreview() {
    val songs = listOf(
        Song(1L, "Moonlight Sunrise", "TWICE", "Ready to Be", 180_000L, sourceUri = "", source = SongSource.LOCAL),
        Song(2L, "Ditto", "NewJeans", "OMG", 186_000L, sourceUri = "", source = SongSource.LOCAL)
    )
    InamiTheme {
        LibrarySearchBar(
            query = "TWICE",
            active = true,
            results = UiState.Content(songs),
            onQueryChange = {},
            onActiveChange = {},
            onSongClick = {}
        )
    }
}
