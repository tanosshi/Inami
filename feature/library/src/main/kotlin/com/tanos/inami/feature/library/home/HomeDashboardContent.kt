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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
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
    state: HomeDashboardState,
    onSongClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onOpenRecentlyAdded: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenFavourites: () -> Unit,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    lastFm: LastFmHomeUiState? = null,
    lastFmActions: LastFmHomeActions? = null,
) {
    val haptic = LocalHapticController.current
    val pullState = rememberPullToRefreshState()
    val layoutDirection = LocalLayoutDirection.current
    val motion = InamiMotion.current
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.canScrollBackward } }
    val topFade by animateFloatAsState(
        targetValue = if (scrolled) 1f else 0f,
        animationSpec = motion.fastEffects(),
        label = "homeTopFade",
    )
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
        onRefresh()
    }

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
                .topFadingEdge(TopFadeHeight) { topFade },
            contentPadding = listPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            item(key = "home-greeting") {
                HomeGreeting(Modifier.homeSection(this).padding(horizontal = HomeEdgePadding))
            }
            item(key = "home-shortcuts") {
                HomeShortcutRow(
                    onOpenRecentlyPlayed = onOpenRecentlyPlayed,
                    onOpenRecentlyAdded = onOpenRecentlyAdded,
                    onOpenMostPlayed = onOpenMostPlayed,
                    onOpenFavourites = onOpenFavourites,
                    modifier = Modifier.homeSection(this).padding(horizontal = HomeEdgePadding - 4.dp),
                )
            }
            when {
                !state.isLoaded -> item(key = "home-loading") {
                    HomeLoadingSkeleton(Modifier.homeSection(this))
                }
                state.isLibraryEmpty -> item(key = "home-empty") {
                    HomeEmptyLibrary(
                        isRefreshing = state.isRefreshing,
                        onRescan = refresh,
                        modifier = Modifier.homeSection(this).padding(horizontal = HomeEdgePadding),
                    )
                }
                else -> {
                    if (state.suggestions.isNotEmpty()) {
                        item(key = "home-suggestions") {
                            HomeSection(
                                title = "Made for you",
                                subtitle = "From what you play the most",
                                modifier = Modifier.homeSection(this),
                            ) {
                                SuggestionCarousel(state.suggestions, onSongClick)
                            }
                        }
                    }
                    if (state.topArtists.size >= MINIMUM_TOP_ARTISTS) {
                        item(key = "home-artists") {
                            HomeSection(title = "Top artists", modifier = Modifier.homeSection(this)) {
                                TopArtistsRow(state.topArtists, onArtistClick)
                            }
                        }
                    }
                    if (state.genreTags.size > MINIMUM_CLOUD_GENRES) {
                        item(key = "home-genres") {
                            HomeGenreTagCloudSection(
                                tags = state.genreTags,
                                onGenreClick = { tag -> onGenreClick(tag.genreId, tag.name) },
                                onSeeAllClick = onOpenGenres,
                                modifier = Modifier.homeSection(this),
                            )
                        }
                    }
                    if (state.recentSongs.isNotEmpty()) {
                        item(key = "home-recent") {
                            HomeSection(
                                title = "Recently added",
                                actionLabel = "See all",
                                onAction = onOpenRecentlyAdded,
                                modifier = Modifier.homeSection(this),
                            ) {
                                RecentlyAddedRow(state.recentSongs, onSongClick)
                            }
                        }
                    }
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
    if (!state.connected) {
        item(key = "lastfm-connect") { LastFmConnectCard(actions.onConnect, Modifier.homeSection(this)) }
        return
    }
    item(key = "lastfm-summary") { LastFmSummaryCard(state, actions, Modifier.homeSection(this)) }
    feed.nowPlaying?.let { track ->
        item(key = "lastfm-now") { LastFmNowScrobbling(track, actions, Modifier.homeSection(this)) }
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
                LastFmRecentRow(feed.recentTracks, actions, state.resolvingKeys)
            }
        }
    }
    if (feed.weeklyTracks.isNotEmpty()) {
        item(key = "lastfm-week-tracks") {
            HomeSection(title = "On repeat this week", modifier = Modifier.homeSection(this)) {
                LastFmTopTracksRow(feed.weeklyTracks, actions, state.resolvingKeys, ranked = true)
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
                LastFmDiscoverRow(feed.discover, actions, state.resolvingKeys)
            }
        }
    }
    if (feed.lovedTracks.isNotEmpty()) {
        item(key = "lastfm-loved") {
            HomeSection(title = "Loved on Last.fm", modifier = Modifier.homeSection(this)) {
                LastFmTopTracksRow(feed.lovedTracks, actions, state.resolvingKeys, ranked = false)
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

/** Fades content into the top edge instead of slicing it once the list has scrolled. */
private fun Modifier.topFadingEdge(height: Dp, strength: () -> Float): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val amount = strength()
            if (amount <= 0f) return@drawWithContent
            val fadePx = height.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 1f - amount),
                    1f to Color.Black,
                    startY = 0f,
                    endY = fadePx,
                ),
                size = Size(size.width, fadePx),
                blendMode = BlendMode.DstIn,
            )
        }

private const val MINIMUM_CLOUD_GENRES = 6
private const val MINIMUM_TOP_ARTISTS = 3
private val TopFadeHeight = 24.dp
private val SectionSpacing = 28.dp
private val MaxHomeWidth = 1080.dp
internal val HomeEdgePadding = 16.dp
