package com.tanos.inami.app

import com.tanos.inami.model.LibraryFolder
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.model.Song
import com.tanos.inami.remote.backend.RemoteMusicRepository

@Stable
internal class RemoteFolderNavigation {
    private val trail = mutableStateListOf<Long>()
    val ids: List<Long> get() = trail
    val selected: Long? get() = trail.lastOrNull()
    fun open(id: Long) {
        val existing = trail.indexOf(id)
        if (existing >= 0) while (trail.lastIndex > existing) trail.removeAt(trail.lastIndex)
        else trail.add(id)
    }
    fun up() { if (trail.isNotEmpty()) trail.removeAt(trail.lastIndex) }
    fun root() { trail.clear() }
}

@Composable
internal fun rememberRemoteFolderNavigation(owner: Any): RemoteFolderNavigation =
    remember(owner) { RemoteFolderNavigation() }

/** The ordinary Folders destination, backed exclusively by the selected device's cache. */
@Composable
internal fun RemoteFolderBrowserContent(
    repository: RemoteMusicRepository,
    request: SongPagingRequest,
    favoriteIds: Set<Long>,
    selectedSongIds: Set<Long>,
    onSongClick: (Long, List<Song>) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song, List<Song>) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    contentPadding: PaddingValues,
) {
    val navigation = rememberRemoteFolderNavigation(repository)
    val selected = navigation.selected
    val pages = remember(repository, selected) { repository.pagedFolders(selected) }.collectAsLazyPagingItems()
    val folderFlow = remember(repository, selected) {
        selected?.let(repository::observeFolder) ?: kotlinx.coroutines.flow.flowOf(null)
    }
    val folder by folderFlow.collectAsState(null)
    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        // Breadcrumbs retain only cache IDs. Names are read reactively, so revoked names disappear.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = navigation::root) { Text("Folders") }
            if (selected != null) TextButton(onClick = navigation::up) { Text("Up") }
        }
        if (navigation.ids.isNotEmpty()) {
            androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                items(navigation.ids.size) { index ->
                    val id = navigation.ids[index]
                    val breadcrumb by remember(repository, id) { repository.observeFolder(id) }.collectAsState(null)
                    TextButton(onClick = { navigation.open(id) }) { Text(breadcrumb?.name ?: "Folder") }
                }
            }
        }
        if (pages.loadState.refresh is LoadState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (pages.loadState.refresh is LoadState.Error) TextButton(onClick = pages::retry) { Text("Couldn't load folders. Retry") }
        val folderListModifier = if (selected == null) Modifier.weight(1f) else Modifier.heightIn(max = 180.dp)
        LazyColumn(folderListModifier.fillMaxWidth()) {
            items(pages.itemCount, key = pages.itemKey { it.id }) { index ->
                pages[index]?.let { child ->
                    ListItem(
                        headlineContent = { Text(child.name ?: "Folder") },
                        supportingContent = { Text(child.songCount.toString() + " songs · " + child.childCount + " folders") },
                        leadingContent = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                        modifier = Modifier.clickable { navigation.open(child.id) },
                    )
                }
            }
            if (pages.loadState.append is LoadState.Loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (pages.loadState.append is LoadState.Error) item {
                TextButton(onClick = pages::retry) { Text("Load more folders: retry") }
            }
            if (selected == null && pages.itemCount == 0 && pages.loadState.refresh is LoadState.NotLoading)
                item { Text("No shared folders", modifier = Modifier.padding(20.dp)) }
        }
        if (selected != null) {
            if (folder == null) Text("This folder is unavailable or is still syncing.", modifier = Modifier.padding(16.dp))
            else {
                Text(folder!!.songCount.toString() + " songs · " + folder!!.childCount + " folders",
                    modifier = Modifier.padding(horizontal = 16.dp))
                Box(Modifier.weight(1f)) {
                    InamiPagedTracksContent(repository, request.copy(folderId = selected),
                        folder!!.name ?: "Folder", favoriteIds, selectedSongIds,
                        onSongClick, onSongSelect, onSongOptions, onFavoriteChange)
                }
            }
        }
    }
}
