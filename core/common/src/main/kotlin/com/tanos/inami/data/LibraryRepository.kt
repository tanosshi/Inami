package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun observeScanState(): Flow<ScanState>

    suspend fun addSafTree(treeUri: String)

    /** Adds files Inami just saved into [treeUri] without a scan, so they are in the library when this returns. */
    suspend fun addDownloadedFiles(treeUri: String, fileUris: Collection<String>)

    suspend fun hasFile(fileUri: String): Boolean

    suspend fun removeSafTree(treeUri: String)

    fun observeSafTrees(): Flow<List<String>>

    suspend fun addIgnoredSafTree(treeUri: String)

    suspend fun removeIgnoredSafTree(treeUri: String)

    fun observeIgnoredSafTrees(): Flow<List<String>>

    suspend fun rescan(source: ScanSource? = null): InamiResult<Unit>

    suspend fun refreshOnLaunch(): InamiResult<Unit>

    /**
     * Report the current audio-library permission state. On a granted→denied flip, MediaStore-sourced
     * songs are hidden; on denied→granted they are unhidden and (if enabled) a rescan starts.
     */
    suspend fun onAudioPermissionState(granted: Boolean)

    fun startWatchingForChanges()

    /** Runs the duplicate-hiding pass immediately; returns the number of songs hidden. */
    suspend fun removeDuplicatesNow(): Int

    /** Un-hides all duplicate-hidden songs (used when the setting is turned off). */
    suspend fun unhideDuplicates()

    fun observeHiddenDuplicateCount(): kotlinx.coroutines.flow.Flow<Int> = kotlinx.coroutines.flow.flowOf(0)

    suspend fun debugCorruptHalfLibrary(): Int

    suspend fun debugClearLibrary()

    fun schedulePeriodicScan()

    fun cancelPeriodicScan()

    fun observePeriodicScanScheduled(): Flow<Boolean>

    suspend fun songsNeedingEnrichment(limit: Int = 200): List<Song>
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val scanned: Int, val total: Int) : ScanState
    data class Done(val added: Int, val updated: Int, val removed: Int) : ScanState
    data class Error(val message: String) : ScanState
}
