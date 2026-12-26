package com.tanos.inami.feature.library.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.HabitDataReadiness
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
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

@OptIn(ExperimentalMaterial3Api::class)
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
) {
    val motion = InamiMotion.current
    val haptics = LocalHapticController.current
    var staged by remember(current, entityType, skipAwareRanking) {
        mutableStateOf(current.validFor(entityType, skipAwareRanking))
    }
    val filterChoices = remember(entityType) { entityType.availableFilters() }
    var showingFilters by remember(initialSection, filterChoices) {
        mutableStateOf(initialSection == LibrarySortFilterSection.FILTER && filterChoices.isNotEmpty())
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(Unit) { haptics.sectionOpen() }

    ModalBottomSheet(
        onDismissRequest = {
            haptics.sectionClose()
            onDismiss()
        },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    targetState = showingFilters,
                    transitionSpec = {
                        fadeIn(motion.effects()) togetherWith
                            fadeOut(motion.fastEffects())
                    },
                    label = "library-sort-filter-title",
                    modifier = Modifier.weight(1f),
                ) { filters ->
                    Text(
                        text = if (filters) "Filters" else "Sort",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                if (filterChoices.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            haptics.toggleSwitch()
                            showingFilters = !showingFilters
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        AnimatedContent(
                            targetState = showingFilters,
                            transitionSpec = {
                                fadeIn(motion.effects()) togetherWith
                                    fadeOut(motion.fastEffects())
                            },
                            label = "library-sort-filter-switch",
                        ) { filters ->
                            Text(if (filters) "Show sorting" else "Show filters")
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = showingFilters,
                transitionSpec = InamiMotion.current.crossfade(),
                contentAlignment = Alignment.TopStart,
                label = "library-sort-filter-content",
                modifier = Modifier.fillMaxWidth(),
            ) { filters ->
                if (filters) {
                    FilterChoices(
                        choices = filterChoices,
                        selected = staged.filters,
                        mode = staged.filterMode,
                        onModeChange = { staged = staged.copy(filterMode = it) },
                        onToggle = { option ->
                            staged = staged.copy(
                                filters = staged.filters.toggle(option),
                            )
                        },
                    )
                } else {
                    SortChoices(
                        choices = entityType.availableSortFields(skipAwareRanking),
                        state = staged,
                        onStateChange = { staged = it },
                        showAutoPlaylistPin = entityType == LibraryEntityType.PLAYLISTS,
                        habitDataMissing = habitReadiness?.isEnough == false,
                        onFixHabitData = onFixHabitData?.let { fix ->
                            {
                                haptics.sectionClose()
                                onDismiss()
                                fix()
                            }
                        },
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
            ) {
                TextButton(
                    onClick = {
                        haptics.sectionClose()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        haptics.quickClick()
                        onApply(staged)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("OK")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortChoices(
    choices: List<LibrarySortField>,
    state: LibrarySortFilterState,
    onStateChange: (LibrarySortFilterState) -> Unit,
    habitDataMissing: Boolean,
    onFixHabitData: (() -> Unit)?,
    showAutoPlaylistPin: Boolean = false,
) {
    val motion = InamiMotion.current
    val haptics = LocalHapticController.current
    var showingMore by remember(choices, state.field) {
        mutableStateOf(state.field !in sortChoicesPage(choices, showingMore = false))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = showingMore,
            transitionSpec = {
                fadeIn(motion.effects()) togetherWith
                    fadeOut(motion.fastEffects())
            },
            label = "library-sort-page",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
        ) { more ->
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(sortChoicesPage(choices, more), key = LibrarySortField::name) { field ->
                    val selected = state.field == field
                    val unavailable = field == LibrarySortField.USUALLY_PLAYED_NOW && habitDataMissing
                    val disabledColor = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha)
                    ListItem(
                        headlineContent = { Text(field.label) },
                        supportingContent = sortFieldHint(field, unavailable)?.let { hint ->
                            @Composable {
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (unavailable) disabledColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        leadingContent = {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                enabled = !unavailable,
                            )
                        },
                        trailingContent = if (unavailable && onFixHabitData != null) {
                            {
                                TextButton(onClick = onFixHabitData, shapes = ButtonDefaults.shapes()) {
                                    Text("How to fix")
                                }
                            }
                        } else {
                            null
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = Color.Transparent,
                            headlineColor = if (unavailable) disabledColor else MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selected,
                                enabled = !unavailable,
                                role = Role.RadioButton,
                                onClick = {
                                    haptics.quickClick()
                                    onStateChange(state.withField(field))
                                },
                            ),
                    )
                }
            }
        }

        if (choices.size > PrimarySortChoiceCount) {
            TextButton(
                onClick = {
                    if (showingMore) haptics.sectionClose() else haptics.sectionOpen()
                    showingMore = !showingMore
                },
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                AnimatedContent(
                    targetState = showingMore,
                    transitionSpec = {
                        fadeIn(motion.effects()) togetherWith
                            fadeOut(motion.fastEffects())
                    },
                    label = "library-sort-more",
                ) { more ->
                    Icon(
                        imageVector = if (more) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.MoreHoriz,
                        contentDescription = if (more) {
                            "Show primary sorting options"
                        } else {
                            "Show more sorting options"
                        },
                    )
                }
            }
        }

        if (showAutoPlaylistPin) {
            ListItem(
                headlineContent = { Text("Keep auto playlists on top") },
                leadingContent = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                trailingContent = { InamiSwitch(checked = state.pinAutoPlaylists, onCheckedChange = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShapes.large)
                    .toggleable(
                        value = state.pinAutoPlaylists,
                        role = Role.Switch,
                        onValueChange = { pinned ->
                            haptics.toggleSwitch()
                            onStateChange(state.copy(pinAutoPlaylists = pinned))
                        },
                    ),
            )
        }

        if (state.field.hasDirection) {
            InamiConnectedChoiceGroup(
                options = LibrarySortDirection.entries,
                selected = state.direction,
                onSelect = { direction ->
                    onStateChange(state.copy(direction = direction))
                },
                label = { direction ->
                    val byTime = state.field == LibrarySortField.LAST_PLAYED
                    when (direction) {
                        LibrarySortDirection.ASCENDING -> if (byTime) "Oldest first" else "Ascending"
                        LibrarySortDirection.DESCENDING -> if (byTime) "Latest first" else "Descending"
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}

/** The song played longest ago is never what this sort is picked for. */
internal fun LibrarySortFilterState.withField(field: LibrarySortField): LibrarySortFilterState =
    if (field == LibrarySortField.LAST_PLAYED && this.field != field) {
        copy(field = field, direction = LibrarySortDirection.DESCENDING)
    } else {
        copy(field = field)
    }

private const val PrimarySortChoiceCount = 5
private const val DisabledContentAlpha = 0.38f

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

internal fun sortChoicesPage(
    choices: List<LibrarySortField>,
    showingMore: Boolean,
): List<LibrarySortField> = when {
    choices.size <= PrimarySortChoiceCount -> choices
    showingMore -> choices.drop(PrimarySortChoiceCount)
    else -> choices.take(PrimarySortChoiceCount)
}

@Composable
private fun FilterChoices(
    choices: List<LibraryFilterOption>,
    selected: Set<LibraryFilterOption>,
    mode: LibraryFilterMode,
    onModeChange: (LibraryFilterMode) -> Unit,
    onToggle: (LibraryFilterOption) -> Unit,
) {
    val haptics = LocalHapticController.current
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { option ->
                val isSelected = option in selected
                FilterChip(
                    shape = cardShapes.extraLargeIncreased,
                    selected = isSelected,
                    onClick = {
                        haptics.toggleSwitch()
                        onToggle(option)
                    },
                    label = { Text(option.label) },
                    leadingIcon = if (isSelected) {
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
        }
        if (choices.size < 2) return@Column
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
            label = { it.name },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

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
    )
}

private fun Set<LibraryFilterOption>.toggle(option: LibraryFilterOption): Set<LibraryFilterOption> =
    if (option in this) this - option else this + option
