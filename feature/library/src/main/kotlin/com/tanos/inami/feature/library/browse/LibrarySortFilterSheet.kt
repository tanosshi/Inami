package com.tanos.inami.feature.library.browse

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController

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
) {
    val haptics = LocalHapticController.current
    var staged by remember(current, entityType) { mutableStateOf(current.validFor(entityType)) }
    var showingFilters by remember(initialSection) {
        mutableStateOf(initialSection == LibrarySortFilterSection.FILTER)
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
                        fadeIn(tween(durationMillis = 180)) togetherWith
                            fadeOut(tween(durationMillis = 140))
                    },
                    label = "library-sort-filter-title",
                    modifier = Modifier.weight(1f),
                ) { filters ->
                    Text(
                        text = if (filters) "Filters" else "Sort",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                TextButton(
                    onClick = {
                        haptics.toggleSwitch()
                        showingFilters = !showingFilters
                    },
                ) {
                    AnimatedContent(
                        targetState = showingFilters,
                        transitionSpec = {
                            fadeIn(tween(durationMillis = 180)) togetherWith
                                fadeOut(tween(durationMillis = 140))
                        },
                        label = "library-sort-filter-switch",
                    ) { filters ->
                        Text(if (filters) "Show sorting" else "Show filters")
                    }
                }
            }

            AnimatedContent(
                targetState = showingFilters,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                contentAlignment = Alignment.TopStart,
                label = "library-sort-filter-content",
                modifier = Modifier.fillMaxWidth(),
            ) { filters ->
                if (filters) {
                    FilterChoices(
                        choices = entityType.availableFilters(),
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
                        choices = entityType.availableSortFields(),
                        state = staged,
                        onStateChange = { staged = it },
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
) {
    val haptics = LocalHapticController.current
    var showingMore by remember(choices, state.field) {
        mutableStateOf(state.field !in sortChoicesPage(choices, showingMore = false))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = showingMore,
            transitionSpec = {
                fadeIn(tween(durationMillis = 180)) togetherWith
                    fadeOut(tween(durationMillis = 140))
            },
            label = "library-sort-page",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
        ) { more ->
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(sortChoicesPage(choices, more), key = LibrarySortField::name) { field ->
                    val selected = state.field == field
                    ListItem(
                        headlineContent = { Text(field.label) },
                        leadingContent = {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = {
                                    haptics.quickClick()
                                    onStateChange(state.copy(field = field))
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
            ) {
                AnimatedContent(
                    targetState = showingMore,
                    transitionSpec = {
                        fadeIn(tween(durationMillis = 180)) togetherWith
                            fadeOut(tween(durationMillis = 140))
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

        if (state.field != LibrarySortField.SHUFFLED) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                LibrarySortDirection.entries.forEachIndexed { index, direction ->
                    SegmentedButton(
                        selected = state.direction == direction,
                        onClick = {
                            haptics.toggleSwitch()
                            onStateChange(state.copy(direction = direction))
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = LibrarySortDirection.entries.size,
                        ),
                        modifier = Modifier.weight(1f),
                        label = {
                            Text(
                                when (direction) {
                                    LibrarySortDirection.ASCENDING -> "Ascending"
                                    LibrarySortDirection.DESCENDING -> "Descending"
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

private const val PrimarySortChoiceCount = 5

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
        if (choices.isEmpty()) {
            Text(
                text = "No filters available for this view",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
            return@Column
        }
        Text(
            text = "Match filters",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            LibraryFilterMode.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = mode == option,
                    onClick = {
                        haptics.toggleSwitch()
                        onModeChange(option)
                    },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = LibraryFilterMode.entries.size,
                    ),
                    modifier = Modifier.weight(1f),
                    label = { Text(option.name) },
                )
            }
        }
        choices.forEach { option ->
            FilterChip(
                shape = RoundedCornerShape(32.dp),
                selected = option in selected,
                onClick = {
                    haptics.toggleSwitch()
                    onToggle(option)
                },
                label = { Text(option.label) },
            )
        }
    }
}

private fun LibraryEntityType.availableSortFields(): List<LibrarySortField> = when (this) {
    LibraryEntityType.TRACKS -> LibrarySortField.entries
    LibraryEntityType.ALBUMS -> listOf(
        LibrarySortField.TITLE,
        LibrarySortField.ARTIST,
        LibrarySortField.DATE_ADDED,
        LibrarySortField.YEAR,
        LibrarySortField.SHUFFLED,
    )
    LibraryEntityType.ARTISTS -> listOf(
        LibrarySortField.TITLE,
        LibrarySortField.SHUFFLED,
    )
    LibraryEntityType.PLAYLISTS -> listOf(
        LibrarySortField.TITLE,
        LibrarySortField.DATE_ADDED,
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

private fun LibraryEntityType.availableFilters(): List<LibraryFilterOption> = when (this) {
    LibraryEntityType.TRACKS -> LibraryFilterOption.entries
    LibraryEntityType.ALBUMS,
    LibraryEntityType.PLAYLISTS,
    -> listOf(LibraryFilterOption.LIKED)
    LibraryEntityType.ARTISTS,
    LibraryEntityType.RECENT_HISTORY,
    LibraryEntityType.MOST_HISTORY,
    -> emptyList()
}

private fun LibrarySortFilterState.validFor(entityType: LibraryEntityType): LibrarySortFilterState {
    val fields = entityType.availableSortFields()
    val filters = entityType.availableFilters().toSet()
    return copy(
        field = field.takeIf(fields::contains) ?: fields.first(),
        filters = this.filters.intersect(filters),
    )
}

private fun Set<LibraryFilterOption>.toggle(option: LibraryFilterOption): Set<LibraryFilterOption> =
    if (option in this) this - option else this + option
