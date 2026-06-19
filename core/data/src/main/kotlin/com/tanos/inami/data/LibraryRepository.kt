package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun observeScanState(): Flow<ScanState>

    /** Persist a SAF tree the user picked via `ACTION_OPEN_DOCUMENT_TREE` (writable for tags). */
    suspend fun addSafTree(treeUri: String)

    suspend fun removeSafTree(treeUri: String)

    fun observeSafTrees(): Flow<List<String>>

    suspend fun addIgnoredSafTree(treeUri: String)

    suspend fun removeIgnoredSafTree(treeUri: String)

    fun observeIgnoredSafTrees(): Flow<List<String>>

    suspend fun rescan(source: ScanSource? = null): InamiResult<Unit>

    suspend fun refreshOnLaunch(): InamiResult<Unit>

    suspend fun debugCorruptHalfLibrary(): Int

    suspend fun debugClearLibrary()

    fun schedulePeriodicScan()

    suspend fun songsNeedingEnrichment(limit: Int = 200): List<Song>
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val scanned: Int, val total: Int) : ScanState
    data class Done(val added: Int, val updated: Int, val removed: Int) : ScanState
    data class Error(val message: String) : ScanState
}
