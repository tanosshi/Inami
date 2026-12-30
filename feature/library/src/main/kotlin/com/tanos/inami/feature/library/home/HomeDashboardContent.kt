package com.tanos.inami.feature.library.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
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
import com.tanos.inami.feature.library.home.styles.ChartTop
import com.tanos.inami.feature.library.home.styles.HomeSentenceDeck
import com.tanos.inami.feature.library.home.styles.NoSections
import com.tanos.inami.feature.library.home.styles.SentenceHero
import com.tanos.inami.feature.library.home.styles.StyledHome
import com.tanos.inami.feature.library.home.styles.StyledHomeSkeleton
import com.tanos.inami.feature.library.home.styles.drawsSections
import com.tanos.inami.feature.library.home.styles.rememberHomeTop
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.HomeGrowth
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeRange
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.HomeStyle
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

/** Home in the chosen style, on the page colour that goes with it. */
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
    /** What the Sentence style says; the other styles never ask. */
    sentences: HomeSentenceDeck? = null,
) {
    HomePageTheme(layout.style.coloursPage) {
        HomePage(
            state,
            layout,
            actions,
            modifier,
            contentPadding,
            lastFm,
            lastFmActions,
            memories,
            highlights,
            highlightActions,
            snackbarHostState,
            rangeOverride,
            onClearRangeOverride,
            emptyLibrary,
            relaxingSounds,
            sentences,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomePage(
    state: HomeUiState,
    layout: HomeLayout,
    actions: HomeDashboardActions,
    modifier: Modifier,
    contentPadding: PaddingValues,
    lastFm: LastFmHomeUiState?,
    lastFmActions: LastFmHomeActions?,
    memories: HomeMemoriesState?,
    highlights: HomeHighlightsState?,
    highlightActions: HomeHighlightActions?,
    snackbarHostState: SnackbarHostState?,
    rangeOverride: HomeRange?,
    onClearRangeOverride: () -> Unit,
    emptyLibrary: @Composable (Modifier) -> Unit,
    relaxingSounds: @Composable (PaddingValues) -> Unit,
    sentences: HomeSentenceDeck?,
) {
    val haptic = LocalHapticController.current
    val remote = LocalBackendUiPolicy.current.remote
    val localMemories = memories.takeUnless { remote }
    val localHighlights = highlights.takeUnless { remote || highlightActions == null }
    val pullState = rememberPullToRefreshState()
    val layoutDirection = LocalLayoutDirection.current
    // A new style starts at its own top.
    val listState = key(layout.style) { rememberLazyListState() }
    // The scroll collector allocates on every frame of the most-scrolled screen; only a perf build pays for it.
    val homeTag = remember(listState) { "home#" + Integer.toHexString(System.identityHashCode(listState)) }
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

    val data = HomeData(state, actions, lastFm, lastFmActions, localMemories, localHighlights, highlightActions, relaxingSounds)
    val creditUser = lastFm?.takeIf { state.isLoaded && it.enabled && it.connected }?.username
    // Without a library there is nothing to style, so every style starts from the same empty page.
    val styled = layout.style.drawsSections && !(state.isLoaded && state.isLibraryEmpty)

    val ownTop = layout.style.takeIf { it.hasOwnTop && state.isLoaded && !state.isLibraryEmpty }
    val top = if (ownTop != null) rememberHomeTop(data) else null

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = refresh,
        // Reaches under the bar of the shell, which has the same colour.
        modifier = modifier.fillMaxSize().then(if (layout.style.coloursPage) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier),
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
        if (styled) {
            Crossfade(state.isLoaded, animationSpec = InamiMotion.current.effects(), label = "styledHomeLoaded") { loaded ->
                if (!loaded) {
                    StyledHomeSkeleton(contentPadding)
                } else {
                    // A new style starts at its own top.
                    key(layout.style) {
                        StyledHome(
                            style = layout.style,
                            data = data,
                            shown = shownSections,
                            allHidden = visibleSections.isEmpty(),
                            fresh = layout.growth.fresh,
                            contentPadding = contentPadding,
                            rangeChip = rangeOverride?.let { range -> { RangeOverrideChip(range, state.settlingSections.isNotEmpty(), onClearRangeOverride) } },
                            credit = creditUser?.let { user -> { PoweredByAudioscrobbler(url = LastFmLinks.user(user) ?: LastFmLinks.HOME) } },
                        )
                    }
                }
            }
        } else LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .scrollTopFade(listState),
            contentPadding = listPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            if (top != null) item(key = "home-top") {
                val place = Modifier.homeSection(this).padding(horizontal = HomeEdgePadding)
                if (ownTop == HomeStyle.SENTENCE) SentenceHero(top, sentences, place) else ChartTop(top, place)
            } else if (!layout.style.hasOwnTop || state.isLoaded) item(key = "home-greeting") {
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
                        RangeOverrideChip(rangeOverride, state.settlingSections.isNotEmpty(), onClearRangeOverride)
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
                    homeParts(shownSections, lastFm).forEach { part -> with(items) { partItem(part, data) } }
                    if (shownSections.isEmpty()) {
                        item(key = "home-none-ready") { NoSections(allHidden = false, actions.arrange, Modifier.homeSection(this)) }
                    }
                }
            }
            if (creditUser != null) {
                item(key = "home-audioscrobbler") {
                    Box(Modifier.homeSection(this).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PoweredByAudioscrobbler(url = LastFmLinks.user(creditUser) ?: LastFmLinks.HOME)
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

@Composable
private fun RangeOverrideChip(range: HomeRange, settling: Boolean, onClear: () -> Unit) {
    val haptic = LocalHapticController.current
    InputChip(
        selected = true,
        onClick = {
            haptic.quickClick()
            onClear()
        },
        label = { Text("Every section: ${range.label}") },
        leadingIcon = {
            Crossfade(settling, animationSpec = InamiMotion.current.effects(), label = "homeRangeSettling") { busy ->
                if (busy) {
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

/** The standard list, but with something of its own where the greeting stands. */
private val HomeStyle.hasOwnTop: Boolean
    get() = this == HomeStyle.SENTENCE || this == HomeStyle.CHART

/** Adds the items of a section, each with the menu that moves or hides the section. */
private class HomeItems(
    private val shown: List<HomeSection>,
    private val arranger: HomeArranger,
    private val arrange: HomeArrangeActions?,
    private val fresh: HomeSection?,
) {
    fun LazyListScope.partItem(part: HomePart, data: HomeData) = item(key = part.key) {
        val section = part.section
        val trim = if (section == HomeSection.SHORTCUTS) {
            Modifier.trimSectionSpacing(top = ShortcutSpacingTrimTop, bottom = ShortcutSpacingTrimBottom)
        } else {
            Modifier
        }
        ArrangeableSection(part.key, section, shown, arranger, arrange, Modifier.homeSection(this).then(trim)) {
            if (section in HomeGrowth.SECTIONS) {
                GrownSection(section, section == fresh, arrange) { HomePartContent(part, data) }
            } else {
                HomePartContent(part, data)
            }
        }
    }
}

/** The compact chip row sits closer to its neighbours than full sections do; reports a shorter height, draws in place. */
private fun Modifier.trimSectionSpacing(top: Dp, bottom: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val trimTop = top.roundToPx()
    val height = (placeable.height - trimTop - bottom.roundToPx()).coerceAtLeast(0)
    layout(placeable.width, height) { placeable.place(0, -trimTop) }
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
private val ShortcutSpacingTrimTop = 8.dp
private val RangeChipTrimTop = 16.dp
private val ShortcutSpacingTrimBottom = 6.dp
private val MaxHomeWidth = 1080.dp
internal val HomeEdgePadding = 16.dp
