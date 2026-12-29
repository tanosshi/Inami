package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.library.browse.ArtistPickerHost
import com.tanos.inami.feature.library.browse.rememberArtistCreditOpener
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

@Composable
fun PlaylistBuilderScreen(
    playlistId: Long,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onPlaySongInPlaylist: ((tracks: List<Song>, songId: Long) -> Unit)? = null,
    onShufflePlaylistTracks: ((tracks: List<Song>) -> Unit)? = null,
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenOnlineArtist: (String) -> Unit = {},
    onOpenSongProperties: (Long) -> Unit = {},
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    onOpenSongPicker: () -> Unit = {},
    headerContent: (@Composable (enabled: Boolean) -> Unit)? = null,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.observeDetail(playlistId) }
    val collectedDetail by viewModel.detail.collectAsStateWithLifecycle()
    val detail = if (collectedDetail.playlistId == playlistId) {
        collectedDetail
    } else {
        PlaylistDetailState(playlistId = playlistId)
    }
    val playlistsState by viewModel.playlists.collectAsStateWithLifecycle()
    val availablePlaylists = when (val state = playlistsState) {
        is UiState.Content -> state.data.filterNot { it.id == playlistId }
        else -> emptyList()
    }
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val appSettings by viewModel.settings.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
    val resolveLogs by viewModel.resolveLogs.collectAsStateWithLifecycle()
    val resolveEnginesAvailable = appSettings.streamingEnabled || appSettings.soulseekEnabled
    val playCounts by remember(playlistId) { viewModel.autoPlaylistPlayCounts(playlistId) }
        .collectAsStateWithLifecycle(emptyMap())
    val screenStyle = appSettings.libraryDisplay.playlistScreenStyle
    val downloadsAvailable = LocalProviders.current.supports(ProviderCapability.DOWNLOAD)
    val mixed = remember(detail.rows) { detail.rows.any { it !is PlaylistDisplayRow.Local } }
    val nonePlayable = remember(detail.tracks, detail.unavailableSongIds) {
        detail.tracks.isNotEmpty() && detail.tracks.all { it.id in detail.unavailableSongIds }
    }
    val playlistKey = playlistId.toString()
    val rowOrder by viewModel.rowOrder.collectAsStateWithLifecycle()
    val orderKnown = rowOrder.playlistKey == playlistKey
    val order = remember(rowOrder, playlistKey) {
        PlaylistOrderUi(
            sort = rowOrder.sort.takeIf { orderKnown } ?: PlaylistSort(),
            rows = rowOrder.items.takeIf { orderKnown },
            onSort = { viewModel.sortPlaylist(playlistKey, it) },
        )
    }
    val artistOpener = rememberArtistCreditOpener { name ->
        viewModel.openArtist(name, onFound = onOpenArtist, onMissing = { onOpenOnlineArtist(name) })
    }
    ArtistPickerHost(artistOpener)

    CompositionLocalProvider(
        LocalAutoPlaylistPlays provides playCounts,
        LocalPlaylistScreenStyle provides screenStyle,
    ) {
    PlaylistBuilderContent(
        choice = headerContent,
        // Songs appear in their remembered order at once instead of jumping into it.
        detail = if (orderKnown) detail else detail.copy(loaded = false),
        order = order,
        contentPadding = contentPadding,
        showCovers = appSettings.playlistShowCovers,
        availablePlaylists = availablePlaylists,
        onAddSongToPlaylist = { targetPlaylistId, song ->
            viewModel.addToPlaylist(targetPlaylistId, listOf(song.id))
        },
        onAddOnlineTrackToPlaylist = viewModel::addOnlineTrackToPlaylist,
        onAddMusic = onOpenSongPicker,
        onPlaySelection = viewModel::playSelection,
        onRemoveSelection = { localSongIds, onlineTrackIds ->
            viewModel.removeSelection(playlistId, localSongIds, onlineTrackIds)
        },
        onNavigateUp = onNavigateUp,
        onSongClick = { songId ->
            if (detail.rows.any { it !is PlaylistDisplayRow.Local }) {
                viewModel.playMixed(songId)
            } else {
                val playable = (order.rows?.songs() ?: detail.tracks).filterNot { it.id in detail.unavailableSongIds }
                viewModel.recordPlay(playlistId.toString())
                onPlaySongInPlaylist?.invoke(playable, songId) ?: onSongClick(songId)
            }
        },
        onRecoverMissingSong = viewModel::recoverMissingSong.takeIf { LocalProviders.current.supports(ProviderCapability.DOWNLOAD) },
        // Online rows only render while streaming is on, so the swap would hide the song otherwise.
        onAddMissingAsOnline = viewModel::addMissingSongAsOnlineEntry.takeIf { appSettings.streamingEnabled },
        onReAddOnline = viewModel::reAddAsOnlineEntry.takeIf { LocalProviders.current.supports(ProviderCapability.SEARCH) },
        onDismissRecovery = viewModel::dismissMissingSongRecovery,
        isRefreshing = detail.refreshing,
        onRefresh = { viewModel.refreshDetail(playlistId) },
        onShufflePlaylistTracks = onShufflePlaylistTracks?.let { shuffle ->
            { tracks ->
                viewModel.recordPlay(playlistId.toString())
                shuffle(tracks)
            }
        },
        onMoveTrack = viewModel::moveTrack,
        onCommitReorder = viewModel::commitReorder,
        onRemoveFromPlaylist = { viewModel.removeFromPlaylist(playlistId, it) },
        onOpenCrossSync = if (playlistSyncAvailable(detail.crossSyncLink, appSettings.streamingEnabled)) {
            { onOpenCrossSync(playlistId) }
        } else {
            null
        },
        onKeepOffline = if (downloadsAvailable) {
            { viewModel.setKeepOffline(playlistId, it) }
        } else {
            null
        },
        notices = viewModel.notices,
        streamingEnabled = appSettings.streamingEnabled,
        onPlayAllOverride = { viewModel.playMixed() }.takeIf { mixed || nonePlayable },
        onShuffleAllOverride = { viewModel.playMixed(shuffled = true) }.takeIf { mixed || nonePlayable },
        onDeletePlaylist = {
            viewModel.deletePlaylist(playlistId, onNavigateUp)
        },
        onOnlineTrackClick = viewModel::playYouTubeMusicTrack,
        onRetryPendingTrack = viewModel::retryPendingCrossSyncTrack,
        onRemovePendingTrack = viewModel::removePendingCrossSyncTrack,
        onRenamePlaylist = { name -> viewModel.renamePlaylist(playlistId, name) },
        onSetCover = { uri -> viewModel.setPlaylistCover(playlistId, uri) },
        songActions = SongSheetActions(
            onPlaySongNext = viewModel::playSongNext,
            onPlayOnlineNext = viewModel::playOnlineTrackNext,
            onRecycleSong = viewModel::recycleSong,
            onForceDeleteSong = viewModel::forceDeleteSong,
            onDownload = { tracks: List<RemoteTrack> -> viewModel.downloadTracks(playlistId, tracks) }.takeIf { downloadsAvailable },
            onGoToArtist = artistOpener::open,
            onGoToAlbum = { song -> viewModel.openAlbumFor(song, onOpenAlbum) },
            onSongProperties = onOpenSongProperties,
            onOnlineProperties = onOpenOnlineSongProperties,
        ),
        playingSongId = playbackState.currentSong?.id,
        recommendations = recommendations,
        onLoadRecommendations = viewModel::loadRecommendations,
        onRefreshRecommendations = viewModel::refreshPlaylistRecommendations,
        onPlayRecommendation = viewModel::playRecommendation,
        onAddRecommendation = viewModel::addRecommendation,
        onDismissRecommendationMessage = viewModel::dismissRecommendationMessage,
        resolveLogs = resolveLogs,
        onResolveNotFound = detail.playlist?.importLog
            ?.takeIf { it.notFound.isNotEmpty() && resolveEnginesAvailable }
            ?.let { log -> { viewModel.startResolveNotFound(playlistId, log) } },
        shareLink = detail.crossSyncLink?.let { onlinePlaylistLink(it.remotePlaylistId) }
            ?: detail.spotifyLink?.let { spotifyPlaylistLink(it.spotifyPlaylistId) },
        modifier = modifier,
    )
    }
}

/** Any playlist of the user can start to sync; the stand-in of an opened online playlist already is the online one. */
internal fun playlistSyncAvailable(link: com.tanos.inami.data.CrossSyncPlaylistLink?, streamingEnabled: Boolean): Boolean =
    if (link == null) streamingEnabled else !link.autoLinked
