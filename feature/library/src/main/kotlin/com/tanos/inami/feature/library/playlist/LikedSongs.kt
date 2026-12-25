package com.tanos.inami.feature.library.playlist

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AccountConnections
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.LikedSongsStore
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.LoadingState
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.likedSongsId
import com.tanos.inami.model.service
import com.tanos.inami.model.songCountLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One account's liked songs: its online playlist, or this phone's playlist once they are kept in sync. */
internal data class LikedSongsSide(val service: OnlineService, val item: PlaylistListItem)

internal fun List<PlaylistListItem>.likedSongsSides(links: List<CrossSyncPlaylistLink>): List<LikedSongsSide> {
    val syncedService = links.filter { it.synced && it.fromYouTubeMusic && it.remotePlaylistId.removePrefix("VL") == it.service.likedSongsId }
        .associate { it.localPlaylistId to it.service }
    return mapNotNull { item ->
        val service = when (item) {
            is PlaylistListItem.Local -> syncedService[item.playlist.id]
            is PlaylistListItem.Online -> item.playlist.service.takeIf { item.playlist.isLikedSongs }
        }
        service?.let { LikedSongsSide(it, item) }
    }.distinctBy { it.service }.sortedBy { it.service }
}

/** Lists the liked songs of two accounts as one entry, at the place of the first of them. */
internal fun List<PlaylistListItem>.withOneLikedSongs(
    links: List<CrossSyncPlaylistLink>,
    accountPlaylists: List<YouTubeMusicPlaylist>,
): List<PlaylistTabItem> {
    val sides = likedSongsSides(links)
    if (sides.size < 2) return this
    val merged = sides.mapTo(HashSet()) { it.item.key }
    val entry = LikedSongsItem(
        sides = sides,
        // Spotify has a cover of its own for them; without it the heart shows.
        artwork = accountPlaylists.firstOrNull { it.id == SpotifyIds.LIKED_SONGS }?.thumbnailUrl,
    )
    val place = indexOfFirst { it.key in merged }
    return buildList {
        this@withOneLikedSongs.forEachIndexed { index, item ->
            if (index == place) add(entry) else if (item.key !in merged) add(item)
        }
    }
}

internal data class LikedSongsUi(val sides: List<LikedSongsSide>, val selected: LikedSongsSide?)

/** Null while the wanted account still loads, so the page doesn't open on the other one first. */
internal fun likedSongsUi(sides: List<LikedSongsSide>, last: OnlineService?, connections: AccountConnections): LikedSongsUi? {
    val wanted = sides.firstOrNull { it.service == last }
    val awaited = if (last != null) listOf(last) else OnlineService.entries
    if (wanted == null && (last != null || sides.isEmpty()) && awaited.any { connections[it] == YouTubeMusicConnection.Loading }) return null
    return LikedSongsUi(sides, wanted ?: sides.firstOrNull())
}

@HiltViewModel
internal class LikedSongsViewModel @Inject constructor(
    playlistRepository: PlaylistRepository,
    settingsRepository: SettingsRepository,
    accounts: OnlineAccounts,
    private val store: LikedSongsStore,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val connections = combine(accounts.connections, settingsRepository.observeSettings()) { connections, settings ->
        if (settings.streamingEnabled) connections else AccountConnections()
    }

    val ui: StateFlow<LikedSongsUi?> = combine(
        playlistRepository.observePlaylists(),
        playlistRepository.observeCrossSyncLinks(),
        playlistRepository.observeOnlineCopies().catch { emit(emptyMap()) },
        connections,
        store.lastService,
    ) { playlists, links, copies, current, last ->
        val entries = playlistListEntries(playlists, links, current.playlists, copies)
        val items = entries.local.map(PlaylistListItem::Local) +
            entries.online.map { PlaylistListItem.Online(it, linkedLocalId = null, createdAtSec = null) }
        likedSongsUi(items.likedSongsSides(links), last, current)
    }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun choose(service: OnlineService) {
        viewModelScope.launch {
            try {
                store.opened(service)
            } catch (error: IOException) {
                Log.w("LikedSongs", "choice not saved: ${error.javaClass.simpleName}")
            }
        }
    }
}

/**
 * The liked songs of every connected account on one page. Each account keeps its own playlist page; [localPage] and
 * [onlinePage] draw it with the switch between the accounts in its header.
 */
@Composable
fun LikedSongsScreen(
    localPage: @Composable (playlistId: Long, header: (@Composable (enabled: Boolean) -> Unit)?) -> Unit,
    onlinePage: @Composable (playlist: YouTubeMusicPlaylist, header: (@Composable (enabled: Boolean) -> Unit)?) -> Unit,
) {
    LikedSongsPage(localPage, onlinePage, hiltViewModel())
}

@Composable
private fun LikedSongsPage(
    localPage: @Composable (playlistId: Long, header: (@Composable (enabled: Boolean) -> Unit)?) -> Unit,
    onlinePage: @Composable (playlist: YouTubeMusicPlaylist, header: (@Composable (enabled: Boolean) -> Unit)?) -> Unit,
    viewModel: LikedSongsViewModel,
) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val ui = state ?: return LoadingState(Modifier.fillMaxSize())
    val side = ui.selected ?: return EmptyState(
        message = "No liked songs here",
        hint = "Connect YouTube Music or Spotify in Settings to see them.",
        modifier = Modifier.fillMaxSize(),
    )
    val header: (@Composable (Boolean) -> Unit)? = if (ui.sides.size < 2) null else { enabled ->
        InamiConnectedChoiceGroup(
            options = ui.sides.map { it.service },
            selected = side.service,
            onSelect = viewModel::choose,
            label = { it.label },
            disabledReason = { if (enabled) null else "Busy with this playlist" },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        )
    }
    key(side.item.key) {
        when (val item = side.item) {
            is PlaylistListItem.Local -> localPage(item.playlist.id, header)
            is PlaylistListItem.Online -> onlinePage(item.playlist, header)
        }
    }
}

/** Which account's liked songs the options are for. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LikedSongsOptionsSheet(sides: List<LikedSongsSide>, onPick: (LikedSongsSide) -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "Liked songs",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 14.dp),
            )
            sides.forEachIndexed { index, side ->
                SegmentedListItem(
                    index = index,
                    count = sides.size,
                    onClick = {
                        haptic.quickClick()
                        onPick(side)
                    },
                    onClickLabel = "Show options",
                ) {
                    ArtworkImage(
                        model = side.item.artwork,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = InamiArtworkShapes.thumbnail,
                        fallbackIcon = { Icon(Icons.Rounded.Favorite, contentDescription = null) },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(side.service.label, style = MaterialTheme.typography.titleMediumEmphasized)
                        side.item.songCount?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private val PlaylistListItem.artwork: String?
    get() = when (this) {
        is PlaylistListItem.Local -> playlist.coverModel
        is PlaylistListItem.Online -> playlist.thumbnailUrl
    }

private val PlaylistListItem.songCount: String?
    get() = when (this) {
        is PlaylistListItem.Local -> playlist.songCountLabel()
        is PlaylistListItem.Online -> playlist.trackCount?.let { if (it == 1) "1 song" else "$it songs" }
    }
