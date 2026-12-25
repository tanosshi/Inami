package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.feature.library.home.MostPlayedScreen as LibraryMostPlayedScreen
import com.tanos.inami.feature.library.home.RecentlyPlayedScreen as LibraryRecentlyPlayedScreen
import com.tanos.inami.feature.library.playlist.PlaylistBuilderScreen as LibraryPlaylistBuilderScreen
import com.tanos.inami.feature.library.playlist.PlaylistCrossSyncScreen as LibraryPlaylistCrossSyncScreen
import com.tanos.inami.feature.library.smart.SmartPlaylistEditorScreen as LibrarySmartPlaylistEditorScreen
import com.tanos.inami.feature.library.tageditor.TagEditorScreen as LibraryTagEditorScreen
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.nav.PlaylistCrossSync
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.SmartPlaylistEditor
import com.tanos.inami.feature.shell.nav.TagEditor
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.RemoteTrack

@Composable
fun PlaylistDetailScreen(
    key: PlaylistDetail,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenOnlineArtist: (String) -> Unit = {},
    onOpenSongProperties: (Long) -> Unit = {},
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    onOpenSongPicker: () -> Unit = {},
    headerContent: (@Composable (enabled: Boolean) -> Unit)? = null,
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    var openCounted by rememberSaveable(key.id) { mutableStateOf(false) }
    LaunchedEffect(key.id) {
        if (!openCounted) {
            openCounted = true
            handoff.recordPlaylistOpened(key.id)
        }
    }
    Box(modifier.fillMaxSize()) {
        LibraryPlaylistBuilderScreen(
            playlistId = key.id,
            onNavigateUp = onNavigateUp,
            onSongClick = { songId -> handoff.playSong(songId) },
            onPlaySongInPlaylist = { tracks, songId -> handoff.playPlaylist(tracks, songId) },
            onShufflePlaylistTracks = { tracks -> handoff.shufflePlaylist(tracks) },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onOpenOnlineArtist = onOpenOnlineArtist,
            onOpenSongProperties = onOpenSongProperties,
            onOpenOnlineSongProperties = onOpenOnlineSongProperties,
            onOpenCrossSync = onOpenCrossSync,
            onOpenSongPicker = onOpenSongPicker,
            headerContent = headerContent,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        )
    }
}

@Composable
fun PlaylistCrossSyncScreen(
    key: PlaylistCrossSync,
    onNavigateUp: () -> Unit,
    onConnectAccount: (OnlineService) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    Box(modifier.fillMaxSize()) {
        LibraryPlaylistCrossSyncScreen(
            playlistId = key.id,
            onNavigateUp = onNavigateUp,
            onConnectAccount = onConnectAccount,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        )
    }
}

@Composable
fun TagEditorScreen(
    key: TagEditor,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LibraryTagEditorScreen(
        songId = key.songId,
        onNavigateUp = onNavigateUp,
        onWritten = onNavigateUp,
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
fun SmartPlaylistEditorScreen(
    key: SmartPlaylistEditor,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LibrarySmartPlaylistEditorScreen(
        smartPlaylistId = key.id,
        onNavigateUp = onNavigateUp,
        onSaved = onNavigateUp,
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
fun RecentlyPlayedScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LibraryRecentlyPlayedScreen(
        onNavigateUp = onNavigateUp,
        onSongClick = { songId -> handoff.playSong(songId) },
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
    )
}

@Composable
fun MostPlayedScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LibraryMostPlayedScreen(
        onNavigateUp = onNavigateUp,
        onSongClick = { songId -> handoff.playSong(songId) },
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenProperties = onOpenProperties,
    )
}
