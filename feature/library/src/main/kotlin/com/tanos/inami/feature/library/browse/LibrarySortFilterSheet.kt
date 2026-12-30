package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiChoiceRow
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.HabitDataReadiness
import com.tanos.inami.model.ReleaseYears
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.theme.cardShapes
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class LibraryEntityType {
    TRACKS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    RECENT_HISTORY,
    MOST_HISTORY,
}

enum class LibrarySortFilterSection {
    SORT,
    FILTER,
}

@Composable
fun LibrarySortFilterSheet(
    entityType: LibraryEntityType,
    current: LibrarySortFilterState,
    onApply: (LibrarySortFilterState) -> Unit,
    onDismiss: () -> Unit,
    initialSection: LibrarySortFilterSection = LibrarySortFilterSection.SORT,
    skipAwareRanking: Boolean = false,
    habitReadiness: HabitDataReadiness? = null,
    onFixHabitData: (() -> Unit)? = null,
    /** Songs or albums per release year, for the entities that can be filtered by it. */
    years: Map<Int, Int>? = null,
) {
    val haptics = LocalHapticController.current
    // The sheet is the only place that changes this while it is open, so its own last word wins over a late echo.
    var edited by remember(entityType) { mutableStateOf<LibrarySortFilterState?>(null) }
    val state = edited ?: remember(current, entityType, skipAwareRanking) { current.validFor(entityType, skipAwareRanking) }
    val change: (LibrarySortFilterState) -> Unit = {
        edited = it
        onApply(it)
    }
    val filterChoices = remember(entityType) { entityType.availableFilters() }
    var section by rememberSaveable(initialSection) {
        mutableStateOf(if (filterChoices.isEmpty()) LibrarySortFilterSection.SORT else initialSection)
    }
    val close = {
        haptics.sectionClose()
        onDismiss()
    }
    LaunchedEffect(Unit) { haptics.sectionOpen() }

    InamiSheet(
        title = if (section == LibrarySortFilterSection.SORT) "Sort ${entityType.noun}" else "Filter ${entityType.noun}",
        onDismiss = close,
    ) {
        if (filterChoices.isNotEmpty()) {
            InamiConnectedChoiceGroup(
                options = LibrarySortFilterSection.entries,
                selected = section,
                onSelect = { section = it },
                label = { if (it == LibrarySortFilterSection.SORT) "Sort" else "Filter" },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
        AnimatedContent(
            targetState = section,
            transitionSpec = InamiMotion.current.crossfade(),
            contentAlignment = Alignment.TopStart,
            label = "library-sort-filter-content",
            modifier = Modifier.fillMaxWidth(),
        ) { shown ->
            if (shown == LibrarySortFilterSection.FILTER) {
                FilterChoices(
                    choices = filterChoices,
                    selected = state.filters,
                    mode = state.filterMode,
                    onModeChange = { change(state.copy(filterMode = it)) },
                    onToggle = { option -> change(state.copy(filters = state.filters.toggle(option))) },
                    years = years?.takeIf { entityType.filtersByYear },
                    releaseYears = state.releaseYears,
                    onReleaseYearsChange = { change(state.copy(releaseYears = it)) },
                )
            } else {
                SortChoices(
                    choices = entityType.availableSortFields(skipAwareRanking),
                    state = state,
                    onStateChange = change,
                    showAutoPlaylistPin = entityType == LibraryEntityType.PLAYLISTS,
                    habitDataMissing = habitReadiness?.isEnough == false,
                    onFixHabitData = onFixHabitData?.let { fix ->
                        {
                            close()
                            fix()
                        }
                    },
                )
            }
        }
    }
}

private val LibraryEntityType.noun: String
    get() = when (this) {
        LibraryEntityType.TRACKS -> "songs"
        LibraryEntityType.ALBUMS -> "albums"
        LibraryEntityType.ARTISTS -> "artists"
        LibraryEntityType.PLAYLISTS -> "playlists"
        LibraryEntityType.RECENT_HISTORY, LibraryEntityType.MOST_HISTORY -> "history"
    }

@Composable
private fun SortChoices(
    choices: List<LibrarySortField>,
    state: LibrarySortFilterState,
    onStateChange: (LibrarySortFilterState) -> Unit,
    habitDataMissing: Boolean,
    onFixHabitData: (() -> Unit)?,
    showAutoPlaylistPin: Boolean,
) {
    val haptics = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Tap the picked one again to turn the order around. Changes show right away.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            choices.forEachIndexed { index, field ->
                val selected = state.field == field
                val unavailable = field == LibrarySortField.USUALLY_PLAYED_NOW && habitDataMissing
                InamiChoiceRow(
                    index = index,
                    count = choices.size,
                    title = field.label,
                    detail = (if (selected) state.directionLabel() else null) ?: sortFieldHint(field, unavailable),
                    selected = selected,
                    enabled = !unavailable,
                    onClick = {
                        haptics.quickClick()
                        onStateChange(state.picked(field))
                    },
                ) {
                    when {
                        unavailable && onFixHabitData != null ->
                            TextButton(onClick = onFixHabitData, shapes = ButtonDefaults.shapes()) { Text("How to fix") }
                        selected && field.hasDirection -> SortArrow(state.direction)
                        selected -> Icon(Icons.Rounded.Check, contentDescription = null)
                    }
                }
            }
        }
        if (showAutoPlaylistPin) {
            SegmentedListItem(
                index = 0,
                count = 1,
                onClick = {
                    haptics.toggleSwitch()
                    onStateChange(state.copy(pinAutoPlaylists = !state.pinAutoPlaylists))
                },
                containerColor = colors.surfaceContainerHigh,
                modifier = Modifier.semantics {
                    role = Role.Switch
                    toggleableState = ToggleableState(state.pinAutoPlaylists)
                },
            ) {
                InamiRowIcon(Icons.Rounded.AutoAwesome)
                InamiRowText("Keep auto playlists on top", detail = null)
                InamiSwitch(checked = state.pinAutoPlaylists, onCheckedChange = null)
            }
        }
    }
}

/** Turns over when the order does. */
@Composable
private fun SortArrow(direction: LibrarySortDirection) {
    val turn by animateFloatAsState(
        if (direction == LibrarySortDirection.ASCENDING) 0f else 180f,
        InamiMotion.current.spatial(),
        label = "sortArrow",
    )
    Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.graphicsLayer { rotationZ = turn })
}

/** Nobody picks these to see the oldest or the smallest first. */
private val LargestFirstFields = setOf(
    LibrarySortField.LAST_PLAYED,
    LibrarySortField.YEAR,
    LibrarySortField.DATE_ADDED,
    LibrarySortField.MOST_PLAYED,
    LibrarySortField.SKIP_RATE,
    LibrarySortField.FILE_SIZE,
)

internal fun LibrarySortFilterState.withField(field: LibrarySortField): LibrarySortFilterState = when {
    this.field == field -> this
    field in LargestFirstFields -> copy(field = field, direction = LibrarySortDirection.DESCENDING)
    else -> copy(field = field, direction = LibrarySortDirection.ASCENDING)
}

/** A tap on a sort: a new one starts in its usual order, the picked one turns around. */
internal fun LibrarySortFilterState.picked(field: LibrarySortField): LibrarySortFilterState = when {
    this.field != field -> withField(field)
    !field.hasDirection -> this
    direction == LibrarySortDirection.ASCENDING -> copy(direction = LibrarySortDirection.DESCENDING)
    else -> copy(direction = LibrarySortDirection.ASCENDING)
}

internal fun LibrarySortFilterState.directionLabel(): String? {
    val (ascending, descending) = when (field) {
        LibrarySortField.TITLE, LibrarySortField.ARTIST, LibrarySortField.ALBUM -> "A to Z" to "Z to A"
        LibrarySortField.DATE_ADDED, LibrarySortField.YEAR -> "Oldest first" to "Newest first"
        LibrarySortField.LAST_PLAYED -> "Longest ago first" to "Latest first"
        LibrarySortField.MOST_PLAYED -> "Fewest plays first" to "Most plays first"
        LibrarySortField.DURATION -> "Shortest first" to "Longest first"
        LibrarySortField.TRACK_NUMBER -> "First to last" to "Last to first"
        LibrarySortField.FILE_SIZE -> "Smallest first" to "Largest first"
        LibrarySortField.SKIP_RATE -> "Least skipped first" to "Most skipped first"
        LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> return null
    }
    return if (direction == LibrarySortDirection.ASCENDING) ascending else descending
}

@Composable
private fun sortFieldHint(field: LibrarySortField, unavailable: Boolean): String? = when (field) {
    LibrarySortField.USUALLY_PLAYED_NOW -> if (unavailable) {
        "Not enough data"
    } else {
        val time = remember {
            LocalTime.now().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        }
        "What you usually play around $time"
    }
    LibrarySortField.SKIP_RATE -> "How often you skip a song in its first 30 seconds"
    else -> null
}

@Composable
private fun FilterChoices(
    choices: List<LibraryFilterOption>,
    selected: Set<LibraryFilterOption>,
    mode: LibraryFilterMode,
    onModeChange: (LibraryFilterMode) -> Unit,
    onToggle: (LibraryFilterOption) -> Unit,
    years: Map<Int, Int>?,
    releaseYears: ReleaseYears,
    onReleaseYearsChange: (ReleaseYears) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { option ->
                ChoiceChip(option.label, selected = option in selected) { onToggle(option) }
            }
        }
        if (choices.size >= 2) {
            Text(
                text = "Match filters",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            )
            InamiConnectedChoiceGroup(
                options = LibraryFilterMode.entries,
                selected = mode,
                onSelect = { option ->
                    onModeChange(option)
                },
                label = { if (it == LibraryFilterMode.AND) "All of them" else "Any of them" },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!years.isNullOrEmpty()) ReleaseYearChoices(years, releaseYears, onReleaseYearsChange)
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val haptics = LocalHapticController.current
    FilterChip(
        shape = cardShapes.extraLargeIncreased,
        selected = selected,
        onClick = {
            haptics.toggleSwitch()
            onClick()
        },
        label = { Text(label) },
        leadingIcon = if (selected) {
            {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}

/** Decades that hold something, newest first. A chosen decade opens its single years underneath. */
@Composable
private fun ReleaseYearChoices(years: Map<Int, Int>, chosen: ReleaseYears, onChange: (ReleaseYears) -> Unit) {
    val motion = InamiMotion.current
    val decades = remember(years, chosen.decades) {
        val counts = years.entries.groupBy({ ReleaseYears.decadeOf(it.key) }, { it.value }).mapValues { it.value.sum() }
        // A decade that emptied since it was chosen stays, so it can be taken off again.
        (counts.keys + chosen.decades).sortedDescending().map { it to (counts[it] ?: 0) }
    }
    Column(Modifier.padding(top = 20.dp)) {
        Text("Released", style = MaterialTheme.typography.titleMediumEmphasized)
        if (decades.all { it.first == ReleaseYears.UNKNOWN }) {
            Text(
                "Nothing here has a year yet. Enrich your songs or edit their tags to add one.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (chosen.isEmpty) return@Column
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            decades.forEach { (decade, count) ->
                ChoiceChip(
                    label = "${if (decade == ReleaseYears.UNKNOWN) "No year" else "${decade}s"} · ${"%,d".format(count)}",
                    selected = decade in chosen.decades,
                ) { onChange(chosen.toggleDecade(decade)) }
            }
        }
        decades.forEach { (decade, _) ->
            if (decade == ReleaseYears.UNKNOWN) return@forEach
            key(decade) {
                AnimatedVisibility(
                    visible = decade in chosen.decades,
                    enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                    exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
                ) {
                    val inDecade = remember(years, decade, chosen.years) {
                        (years.keys + chosen.years).filter { ReleaseYears.decadeOf(it) == decade }.distinct().sorted()
                    }
                    Column(Modifier.padding(top = 8.dp)) {
                        Text(
                            if (inDecade.none { it in chosen.years }) "${decade}s, every year" else "${decade}s, only",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            inDecade.forEach { year ->
                                ChoiceChip(year.toString(), selected = year in chosen.years) { onChange(chosen.toggleYear(year)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal val LibraryEntityType.filtersByYear: Boolean
    get() = this == LibraryEntityType.TRACKS || this == LibraryEntityType.ALBUMS

internal fun LibraryEntityType.availableSortFields(skipAwareRanking: Boolean): List<LibrarySortField> = when (this) {
    LibraryEntityType.TRACKS -> listOfNotNull(
        LibrarySortField.TITLE,
        LibrarySortField.ARTIST,
        LibrarySortField.ALBUM,
        LibrarySortField.DATE_ADDED,
        LibrarySortField.USUALLY_PLAYED_NOW,
        LibrarySortField.LAST_PLAYED,
        LibrarySortField.MOST_PLAYED,
        LibrarySortField.SKIP_RATE.takeIf { skipAwareRanking },
        LibrarySortField.YEAR,
        LibrarySortField.DURATION,
        LibrarySortField.TRACK_NUMBER,
        LibrarySortField.FILE_SIZE,
        LibrarySortField.SHUFFLED,
    )
    LibraryEntityType.ALBUMS -> listOf(
        LibrarySortField.TITLE,
        LibrarySortField.ARTIST,
        LibrarySortField.DATE_ADDED,
        LibrarySortField.YEAR,
        LibrarySortField.USUALLY_PLAYED_NOW,
        LibrarySortField.SHUFFLED,
    )
    LibraryEntityType.ARTISTS -> listOf(
        LibrarySortField.TITLE,
        LibrarySortField.USUALLY_PLAYED_NOW,
        LibrarySortField.SHUFFLED,
    )
    LibraryEntityType.PLAYLISTS -> listOf(
        LibrarySortField.TITLE,
        LibrarySortField.LAST_PLAYED,
        LibrarySortField.DATE_ADDED,
        LibrarySortField.USUALLY_PLAYED_NOW,
        LibrarySortField.SHUFFLED,
    )
    LibraryEntityType.RECENT_HISTORY -> listOf(
        LibrarySortField.LAST_PLAYED,
        LibrarySortField.TITLE,
        LibrarySortField.ARTIST,
        LibrarySortField.ALBUM,
    )
    LibraryEntityType.MOST_HISTORY -> listOf(
        LibrarySortField.MOST_PLAYED,
        LibrarySortField.LAST_PLAYED,
        LibrarySortField.TITLE,
        LibrarySortField.ARTIST,
        LibrarySortField.ALBUM,
    )
}

internal fun LibraryEntityType.availableFilters(): List<LibraryFilterOption> = when (this) {
    LibraryEntityType.TRACKS -> listOf(
        LibraryFilterOption.LIKED,
        LibraryFilterOption.DOWNLOADED,
        LibraryFilterOption.NEVER_PLAYED,
        LibraryFilterOption.ADDED_TODAY,
        LibraryFilterOption.ADDED_THIS_WEEK,
        LibraryFilterOption.DUPLICATES,
    )
    LibraryEntityType.ALBUMS,
    LibraryEntityType.PLAYLISTS,
    -> listOf(LibraryFilterOption.LIKED)
    LibraryEntityType.RECENT_HISTORY -> listOf(
        LibraryFilterOption.LIKED,
        LibraryFilterOption.PLAYED_THIS_WEEK,
        LibraryFilterOption.ON_REPEAT,
        LibraryFilterOption.LATE_NIGHT,
    )
    LibraryEntityType.MOST_HISTORY -> listOf(
        LibraryFilterOption.LIKED,
        LibraryFilterOption.PLAYED_THIS_WEEK,
        LibraryFilterOption.TEN_PLUS_PLAYS,
        LibraryFilterOption.OVER_A_MONTH_AGO,
    )
    LibraryEntityType.ARTISTS -> emptyList()
}

internal fun LibrarySortFilterState.validFor(
    entityType: LibraryEntityType,
    skipAwareRanking: Boolean,
): LibrarySortFilterState {
    val fields = entityType.availableSortFields(skipAwareRanking)
    val filters = entityType.availableFilters().toSet()
    return copy(
        field = field.takeIf(fields::contains) ?: fields.first(),
        filters = this.filters.intersect(filters),
        releaseYears = if (entityType.filtersByYear) releaseYears else ReleaseYears(),
    )
}

private fun Set<LibraryFilterOption>.toggle(option: LibraryFilterOption): Set<LibraryFilterOption> =
    if (option in this) this - option else this + option
