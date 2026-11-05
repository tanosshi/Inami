package com.tanos.inami.feature.library.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.tanos.inami.model.HomeRange
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layout
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.designsystem.component.PoweredByAudioscrobbler
import com.tanos.inami.designsystem.component.scrollTopFade
import androidx.compose.ui.platform.LocalUriHandler
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.feature.library.model.UiState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Immutable

class HomeDashboardActions(
    val onSongClick: (Long) -> Unit,
    val onArtistClick: (Long) -> Unit,
    val onOpenRecentlyAdded: () -> Unit,
    val onOpenRecentlyPlayed: () -> Unit,
    val onOpenMostPlayed: () -> Unit,
    val onOpenFavourites: () -> Unit,
    val onGenreClick: (Long, String) -> Unit,
    val onOpenGenres: () -> Unit,
    val onOpenPlaylist: (Playlist) -> Unit,
    val onRefresh: () -> Unit,
    val onPlaySongs: (List<Song>, Long?) -> Unit = { _, _ -> },
    val onOpenOnThisDay: () -> Unit = {},
    val onOpenRelease: (com.tanos.inami.model.NewRelease) -> Unit = {},
    val onDismissReleases: () -> Unit = {},
    val onOpenArtistByName: (String) -> Unit = {},
)

/** On this day; null while another device's library is shown, since the history is this phone's. */
@Immutable
class HomeMemoriesState(
    val onThisDay: UiState<OnThisDayUi>,
)

private val HomeUiState.isLibraryEmpty: Boolean
    get() = suggestions.isEmpty() && recentSongs.isEmpty() && topArtists.isEmpty() && quickPicks.isEmpty()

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
    memories: HomeMemoriesState? = null,
    snackbarHostState: SnackbarHostState? = null,
    rangeOverride: HomeRange? = null,
    onClearRangeOverride: () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val localMemories = memories.takeUnless { LocalBackendUiPolicy.current.remote }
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
            if (rangeOverride != null) {
                item(key = "home-range-override") {
                    Box(
                        modifier = Modifier
                            .homeSection(this)
                            .trimSectionSpacing(top = RangeChipTrimTop, bottom = 0.dp)
                            .fillMaxWidth()
                            .padding(horizontal = HomeEdgePadding),
                    ) {
                        InputChip(
                            selected = true,
                            onClick = {
                                haptic.quickClick()
                                onClearRangeOverride()
                            },
                            label = { Text("Every section: ${rangeOverride.label}") },
                            leadingIcon = {
                                Crossfade(state.settlingSections.isNotEmpty(), animationSpec = InamiMotion.current.effects(), label = "homeRangeSettling") { settling ->
                                    if (settling) {
                                        LoadingIndicator(Modifier.size(InputChipDefaults.IconSize))
                                    } else {
                                        Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize))
                                    }
                                }
                            },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, contentDescription = "Back to each section's own range", modifier = Modifier.size(InputChipDefaults.IconSize))
                            },
                            shape = MaterialTheme.shapes.extraLargeIncreased,
                        )
                    }
                }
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
            if (state.isLoaded) {
                item(key = "home-audioscrobbler") {
                    Box(Modifier.homeSection(this).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PoweredByAudioscrobbler(url = lastFm?.username?.let(LastFmLinks::user) ?: LastFmLinks.HOME)
                    }
                }
            }
        }
        if (snackbarHostState != null) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = contentPadding.calculateBottomPadding()),
            )
        }
    }
}

private fun LazyListScope.shortcuts(actions: HomeDashboardActions) {
    item(key = "home-shortcuts") {
        HomeShortcutRow(
            onOpenRecentlyPlayed = actions.onOpenRecentlyPlayed,
            onOpenRecentlyAdded = actions.onOpenRecentlyAdded,
            onOpenMostPlayed = actions.onOpenMostPlayed,
            onOpenFavourites = actions.onOpenFavourites,
            modifier = Modifier
                .homeSection(this)
                .trimSectionSpacing(top = ShortcutSpacingTrimTop, bottom = ShortcutSpacingTrimBottom)
                .padding(horizontal = HomeEdgePadding - 4.dp),
        )
    }
}

/** The compact chip row sits closer to its neighbours than full sections do; reports a shorter height, draws in place. */
private fun Modifier.trimSectionSpacing(top: Dp, bottom: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val trimTop = top.roundToPx()
    val height = (placeable.height - trimTop - bottom.roundToPx()).coerceAtLeast(0)
    layout(placeable.width, height) { placeable.place(0, -trimTop) }
}

private fun LazyListScope.homeSection(
    section: HomeSection,
    state: HomeUiState,
    showPlaceholders: Boolean,
    actions: HomeDashboardActions,
    lastFm: LastFmHomeUiState?,
    lastFmActions: LastFmHomeActions?,
    memories: HomeMemoriesState?,
) {
    if (section == HomeSection.SHORTCUTS) {
        shortcuts(actions)
        return
    }
    if (section == HomeSection.LAST_FM) {
        if (lastFm != null && lastFmActions != null && lastFm.enabled) lastFmSections(lastFm, lastFmActions)
        return
    }
    if (section == HomeSection.ON_THIS_DAY) {
        // Still computing: showing a placeholder for a moment only to replace it reads as a flicker.
        if (memories == null || memories.onThisDay is UiState.Loading) return
    }
    val availability = homeSectionAvailability(section, state, lastFm, memories)
    if (!availability.ready) {
        // A half-empty speed dial looks broken, so it only appears once it can fill a page.
        if (showPlaceholders && section !in SectionsWithoutPlaceholders) {
            item(key = "home-placeholder-${section.name}") {
                HomeSectionPlaceholder(section, availability.hint, Modifier.homeSection(this))
            }
        }
        return
    }
    item(key = "home-${section.name}") {
        val modifier = Modifier.homeSection(this).settlingFade(section in state.settlingSections)
        when (section) {
            HomeSection.MADE_FOR_YOU -> HomeSection(
                title = "Made for you",
                subtitle = "Picked from what you play",
                modifier = modifier,
            ) { SuggestionCarousel(state.suggestions, actions.onSongClick, resolvingIds = state.resolvingSongIds) }
            HomeSection.SPEED_DIAL -> HomeSection(
                title = "Speed dial",
                subtitle = "Your go-to songs",
                modifier = modifier,
            ) { SpeedDialPager(state.speedDial, actions.onSongClick, resolvingIds = state.resolvingSongIds) }
            HomeSection.QUICK_PLAYLISTS -> HomeSection(title = "Your playlists", modifier = modifier) {
                QuickPlaylistGrid(state.quickPlaylists, actions.onOpenPlaylist)
            }
            HomeSection.TOP_ARTISTS -> HomeSection(
                title = "Top artists",
                subtitle = null,
                modifier = modifier,
            ) { TopArtistsRow(state.topArtists, actions.onArtistClick) }
            HomeSection.YOUR_TASTE -> HomeGenreTagCloudSection(
                tags = state.genreTags,
                onGenreClick = { tag -> actions.onGenreClick(tag.genreId, tag.name) },
                onSeeAllClick = actions.onOpenGenres,
                modifier = modifier,
            )
            HomeSection.QUICK_PICKS -> HomeSection(
                title = "Quick picks",
                subtitle = "Played recently, ready to go again",
                actionLabel = "History",
                onAction = actions.onOpenRecentlyPlayed,
                modifier = modifier,
            ) { QuickPicksRow(state.quickPicks, actions.onSongClick) }
            HomeSection.RECENTLY_ADDED -> HomeSection(
                title = "Recently added",
                actionLabel = "See all",
                onAction = actions.onOpenRecentlyAdded,
                modifier = modifier,
            ) { RecentlyAddedRow(state.recentSongs, actions.onSongClick) }
            HomeSection.ON_THIS_DAY -> (memories?.onThisDay as? UiState.Content)?.data?.let { memory ->
                OnThisDayCard(
                    memory = memory,
                    onOpen = actions.onOpenOnThisDay,
                    onPlay = { actions.onPlaySongs(memory.songs, null) },
                    modifier = modifier,
                )
            }
            HomeSection.NEW_RELEASES -> HomeSection(
                title = "New releases",
                subtitle = "Fresh from the artists you play the most",
                trailing = { NewReleaseDismissButton(actions.onDismissReleases, Modifier.padding(start = 8.dp)) },
                modifier = modifier,
            ) {
                NewReleaseSection(
                    releases = state.newReleases.releases,
                    onOpenRelease = actions.onOpenRelease,
                    onOpenArtist = actions.onOpenArtistByName,
                    resolvingIds = state.resolvingSongIds,
                )
            }
            HomeSection.SHORTCUTS, HomeSection.LAST_FM -> Unit
        }
    }
}

private fun LazyListScope.lastFmSections(state: LastFmHomeUiState, actions: LastFmHomeActions) {
    val feed = state.feed
    val covers = state.localCovers
    if (!state.connected) {
        item(key = "lastfm-connect") { LastFmConnectCard(actions.onConnect, Modifier.homeSection(this)) }
        return
    }
    if (!feed.hasContent() && feed.isLoading) {
        item(key = "lastfm-loading") {
            HomeSection(title = "Recently scrobbled", modifier = Modifier.homeSection(this)) { LastFmLoadingRow() }
        }
        return
    }
    if (feed.recentTracks.isNotEmpty() || feed.nowPlaying != null) {
        item(key = "lastfm-recent") {
            var confirmScrobbling by rememberSaveable { mutableStateOf(false) }
            val status = lastFmStatus(state, actions) { confirmScrobbling = true }
            if (confirmScrobbling) {
                EnableScrobblingDialog(
                    onConfirm = {
                        confirmScrobbling = false
                        actions.onEnableScrobbling()
                    },
                    onDismiss = { confirmScrobbling = false },
                )
            }
            HomeSection(
                title = "Recently scrobbled",
                subtitle = status.message,
                actionLabel = status.actionLabel,
                onAction = status.onAction,
                modifier = Modifier.homeSection(this),
            ) {
                LastFmRecentRow(feed.recentTracks, actions, state.resolvingKeys, covers, nowPlaying = feed.nowPlaying)
            }
        }
    }
    if (feed.weeklyTracks.isNotEmpty()) {
        item(key = "lastfm-week-tracks") {
            HomeSection(
                title = "On repeat this week",
                actionLabel = LAST_FM_LINK_TEXT,
                onAction = rememberLastFmLink(LastFmLinks.userWeeklyTracks(state.username))?.onClick,
                modifier = Modifier.homeSection(this),
            ) {
                LastFmTopTracksRow(feed.weeklyTracks, actions, state.resolvingKeys, ranked = true, covers = covers)
            }
        }
    }
    if (feed.weeklyArtists.isNotEmpty()) {
        item(key = "lastfm-week-artists") {
            HomeSection(
                title = "Your week on Last.fm",
                subtitle = "Most scrobbled artists",
                titleLink = rememberLastFmLink(LastFmLinks.userWeeklyArtists(state.username)),
                modifier = Modifier.homeSection(this),
            ) {
                LastFmArtistsRow(feed.weeklyArtists, actions)
            }
        }
    }
    if (feed.discover.isNotEmpty()) {
        item(key = "lastfm-discover") {
            HomeSection(
                title = "Discover via Last.fm",
                subtitle = "Similar to what you've been playing",
                titleLink = rememberLastFmLink(LastFmLinks.RECOMMENDED),
                modifier = Modifier.homeSection(this),
            ) {
                LastFmDiscoverRow(feed.discover, actions, state.resolvingKeys, covers)
            }
        }
    }
    if (feed.lovedTracks.isNotEmpty()) {
        item(key = "lastfm-loved") {
            HomeSection(
                title = "Loved on Last.fm",
                titleLink = rememberLastFmLink(LastFmLinks.userLoved(state.username)),
                modifier = Modifier.homeSection(this),
            ) {
                LastFmTopTracksRow(feed.lovedTracks, actions, state.resolvingKeys, ranked = false, covers = covers)
            }
        }
    }
}

// New releases only ever appears with something new in it: a "checking" card that then vanishes reads as a glitch.
private val SectionsWithoutPlaceholders = setOf(
    HomeSection.NEW_RELEASES,
    HomeSection.SPEED_DIAL,
    HomeSection.ON_THIS_DAY,
)

private const val LAST_FM_LINK_TEXT = "Last.fm"

/** Opens the Last.fm page a section was built from; null leaves the title plain while the username is unknown. */
@Composable
private fun rememberLastFmLink(url: String?): TitleLink? {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    if (url == null) return null
    return remember(url, uriHandler) {
        TitleLink(LAST_FM_LINK_TEXT) { haptic.quickClick(); runCatching { uriHandler.openUri(url) } }
    }
}

private class LastFmStatus(val message: String, val actionLabel: String?, val onAction: (() -> Unit)?)

private fun lastFmStatus(state: LastFmHomeUiState, actions: LastFmHomeActions, onTurnOnScrobbling: () -> Unit): LastFmStatus {
    val feed = state.feed
    return when {
        feed.error != null -> LastFmStatus(feed.error.orEmpty(), "Retry", actions.onRefresh)
        !state.scrobbling -> LastFmStatus("Scrobbling is off", "Turn on", onTurnOnScrobbling)
        feed.pendingScrobbles > 0 -> LastFmStatus(
            if (feed.pendingScrobbles == 1) "1 scrobble waiting to send" else "${feed.pendingScrobbles} scrobbles waiting to send",
            "Send now",
            actions.onRetrySending,
        )
        feed.isLoading -> LastFmStatus("Updating from Last.fm…", null, null)
        else -> LastFmStatus("Straight from your Last.fm history", "Refresh", actions.onRefresh)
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

/** Dims a section while it still shows an earlier range, so the swap to the new one reads as a refresh. */
@Composable
private fun Modifier.settlingFade(settling: Boolean): Modifier {
    val alpha by animateFloatAsState(if (settling) SettlingAlpha else 1f, InamiMotion.current.effects(), label = "homeSectionSettling")
    return graphicsLayer { this.alpha = alpha }
}

private const val SettlingAlpha = 0.45f
private val SectionSpacing = 28.dp
private val ShortcutSpacingTrimTop = 8.dp
private val RangeChipTrimTop = 16.dp
private val ShortcutSpacingTrimBottom = 6.dp
private val MaxHomeWidth = 1080.dp
internal val HomeEdgePadding = 16.dp
