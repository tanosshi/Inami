package com.tanos.inami.feature.library.insight

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.feature.recap.RecapActivity
import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.InsightSong
import com.tanos.inami.model.ListeningInsight
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Two columns from this width, like the other two-pane library screens. */
private val TwoColumnWidth = 600.dp
private val ColumnMaxWidth = 640.dp
private val ScreenPadding = 16.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicInsightScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    viewModel: MusicInsightViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saving by viewModel.savingPlaylist.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val openPlaylist by rememberUpdatedState(onOpenPlaylist)
    val ranges = InsightRange.entries
    val pager = rememberPagerState(initialPage = viewModel.initialRange.ordinal) { ranges.size }

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }
            .distinctUntilChanged()
            .collect { viewModel.selectRange(ranges[it]) }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { if (pager.isScrollInProgress) haptic.pillTabSwitch() }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MusicInsightEvent.PlaylistSaved -> {
                    haptic.successPulse()
                    val result = snackbar.showSnackbar(
                        "Saved ${event.songCount} songs to \"${event.name}\"",
                        actionLabel = "Open",
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) openPlaylist(event.playlistId)
                }
                MusicInsightEvent.PlaylistFailed -> snackbar.showSnackbar("Couldn't save the playlist")
                MusicInsightEvent.NothingToSave -> snackbar.showSnackbar("None of these songs are in your library")
                MusicInsightEvent.NotInLibrary -> snackbar.showSnackbar("This song isn't in your library anymore")
            }
        }
    }
    LaunchedEffect(state.failed, state.insight != null) {
        if (state.failed && state.insight != null) {
            val result = snackbar.showSnackbar("Couldn't update your insight", actionLabel = "Retry")
            if (result == SnackbarResult.ActionPerformed) viewModel.retry()
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val colors = MaterialTheme.colorScheme
    val raised = scrollBehavior.state.collapsedFraction > 0.5f || scrollBehavior.state.overlappedFraction > 0.01f
    val barColor by animateColorAsState(if (raised) colors.surfaceContainer else colors.surface, motion.effects(), label = "insightBar")
    val actions = InsightActions(
        onSelectRange = { range ->
            haptic.pillTabSwitch()
            scope.launch { pager.animateScrollToPage(range.ordinal, animationSpec = motion.spatial()) }
        },
        onRetry = viewModel::retry,
        onPlay = viewModel::play,
        onSaveTopSongs = viewModel::saveTopSongs,
        onOpenArtist = onOpenArtist,
        onOpenAlbum = onOpenAlbum,
        onOpenHistory = onOpenHistory,
        onOpenRecap = { context.startActivity(RecapActivity.intent(context)) },
    )
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Column(Modifier.background(barColor)) {
                LargeFlexibleTopAppBar(
                    title = { Text("Music Insight", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    subtitle = { Text("What, when and how much you listen", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        InamiTooltip("Navigate up") {
                            IconButton(onClick = { haptic.quickClick(); onNavigateUp() }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Navigate up")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                    scrollBehavior = scrollBehavior,
                )
                InamiConnectedChoiceGroup(
                    options = ranges,
                    selected = ranges[pager.targetPage],
                    onSelect = actions.onSelectRange,
                    label = { it.label },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = ScreenPadding, end = ScreenPadding, bottom = 8.dp),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = contentPadding.calculateBottomPadding())) },
    ) { scaffoldPadding ->
        val padding = PaddingValues(
            start = ScreenPadding,
            end = ScreenPadding,
            top = scaffoldPadding.calculateTopPadding() + 8.dp,
            bottom = maxOf(scaffoldPadding.calculateBottomPadding(), contentPadding.calculateBottomPadding()) + 24.dp,
        )
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            key = { ranges[it].name },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val range = ranges[page]
            val insight = state.loaded[range] ?: state.insight?.takeIf { it.range == range }
            val content = InsightPage(
                range = range,
                insight = insight,
                busy = state.range == range && state.loading,
                failed = state.range == range && state.failed && insight == null,
            )
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth >= TwoColumnWidth && insight?.isEmpty == false) {
                    TwoColumns(content, saving, actions, padding)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = padding,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(SectionGap),
                    ) {
                        insightBody(content, saving, actions, InsightPane.ALL)
                    }
                }
            }
        }
    }
}

private class InsightPage(val range: InsightRange, val insight: ListeningInsight?, val busy: Boolean, val failed: Boolean)

private class InsightActions(
    val onSelectRange: (InsightRange) -> Unit,
    val onRetry: () -> Unit,
    val onPlay: (InsightSong) -> Unit,
    val onSaveTopSongs: () -> Unit,
    val onOpenArtist: (Long) -> Unit,
    val onOpenAlbum: (Long) -> Unit,
    val onOpenHistory: () -> Unit,
    val onOpenRecap: () -> Unit,
)

private enum class InsightPane { ALL, OVERVIEW, DETAIL }

@Composable
private fun TwoColumns(page: InsightPage, saving: Boolean, actions: InsightActions, padding: PaddingValues) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f).widthIn(max = ColumnMaxWidth),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(SectionGap),
        ) {
            insightBody(page, saving, actions, InsightPane.OVERVIEW)
        }
        LazyColumn(
            modifier = Modifier.weight(1f).widthIn(max = ColumnMaxWidth),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(SectionGap),
        ) {
            insightBody(page, saving, actions, InsightPane.DETAIL)
        }
    }
}

private fun LazyListScope.insightBody(page: InsightPage, saving: Boolean, actions: InsightActions, pane: InsightPane) {
    val insight = page.insight
    when {
        insight == null && page.failed -> item(key = "error", contentType = "state") {
            InamiErrorState(
                message = "Couldn't read your listening",
                actionLabel = "Try again",
                onAction = actions.onRetry,
                modifier = Modifier.fillParentMaxHeight(0.7f),
            )
        }
        insight == null -> item(key = "loading", contentType = "state") {
            Box(Modifier.fillParentMaxHeight(0.6f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                LoadingIndicatorBlock()
            }
        }
        insight.isEmpty -> item(key = "empty", contentType = "state") {
            EmptyInsight(insight, actions.onSelectRange, Modifier.fillParentMaxHeight(0.6f))
        }
        else -> {
            if (pane != InsightPane.DETAIL) overview(insight, page.busy)
            if (pane != InsightPane.OVERVIEW) detail(insight, saving, actions)
            if (pane != InsightPane.DETAIL) {
                item(key = "note", contentType = "note") {
                    Text(
                        "Counted on this phone. Plays under 5 seconds that didn't finish are left out.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

private fun LazyListScope.overview(insight: ListeningInsight, busy: Boolean) {
    item(key = "hero", contentType = "hero") { InsightHero(insight, busy) }
    item(key = "activity", contentType = "activity") { InsightActivity(insight) }
    item(key = "metrics", contentType = "metrics") { InsightMetrics(insight) }
    item(key = "rhythm-title", contentType = "title") { InsightSectionTitle("When you listen") }
    item(key = "rhythm", contentType = "rhythm") { InsightRhythm(insight) }
    item(key = "habits-title", contentType = "title") { InsightSectionTitle("Listening habits") }
    item(key = "habits", contentType = "habits") { InsightHabits(insight) }
}

private fun LazyListScope.detail(insight: ListeningInsight, saving: Boolean, actions: InsightActions) {
    item(key = "top-title", contentType = "title") {
        InsightSectionTitle(
            if (insight.range == InsightRange.ALL_TIME) "Your all-time top" else "Top of the ${insight.range.label.lowercase()}",
        )
    }
    item(key = "rankings", contentType = "rankings") {
        InsightRankings(
            insight = insight,
            savingPlaylist = saving,
            onPlay = actions.onPlay,
            onOpenArtist = actions.onOpenArtist,
            onOpenAlbum = actions.onOpenAlbum,
            onSaveTopSongs = actions.onSaveTopSongs,
        )
    }
    item(key = "links-title", contentType = "title") { InsightSectionTitle("Look back") }
    item(key = "links", contentType = "links") { InsightLinks(actions.onOpenRecap, actions.onOpenHistory) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingIndicatorBlock() {
    LoadingIndicator(
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = "Loading listening insight" },
    )
}

@Composable
private fun EmptyInsight(insight: ListeningInsight, onSelectRange: (InsightRange) -> Unit, modifier: Modifier = Modifier) {
    val neverPlayed = insight.firstPlayDay == null
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        InamiEmptyState(
            message = if (neverPlayed) "Nothing to look back on yet" else "No music ${insight.range.current.lowercase()} yet",
            icon = Icons.Rounded.Insights,
            hint = if (neverPlayed) {
                "Play some music and your listening shows up here."
            } else {
                "Your insight fills in as you listen."
            },
            actionLabel = if (neverPlayed || insight.range == InsightRange.ALL_TIME) null else "See all time",
            onAction = { onSelectRange(InsightRange.ALL_TIME) },
        )
    }
}
