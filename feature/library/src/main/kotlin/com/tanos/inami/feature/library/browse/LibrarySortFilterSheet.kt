package com.tanos.inami.feature.library.browse

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

enum class LibraryEntityType {
    TRACKS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySortFilterSheet(
    entityType: LibraryEntityType,
    current: LibrarySortFilterState,
    onApply: (LibrarySortFilterState) -> Unit,
    onDismiss: () -> Unit,
) {
    var staged by remember(current, entityType) { mutableStateOf(current.validFor(entityType)) }
    var showingFilters by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = !showingFilters,
                    onClick = { showingFilters = false },
                    label = { Text("Sort") },
                )
                FilterChip(
                    selected = showingFilters,
                    onClick = { showingFilters = true },
                    label = { Text("Filter") },
                )
            }

            AnimatedContent(
                targetState = showingFilters,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "library-sort-filter",
            ) { filters ->
                if (filters) {
                    FilterChoices(
                        choices = entityType.availableFilters(),
                        selected = staged.filters,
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
                    .padding(vertical = 16.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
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

@Composable
private fun SortChoices(
    choices: List<LibrarySortField>,
    state: LibrarySortFilterState,
    onStateChange: (LibrarySortFilterState) -> Unit,
) {
    Column {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(choices, key = LibrarySortField::name) { field ->
                ListItem(
                    headlineContent = { Text(field.label) },
                    leadingContent = {
                        RadioButton(
                            selected = state.field == field,
                            onClick = { onStateChange(state.copy(field = field)) },
                        )
                    },
                )
            }
        }
        if (state.field != LibrarySortField.SHUFFLED) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.direction == LibrarySortDirection.ASCENDING,
                    onClick = {
                        onStateChange(state.copy(direction = LibrarySortDirection.ASCENDING))
                    },
                    label = { Text("Ascending") },
                )
                FilterChip(
                    selected = state.direction == LibrarySortDirection.DESCENDING,
                    onClick = {
                        onStateChange(state.copy(direction = LibrarySortDirection.DESCENDING))
                    },
                    label = { Text("Descending") },
                )
            }
        }
    }
}

@Composable
private fun FilterChoices(
    choices: List<LibraryFilterOption>,
    selected: Set<LibraryFilterOption>,
    onToggle: (LibraryFilterOption) -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        choices.forEach { option ->
            FilterChip(
                selected = option in selected,
                onClick = { onToggle(option) },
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
}

private fun LibraryEntityType.availableFilters(): List<LibraryFilterOption> = when (this) {
    LibraryEntityType.TRACKS -> LibraryFilterOption.entries
    LibraryEntityType.ALBUMS,
    LibraryEntityType.PLAYLISTS,
    -> listOf(LibraryFilterOption.LIKED)
    LibraryEntityType.ARTISTS -> emptyList()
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
