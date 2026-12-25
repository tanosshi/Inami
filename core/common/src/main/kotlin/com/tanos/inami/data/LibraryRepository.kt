package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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

    fun observeCleanup(): Flow<LibraryCleanup> = flowOf(LibraryCleanup())

    /** Playlist songs whose file is gone, by title. */
    fun observeMissingSongs(limit: Int): Flow<List<MissingSong>> = flowOf(emptyList())

    /** Takes every song without a file out of its playlists; returns how many songs that were. */
    suspend fun removeMissingFromPlaylists(): Int = 0

    /** Added folders Inami can't open now: the card was taken out, or the access was withdrawn. Checked again after a scan. */
    fun observeUnreadableFolders(): Flow<Set<String>> = flowOf(emptySet())

    suspend fun debugCorruptHalfLibrary(): Int

    suspend fun debugClearLibrary()

    fun schedulePeriodicScan()

    fun cancelPeriodicScan()

    fun observePeriodicScanScheduled(): Flow<Boolean>
}

/** What can be tidied: copies kept out of sight, playlist songs without a file, and the recycling bin. */
data class LibraryCleanup(
    val duplicates: Int = 0,
    val duplicateBytes: Long = 0,
    val missing: Int = 0,
    val recycled: Int = 0,
    val recycledBytes: Long = 0,
)

data class MissingSong(val song: Song, val playlists: String)

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val scanned: Int, val total: Int) : ScanState
    data class Done(val added: Int, val updated: Int, val removed: Int) : ScanState
    data class Error(val message: String) : ScanState
}
