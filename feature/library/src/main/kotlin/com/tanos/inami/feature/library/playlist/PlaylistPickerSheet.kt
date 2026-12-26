package com.tanos.inami.feature.library.playlist

import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.PlaylistArtworkFallback
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.model.Playlist
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class PlaylistPickerItem(
    val id: String,
    val title: String,
    val supportingText: String? = null,
    val artworkUri: String? = null,
)

/** Playlists a song can be put into; smart ones fill themselves. */
fun List<Playlist>.toPickerItems(): List<PlaylistPickerItem> = filterNot(Playlist::isSmart).map { playlist ->
    PlaylistPickerItem(
        id = playlist.id.toString(),
        title = playlist.name,
        supportingText = if (playlist.trackCount == 1) "1 song" else "${playlist.trackCount} songs",
        artworkUri = playlist.coverModel,
    )
}

internal fun List<PlaylistPickerItem>.pinnedFirst(pins: List<String>): List<PlaylistPickerItem> {
    if (pins.isEmpty()) return this
    val places = pins.withIndex().associate { (index, id) -> id to index }
    return sortedBy { places[it.id] ?: Int.MAX_VALUE }
}

@HiltViewModel
class PlaylistPickerViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {
    /** Pinned playlists come first here too. */
    val pins: StateFlow<List<String>> = playlistRepository.observePlaylistShelf()
        .map { it.pins }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(name: String, onCreated: (PlaylistPickerItem) -> Unit, onFailed: () -> Unit) {
        viewModelScope.launch {
            val id = try {
                playlistRepository.createPlaylist(name.trim())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onFailed()
                return@launch
            }
            onCreated(PlaylistPickerItem(id = id.toString(), title = name.trim()))
        }
    }
}

/** Every "Add to playlist" in the app. A playlist made here gets the songs right away, through [onSelect]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(
    items: List<PlaylistPickerItem>,
    onSelect: (PlaylistPickerItem) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Add to playlist",
    viewModel: PlaylistPickerViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val pins by viewModel.pins.collectAsStateWithLifecycle()
    val ordered = remember(items, pins) { items.pinnedFirst(pins) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (items.isEmpty()) {
                InamiEmptyState(
                    message = if (failed) "Couldn't create the playlist" else "No playlists yet",
                    icon = Icons.AutoMirrored.Outlined.QueueMusic,
                    hint = if (failed) null else "Make one and the music goes straight in.",
                    actionLabel = "New playlist",
                    onAction = { haptic.quickClick(); naming = true },
                    compact = true,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                )
            } else {
                LazyColumn {
                    item(key = "new-playlist") {
                        ListItem(
                            headlineContent = { Text("New playlist") },
                            supportingContent = if (failed) {
                                { Text("Couldn't create the playlist", color = MaterialTheme.colorScheme.error) }
                            } else {
                                null
                            },
                            leadingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(MaterialTheme.colorScheme.primaryContainer, InamiArtworkShapes.compact),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            },
                            modifier = Modifier.clickable { haptic.quickClick(); naming = true },
                        )
                    }
                    items(
                        items = ordered,
                        key = PlaylistPickerItem::id,
                    ) { item ->
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = item.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = item.supportingText?.let { supporting ->
                                {
                                    Text(
                                        text = supporting,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            },
                            leadingContent = {
                                ArtworkImage(
                                    model = item.artworkUri,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    shape = InamiArtworkShapes.compact,
                                    fallbackIcon = { PlaylistArtworkFallback() },
                                )
                            },
                            modifier = Modifier.clickable { haptic.quickClick(); onSelect(item) },
                        )
                    }
                }
            }
        }
    }
    if (naming) {
        CreatePlaylistDialog(
            onDismiss = { naming = false },
            onCreate = { name ->
                naming = false
                failed = false
                viewModel.create(name, onCreated = onSelect, onFailed = { failed = true })
            },
        )
    }
}
