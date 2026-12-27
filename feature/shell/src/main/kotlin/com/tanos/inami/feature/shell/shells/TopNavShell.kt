package com.tanos.inami.feature.shell.shells

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.material3.IconToggleButton
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.IconButtonDefaults
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.tanos.inami.model.NavRailSide
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.component.WideMiniPlayerHost
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.InamiSwipeLinkedTabRow
import com.tanos.inami.designsystem.component.InamiTabPager
import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibrarySortFilterSheet
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.hasActiveSortOrFilter
import com.tanos.inami.feature.library.browse.rememberTrackSelectionController
import com.tanos.inami.feature.shell.nav.InamiNavDisplay
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsSearchId
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.TOP_NAV_ROUTES
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.feature.shell.nav.topNavRoutesWithTransientSelection
import com.tanos.inami.feature.shell.screens.TabPageContent
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.TabIndicatorStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged

import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.PagerSwipeHaptics
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import com.tanos.inami.model.BottomBarStyle
import com.tanos.inami.model.NavMode

private const val DetailScale = 0.96f
private const val BackPreviewMinAlpha = 0.6f
private const val TabEntranceScale = 0.94f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopNavShell(
    backStack: TopLevelBackStack,
    avatarUrl: String?,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<NavKey> = TOP_NAV_ROUTES,
    showProfileAction: Boolean = true,
    profileBadgeCount: Int = 0,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    tabIndicatorStyle: TabIndicatorStyle = TabIndicatorStyle.UNDERLINE,
    navRailSide: NavRailSide = NavRailSide.LEFT,
    onOpenSettings: () -> Unit = {},
    showDownloadsAction: Boolean = false,
    onOpenDownloads: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    miniPlayerActive: Boolean = false,
    chromeCovered: Boolean = false,
    onDetailShownChange: (Boolean) -> Unit = {},
    navMode: NavMode = NavMode.TOP_AUXIO,
    bottomBarStyle: BottomBarStyle = BottomBarStyle.STANDARD,
    bottomBarLabels: Boolean = false,
    bottomBarAlbumBackdrop: Boolean = true,
    miniPlayer: @Composable (includeNavigationBarInset: Boolean, transparent: Boolean) -> Unit = { _, _ -> },
) {
    val haptic = LocalHapticController.current
    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val songSortFilter = libraryViewModel.sortFilterState.collectAsStateWithLifecycle().value
    val playlistSortFilter = libraryViewModel.playlistSortFilterState.collectAsStateWithLifecycle().value
    val librarySortFilter = if (backStack.topLevelRoute == Playlists) playlistSortFilter else songSortFilter
    val skipAwareRanking = libraryViewModel.skipAwareRanking.collectAsStateWithLifecycle().value
    val habitReadiness = libraryViewModel.habitReadiness.collectAsStateWithLifecycle().value
    val showLibrarySortFilterIndicator = librarySortFilter.hasActiveSortOrFilter()
    val showLibrarySortFilter = remember { mutableStateOf(false) }
    val visibleTabs = topNavRoutesWithTransientSelection(tabs, backStack.topLevelRoute)
    val libraryEntityType = when (backStack.topLevelRoute) {
        Tracks -> LibraryEntityType.TRACKS
        Albums -> LibraryEntityType.ALBUMS
        Artists -> LibraryEntityType.ARTISTS
        Playlists -> LibraryEntityType.PLAYLISTS
        else -> null
    }
    val selectedIndex = visibleTabs.indexOf(backStack.topLevelRoute).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = selectedIndex) { visibleTabs.size }
    PagerSwipeHaptics(pagerState)
    val scope = rememberCoroutineScope()
    val atTabRoot = backStack.currentTabDepth <= 1 && backStack.topLevelRoute in visibleTabs
    val trackSelection = rememberTrackSelectionController()
    val selectionActive = atTabRoot && backStack.topLevelRoute == Tracks && trackSelection.isActive
    // Driven directly: MutableTransitionState is snapshot-backed, so writes from effects animate immediately.
    val detailTransition = remember { MutableTransitionState(!atTabRoot) }
    var tabPageTop by remember { mutableStateOf(0.dp) }
    val motion = InamiMotion.current
    val closingDetail = remember { mutableStateOf(false) }
    var detailBackProgress by remember { mutableFloatStateOf(0f) }
    val reportDetailShown by rememberUpdatedState(onDetailShownChange)
    LaunchedEffect(detailTransition) {
        snapshotFlow { detailTransition.isIdle && detailTransition.currentState }.collect { reportDetailShown(it) }
    }
    LaunchedEffect(atTabRoot) {
        if (!atTabRoot && !closingDetail.value) detailTransition.targetState = true
        if (atTabRoot) {
            detailTransition.targetState = false
            detailBackProgress = 0f
        }
    }
    LaunchedEffect(backStack.topLevelRoute) {
        if (backStack.topLevelRoute != Tracks) trackSelection.clear()
    }
    val navigateBack: () -> Unit = navigateBack@{
        if (backStack.backInterceptor?.invoke() == true) return@navigateBack
        when {
            backStack.currentTabDepth > 2 -> backStack.removeLast()
            backStack.currentTabDepth == 2 && !closingDetail.value -> {
                val closingKey = backStack.currentTop
                closingDetail.value = true
                detailTransition.targetState = false
                scope.launch {
                    // Pop only once the exit spring settles so the leaving screen never swaps mid-motion.
                    snapshotFlow { detailTransition.isIdle && !detailTransition.currentState }.first { it }
                    // Remove the screen that was closing, not whatever a tap pushed during the exit.
                    if (closingKey != null) backStack.removeFromCurrentTab(closingKey)
                    closingDetail.value = false
                    if (backStack.currentTabDepth > 1) detailTransition.targetState = true
                }
            }
        }
    }
    // Registered before the overlay content so a detail screen's own back handler keeps priority.
    // NavDisplay only holds pushed screens, so the first back step over a tab root is driven here:
    // the overlay follows the finger over the real tab page instead of previewing a second copy of it.
    // A back that returns to Settings is taken by the interceptor instead, so the tab root never peeks through.
    PredictiveBackHandler(enabled = backStack.currentTabDepth == 2 && !backStack.interceptsBack()) { progress ->
        if (closingDetail.value) {
            progress.collect { }
            return@PredictiveBackHandler
        }
        try {
            progress.collect { event -> detailBackProgress = event.progress }
            navigateBack()
        } catch (cancelled: CancellationException) {
            Animatable(detailBackProgress).animateTo(0f, motion.fastSpatial()) { detailBackProgress = value }
            throw cancelled
        }
    }

    // NavDisplay does not handle back with a single screen on it, so without this the app itself would close.
    BackHandler(enabled = backStack.currentTabDepth == 2 && backStack.interceptsBack()) { navigateBack() }

    // The tapped tab, shown as selected on the same frame instead of after the pager settles.
    var pendingTab by remember { mutableIntStateOf(-1) }
    var tabJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(pagerState, visibleTabs) {
        // A tap that interrupts another one settles on a page in between, which must not become the tab.
        snapshotFlow { if (pendingTab >= 0) -1 else pagerState.settledPage }.distinctUntilChanged().collect { page ->
            val route = visibleTabs.getOrNull(page) ?: return@collect
            if (backStack.topLevelRoute != route) backStack.switchTo(route)
        }
    }
    LaunchedEffect(selectedIndex) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    val useNavigationRail = supportsTwoPane()
    val bottomNav = navMode == NavMode.BOTTOM && !useNavigationRail
    // Bottom bar and rail switch tabs with a fade through instead of sliding past every page in between.
    val fadesBetweenTabs = bottomNav || useNavigationRail
    val tabEntrance = remember { Animatable(1f) }

    fun goToPage(index: Int) {
        haptic.pillTabSwitch()
        tabJob?.cancel()
        pendingTab = index
        tabJob = scope.launch {
            val job = coroutineContext[Job]
            val fades = fadesBetweenTabs && animationSpeed != AnimationSpeed.NONE
            try {
                if (fades || animationSpeed == AnimationSpeed.NONE) {
                    pagerState.scrollToPage(index)
                } else {
                    pagerState.animateScrollToPage(page = index, animationSpec = motion.spatial())
                }
                visibleTabs.getOrNull(index)?.let { if (backStack.topLevelRoute != it) backStack.switchTo(it) }
            } finally {
                if (tabJob === job) pendingTab = -1
            }
            if (fades) {
                tabEntrance.snapTo(0f)
                tabEntrance.animateTo(1f, motion.spatial())
            } else {
                tabEntrance.snapTo(1f)
            }
        }
    }

    val tappedTab = pendingTab.takeIf { it in visibleTabs.indices }
    val swipedTab by remember(pagerState) { derivedStateOf { pagerState.currentPage } }
    val shownTab = tappedTab ?: swipedTab.coerceIn(0, visibleTabs.lastIndex.coerceAtLeast(0))

    val selectBottomTab: (Int) -> Unit = { index ->
        when {
            index != (tappedTab ?: selectedIndex) -> goToPage(index)
            tappedTab == null && backStack.currentTabDepth > 1 -> {
                haptic.quickClick()
                while (backStack.currentTabDepth > 2) backStack.removeLast()
                navigateBack()
            }
        }
    }
    // Left and right are physical edges, so RTL swaps which Row end each one maps to.
    val railAtEnd = (navRailSide == NavRailSide.RIGHT) != (LocalLayoutDirection.current == LayoutDirection.Rtl)
    val railEdge = if (railAtEnd) Alignment.End else Alignment.Start
    val rail: @Composable () -> Unit = {
        AnimatedVisibility(
            // A covering page is as wide as the window, so the mini player below it must be too.
            visible = useNavigationRail && atTabRoot && !chromeCovered,
            enter = fadeIn(motion.effects()) + expandHorizontally(motion.spatial(), expandFrom = railEdge),
            exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.spatial(), shrinkTowards = railEdge),
        ) {
            TopNavRail(
                tabs = visibleTabs,
                selectedIndex = shownTab,
                enabled = !selectionActive,
                onSelect = ::goToPage,
                atEnd = railAtEnd,
            )
        }
    }
    Row(modifier.fillMaxSize()) {
        if (!railAtEnd) rail()
        Scaffold(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            topBar = {
                AnimatedVisibility(
                    visible = atTabRoot,
                    // Height is never animated: a growing bar reads as the page sliding back down,
                    // and the pages already reserve its space, so it only fades.
                    enter = fadeIn(motion.effects()),
                    exit = fadeOut(motion.fastEffects()),
                ) {
                    AnimatedContent(
                        targetState = selectionActive,
                        transitionSpec = {
                            fadeIn(motion.fastEffects()) togetherWith fadeOut(motion.fastEffects())
                        },
                        label = "trackSelectionHeader",
                    ) { selecting ->
                        if (selecting) {
                            TopAppBar(
                                navigationIcon = {
                                    InamiTooltip("Close selection") {
                                        IconButton(onClick = { haptic.sectionClose(); trackSelection.clear() }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(Icons.Filled.Close, contentDescription = "Close selection")
                                        }
                                    }
                                },
                                title = {
                                    AnimatedContent(
                                        targetState = trackSelection.selectedIds.size,
                                        transitionSpec = {
                                            val up = targetState > initialState
                                            (slideInVertically(motion.fastSpatial()) { if (up) it else -it } + fadeIn(motion.fastEffects())) togetherWith
                                                (slideOutVertically(motion.fastSpatial()) { if (up) -it else it } + fadeOut(motion.fastEffects()))
                                        },
                                        label = "selectionCount",
                                    ) { count ->
                                        Text(
                                            text = "$count selected",
                                            style = MaterialTheme.typography.titleLargeEmphasized,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                actions = {
                                    val selectAllLabel = if (trackSelection.allSelected) "Deselect all tracks" else "Select all tracks"
                                    InamiTooltip(selectAllLabel) {
                                        IconToggleButton(
                                            checked = trackSelection.allSelected,
                                            onCheckedChange = { checked ->
                                                haptic.toggleSwitch()
                                                if (checked) trackSelection.selectAll() else trackSelection.clear()
                                            },
                                            shapes = IconButtonDefaults.toggleableShapes(),
                                        ) {
                                            Icon(
                                                imageVector = if (trackSelection.allSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                                contentDescription = selectAllLabel,
                                            )
                                        }
                                    }
                                },
                            )
                        } else {
                            Column {
                                val devicesAvailable = com.tanos.inami.app.rememberOtherDevicesAvailable()
                                InamiTopBar(
                                    title = {
                                        // With another device around, the target chip (D12) takes the title's place.
                                        AnimatedContent(
                                            targetState = devicesAvailable,
                                            transitionSpec = {
                                                (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.9f))
                                                    .togetherWith(fadeOut(motion.fastEffects()))
                                            },
                                            contentAlignment = Alignment.CenterStart,
                                            label = "topBarTitle",
                                        ) { available ->
                                            if (available) {
                                                com.tanos.inami.app.DeviceTargetChip(available = true)
                                            } else {
                                                Text("Inami", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    },
                                    actions = {
                                        DownloadsAction(
                                            visible = showDownloadsAction,
                                            onClick = onOpenDownloads,
                                        )
                                        com.tanos.inami.feature.library.home.HomeRangeAction(
                                            visible = visibleTabs.getOrNull(selectedIndex) == com.tanos.inami.feature.shell.nav.Home,
                                        )
                                        com.tanos.inami.feature.library.playlist.PlaylistsLayoutAction(
                                            visible = visibleTabs.getOrNull(selectedIndex) == Playlists,
                                        )
                                        InamiTooltip("Search") {
                                            IconButton(onClick = onOpenSearch, shapes = IconButtonDefaults.shapes()) {
                                                Icon(Icons.Filled.Search, contentDescription = "Search")
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = libraryEntityType != null,
                                            enter = fadeIn(motion.fastEffects()) +
                                                expandHorizontally(motion.fastSpatial(), expandFrom = Alignment.End),
                                            exit = fadeOut(motion.fastEffects()) +
                                                shrinkHorizontally(motion.fastSpatial(), shrinkTowards = Alignment.End),
                                        ) {
                                            InamiTooltip("Sort and filter") {
                                                IconButton(onClick = { showLibrarySortFilter.value = true }, shapes = IconButtonDefaults.shapes()) {
                                                    BadgedBox(
                                                        badge = {
                                                            androidx.compose.animation.AnimatedVisibility(
                                                                visible = showLibrarySortFilterIndicator,
                                                                enter = scaleIn(motion.fastSpatial()),
                                                                exit = scaleOut(motion.fastSpatial()),
                                                            ) { Badge() }
                                                        },
                                                    ) {
                                                        Icon(
                                                            Icons.Filled.FilterList,
                                                            contentDescription = if (showLibrarySortFilterIndicator) {
                                                                "Sort and filter, filters active"
                                                            } else {
                                                                "Sort and filter"
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        SettingsOrProfileAction(
                                            showProfile = showProfileAction,
                                            avatarUrl = avatarUrl,
                                            badgeCount = profileBadgeCount,
                                            onOpenProfile = onOpenProfile,
                                            onOpenSettings = onOpenSettings,
                                        )
                                    },
                                )
                                if (!useNavigationRail && !bottomNav) {
                                    InamiSwipeLinkedTabRow(
                                        labels = visibleTabs.map { routeMeta(it).label },
                                        pagerState = pagerState,
                                        selectedIndex = shownTab,
                                        indicatorStyle = tabIndicatorStyle,
                                        onTabClick = ::goToPage,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (bottomNav) {
                    BottomNavChrome(
                        style = bottomBarStyle,
                        tabs = visibleTabs,
                        pagerState = pagerState,
                        selectedIndex = tappedTab ?: selectedIndex,
                        enabled = !selectionActive,
                        miniPlayerActive = miniPlayerActive,
                        chromeCovered = chromeCovered,
                        labels = bottomBarLabels,
                        albumBackdrop = bottomBarAlbumBackdrop,
                        onSelect = selectBottomTab,
                        miniPlayer = miniPlayer,
                    )
                } else {
                    // Top tabs (and the rail) leave the mini player standing alone, so it takes the
                    // cover by itself: artwork colours plus its own cover-backed sheet.
                    AlbumCoverTheme(enabled = bottomBarAlbumBackdrop) { cover ->
                        // Around the rounded mini player the tab below would peek out under a covering page.
                        Box(if (chromeCovered) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier) {
                            WideMiniPlayerHost {
                                AlbumCoverSurface(cover, Modifier.fillMaxWidth(), ChromeShape) {
                                    miniPlayer(true, cover != null)
                                }
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            // A detail hides the top bar, which collapses the pages' top inset to zero and then grows
            // it back as the bar returns. Following that re-inset moves the page under the closing
            // screen, so the pages always keep the top bar's full height instead.
            if (atTabRoot) SideEffect { tabPageTop = maxOf(tabPageTop, innerPadding.calculateTopPadding()) }
            val layoutDirection = LocalLayoutDirection.current
            val pagePadding = if (tabPageTop > 0.dp) {
                PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = tabPageTop,
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    bottom = innerPadding.calculateBottomPadding(),
                )
            } else {
                innerPadding
            }
            val safeTop = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
            val detailPadding = PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDirection),
                top = safeTop,
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding(),
            )
            Box(Modifier.fillMaxSize()) {
                InamiTabPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (fadesBetweenTabs) {
                                Modifier.graphicsLayer {
                                    val entrance = tabEntrance.value
                                    alpha = entrance.coerceIn(0f, 1f)
                                    val scale = TabEntranceScale + (1f - TabEntranceScale) * entrance
                                    scaleX = scale
                                    scaleY = scale
                                }
                            } else {
                                Modifier
                            },
                        ),
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !selectionActive,
                ) { page ->
                    TabPageContent(
                        route = visibleTabs[page],
                        backStack = backStack,
                        contentPadding = pagePadding,
                        onOpenSettings = onOpenSettings,
                        miniPlayerActive = miniPlayerActive,
                        trackSelectionController = trackSelection,
                        libraryViewModel = libraryViewModel,
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visibleState = detailTransition,
                    modifier = Modifier.fillMaxSize(),
                    // Nobody sees it move below a covering page, which waits for it to stand still.
                    enter = if (chromeCovered) {
                        EnterTransition.None
                    } else {
                        fadeIn(motion.fastEffects(), initialAlpha = 0.6f) +
                            scaleIn(motion.fastSpatial(), initialScale = DetailScale)
                    },
                    exit = if (chromeCovered) {
                        ExitTransition.None
                    } else {
                        fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = DetailScale)
                    },
                ) {
                    InamiNavDisplay(
                        backStack = backStack,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val progress = detailBackProgress.coerceIn(0f, 1f)
                                val scale = 1f - (1f - DetailScale) * progress
                                scaleX = scale
                                scaleY = scale
                                alpha = 1f - (1f - BackPreviewMinAlpha) * progress
                            },
                        contentPadding = detailPadding,
                        animationSpeed = animationSpeed,
                        covered = chromeCovered,
                        onNavigateBack = navigateBack,
                        onOpenSettings = onOpenSettings,
                        onOpenDownloads = onOpenDownloads,
                    )
                }
            }
        }
        if (railAtEnd) rail()
    }

    if (showLibrarySortFilter.value && libraryEntityType != null) {
        LibrarySortFilterSheet(
            entityType = libraryEntityType,
            current = librarySortFilter,
            onApply = if (libraryEntityType == LibraryEntityType.PLAYLISTS) {
                libraryViewModel::applyPlaylistSortFilter
            } else {
                libraryViewModel::applySortFilter
            },
            skipAwareRanking = skipAwareRanking,
            habitReadiness = habitReadiness,
            onFixHabitData = {
                backStack.add(SettingsCategoryDetail(SettingsCategory.LIBRARY, SettingsSearchId.USUALLY_PLAYED_NOW.name))
            },
            years = when (libraryEntityType) {
                LibraryEntityType.TRACKS -> libraryViewModel.songYears.collectAsStateWithLifecycle().value
                LibraryEntityType.ALBUMS -> libraryViewModel.albumYears.collectAsStateWithLifecycle().value
                else -> null
            },
            onDismiss = { showLibrarySortFilter.value = false },
        )
    }
}

/**
 * A customizable tab row whose indicator is driven by the pager's exact scroll position.
 *
 * Keeping the indicator on the same position signal as the pages makes it follow a drag instead
 * of waiting for the destination page to become selected.
 */

/** The profile picture stands in for the gear, so whatever waits behind either button is counted on the one that shows. */
@Composable
private fun SettingsOrProfileAction(
    showProfile: Boolean,
    avatarUrl: String?,
    badgeCount: Int,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = showProfile,
        transitionSpec = {
            (fadeIn(motion.effects()) + scaleIn(motion.fastSpatial(), initialScale = 0.8f))
                .togetherWith(fadeOut(motion.fastEffects()))
        },
        label = "settingsOrProfile",
    ) { profile ->
        val name = if (profile) "Profile" else "Settings"
        val label = if (badgeCount > 0) "$name, $badgeCount unread" else name
        InamiTooltip(label) {
            IconButton(onClick = if (profile) onOpenProfile else onOpenSettings, shapes = IconButtonDefaults.shapes()) {
                BadgedBox(badge = { if (badgeCount > 0) Badge { Text(if (badgeCount > 99) "99+" else badgeCount.toString()) } }) {
                    when {
                        !profile -> Icon(Icons.Filled.Settings, contentDescription = label)
                        avatarUrl.isNullOrEmpty() ->
                            Icon(Icons.Filled.AccountCircle, contentDescription = label, modifier = Modifier.size(32.dp))
                        else -> ArtworkImage(
                            model = avatarUrl,
                            contentDescription = label,
                            modifier = Modifier.size(32.dp),
                            shape = CircleShape,
                        )
                    }
                }
            }
        }
    }
}
