package com.tanos.inami.data

import com.tanos.inami.platform.PathRef
import kotlinx.coroutines.flow.StateFlow

enum class LibraryScanPhase {
    IDLE,
    SCANNING,
    COMPLETE,
    ERROR,
}

data class LibraryManagementState(
    val roots: List<PathRef> = emptyList(),
    val phase: LibraryScanPhase = LibraryScanPhase.IDLE,
    val discoveredFileCount: Int = 0,
    val indexedFileCount: Int = 0,
    val message: String? = null,
)

interface LibraryManager {
    val state: StateFlow<LibraryManagementState>

    suspend fun chooseAndAddRoot(): Boolean
    suspend fun removeRoot(root: PathRef)
    suspend fun scan()
}
