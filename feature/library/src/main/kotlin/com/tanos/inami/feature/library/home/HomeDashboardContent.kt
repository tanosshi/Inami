package com.tanos.inami.feature.library.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.PoweredByAudioscrobbler
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.HomeGrowth
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeRange
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song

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
    val onOpenAmbience: () -> Unit = {},
    /** Set until the page that lists every feature was opened once. */
    /** Null where Home can't be changed. */
    val arrange: HomeArrangeActions? = null,
)

/** On this day; null while another device's library is shown, since the history is this phone's. */
@Immutable
class HomeMemoriesState(
    val onThisDay: UiState<OnThisDayUi>,
)

private val HomeUiState.isLibraryEmpty: Boolean
    get() = suggestions.isEmpty() && recentSongs.isEmpty() && topArtists.isEmpty() && quickPicks.isEmpty()

private val HomeUiState.nothingToResume: Boolean
    get() = isLibraryEmpty || (!artistsRanked && speedDial.isEmpty() && quickPicks.isEmpty())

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
    highlights: HomeHighlightsState? = null,
    highlightActions: HomeHighlightActions? = null,
    snackbarHostState: SnackbarHostState? = null,
    rangeOverride: HomeRange? = null,
    onClearRangeOverride: () -> Unit = {},
    /** Stands in for the sections while there isn't a single song. */
    emptyLibrary: @Composable (Modifier) -> Unit = {},
    /** The row of Ambience sounds, which another module owns. */
    relaxingSounds: @Composable (PaddingValues) -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val remote = LocalBackendUiPolicy.current.remote
    val localMemories = memories.takeUnless { remote }
    val localHighlights = highlights.takeUnless { remote || highlightActions == null }
    val pullState = rememberPullToRefreshState()
    val layoutDirection = LocalLayoutDirection.current
    val listState = rememberLazyListState()
    // The scroll collector allocates on every frame of the most-scrolled screen; only a perf build pays for it.
    val homeTag = remember { "home#" + Integer.toHexString(System.identityHashCode(listState)) }
    if (PerfDiagnostics.enabled) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            PerfDiagnostics.event("home_compose") { "homeTag=$homeTag attached top=${contentPadding.calculateTopPadding()}" }
            onDispose { PerfDiagnostics.event("home_compose") { "homeTag=$homeTag disposed" } }
        }
        androidx.compose.runtime.LaunchedEffect(listState) {
            androidx.compose.runtime.snapshotFlow {
                Triple(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, listState.isScrollInProgress)
            }.collect { (index, offset, scrolling) ->
                PerfDiagnostics.event("home_scroll") { "homeTag=$homeTag idx=$index off=$offset scrolling=$scrolling" }
            }
        }
    }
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
    val shownSections = remember(visibleSections, state, lastFm, localMemories, localHighlights) {
        visibleSections.filter { homeSectionAvailability(it, state, lastFm, localMemories, localHighlights).ready }
    }
    val arranger = remember { HomeArranger() }
    val lastOrder = remember { arrayOf(visibleSections) }
    SideEffect {
        // The list follows its top item by key, so moving that one would scroll Home along with it.
        if (lastOrder[0] != visibleSections) {
            lastOrder[0] = visibleSections
            Snapshot.withoutReadObservation {
                listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(visibleSections, state) {
        if (!PerfDiagnostics.enabled) return@LaunchedEffect
        PerfDiagnostics.event("home_sections") {
            "homeTag=$homeTag sections=${visibleSections.joinToString(",")} loaded=${state.isLoaded} empty=${state.isLibraryEmpty}"
        }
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
                .scrollTopFade(listState),
            contentPadding = listPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            item(key = "home-greeting") {
                HomeGreeting(
                    subtitle = if (state.isLoaded && state.nothingToResume) "Let's find you something to play" else "Pick up where you left off",
                    modifier = Modifier.homeSection(this).padding(horizontal = HomeEdgePadding),
                )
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
                            shape = cardShapes.extraLargeIncreased,
                        )
                    }
                }
            }
            when {
                !state.isLoaded -> item(key = "home-loading") {
                    HomeLoadingSkeleton(Modifier.homeSection(this))
                }
                state.isLibraryEmpty -> {
                    item(key = "home-empty") {
                        emptyLibrary(Modifier.homeSection(this).padding(horizontal = HomeEdgePadding))
                    }
                }
                visibleSections.isEmpty() -> item(key = "home-all-hidden") {
                    InamiEmptyState(
                        message = "Every section is hidden",
                        hint = "Bring back what you want to see on Home.",
                        icon = Icons.Rounded.VisibilityOff,
                        actionLabel = "Choose sections".takeIf { actions.arrange != null },
                        onAction = actions.arrange?.onEditHome ?: {},
                        modifier = Modifier.homeSection(this),
                    )
                }
                else -> {
                    val items = HomeItems(shownSections, arranger, actions.arrange, layout.growth.fresh)
                    shownSections.forEach { section ->
                        homeSection(section, items, state, actions, lastFm, lastFmActions, localMemories, localHighlights, highlightActions, relaxingSounds)
                    }
                }
            }
            if (state.isLoaded && lastFm != null && lastFm.enabled && lastFm.connected) {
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

/** Adds the items of a section, each with the menu that moves or hides the section. */
private class HomeItems(
    private val shown: List<HomeSection>,
    private val arranger: HomeArranger,
    private val arrange: HomeArrangeActions?,
    private val fresh: HomeSection?,
) {
    fun LazyListScope.sectionItem(
        key: String,
        section: HomeSection,
        modifier: Modifier = Modifier,
        content: @Composable () -> Unit,
    ) = item(key = key) {
        ArrangeableSection(key, section, shown, arranger, arrange, Modifier.homeSection(this).then(modifier)) {
            if (section in HomeGrowth.SECTIONS) GrownSection(section, section == fresh, arrange, content) else content()
        }
    }
}

private fun LazyListScope.shortcuts(items: HomeItems, actions: HomeDashboardActions) = with(items) {
    sectionItem(
        key = "home-shortcuts",
        section = HomeSection.SHORTCUTS,
        modifier = Modifier.trimSectionSpacing(top = ShortcutSpacingTrimTop, bottom = ShortcutSpacingTrimBottom),
    ) {
        HomeShortcutRow(
            onOpenRecentlyPlayed = actions.onOpenRecentlyPlayed,
            onOpenRecentlyAdded = actions.onOpenRecentlyAdded,
            onOpenMostPlayed = actions.onOpenMostPlayed,
            onOpenFavourites = actions.onOpenFavourites,
            modifier = Modifier.padding(horizontal = HomeEdgePadding - 4.dp),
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
    items: HomeItems,
    state: HomeUiState,
    actions: HomeDashboardActions,
    lastFm: LastFmHomeUiState?,
    lastFmActions: LastFmHomeActions?,
    memories: HomeMemoriesState?,
    highlights: HomeHighlightsState?,
    highlightActions: HomeHighlightActions?,
    relaxingSounds: @Composable (PaddingValues) -> Unit,
) {
    if (section == HomeSection.SHORTCUTS) {
        shortcuts(items, actions)
        return
    }
    if (section == HomeSection.LAST_FM) {
        if (lastFm != null && lastFmActions != null) lastFmSections(items, lastFm, lastFmActions)
        return
    }
    if (section in HighlightSections) {
        if (highlights != null && highlightActions != null) {
            with(items) { sectionItem("home-${section.name}", section) { HighlightSection(section, highlights, highlightActions) } }
        }
        return
    }
    with(items) {
        sectionItem("home-${section.name}", section) {
            val modifier = Modifier.settlingFade(section in state.settlingSections)
            when (section) {
                HomeSection.MADE_FOR_YOU -> HomeSection(
                    title = "Made for you",
                    subtitle = "Picked from what you play",
                    modifier = modifier,
                ) { SuggestionCarousel(state.suggestions, actions.onSongClick, resolvingIds = state.resolvingSongIds) }
                HomeSection.RELAXING_SOUNDS -> HomeSection(
                    title = "Relaxing sounds",
                    subtitle = "On their own or under your music",
                    actionLabel = "More",
                    onAction = actions.onOpenAmbience,
                    modifier = modifier,
                ) { relaxingSounds(PaddingValues(horizontal = HomeEdgePadding)) }
                HomeSection.SPEED_DIAL -> HomeSection(
                    title = "Speed dial",
                    subtitle = "Your go-to songs",
                    modifier = modifier,
                ) { SpeedDialPager(state.speedDial, actions.onSongClick, resolvingIds = state.resolvingSongIds) }
                HomeSection.QUICK_PLAYLISTS -> HomeSection(title = "Your playlists", modifier = modifier) {
                    QuickPlaylistGrid(state.quickPlaylists, actions.onOpenPlaylist)
                }
                HomeSection.TOP_ARTISTS -> HomeSection(
                    title = topArtistsTitle(state.sectionRanges[HomeSection.TOP_ARTISTS], state.artistsRanked),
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
                HomeSection.SHORTCUTS, HomeSection.LAST_FM, HomeSection.YOUR_WEEK, HomeSection.LINE_FOR_TODAY,
                HomeSection.FORGOTTEN_FAVOURITES, HomeSection.ALMOST_THERE, HomeSection.MATCH_MY_PACE, HomeSection.STILL_UNHEARD,
                -> Unit
            }
        }
    }
}

/** "Top artists this week", naming the window the section is ranked from; plain while the first ranking is pending. */
private fun topArtistsTitle(range: HomeRange?, ranked: Boolean): String = when {
    !ranked -> "From your artists"
    range == null -> "Top artists"
    else -> "Top artists ${range.sectionSuffix}"
}

private fun LazyListScope.lastFmSections(items: HomeItems, state: LastFmHomeUiState, actions: LastFmHomeActions) = with(items) {
    val feed = state.feed
    val covers = state.localCovers
    if (feed.weeklyTracks.isNotEmpty()) {
        sectionItem("lastfm-week-tracks", HomeSection.LAST_FM) {
            HomeSection(
                title = "On repeat this week",
                actionLabel = LAST_FM_LINK_TEXT,
                onAction = rememberLastFmLink(LastFmLinks.userWeeklyTracks(state.username))?.onClick,
            ) {
                LastFmTopTracksRow(feed.weeklyTracks, actions, state.resolvingKeys, ranked = true, covers = covers)
            }
        }
    }
    if (feed.weeklyArtists.isNotEmpty()) {
        sectionItem("lastfm-week-artists", HomeSection.LAST_FM) {
            HomeSection(
                title = "Your week on Last.fm",
                subtitle = "Most scrobbled artists",
                titleLink = rememberLastFmLink(LastFmLinks.userWeeklyArtists(state.username)),
            ) {
                LastFmArtistsRow(feed.weeklyArtists, actions)
            }
        }
    }
    if (feed.discover.isNotEmpty()) {
        sectionItem("lastfm-discover", HomeSection.LAST_FM) {
            HomeSection(
                title = "Discover via Last.fm",
                subtitle = "Similar to what you've been playing",
                titleLink = rememberLastFmLink(LastFmLinks.RECOMMENDED),
            ) {
                LastFmDiscoverRow(feed.discover, actions, state.resolvingKeys, covers)
            }
        }
    }
    if (feed.lovedTracks.isNotEmpty()) {
        sectionItem("lastfm-loved", HomeSection.LAST_FM) {
            HomeSection(
                title = "Loved on Last.fm",
                titleLink = rememberLastFmLink(LastFmLinks.userLoved(state.username)),
            ) {
                LastFmTopTracksRow(feed.lovedTracks, actions, state.resolvingKeys, ranked = false, covers = covers)
            }
        }
    }
}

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
