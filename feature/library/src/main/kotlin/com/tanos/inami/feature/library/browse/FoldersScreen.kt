package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.library.model.FolderNode
import com.tanos.inami.feature.library.model.UiState

@Composable
fun FoldersScreen(
    onFolderClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.folders.collectAsStateWithLifecycle()
    FoldersContent(state = state, onFolderClick = onFolderClick, modifier = modifier, contentPadding = contentPadding)
}

@Composable
private fun FoldersContent(
    state: UiState<List<FolderNode>>,
    onFolderClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No folders yet",
        emptyHint = "Add a folder or run a scan to populate this list.",
        modifier = modifier,
    ) { folders ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            items(folders, key = { it.path }) { folder ->
                IconRow(
                    title = folder.displayName,
                    subtitle = "${folder.trackCount} ${if (folder.trackCount == 1) "track" else "tracks"}",
                    modifier = Modifier.clickable { onFolderClick(folder.path) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                        )
                    },
                )
            }
        }
    }
}

@Preview
@Composable
private fun FoldersContentPreview() {
    InamiTheme {
        FoldersContent(
            state = UiState.Content(
                listOf(
                    FolderNode("/storage/Music/Synthwave", "Synthwave", 12),
                    FolderNode("/storage/Music/Indie", "Indie", 8),
                ),
            ),
            onFolderClick = {},
        )
    }
}
