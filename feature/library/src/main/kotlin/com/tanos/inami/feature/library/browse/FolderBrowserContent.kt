package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.flowOf

/** The folders the user opened, root first. Holds IDs only; names are read live from the repository. */
@Stable
class FolderNavigation {
    private val trail = mutableStateListOf<Long>()
    val ids: List<Long> get() = trail
    val selected: Long? get() = trail.lastOrNull()

    fun open(id: Long) {
        val existing = trail.indexOf(id)
        if (existing >= 0) while (trail.lastIndex > existing) trail.removeAt(trail.lastIndex)
        else trail.add(id)
    }

    fun up() {
        if (trail.isNotEmpty()) trail.removeAt(trail.lastIndex)
    }

    fun root() = trail.clear()
}

/** Browsing position per backend: switching devices starts again at the top. */
@Composable
fun rememberFolderNavigation(owner: Any): FolderNavigation = remember(owner) { FolderNavigation() }

/** A folder without a name (hidden by the other device, or not synced yet) still gets a label. */
fun folderLabel(name: String?): String = name?.takeIf(String::isNotBlank) ?: "Folder"

/**
 * The Folders destination for every backend: subfolders on top, and the songs of the open folder below,
 * with the same rows, selection and queueing as Tracks.
 */
@Composable
fun FolderBrowserContent(
    music: MusicRepository,
    request: SongPagingRequest,
    favoriteIds: Set<Long>,
    selectedSongIds: Set<Long>,
    onPlay: (songId: Long, queue: List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    errorMessage: (Throwable) -> String,
    contentPadding: PaddingValues,
    emptyMessage: String = "No folders yet",
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: () -> Unit = {},
    header: @Composable () -> Unit = {},
) {
    val navigation = rememberFolderNavigation(music)
    val selected = navigation.selected
    val pages = remember(music, selected) { music.pagedFolders(selected) }.collectAsLazyPagingItems()
    val folder by remember(music, selected) { selected?.let(music::observeFolder) ?: flowOf(null) }.collectAsState(null)
    val folderListState = rememberLazyListState()
    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        if (selected == null) header()
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = navigation::root, shapes = ButtonDefaults.shapes()) { Text("Folders") }
            if (selected != null) TextButton(onClick = navigation::up, shapes = ButtonDefaults.shapes()) { Text("Up") }
        }
        if (navigation.ids.isNotEmpty()) {
            LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                items(navigation.ids.size, key = { navigation.ids[it] }) { index ->
                    val id = navigation.ids[index]
                    val crumb by remember(music, id) { music.observeFolder(id) }.collectAsState(null)
                    TextButton(onClick = { navigation.open(id) }, shapes = ButtonDefaults.shapes()) { Text(folderLabel(crumb?.name)) }
                }
            }
        }
        if (pages.loadState.refresh is LoadState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (pages.loadState.refresh is LoadState.Error) TextButton(onClick = pages::retry, shapes = ButtonDefaults.shapes()) { Text("Couldn't load folders. Retry") }
        if (selected == null && pages.itemCount == 0 && pages.loadState.refresh is LoadState.NotLoading) {
            EmptyState(emptyMessage, hint = emptyHint, actionLabel = emptyActionLabel, onAction = onEmptyAction)
            return@Column
        }
        LazyColumn(
            modifier = (if (selected == null) Modifier.weight(1f) else Modifier.heightIn(max = 220.dp))
                .fillMaxWidth()
                .scrollTopFade(folderListState),
            state = folderListState,
        ) {
            items(pages.itemCount, key = pages.itemKey { it.id }) { index ->
                val child = pages[index] ?: return@items
                ListItem(
                    headlineContent = { Text(folderLabel(child.name)) },
                    supportingContent = { Text("${child.songCount} songs · ${child.childCount} folders") },
                    leadingContent = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                    modifier = Modifier.clickable { navigation.open(child.id) },
                )
            }
            if (pages.loadState.append is LoadState.Loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (pages.loadState.append is LoadState.Error) item {
                TextButton(onClick = pages::retry, shapes = ButtonDefaults.shapes()) { Text("Couldn't load more folders. Retry") }
            }
        }
        if (selected != null) {
            if (folder == null) {
                Text("This folder is unavailable or is still syncing.", modifier = Modifier.padding(16.dp))
            } else {
                Box(Modifier.weight(1f)) {
                    PagedTracksContent(
                        music = music,
                        request = remember(request, selected) { request.copy(folderId = selected) },
                        favoriteIds = favoriteIds,
                        selectedSongIds = selectedSongIds,
                        onPlay = onPlay,
                        onSongSelect = onSongSelect,
                        onSongOptions = onSongOptions,
                        onFavoriteChange = onFavoriteChange,
                        errorMessage = errorMessage,
                        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
                        emptyMessage = "No songs directly in this folder",
                    )
                }
            }
        }
    }
}
