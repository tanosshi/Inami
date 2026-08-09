package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibrarySortFilterSheet
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.hasActiveSortOrFilter
import com.tanos.inami.feature.library.browse.withDateAddedSortPreset
import com.tanos.inami.feature.library.browse.rememberTrackSelectionController
import com.tanos.inami.feature.shell.nav.InamiNavDisplay
import com.tanos.inami.feature.shell.nav.Albums
import com.tanos.inami.feature.shell.nav.Artists
import com.tanos.inami.feature.shell.nav.Playlists
import com.tanos.inami.feature.shell.nav.Tracks
import com.tanos.inami.feature.shell.nav.TOP_NAV_ROUTES
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.routeMeta
import com.tanos.inami.feature.shell.nav.topNavRoutesWithTransientSelection
import com.tanos.inami.feature.shell.screens.TabPageContent
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.TabIndicatorStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged

import com.tanos.inami.designsystem.LocalHapticController
import androidx.compose.runtime.remember
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopNavShell(
    backStack: TopLevelBackStack,
    avatarUrl: String?,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<NavKey> = TOP_NAV_ROUTES,
    showProfileAction: Boolean = true,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    tabIndicatorStyle: TabIndicatorStyle = TabIndicatorStyle.UNDERLINE,
    onOpenSettings: () -> Unit = {},
    showDownloadsAction: Boolean = false,
    onOpenDownloads: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    miniPlayerActive: Boolean = false,
    miniPlayer: @Composable (selectionActive: Boolean) -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val librarySortFilter = libraryViewModel.sortFilterState.collectAsStateWithLifecycle().value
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
    val scope = rememberCoroutineScope()
    val atTabRoot = backStack.currentTabDepth <= 1 && backStack.topLevelRoute in visibleTabs
    val trackSelection = rememberTrackSelectionController()
    val selectionActive = atTabRoot && backStack.topLevelRoute == Tracks && trackSelection.isActive
    val detailVisible = remember { mutableStateOf(!atTabRoot) }
    val closingDetail = remember { mutableStateOf(false) }
    LaunchedEffect(atTabRoot) {
        if (!atTabRoot && !closingDetail.value) detailVisible.value = true
        if (atTabRoot) detailVisible.value = false
    }
    LaunchedEffect(backStack.topLevelRoute) {
        if (backStack.topLevelRoute != Tracks) trackSelection.clear()
    }
    val navigateBack: () -> Unit = {
        when {
            backStack.currentTabDepth > 2 -> backStack.removeLast()
            backStack.currentTabDepth == 2 && !closingDetail.value -> {
                closingDetail.value = true
                detailVisible.value = false
                scope.launch {
                    delay(90)
                    backStack.removeLast()
                    closingDetail.value = false
                }
            }
        }
    }



    LaunchedEffect(pagerState, visibleTabs) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { page ->
            val route = visibleTabs.getOrNull(page) ?: return@collect
            if (backStack.topLevelRoute != route) backStack.switchTo(route)
        }
    }
    LaunchedEffect(selectedIndex) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    fun goToPage(index: Int) {
        haptic.pillTabSwitch()
        scope.launch {
            when (animationSpeed) {
                AnimationSpeed.NONE -> pagerState.scrollToPage(index)
                AnimationSpeed.FAST -> pagerState.animateScrollToPage(
                    page = index,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                )
                AnimationSpeed.SLOW -> pagerState.animateScrollToPage(
                    page = index,
                    animationSpec = tween(durationMillis = 450),
                )
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (atTabRoot) {
                AnimatedContent(
                    targetState = selectionActive,
                    transitionSpec = {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(90))
                    },
                    label = "trackSelectionHeader",
                ) { selecting ->
                    if (selecting) {
                        TopAppBar(
                            title = {
                                Text(
                                    text = "${trackSelection.selectedIds.size} selected",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            actions = {
                                IconButton(onClick = trackSelection::selectAll) {
                                    Icon(
                                        imageVector = if (trackSelection.allSelected) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.RadioButtonUnchecked
                                        },
                                        contentDescription = "Select all tracks",
                                    )
                                }
                                if (showDownloadsAction) {
                                    IconButton(onClick = {}, enabled = false) {
                                        Icon(Icons.Filled.Download, contentDescription = "Downloads disabled")
                                    }
                                }
                                IconButton(onClick = {}, enabled = false) {
                                    Icon(Icons.Filled.Search, contentDescription = "Search disabled")
                                }
                                if (showProfileAction) {
                                    IconButton(onClick = {}, enabled = false) {
                                        if (avatarUrl.isNullOrEmpty()) {
                                            Icon(
                                                Icons.Filled.AccountCircle,
                                                contentDescription = "Profile disabled",
                                                modifier = Modifier.size(32.dp),
                                            )
                                        } else {
                                            ArtworkImage(
                                                model = avatarUrl,
                                                contentDescription = "Profile disabled",
                                                modifier = Modifier.size(32.dp).alpha(0.38f),
                                                shape = CircleShape,
                                            )
                                        }
                                    }
                                } else {
                                    IconButton(onClick = {}, enabled = false) {
                                        Icon(Icons.Filled.Settings, contentDescription = "Settings disabled")
                                    }
                                }
                                IconButton(onClick = trackSelection::clear) {
                                    Icon(Icons.Filled.Close, contentDescription = "Close selection")
                                }
                            },
                        )
                    } else {
                        Column {
                            TopAppBar(
                                title = {
                                    Text(
                                        "Inami",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                actions = {
                                    DownloadsAction(
                                        visible = showDownloadsAction,
                                        onClick = onOpenDownloads,
                                    )
                                    IconButton(onClick = onOpenSearch) {
                                        Icon(Icons.Filled.Search, contentDescription = "Search")
                                    }
                                    AnimatedVisibility(
                                        visible = libraryEntityType != null,
                                        enter = fadeIn(
                                            animationSpec = tween(
                                                animationDurationMillis(animationSpeed, fastDurationMillis = 150),
                                                easing = LinearOutSlowInEasing,
                                            ),
                                        ) + expandHorizontally(
                                            expandFrom = Alignment.End,
                                            animationSpec = tween(
                                                animationDurationMillis(animationSpeed, fastDurationMillis = 180),
                                                easing = FastOutSlowInEasing,
                                            ),
                                        ),
                                        exit = fadeOut(
                                            animationSpec = tween(
                                                animationDurationMillis(animationSpeed, fastDurationMillis = 120),
                                            ),
                                        ) + shrinkHorizontally(
                                            shrinkTowards = Alignment.End,
                                            animationSpec = tween(
                                                animationDurationMillis(animationSpeed, fastDurationMillis = 180),
                                                easing = FastOutSlowInEasing,
                                            ),
                                        ),
                                    ) {
                                        IconButton(onClick = { showLibrarySortFilter.value = true }) {
                                            Box(modifier = Modifier.size(24.dp)) {
                                                Icon(
                                                    Icons.Filled.FilterList,
                                                    contentDescription = "Sort and filter",
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                if (showLibrarySortFilterIndicator) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(6.dp)
                                                            .background(
                                                                MaterialTheme.colorScheme.primary,
                                                                CircleShape,
                                                            ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (showProfileAction) {
                                        IconButton(onClick = onOpenProfile) {
                                            if (avatarUrl.isNullOrEmpty()) {
                                                Icon(
                                                    Icons.Filled.AccountCircle,
                                                    contentDescription = "Profile",
                                                    modifier = Modifier.size(32.dp),
                                                )
                                            } else {
                                                ArtworkImage(
                                                    model = avatarUrl,
                                                    contentDescription = "Profile",
                                                    modifier = Modifier.size(32.dp),
                                                    shape = CircleShape,
                                                )
                                            }
                                        }
                                    } else {
                                        IconButton(onClick = onOpenSettings) {
                                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                                        }
                                    }
                                },
                            )
                            SwipeLinkedTabRow(
                                tabs = visibleTabs,
                                pagerState = pagerState,
                                selectedIndex = selectedIndex,
                                indicatorStyle = tabIndicatorStyle,
                                onTabClick = ::goToPage,
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth()) {
                miniPlayer(selectionActive)
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                userScrollEnabled = !selectionActive,
            ) { page ->
                TabPageContent(
                    route = visibleTabs[page],
                    backStack = backStack,
                    contentPadding = innerPadding,
                    onOpenSettings = onOpenSettings,
                    miniPlayerActive = miniPlayerActive,
                    trackSelectionController = trackSelection,
                    libraryViewModel = libraryViewModel,
                    onOpenTracks = {
                        libraryViewModel.applySortFilter(
                            librarySortFilter.withDateAddedSortPreset(),
                        )
                        val tracksPage = visibleTabs.indexOf(Tracks)
                        if (tracksPage >= 0) {
                            goToPage(tracksPage)
                        } else {
                            backStack.switchTo(Tracks)
                        }
                    },
                )
            }
            AnimatedVisibility(
                visible = detailVisible.value,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(
                    animationSpec = tween(
                        animationDurationMillis(animationSpeed, fastDurationMillis = 60),
                        easing = LinearOutSlowInEasing,
                    ),
                    initialAlpha = 0.6f,
                ) + scaleIn(
                    initialScale = 0.992f,
                    animationSpec = tween(
                        animationDurationMillis(animationSpeed, fastDurationMillis = 90),
                        easing = LinearOutSlowInEasing,
                    ),
                ),
                exit = fadeOut(
                    animationSpec = tween(
                        animationDurationMillis(animationSpeed, fastDurationMillis = 60),
                        easing = LinearOutSlowInEasing,
                    ),
                    targetAlpha = 0.6f,
                ) + scaleOut(
                    targetScale = 0.992f,
                    animationSpec = tween(
                        animationDurationMillis(animationSpeed, fastDurationMillis = 90),
                        easing = LinearOutSlowInEasing,
                    ),
                ),
            ) {
                InamiNavDisplay(
                    backStack = backStack,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = innerPadding,
                    animationSpeed = animationSpeed,
                    onNavigateBack = navigateBack,
                    onOpenSettings = onOpenSettings,
                    onOpenDownloads = onOpenDownloads,
                )
            }
        }
    }

    if (showLibrarySortFilter.value && libraryEntityType != null) {
        LibrarySortFilterSheet(
            entityType = libraryEntityType,
            current = librarySortFilter,
            onApply = libraryViewModel::applySortFilter,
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
@Composable
private fun SwipeLinkedTabRow(
    tabs: List<NavKey>,
    pagerState: PagerState,
    selectedIndex: Int,
    indicatorStyle: TabIndicatorStyle,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return

    val scrollState = rememberScrollState()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(if (indicatorStyle == TabIndicatorStyle.PILL) 52.dp else 48.dp)
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.CenterStart,
    ) {
        val unconstrainedTabWidth = maxWidth / tabs.size.coerceAtMost(PreferredVisibleTopNavigationTabs)
        val tabWidth = unconstrainedTabWidth.coerceIn(
            MinimumTopNavigationTabWidth,
            MaximumTopNavigationTabWidth,
        )
        val tabsWidth = tabWidth * tabs.size
        val contentWidth = tabsWidth.coerceAtLeast(maxWidth)
        val tabsStartOffset = (contentWidth - tabsWidth) / 2
        val indicatorInset = 6.dp
        val pagerPosition =
            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, tabs.lastIndex.toFloat())
        val density = LocalDensity.current
        val tabWidthPx = with(density) { tabWidth.roundToPx() }
        val tabsStartOffsetPx = with(density) { tabsStartOffset.roundToPx() }
        val viewportWidthPx = constraints.maxWidth

        LaunchedEffect(
            pagerState,
            tabs.size,
            tabWidthPx,
            tabsStartOffsetPx,
            viewportWidthPx,
        ) {
            snapshotFlow { pagerState.currentPage to scrollState.maxValue }
                .distinctUntilChanged()
                .collectLatest { (page, maxScrollValue) ->
                    val target = topNavigationScrollTarget(
                        tabIndex = page,
                        tabWidthPx = tabWidthPx,
                        tabsStartOffsetPx = tabsStartOffsetPx,
                        viewportWidthPx = viewportWidthPx,
                        scrollValue = scrollState.value,
                        maxScrollValue = maxScrollValue,
                    )
                    if (target != null && target != scrollState.value) {
                        scrollState.animateScrollTo(
                            value = target,
                            animationSpec = tween(
                                durationMillis = TopNavigationScrollDurationMillis,
                                easing = FastOutSlowInEasing,
                            ),
                        )
                    }
                }
        }

        Box(
            Modifier
                .fillMaxSize()
                .horizontalScroll(scrollState),
        ) {
            Box(
                Modifier
                    .width(contentWidth)
                    .fillMaxSize(),
            ) {
                when (indicatorStyle) {
                    TabIndicatorStyle.UNDERLINE -> Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .offset(
                                x = tabsStartOffset + tabWidth * (pagerPosition + 0.5f) - 12.dp,
                                y = (-4).dp,
                            )
                            .width(24.dp)
                            .height(3.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(50),
                            ),
                    )

                    TabIndicatorStyle.PILL -> Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .offset(x = tabsStartOffset + tabWidth * pagerPosition + indicatorInset)
                            .width(tabWidth - indicatorInset * 2)
                            .height(36.dp)
                            .background(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(50),
                            ),
                    )
                }

                Row(Modifier.fillMaxSize()) {
                    if (tabsStartOffset > 0.dp) {
                        Spacer(Modifier.width(tabsStartOffset))
                    }
                    tabs.forEachIndexed { index, route ->
                        val meta = routeMeta(route)
                        Tab(
                            selected = index == selectedIndex,
                            onClick = { onTabClick(index) },
                            modifier = Modifier
                                .width(tabWidth)
                                .fillMaxHeight()
                                .clip(MaterialTheme.shapes.large),
                            selectedContentColor = when (indicatorStyle) {
                                TabIndicatorStyle.UNDERLINE -> MaterialTheme.colorScheme.primary
                                TabIndicatorStyle.PILL -> MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            text = {
                                Text(meta.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                        )
                    }
                }
            }
        }
    }
}

internal fun topNavigationScrollTarget(
    tabIndex: Int,
    tabWidthPx: Int,
    tabsStartOffsetPx: Int,
    viewportWidthPx: Int,
    scrollValue: Int,
    maxScrollValue: Int,
): Int? {
    if (tabWidthPx <= 0 || viewportWidthPx <= 0 || maxScrollValue <= 0) return null

    val tabStart = tabsStartOffsetPx + tabIndex * tabWidthPx
    val tabEnd = tabStart + tabWidthPx
    val revealInset = (tabWidthPx / 2).coerceAtMost(viewportWidthPx / 4)
    val safeStart = scrollValue + revealInset
    val safeEnd = scrollValue + viewportWidthPx - revealInset
    if (tabStart >= safeStart && tabEnd <= safeEnd) return null

    return (tabStart + tabWidthPx / 2 - viewportWidthPx / 2)
        .coerceIn(0, maxScrollValue)
}

private val MinimumTopNavigationTabWidth = 88.dp
private val MaximumTopNavigationTabWidth = 144.dp
private const val PreferredVisibleTopNavigationTabs = 4
private const val TopNavigationScrollDurationMillis = 240
