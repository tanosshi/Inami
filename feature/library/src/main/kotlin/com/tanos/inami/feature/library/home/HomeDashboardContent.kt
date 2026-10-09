package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song

@Immutable
data class HomeDashboardArtist(
    val id: Long,
    val name: String,
    val artworkUri: String?,
    val playCount: Int,
)

@Immutable
data class HomeDashboardState(
    val recentSongs: List<Song> = emptyList(),
    val suggestions: List<Song> = emptyList(),
    val topArtists: List<HomeDashboardArtist> = emptyList(),
    val genreTags: List<GenreCloudTag> = emptyList(),
    val isRefreshing: Boolean = false,
    val isLoaded: Boolean = false,
) {
    val isLibraryEmpty: Boolean
        get() = suggestions.isEmpty() && recentSongs.isEmpty() && topArtists.isEmpty()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeDashboardContent(
    state: HomeUiState,
    layout: HomeLayout,
    actions: HomeDashboardActions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    lastFm: LastFmHomeUiState? = null,
    lastFmActions: LastFmHomeActions? = null,
) {
    val haptic = LocalHapticController.current
    val pullState = rememberPullToRefreshState()
    val layoutDirection = LocalLayoutDirection.current
    val listState = rememberLazyListState()
    val listPadding = remember(contentPadding, layoutDirection) {
        PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = 8.dp,
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        )
    }
    val refresh = {
        haptic.pullRefreshRelease()
        actions.onRefresh()
    }
    val visibleSections = remember(layout) { layout.ordered.filter { it.visible }.map { it.section } }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = refresh,
        modifier = modifier.fillMaxSize(),
        state = pullState,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = state.isRefreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = contentPadding.calculateTopPadding()),
            )
        },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .scrollTopFade(listState),
            contentPadding = listPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            item(key = "home-greeting") {
                HomeGreeting(Modifier.homeSection(this).padding(horizontal = HomeEdgePadding))
            }
            when {
                !state.isLoaded -> item(key = "home-loading") {
                    HomeLoadingSkeleton(Modifier.homeSection(this))
                }
                state.isLibraryEmpty -> {
                    if (HomeSection.SHORTCUTS in visibleSections) shortcuts(actions)
                    item(key = "home-empty") {
                        HomeEmptyLibrary(
                            isRefreshing = state.isRefreshing,
                            onRescan = refresh,
                            modifier = Modifier.homeSection(this).padding(horizontal = HomeEdgePadding),
                        )
                    }
                }
                else -> visibleSections.forEach { section ->
                    homeSection(section, state, layout.showPlaceholders, actions, lastFm, lastFmActions, localMemories)
                }
            }
            if (lastFm != null && lastFmActions != null && lastFm.enabled && state.isLoaded) {
                lastFmSections(lastFm, lastFmActions)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.lastFmSections(state: LastFmHomeUiState, actions: LastFmHomeActions) {
    val feed = state.feed
    val covers = state.localCovers
    if (!state.connected) {
        item(key = "lastfm-connect") { LastFmConnectCard(actions.onConnect, Modifier.homeSection(this)) }
        return
    }
    item(key = "lastfm-summary") { LastFmSummaryCard(state, actions, Modifier.homeSection(this)) }
    feed.nowPlaying?.let { track ->
        item(key = "lastfm-now") { LastFmNowScrobbling(track, actions, Modifier.homeSection(this), covers) }
    }
    if (!feed.hasContent() && feed.isLoading) {
        item(key = "lastfm-loading") {
            HomeSection(title = "Recently scrobbled", modifier = Modifier.homeSection(this)) { LastFmLoadingRow() }
        }
        return
    }
    if (feed.recentTracks.isNotEmpty()) {
        item(key = "lastfm-recent") {
            HomeSection(title = "Recently scrobbled", subtitle = "Straight from your Last.fm history", modifier = Modifier.homeSection(this)) {
                LastFmRecentRow(feed.recentTracks, actions, state.resolvingKeys, covers)
            }
        }
    }
    if (feed.weeklyTracks.isNotEmpty()) {
        item(key = "lastfm-week-tracks") {
            HomeSection(title = "On repeat this week", modifier = Modifier.homeSection(this)) {
                LastFmTopTracksRow(feed.weeklyTracks, actions, state.resolvingKeys, ranked = true, covers = covers)
            }
        }
    }
    if (feed.weeklyArtists.isNotEmpty()) {
        item(key = "lastfm-week-artists") {
            HomeSection(title = "Your week on Last.fm", subtitle = "Most scrobbled artists", modifier = Modifier.homeSection(this)) {
                LastFmArtistsRow(feed.weeklyArtists, actions)
            }
        }
    }
    if (feed.discover.isNotEmpty()) {
        item(key = "lastfm-discover") {
            HomeSection(title = "Discover via Last.fm", subtitle = "Similar to what you've been playing", modifier = Modifier.homeSection(this)) {
                LastFmDiscoverRow(feed.discover, actions, state.resolvingKeys, covers)
            }
        }
    }
    if (feed.lovedTracks.isNotEmpty()) {
        item(key = "lastfm-loved") {
            HomeSection(title = "Loved on Last.fm", modifier = Modifier.homeSection(this)) {
                LastFmTopTracksRow(feed.lovedTracks, actions, state.resolvingKeys, ranked = false, covers = covers)
            }
        }
    }
}

@Composable
private fun Modifier.homeSection(scope: LazyItemScope): Modifier {
    val motion = InamiMotion.current
    return with(scope) {
        animateItem(
            fadeInSpec = motion.effects(),
            placementSpec = motion.spatial(),
            fadeOutSpec = motion.fastEffects(),
        )
    }
        .widthIn(max = MaxHomeWidth)
        .fillMaxWidth()
}

private val SectionSpacing = 28.dp
private val MaxHomeWidth = 1080.dp
internal val HomeEdgePadding = 16.dp
