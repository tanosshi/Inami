package com.tanos.inami.feature.library.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@Stable
class TrackSelectionController {
    var selectedIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    var availableIds by mutableStateOf<List<Long>>(emptyList())
        private set

    val isActive: Boolean
        get() = selectedIds.isNotEmpty()

    val allSelected: Boolean
        get() = availableIds.isNotEmpty() && selectedIds.size == availableIds.size

    fun syncAvailable(ids: List<Long>) {
        availableIds = ids
        selectedIds = selectedIds.intersect(ids.toSet())
    }

    fun select(id: Long) {
        selectedIds = selectedIds + id
    }

    fun toggle(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun selectAll() {
        if (availableIds.isNotEmpty()) selectedIds = selectedIds + availableIds
    }

    fun clear() {
        selectedIds = emptySet()
    }
}

@Composable
fun rememberTrackSelectionController(): TrackSelectionController = remember { TrackSelectionController() }
