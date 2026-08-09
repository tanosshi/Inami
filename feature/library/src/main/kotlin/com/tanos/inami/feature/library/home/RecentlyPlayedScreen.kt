package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.model.SongListItem

internal fun filterRecentlyPlayedSongs(
    songs: List<SongListItem>,
    playedIds: Set<Long>,
): List<SongListItem> = songs.filter { it.id in playedIds }

@Composable
fun RecentlyPlayedScreen(
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onPlayClick: (Long) -> Unit = onSongClick,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    viewModel: ListeningHistoryViewModel = hiltViewModel(),
) {
    ListeningHistoryRoute(
        mode = ListeningHistoryMode.RECENTLY_PLAYED,
        onNavigateUp = onNavigateUp,
        onSongClick = onSongClick,
        onPlayClick = onPlayClick,
        modifier = modifier,
        contentPadding = contentPadding,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
        viewModel = viewModel,
    )
}
