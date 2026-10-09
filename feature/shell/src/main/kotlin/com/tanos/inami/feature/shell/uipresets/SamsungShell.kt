package com.tanos.inami.feature.shell.uipresets

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.Favourites
import com.tanos.inami.feature.shell.nav.Folders
import com.tanos.inami.feature.shell.nav.Genres
import com.tanos.inami.feature.shell.nav.InamiNavDisplay
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.SmartPlaylistEditor
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.feature.shell.screens.SettingsStyleScreenEntrance
import com.tanos.inami.feature.shell.screens.TabPageContent
import com.tanos.inami.feature.shell.shells.DownloadsAction
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.designsystem.component.WideMiniPlayerHost
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

private val SAMSUNG_TABS: List<NavKey> =
    listOf(Favourites, Playlists, Tracks, Folders, Albums, Artists, Genres)

@Composable
fun SamsungShell(
    backStack: TopLevelBackStack,
    modifier: Modifier = Modifier,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    onOpenSettings: () -> Unit = {},
    showDownloadsAction: Boolean = false,
    onOpenDownloads: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    miniPlayer: @Composable () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val atRoot = backStack.currentTabDepth <= 1
    val active = backStack.entries.lastOrNull()
    val playlistDetailActive = active is PlaylistDetail
    val selectedIndex = SAMSUNG_TABS.indexOf(backStack.topLevelRoute).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = selectedIndex) { SAMSUNG_TABS.size }
    val scope = rememberCoroutineScope()
    val tabScrollState = rememberScrollState()
    val tabPositions = remember { mutableStateMapOf<Int, Int>() }
    var tabStripWidth by remember { mutableStateOf(0) }


    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val route = SAMSUNG_TABS.getOrNull(page) ?: return@collect
            if (backStack.topLevelRoute != route) backStack.switchTo(route)
        }
    }
    LaunchedEffect(selectedIndex) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val center = tabPositions[page] ?: return@collect
            val target = (center - tabStripWidth / 2).coerceAtLeast(0)
            tabScrollState.animateScrollTo(target)
        }
    }

    fun goToPage(index: Int) {
        haptic.pillTabSwitch()
        scope.launch {
            when (animationSpeed) {
                AnimationSpeed.NONE -> pagerState.scrollToPage(index)
                AnimationSpeed.FAST -> pagerState.animateScrollToPage(
                    page = index,
                    animationSpec = tween(durationMillis = 140, easing = LinearOutSlowInEasing),
                )
                AnimationSpeed.SLOW -> pagerState.animateScrollToPage(
                    page = index,
                    animationSpec = tween(durationMillis = 280, easing = LinearOutSlowInEasing),
                )
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!playlistDetailActive) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .statusBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 76.dp)
                            .padding(start = 24.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Samsung Music",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 19.sp,
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        if (backStack.topLevelRoute == Playlists) {
                            IconButton(onClick = { haptic.screenTransition() }) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = "New playlist",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        DownloadsAction(
                            visible = showDownloadsAction,
                            onClick = onOpenDownloads,
                            tint = Color.White,
                        )
                        IconButton(onClick = {
                            haptic.screenTransition()
                            onOpenSearch()
                        }) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Search",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        IconButton(onClick = {
                            haptic.screenTransition()
                            onOpenSettings()
                        }) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = "Settings",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .onSizeChanged { tabStripWidth = it.width }
                            .horizontalScroll(tabScrollState)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    )
                    {
                        SAMSUNG_TABS.forEachIndexed { index, route ->
                            val pageDistance = abs(
                                (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction,
                            )
                            val emphasis = (1f - pageDistance).coerceIn(0f, 1f)
                            Text(
                                text = routeMeta(route).label,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = (14f + 8f * emphasis).sp,
                                ),
                                fontWeight = if (emphasis > 0.5f) FontWeight.Bold else FontWeight.Normal,
                                color = Color.White.copy(alpha = 0.55f + 0.45f * emphasis),
                                modifier = Modifier
                                    .onPlaced { tabPositions[index] = it.positionInParent().x.toInt() + it.size.width / 2 }
                                    .padding(horizontal = 12.dp, vertical = 1.dp)
                                    .clickable { goToPage(index) },
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            WideMiniPlayerHost(
                Modifier
                    .background(Color.Black)
                    .navigationBarsPadding()
                    .padding(horizontal = 0.dp, vertical = 0.dp),
            ) {
                miniPlayer()
            }
        },
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .background(Color.Black),
            shape = if (playlistDetailActive) {
                RoundedCornerShape(0.dp)
            } else {
                RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            },
            color = if (playlistDetailActive) Color.Black else Color(0xFF17171A),
        ) {
            val bodyPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())
            if (atRoot && backStack.topLevelRoute in SAMSUNG_TABS) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                ) { page ->
                    SamsungTabPage(
                        route = SAMSUNG_TABS[page],
                        backStack = backStack,
                        contentPadding = bodyPadding,
                        onOpenSettings = onOpenSettings,
                    )
                }
            } else {
                if (active is AlbumDetail) {
                    SettingsStyleScreenEntrance {
                        SamsungAlbumDetailContent(
                            key = active,
                            onNavigateUp = backStack::removeLast,
                            contentPadding = bodyPadding,
                        )
                    }
                } else if (active is ArtistDetail) {
                    SettingsStyleScreenEntrance {
                        SamsungArtistDetailContent(
                            key = active,
                            onNavigateUp = backStack::removeLast,
                            onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                            contentPadding = bodyPadding,
                        )
                    }
                } else if (active is PlaylistDetail) {
                    SettingsStyleScreenEntrance {
                        SamsungPlaylistDetailContent(
                            key = active,
                            onNavigateUp = backStack::removeLast,
                            contentPadding = bodyPadding,
                        )
                    }
                } else {
                    InamiNavDisplay(
                        backStack = backStack,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = bodyPadding,
                        onOpenSettings = onOpenSettings,
                            onOpenDownloads = onOpenDownloads,
                    )
                }
            }
        }
    }
}

@Composable
private fun SamsungTabPage(
    route: NavKey,
    backStack: TopLevelBackStack,
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
) {
    when (route) {
        Tracks -> SamsungTracksContent(contentPadding = contentPadding)
        Playlists -> SamsungPlaylistsContent(
            onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
            onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
            contentPadding = contentPadding,
        )
        Albums -> SamsungAlbumsContent(
            onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
            contentPadding = contentPadding,
        )
        Artists -> SamsungArtistsContent(
            onOpenArtist = { id -> backStack.add(ArtistDetail(id)) },
            contentPadding = contentPadding,
        )
        Folders -> SamsungFoldersContent(contentPadding = contentPadding)
        Genres -> SamsungGenresContent(contentPadding = contentPadding)
        else -> TabPageContent(
            route = route,
            backStack = backStack,
            contentPadding = contentPadding,
            onOpenSettings = onOpenSettings,
        )
    }
}
