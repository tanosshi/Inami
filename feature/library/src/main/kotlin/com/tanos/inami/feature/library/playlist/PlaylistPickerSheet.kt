package com.tanos.inami.feature.library.playlist

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiCheckRow
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.PlaylistArtworkFallback
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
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

/** The song a picker is about, under its title. */
fun Song.pickerSubtitle(): String = listOf(title, artist).filter(String::isNotBlank).joinToString(" · ")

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

    fun playlistsWith(songId: Long?): Flow<Set<Long>> =
        if (songId == null) flowOf(emptySet()) else playlistRepository.observePlaylistsWith(songId).catch { emit(emptySet()) }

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

/**
 * Every "Add to playlist" in the app. Several playlists can be ticked in one visit; a playlist made here is added to
 * right away, together with the ticked ones. [songId] marks the playlists that already hold that library song.
 */
@Composable
fun PlaylistPickerSheet(
    items: List<PlaylistPickerItem>,
    onAdd: (List<Long>) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    songId: Long? = null,
    viewModel: PlaylistPickerViewModel = hiltViewModel(),
) {
    val pins by viewModel.pins.collectAsStateWithLifecycle()
    val holdingFlow = remember(viewModel, songId) { viewModel.playlistsWith(songId) }
    val holding by holdingFlow.collectAsStateWithLifecycle(emptySet())
    val ordered = remember(items, pins) { items.pinnedFirst(pins) }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(ordered, query) { ordered.named(query) }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    // A playlist deleted or filled while the sheet is open must not stay ticked.
    val chosen = remember(picked, items, holding) {
        items.filter { it.id in picked && it.id.toLong() !in holding }
    }
    InamiSheet(
        title = "Add to playlist",
        subtitle = subtitle,
        onDismiss = onDismiss,
        scrollable = false,
        modifier = Modifier.imePadding(),
    ) {
        if (items.isEmpty()) {
            InamiEmptyState(
                message = if (failed) "Couldn't create the playlist" else "No playlists yet",
                icon = Icons.AutoMirrored.Outlined.QueueMusic,
                hint = if (failed) null else "Make one and the music goes straight in.",
                actionLabel = "New playlist",
                onAction = { naming = true },
                compact = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
            return@InamiSheet
        }
        if (items.size >= SEARCH_FROM) {
            InamiSearchField(query = query, onQueryChange = { query = it }, placeholder = "Find a playlist")
        }
        PlaylistRows(
            items = shown,
            picked = picked,
            holding = holding,
            createFailed = failed,
            onNew = { naming = true },
            onPick = { id, on -> picked = if (on) picked + id else picked - id },
            modifier = Modifier.weight(1f, fill = false),
        )
        HeroButton(
            label = when (chosen.size) {
                0 -> "Pick a playlist"
                1 -> "Add to ${chosen.single().title}"
                else -> "Add to ${chosen.size} playlists"
            },
            primary = true,
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { onAdd(chosen.map { it.id.toLong() }) }
    }
    if (naming) {
        CreatePlaylistDialog(
            onDismiss = { naming = false },
            onCreate = { name ->
                naming = false
                failed = false
                viewModel.create(
                    name = name,
                    onCreated = { created -> onAdd(chosen.map { it.id.toLong() } + created.id.toLong()) },
                    onFailed = { failed = true },
                )
            },
        )
    }
}

@Composable
private fun PlaylistRows(
    items: List<PlaylistPickerItem>,
    picked: List<String>,
    holding: Set<Long>,
    createFailed: Boolean,
    onNew: () -> Unit,
    onPick: (String, Boolean) -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val count = items.size + 1
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        item(key = "new-playlist", contentType = "new") {
            SegmentedListItem(
                index = 0,
                count = count,
                onClick = {
                    haptic.quickClick()
                    onNew()
                },
                containerColor = colors.surfaceContainerHigh,
            ) {
                Box(
                    Modifier.size(48.dp).background(colors.primary, InamiArtworkShapes.compact),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Add, contentDescription = null, tint = colors.onPrimary) }
                InamiRowText(
                    title = "New playlist",
                    detail = if (createFailed) "Couldn't create the playlist" else null,
                    detailColor = colors.error,
                )
            }
        }
        itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> "playlist" }) { index, item ->
            val holds = item.id.toLong() in holding
            InamiCheckRow(
                index = index + 1,
                count = count,
                title = item.title,
                detail = if (holds) "Already in here" else item.supportingText,
                checked = !holds && item.id in picked,
                onCheckedChange = { onPick(item.id, it) },
                enabled = !holds,
                leading = {
                    ArtworkImage(
                        model = item.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = InamiArtworkShapes.compact,
                        fallbackIcon = { PlaylistArtworkFallback() },
                    )
                },
            )
        }
        if (items.isEmpty()) {
            item(key = "no-match") {
                Text(
                    "No playlist with that name",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

/** A handful of playlists is quicker to read than to search. */
private const val SEARCH_FROM = 6

internal fun List<PlaylistPickerItem>.named(query: String): List<PlaylistPickerItem> {
    val words = query.trim()
    return if (words.isEmpty()) this else filter { it.title.contains(words, ignoreCase = true) }
}
