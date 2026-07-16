package com.tanos.inami.feature.shell.uipresets

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.Genres
import com.tanos.inami.feature.shell.nav.Home
import com.tanos.inami.feature.shell.nav.InamiNavDisplay
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.OnlinePlaylistDetail
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.SmartPlaylistEditor
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.screens.TabPageContent
import com.tanos.inami.feature.shell.shells.DownloadsAction
import com.tanos.inami.feature.streaming.StreamingScreen
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.AnimationSpeed

import com.tanos.inami.designsystem.LocalHapticController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmShell(
    backStack: TopLevelBackStack,
    avatarUrl: String?,
    profileLetter: String,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    showProfileAction: Boolean = true,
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
    var samplesMode by rememberSaveable { mutableStateOf(false) }
    var searchMode by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (atRoot) TopAppBar(
                title = {
                    Text(
                        text = "Inami",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    if (showProfileAction) {
                        IconButton(onClick = {
                            haptic.screenTransition()
                            onOpenProfile()
                        }) {
                            if (!avatarUrl.isNullOrBlank()) {
                                ArtworkImage(
                                    model = avatarUrl,
                                    contentDescription = "Open profile",
                                    modifier = Modifier.size(32.dp),
                                    shape = CircleShape,
                                )
                            } else {
                                Surface(
                                    modifier = Modifier.size(32.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                ) {
                                    Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                                        Text(
                                            text = profileLetter,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    DownloadsAction(
                        visible = showDownloadsAction,
                        onClick = onOpenDownloads,
                    )
                    IconButton(onClick = {
                        haptic.screenTransition()
                        searchMode = true
                    }) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                },
            )
        },
        bottomBar = {
            Column {
                Box(Modifier.fillMaxWidth()) { miniPlayer() }
                if (atRoot) NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                    NavigationBarItem(
                        selected = !samplesMode && !searchMode && backStack.topLevelRoute == Home,
                        onClick = {
                            haptic.pillTabSwitch()
                            samplesMode = false
                            searchMode = false
                            backStack.switchTo(Home)
                        },
                        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                        label = { Text("Home") },
                    )
                    NavigationBarItem(
                        selected = samplesMode,
                        onClick = { 
                            haptic.pillTabSwitch()
                            samplesMode = true; searchMode = false 
                        },
                        icon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
                        label = { Text("Samples") },
                    )
                    NavigationBarItem(
                        selected = !samplesMode && !searchMode && backStack.topLevelRoute == Genres,
                        onClick = {
                            haptic.pillTabSwitch()
                            samplesMode = false
                            searchMode = false
                            backStack.switchTo(Genres)
                        },
                        icon = { Icon(Icons.Filled.Explore, contentDescription = null) },
                        label = { Text("Explore") },
                    )
                    NavigationBarItem(
                        selected = !samplesMode && !searchMode && backStack.topLevelRoute == Playlists,
                        onClick = {
                            haptic.pillTabSwitch()
                            samplesMode = false
                            searchMode = false
                            backStack.switchTo(Playlists)
                        },
                        icon = { Icon(Icons.Filled.LibraryMusic, contentDescription = null) },
                        label = { Text("Library") },
                    )
                }
            }
        },
    ) { innerPadding ->
        val bodyKey: Any = when {
            searchMode && atRoot -> "search"
            samplesMode && atRoot -> "samples"
            atRoot -> backStack.topLevelRoute
            else -> "stack"
        }
        Crossfade(
            targetState = bodyKey,
            animationSpec = animationSpeed.crossfadeSpec(),
            label = "ytmTabs",
        ) { key ->
            when {
                key == "search" -> StreamingScreen(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    onOpenArtist = { artist ->
                        backStack.add(ArtistDetail(artist.sourceId, artist.name, artist.imageUrl))
                    },
                    onOpenPlaylist = { playlist ->
                        backStack.add(
                            OnlinePlaylistDetail(
                                playlist.id,
                                playlist.title,
                                playlist.thumbnailUrl,
                                playlist.trackCount,
                            ),
                        )
                    },
                )
                key == "samples" -> YtmSamplesPlaceholder(contentPadding = innerPadding)
                key == Home -> YtmHomeContent(
                    onOpenAlbum = { id -> backStack.add(AlbumDetail(id)) },
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id)) },
                    onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                    contentPadding = innerPadding,
                )
                key == Genres -> YtmExploreContent(
                    onOpenAlbum = { id -> backStack.add(AlbumDetail(id)) },
                    contentPadding = innerPadding,
                )
                key == Playlists -> YtmLibraryContent(
                    onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                    onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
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
