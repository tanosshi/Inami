package com.tanos.inami.feature.library.home

import android.app.DatePickerDialog
import android.content.Context
import android.content.DialogInterface
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.LibraryEntityType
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
        onSongClick = { onSongClick(it.songId) },
        onMoreClick = { entry ->
            scope.launch {
                actionSong = viewModel.getSong(entry.songId)
                if (actionSong == null) snackbarHostState.showSnackbar("Song is no longer available")
            }
        },
        onRetry = viewModel::retry,
        onHighlightFinished = viewModel::clearHighlight,
        modifier = modifier,
        contentPadding = contentPadding,
    )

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
) {
    val featured = remember(state.items, mode) { featuredHistoryEntry(mode, state.items) }
    val renderedRows = remember(state.items, featured, state.selectedDate, state.activeSort, mode) {
        historyRenderedRows(mode, state, featured)
    }
    val entryIndexes = remember(state, featured, renderedRows) {
        historyEntryLazyIndexes(state, featured, renderedRows)
    }

    LaunchedEffect(state.highlightedKey, entryIndexes) {
        val key = state.highlightedKey ?: return@LaunchedEffect
        val index = entryIndexes[key] ?: return@LaunchedEffect
        listState.animateScrollToItem(index)
        delay(HIGHLIGHT_DURATION_MS)
        onHighlightFinished(key)
    }

    Scaffold(
        modifier = modifier
            .padding(contentPadding)
            .consumeWindowInsets(contentPadding),
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding,
        ) {
            item(key = "history-header") {
                InamiTopBar(
                    title = if (mode == ListeningHistoryMode.RECENTLY_PLAYED) {
                        "Recently played"
                    } else {
                        "Most played"
                    },
                    onNavigateUp = onNavigateUp,
                )
            }
            item(key = "history-actions") {
                HistoryActionRow(
                    sortActive = state.activeSort != defaultHistorySort(mode),
                    filterActive = state.activeSort.filters.isNotEmpty(),
                    selectedDate = state.selectedDate,
                    randomEnabled = state.items.isNotEmpty(),
                    onSortClick = onSortClick,
                    onFilterClick = onFilterClick,
                    onDateClick = onDateClick,
                    onRandomClick = onRandomClick,
                )
            }
            state.selectedDate?.let { selectedDate ->
                item(key = "active-date") {
                    Text(
                        text = "Showing ${formatHistoryDate(selectedDate)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
            featured?.let { entry ->
                item(key = "featured:${entry.stableKey}") {
                    FeaturedHistoryItem(
                        entry = entry,
                        highlighted = state.highlightedKey == entry.stableKey,
                        onClick = { onSongClick(entry) },
                        onMoreClick = { onMoreClick(entry) },
                    )
                }
            }
            if (state.isLoading || state.errorMessage != null || (!state.isLoading && state.items.isEmpty())) {
                item(key = "history-state") {
                    HistoryInlineState(
                        isLoading = state.isLoading,
                        isEmpty = state.items.isEmpty(),
                        selectedDate = state.selectedDate,
                        errorMessage = state.errorMessage,
                        onRetry = onRetry,
                    )
                }
            }
            items(
                items = renderedRows,
                key = HistoryRenderedRow::stableKey,
            ) { row ->
                when (row) {
                    is HistoryRenderedRow.DateHeader -> HistoryDateHeader(row.date)
                    is HistoryRenderedRow.Entry -> HistorySongRow(
                        entry = row.entry,
                        highlighted = state.highlightedKey == row.entry.stableKey,
                        onClick = { onSongClick(row.entry) },
                        onMoreClick = { onMoreClick(row.entry) },
                    )
                }
            }
            item(key = "history-bottom-inset") { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun HistoryActionRow(
    sortActive: Boolean,
    filterActive: Boolean,
    selectedDate: LocalDate?,
    randomEnabled: Boolean,
    onSortClick: () -> Unit,
    onFilterClick: () -> Unit,
    onDateClick: () -> Unit,
    onRandomClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HistoryActionButton(
            icon = Icons.Filled.SwapVert,
            description = if (sortActive) "Sort, active" else "Sort",
            active = sortActive,
            onClick = onSortClick,
        )
        HistoryActionButton(
            icon = Icons.Filled.FilterList,
            description = if (filterActive) "Filter, active" else "Filter",
            active = filterActive,
            onClick = onFilterClick,
        )
        HistoryActionButton(
            icon = Icons.Filled.CalendarMonth,
            description = selectedDate?.let { "Date filter, ${formatHistoryDate(it)}" } ?: "Choose date",
            active = selectedDate != null,
            onClick = onDateClick,
        )
        HistoryActionButton(
            icon = Icons.Filled.Casino,
            description = "Choose a random song",
            enabled = randomEnabled,
            onClick = onRandomClick,
        )
    }
}

@Composable
private fun HistoryActionButton(
    icon: ImageVector,
    description: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(50.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description)
        }
    }
}

@Composable
private fun FeaturedHistoryItem(
    entry: HistoryEntryUi,
    highlighted: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val color by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        label = "featured-history-highlight",
    )
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = entry.accessibilityLabel() },
        color = color,
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                model = entry.artwork,
                contentDescription = null,
                modifier = Modifier.size(112.dp),
                shape = RoundedCornerShape(18.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (entry.isPlayingNow) "Playing now" else entry.trailingInfo,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.album?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onMoreClick, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More options")
            }
        }
    }
}

@Composable
private fun HistorySongRow(
    entry: HistoryEntryUi,
    highlighted: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val color by animateColorAsState(
        targetValue = if (highlighted) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        label = "history-row-highlight",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .heightIn(min = 92.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = entry.accessibilityLabel() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            model = entry.artwork,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.artist,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            entry.album?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.width(88.dp),
        ) {
            Text(
                text = if (entry.isPlayingNow) "Playing now" else entry.trailingInfo,
                style = MaterialTheme.typography.labelMedium,
                color = if (entry.isPlayingNow) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onMoreClick, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More options")
            }
        }
    }
}

@Composable
private fun HistoryInlineState(
    isLoading: Boolean,
    isEmpty: Boolean,
    selectedDate: LocalDate?,
    errorMessage: String?,
    onRetry: () -> Unit,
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
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text("Loading listening history")
            }
            errorMessage != null -> {
                Text(errorMessage, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text("Retry") }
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
            isLoading -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun HistoryDateHeader(date: LocalDate) {
    Text(
        text = historyDateHeader(date),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 106.dp, end = 20.dp, top = 14.dp, bottom = 2.dp),
    )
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

internal fun featuredHistoryEntry(
    mode: ListeningHistoryMode,
    items: List<HistoryEntryUi>,
): HistoryEntryUi? = when (mode) {
    ListeningHistoryMode.RECENTLY_PLAYED -> items.firstOrNull(HistoryEntryUi::isPlayingNow) ?: items.firstOrNull()
    ListeningHistoryMode.MOST_PLAYED -> items.firstOrNull()
}

internal fun historyRenderedRows(
    mode: ListeningHistoryMode,
    state: ListeningHistoryUiState,
    featured: HistoryEntryUi?,
): List<HistoryRenderedRow> {
    val remaining = state.items.filterNot { it.stableKey == featured?.stableKey }
    val groupDates = mode == ListeningHistoryMode.RECENTLY_PLAYED &&
        state.selectedDate == null &&
        state.activeSort.field == com.tanos.inami.feature.library.browse.LibrarySortField.LAST_PLAYED
    if (!groupDates) return remaining.map(HistoryRenderedRow::Entry)

    val result = mutableListOf<HistoryRenderedRow>()
    var previousDate: LocalDate? = null
    remaining.forEach { entry ->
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
    featured: HistoryEntryUi?,
    rows: List<HistoryRenderedRow>,
): Map<String, Int> {
    var index = 2
    if (state.selectedDate != null) index++
    val result = mutableMapOf<String, Int>()
    featured?.let {
        result[it.stableKey] = index
        index++
    }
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
    HistoryEntryUi("event:3", 1, "Midnight City", "M83", "Hurry Up, We’re Dreaming", null, "21:42", playedAtMillis = 1_786_220_520_000),
    HistoryEntryUi("event:2", 2, "An Ocean Between the Waves with a very long title", "The War on Drugs", "Lost in the Dream", null, "21:17", playedAtMillis = 1_786_219_020_000),
    HistoryEntryUi("event:1", 1, "Midnight City", "M83", "Hurry Up, We’re Dreaming", null, "20:56", playedAtMillis = 1_786_217_760_000),
)

@Preview(name = "Recently played light", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun RecentlyPlayedHistoryPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        ListeningHistoryScreenPreview(
            ListeningHistoryUiState(items = previewEntries, isLoading = false),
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
                items = previewEntries.mapIndexed { index, item ->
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
