package com.tanos.inami.feature.shell.uipresets

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.InamiNavDisplay
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.SmartPlaylistEditor
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.screens.TabPageContent
import com.tanos.inami.feature.shell.shells.DownloadsAction
import com.tanos.inami.model.AnimationSpeed

import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun SpotifyShell(
    backStack: TopLevelBackStack,
    avatarUrl: String?,
    profileLetter: String,
    onOpenProfile: () -> Unit,
    showProfileAction: Boolean = true,
    modifier: Modifier = Modifier,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    onOpenSettings: () -> Unit = {},
    onConnectLastFm: () -> Unit = onOpenSettings,
    showDownloadsAction: Boolean = false,
    onOpenDownloads: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    miniPlayer: @Composable () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val atRoot = backStack.currentTabDepth <= 1
    var searchMode by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    miniPlayer()
                }
                if (atRoot) Box(
                    Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.12f)),
                            ),
                        ),
                )
                if (atRoot) NavigationBar(
                    modifier = Modifier.background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.18f)),
                        ),
                    ),
                    containerColor = Color.Transparent,
                    tonalElevation = 0.dp,
                ) {
                    val navColors = NavigationBarItemDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.background,
                        selectedIconColor = MaterialTheme.colorScheme.onBackground,
                        selectedTextColor = MaterialTheme.colorScheme.onBackground,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NavigationBarItem(
                        selected = !searchMode && backStack.topLevelRoute == Home,
                        onClick = {
                            haptic.pillTabSwitch()
                            searchMode = false
                            backStack.switchTo(Home)
                        },
                        icon = {
                            Icon(
                                if (!searchMode && backStack.topLevelRoute == Home) Icons.Filled.Home
                                else Icons.Outlined.Home,
                                contentDescription = null,
                            )
                        },
                        label = { Text("Home") },
                        colors = navColors,
                    )
                    NavigationBarItem(
                        selected = searchMode,
                        onClick = {
                            haptic.pillTabSwitch()
                            searchMode = true
                        },
                        icon = {
                            Icon(
                                if (searchMode) Icons.Filled.Search else Icons.Outlined.Search,
                                contentDescription = null,
                            )
                        },
                        label = { Text("Search") },
                        colors = navColors,
                    )
                    NavigationBarItem(
                        selected = !searchMode && backStack.topLevelRoute == Tracks,
                        onClick = {
                            haptic.pillTabSwitch()
                            searchMode = false
                            backStack.switchTo(Tracks)
                        },
                        icon = {
                            Icon(
                                if (!searchMode && backStack.topLevelRoute == Tracks) Icons.Filled.LibraryMusic
                                else Icons.Outlined.LibraryMusic,
                                contentDescription = null,
                            )
                        },
                        label = { Text("Your Library") },
                        colors = navColors,
                    )
                }
            }
        },
    ) { innerPadding ->
        val bodyKey: Any = when {
            searchMode && atRoot -> "search"
            atRoot -> backStack.topLevelRoute
            else -> "stack"
        }
        Crossfade(
            targetState = bodyKey,
            animationSpec = animationSpeed.crossfadeSpec(),
            label = "spotifyTabs",
        ) { key ->
            when {
                key == "search" -> SpotifySearchScreen(
                    avatarUrl = avatarUrl,
                    profileLetter = profileLetter,
                    onOpenProfile = onOpenProfile,
                    showProfileAction = showProfileAction,
                    contentPadding = innerPadding,
                )
                key == Home -> SpotifyHomeScreen(
                    avatarUrl = avatarUrl,
                    profileLetter = profileLetter,
                    onOpenProfile = onOpenProfile,
                    showProfileAction = showProfileAction,
                    onOpenSettings = onOpenSettings,
                    showDownloadsAction = showDownloadsAction,
                    onOpenDownloads = onOpenDownloads,
                    onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                    onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id)) },
                    contentPadding = innerPadding,
                )
                key == Tracks -> SpotifyLibraryScreen(
                    avatarUrl = avatarUrl,
                    profileLetter = profileLetter,
                    onOpenProfile = onOpenProfile,
                    showProfileAction = showProfileAction,
                    onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                    onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id)) },
                    contentPadding = innerPadding,
                )
                key is androidx.navigation3.runtime.NavKey -> TabPageContent(
                    route = key,
                    backStack = backStack,
                    contentPadding = innerPadding,
                    onOpenSettings = onOpenSettings,
                )
                else -> InamiNavDisplay(
                    backStack = backStack,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = innerPadding,
                    onOpenSettings = onOpenSettings,
                    onConnectLastFm = onConnectLastFm,
                    onOpenDownloads = onOpenDownloads,
                )
            }
        }
    }
}

@Composable
private fun SpotifyHomeScreen(
    avatarUrl: String?,
    profileLetter: String,
    onOpenProfile: () -> Unit,
    showProfileAction: Boolean,
    onOpenSettings: () -> Unit,
    showDownloadsAction: Boolean,
    onOpenDownloads: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val playlists by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val artists by libraryViewModel.artists.collectAsStateWithLifecycle()
    val tracks by libraryViewModel.tracks.collectAsStateWithLifecycle()

    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(start = 16.dp, top = 16.dp)
                .horizontalScroll(rememberScrollState()),
        ) {
            if (showProfileAction) {
                ArtworkImage(
                    model = avatarUrl,
                    contentDescription = "Last.fm profile",
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(onClick = {
                            haptic.screenTransition()
                            onOpenProfile()
                        }),
                    shape = CircleShape,
                    fallbackIcon = {
                        Text(
                            text = profileLetter,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                )
            }
            DownloadsAction(
                visible = showDownloadsAction,
                onClick = onOpenDownloads,
            )
            Text(
                text = "All",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .padding(start = if (showProfileAction) 12.dp else 0.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Text(
                text = "Music",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
            Text(
                text = "Podcasts",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
            Text(
                text = "Audiobooks",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }

        val playlistData = (playlists as? UiState.Content)?.data.orEmpty().take(8)
        if (playlistData.size > 1) {
            playlistData.chunked(2).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { playlist ->
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clickable {
                                    if (playlist.isSmart) {
                                        onOpenSmartPlaylist(playlist.id)
                                    } else {
                                        onOpenPlaylist(playlist.id)
                                    }
                                },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PlaylistArtworkCollage(
                                    artworkUris = playlist.artworkUris,
                                    modifier = Modifier.size(64.dp),
                                    shape = RoundedCornerShape(
                                        topStart = 6.dp,
                                        bottomStart = 6.dp,
                                    ),
                                )
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                    if (rowItems.size == 1) {
                        Surface(
                            modifier = Modifier.weight(1f).height(64.dp),
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.LibraryMusic, contentDescription = null)
                                }
                                Text(
                                    text = "Local Files",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        val artistData = (artists as? UiState.Content)?.data.orEmpty().take(12)
        if (artistData.isNotEmpty()) {
            Text(
                text = "It's New Music Friday!",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(artistData, key = { it.id }) { artist ->
                    Column(
                        modifier = Modifier
                            .width(148.dp)
                            .clickable { 
                                haptic.screenTransition()
                                onOpenArtist(artist.id.toString()) 
                            },
                    ) {
                        ArtworkImage(
                            model = artist.imageUri,
                            contentDescription = null,
                            modifier = Modifier.size(148.dp),
                            shape = RoundedCornerShape(4.dp),
                        )
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        val trackData = (tracks as? UiState.Content)?.data.orEmpty().take(12)
        if (trackData.isNotEmpty()) {
            Text(
                text = "Friday drops picked for you",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(trackData, key = { it.id }) { song ->
                    Column(
                        modifier = Modifier
                            .width(140.dp)
                            .clickable { 
                                haptic.microDialPrecision()
                                handoff.playSong(song.id) 
                            },
                    ) {
                        ArtworkImage(
                            model = song.artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(140.dp),
                            shape = RoundedCornerShape(4.dp),
                        )
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (playlistData.isEmpty() && artistData.isEmpty() && trackData.isEmpty()) {
            Text(
                text = "Your music will appear here once your library is scanned.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
