package com.tanos.inami.feature.library.home

import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ProviderCapability
import android.app.DatePickerDialog
import android.content.Context
import android.content.DialogInterface
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.NowPlayingArtworkOverlay
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import androidx.compose.runtime.rememberUpdatedState
import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.LibrarySortFilterSection
import com.tanos.inami.feature.library.browse.LibrarySortFilterSheet
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.model.Song
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ListeningHistoryRoute(
    mode: ListeningHistoryMode,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    viewModel: ListeningHistoryViewModel = hiltViewModel(),
) {
    LaunchedEffect(mode) { viewModel.setMode(mode) }
    val collectedState by viewModel.state.collectAsStateWithLifecycle()
    val state = if (collectedState.mode == mode) {
        collectedState
    } else {
        ListeningHistoryUiState(mode = mode, activeSort = defaultHistorySort(mode))
    }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val canStream = LocalProviders.current.supports(ProviderCapability.STREAM)
    var sheetSection by remember { mutableStateOf<LibrarySortFilterSection?>(null) }
    var actionSong by remember { mutableStateOf<Song?>(null) }

    ListeningHistoryScreen(
        mode = mode,
        state = state,
        listState = listState,
        snackbarHostState = snackbarHostState,
        onNavigateUp = onNavigateUp,
        onSortClick = { sheetSection = LibrarySortFilterSection.SORT },
        onFilterClick = { sheetSection = LibrarySortFilterSection.FILTER },
        onDateClick = {
            showHistoryDatePicker(
                context = context,
                selectedDate = state.selectedDate,
                onSelected = viewModel::selectDate,
                onClear = viewModel::clearDate,
            )
        },
        onRandomClick = viewModel::chooseRandom,
        onSongClick = { entry -> if (entry.fromLastFm) viewModel.playLastFm(entry) else onSongClick(entry.songId) },
        onMoreClick = { entry ->
            scope.launch {
                actionSong = viewModel.getSong(entry)
                if (actionSong == null) {
                    snackbarHostState.showSnackbar(
                        when {
                            !entry.fromLastFm -> "Song is no longer available"
                            canStream -> "Not in your library. Tap it to play it online."
                            else -> "This song isn't in your library"
                        },
                    )
                }
            }
        },
        onSourceChange = viewModel::setSource,
        onRetry = viewModel::retry,
        onClearFilters = viewModel::clearFilters,
        onHighlightFinished = viewModel::clearHighlight,
        modifier = modifier,
        contentPadding = contentPadding,
    )

    val currentOnSongClick by rememberUpdatedState(onSongClick)
    LaunchedEffect(viewModel) {
        viewModel.localPlayRequests.collect { songId -> currentOnSongClick(songId) }
    }

    LaunchedEffect(state.userMessage) {
        state.userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearUserMessage()
        }
    }

    sheetSection?.let { initialSection ->
        LibrarySortFilterSheet(
            entityType = when (mode) {
                ListeningHistoryMode.RECENTLY_PLAYED -> LibraryEntityType.RECENT_HISTORY
                ListeningHistoryMode.MOST_PLAYED -> LibraryEntityType.MOST_HISTORY
            },
            current = state.activeSort,
            onApply = {
                viewModel.applySort(it)
                sheetSection = null
            },
            onDismiss = { sheetSection = null },
            initialSection = initialSection,
        )
    }

    actionSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { actionSong = null },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
        )
    }
}

@Composable
fun ListeningHistoryScreen(
    mode: ListeningHistoryMode,
    state: ListeningHistoryUiState,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    onNavigateUp: () -> Unit,
    onSortClick: () -> Unit,
    onFilterClick: () -> Unit,
    onDateClick: () -> Unit,
    onRandomClick: () -> Unit,
    onSongClick: (HistoryEntryUi) -> Unit,
    onMoreClick: (HistoryEntryUi) -> Unit,
    onRetry: () -> Unit,
    onHighlightFinished: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onSourceChange: (HistorySource) -> Unit = {},
    onClearFilters: () -> Unit = {},
) {
    val renderedRows = remember(state.items, state.selectedDate, state.activeSort, mode) {
        historyRenderedRows(mode, state)
    }
    val entryIndexes = remember(state, renderedRows) {
        historyEntryLazyIndexes(state, renderedRows)
    }

    LaunchedEffect(state.highlightedKey, entryIndexes) {
        val key = state.highlightedKey ?: return@LaunchedEffect
        val index = entryIndexes[key] ?: return@LaunchedEffect
        listState.animateScrollToItem(index)
        delay(HIGHLIGHT_DURATION_MS)
        onHighlightFinished(key)
    }

    HomeDetailScaffold(
        title = if (mode == ListeningHistoryMode.RECENTLY_PLAYED) "Recently played" else "Most played",
        subtitle = historySubtitle(state),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
            )
        },
    ) { scaffoldPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = detailListPadding(scaffoldPadding, contentPadding),
        ) {
            item(key = "history-actions") {
                ListeningHistoryToolbar(
                    sortActive = state.activeSort.field != defaultHistorySort(mode).field ||
                        state.activeSort.direction != defaultHistorySort(mode).direction,
                    filterActive = state.activeSort.filters.isNotEmpty(),
                    selectedDate = state.selectedDate,
                    randomEnabled = state.items.isNotEmpty(),
                    onSortClick = onSortClick,
                    onFilterClick = onFilterClick,
                    onDateClick = onDateClick,
                    onRandomClick = onRandomClick,
                    dateDescription = ::formatHistoryDate,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp),
                )
            }
            if (state.lastFmAvailable) {
                item(key = "history-source") {
                    InamiConnectedChoiceGroup(
                        options = HistorySource.entries,
                        selected = state.source,
                        onSelect = onSourceChange,
                        label = HistorySource::label,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            state.selectedDate?.let { selectedDate ->
                item(key = "active-date") {
                    Text(
                        text = "Showing ${formatHistoryDate(selectedDate)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 4.dp),
                    )
                }
            }
            if (state.isLoading || state.errorMessage != null || (!state.isLoading && state.items.isEmpty())) {
                item(key = "history-state") {
                    HistoryInlineState(
                        isLoading = state.isLoading,
                        isEmpty = state.items.isEmpty(),
                        selectedDate = state.selectedDate,
                        filtered = state.activeSort.filters.isNotEmpty(),
                        errorMessage = state.errorMessage,
                        onRetry = onRetry,
                        onClearFilters = onClearFilters,
                    )
                }
            }
            renderedRows.forEachIndexed { index, row ->
                when (row) {
                    is HistoryRenderedRow.DateHeader -> stickyHeader(key = row.stableKey) {
                        HomeGroupHeader(label = historyDateHeader(row.date), trailing = null)
                    }
                    is HistoryRenderedRow.Entry -> item(key = row.stableKey) {
                        HistorySongRow(
                            entry = row.entry,
                            highlighted = state.highlightedKey == row.entry.stableKey,
                            resolving = state.resolvingKey == row.entry.stableKey,
                            isFirst = renderedRows.getOrNull(index - 1) !is HistoryRenderedRow.Entry,
                            isLast = renderedRows.getOrNull(index + 1) !is HistoryRenderedRow.Entry,
                            onClick = { onSongClick(row.entry) },
                            onMoreClick = { onMoreClick(row.entry) },
                            modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                        )
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistorySongRow(
    entry: HistoryEntryUi,
    highlighted: Boolean,
    isFirst: Boolean,
    resolving: Boolean = false,
    isLast: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val container by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = InamiMotion.current.effects(),
        label = "history-row-highlight",
    )
    Surface(
        onClick = {
            haptic.microDialPrecision()
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = segmentTopGap(isFirst))
            .semantics(mergeDescendants = true) { contentDescription = entry.accessibilityLabel() },
        shape = segmentShape(isFirst, isLast),
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                ArtworkImage(
                    model = entry.artwork,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    shape = InamiArtworkShapes.thumbnail,
                )
                if (entry.isPlayingNow) {
                    NowPlayingArtworkOverlay(
                        playing = true,
                        shape = InamiArtworkShapes.thumbnail,
                        modifier = Modifier.size(56.dp),
                    )
                }
                if (resolving) {
                    LoadingIndicator(modifier = Modifier.size(56.dp))
                }
            }
            Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(entry.artist.takeIf(String::isNotBlank), entry.album).joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (entry.isPlayingNow) "Playing now" else entry.trailingInfo,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (entry.isPlayingNow) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            InamiTooltip("More options for ${entry.title}") {
                IconButton(onClick = onMoreClick, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options for ${entry.title}")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryInlineState(
    isLoading: Boolean,
    isEmpty: Boolean,
    selectedDate: LocalDate?,
    filtered: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onClearFilters: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            isLoading && isEmpty -> {
                LoadingIndicator()
                Text("Loading listening history", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            errorMessage != null -> {
                Text(errorMessage, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Retry") }
            }
            isEmpty && filtered -> {
                val haptics = LocalHapticController.current
                Text("No plays match these filters", style = MaterialTheme.typography.titleMediumEmphasized)
                FilledTonalButton(
                    onClick = {
                        haptics.quickClick()
                        onClearFilters()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Clear filters") }
            }
            isEmpty -> {
                Text(
                    if (selectedDate == null) "No listening history yet" else "No plays on this date",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    if (selectedDate == null) {
                        "Songs appear here after you play them."
                    } else {
                        "Choose another date or clear the date filter."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            isLoading -> LoadingIndicator(Modifier.size(32.dp))
        }
    }
}

internal sealed interface HistoryRenderedRow {
    val stableKey: String

    data class DateHeader(val date: LocalDate) : HistoryRenderedRow {
        override val stableKey: String = "date:$date"
    }

    data class Entry(val entry: HistoryEntryUi) : HistoryRenderedRow {
        override val stableKey: String = entry.stableKey
    }
}

private fun historySubtitle(state: ListeningHistoryUiState): String? {
    if (state.isLoading && state.items.isEmpty()) return null
    val unit = if (state.mode == ListeningHistoryMode.RECENTLY_PLAYED) "play" else "song"
    return if (state.items.size == 1) "1 $unit" else "${state.items.size} ${unit}s"
}

internal fun historyRenderedRows(
    mode: ListeningHistoryMode,
    state: ListeningHistoryUiState,
): List<HistoryRenderedRow> {
    val groupDates = mode == ListeningHistoryMode.RECENTLY_PLAYED &&
        state.selectedDate == null &&
        state.activeSort.field == com.tanos.inami.feature.library.browse.LibrarySortField.LAST_PLAYED
    if (!groupDates) return state.items.map(HistoryRenderedRow::Entry)

    val result = mutableListOf<HistoryRenderedRow>()
    var previousDate: LocalDate? = null
    state.items.forEach { entry ->
        val date = entry.playedAtMillis?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
        }
        if (date != null && date != previousDate) {
            result += HistoryRenderedRow.DateHeader(date)
            previousDate = date
        }
        result += HistoryRenderedRow.Entry(entry)
    }
    return result
}

internal fun historyEntryLazyIndexes(
    state: ListeningHistoryUiState,
    rows: List<HistoryRenderedRow>,
): Map<String, Int> {
    var index = 1
    val result = mutableMapOf<String, Int>()
    if (state.lastFmAvailable) index++
    if (state.selectedDate != null) index++
    if (state.isLoading || state.errorMessage != null || (!state.isLoading && state.items.isEmpty())) index++
    rows.forEach { row ->
        if (row is HistoryRenderedRow.Entry) result[row.entry.stableKey] = index
        index++
    }
    return result
}

private fun HistoryEntryUi.accessibilityLabel(): String = listOfNotNull(
    title,
    artist.takeIf(String::isNotBlank),
    album,
    if (isPlayingNow) "Playing now" else trailingInfo,
).joinToString(", ")

private fun showHistoryDatePicker(
    context: Context,
    selectedDate: LocalDate?,
    onSelected: (LocalDate) -> Boolean,
    onClear: () -> Unit,
) {
    val initial = selectedDate ?: LocalDate.now()
    DatePickerDialog(
        context,
        { _, year, month, day -> onSelected(LocalDate.of(year, month + 1, day)) },
        initial.year,
        initial.monthValue - 1,
        initial.dayOfMonth,
    ).apply {
        datePicker.maxDate = System.currentTimeMillis()
        setButton(DialogInterface.BUTTON_NEUTRAL, "Clear") { _, _ -> onClear() }
    }.show()
}

private fun historyDateHeader(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> formatHistoryDate(date)
    }
}

private fun formatHistoryDate(date: LocalDate): String = DateTimeFormatter
    .ofLocalizedDate(FormatStyle.MEDIUM)
    .withLocale(Locale.getDefault())
    .format(date)

private val previewEntries = listOf(
    HistoryEntryUi(
        stableKey = "event:3",
        songId = 1,
        title = "Midnight City",
        artist = "M83",
        album = "Hurry Up, We’re Dreaming",
        artwork = null,
        trailingInfo = "21:42",
        playedAtMillis = 1_786_220_520_000,
    ),
    HistoryEntryUi(
        "event:2",
        2,
        "An Ocean Between the Waves with a very long title",
        "The War on Drugs",
        "Lost in the Dream",
        null,
        "21:17",
        playedAtMillis = 1_786_219_020_000,
    ),
    HistoryEntryUi(
        "event:1",
        1,
        "Midnight City",
        "M83",
        "Hurry Up, We’re Dreaming",
        null,
        "20:56",
        playedAtMillis = 1_786_217_760_000,
    ),
)

@Preview(name = "Recently played light", showBackground = true, widthDp = 360, heightDp = 800)
@Preview(name = "Narrow bright missing artwork", showBackground = true, widthDp = 300, heightDp = 720)
@Composable
private fun RecentlyPlayedHistoryPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        ListeningHistoryScreenPreview(
            ListeningHistoryUiState(items = previewEntries, isLoading = false),
        )
    }
}

@Preview(name = "Selected date and active filter", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun FilteredDateHistoryPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        ListeningHistoryScreenPreview(
            ListeningHistoryUiState(
                items = previewEntries,
                selectedDate = LocalDate.of(2026, 8, 9),
                isLoading = false,
                activeSort = defaultHistorySort(ListeningHistoryMode.RECENTLY_PLAYED).copy(
                    filters = setOf(LibraryFilterOption.LIKED),
                ),
            ),
        )
    }
}

@Preview(name = "Most played dark", showBackground = true, widthDp = 320, heightDp = 800)
@Composable
private fun MostPlayedHistoryPreview() {
    InamiTheme(darkTheme = true, dynamicColor = false) {
        ListeningHistoryScreenPreview(
            ListeningHistoryUiState(
                mode = ListeningHistoryMode.MOST_PLAYED,
                items = listOf(previewEntries[1], previewEntries[0]).mapIndexed { index, item ->
                    item.copy(
                        stableKey = "song:${item.songId}",
                        trailingInfo = "${42 - index * 9} plays",
                        playCount = 42 - index * 9,
                    )
                }.distinctBy(HistoryEntryUi::stableKey),
                isLoading = false,
                activeSort = defaultHistorySort(ListeningHistoryMode.MOST_PLAYED),
                highlightedKey = "song:2",
            ),
        )
    }
}

@Preview(name = "Recently played dark", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun RecentlyPlayedDarkHistoryPreview() {
    InamiTheme(darkTheme = true, dynamicColor = false) {
        ListeningHistoryScreenPreview(
            ListeningHistoryUiState(items = previewEntries, isLoading = false),
        )
    }
}

@Preview(name = "Recently played AMOLED", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun RecentlyPlayedAmoledHistoryPreview() {
    InamiTheme(
        preset = ThemePresets.default,
        darkTheme = true,
        useDynamicColor = false,
        amoledDark = true,
    ) {
        ListeningHistoryScreenPreview(
            ListeningHistoryUiState(items = previewEntries, isLoading = false),
        )
    }
}

@Composable
private fun ListeningHistoryScreenPreview(state: ListeningHistoryUiState) {
    ListeningHistoryScreen(
        mode = state.mode,
        state = state,
        listState = rememberLazyListState(),
        snackbarHostState = remember { SnackbarHostState() },
        onNavigateUp = {},
        onSortClick = {},
        onFilterClick = {},
        onDateClick = {},
        onRandomClick = {},
        onSongClick = {},
        onMoreClick = {},
        onRetry = {},
        onHighlightFinished = {},
    )
}

private const val HIGHLIGHT_DURATION_MS = 1_800L
