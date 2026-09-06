package com.tanos.inami.data

import android.content.IntentSender
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

interface RecyclingBinRepository {

    /** Outcome of a [deleteFromDevice] request. */
    sealed interface SystemDeleteOutcome {
        /**
         * The system requires user consent to delete [pendingIds] — launch [intentSender] and report
         * the result via [onDeleteConsent]. [remainingIds] are songs not covered by this consent
         * (API 29 issues one consent per item); delete them next once consent resolves.
         */
        data class RequiresConsent(
            val intentSender: IntentSender,
            val pendingIds: List<Long>,
            val remainingIds: List<Long>,
        ) : SystemDeleteOutcome

        data class Completed(val deletedIds: List<Long>, val failedIds: List<Long>) : SystemDeleteOutcome
    }

    /** Rows past retention that were purged silently vs. MediaStore rows still awaiting user consent. */
    data class ExpiredCleanupResult(val purgedCount: Int, val pendingMediaStoreCount: Int)

    fun observeRecycled(): Flow<List<Song>>
    suspend fun recycle(songIds: List<Long>): Boolean
    suspend fun restore(songIds: List<Long>)

    /** Remove rows from the database only — does not touch files on disk. */
    suspend fun purge(songIds: List<Long>)

    /** Delete the songs' actual files (MediaStore/SAF/file), asking the OS for consent where required. */
    suspend fun deleteFromDevice(songIds: List<Long>): SystemDeleteOutcome

    /** Report the result of a consent prompt returned by [deleteFromDevice]. */
    suspend fun onDeleteConsent(songIds: List<Long>, granted: Boolean)

    /** Background cleanup: silently deletes expired SAF/file songs; MediaStore songs need the bin screen. */
    suspend fun emptyExpired(retentionDays: Int): ExpiredCleanupResult

    fun scheduleCleanup()

    companion object {
        /** Notification action that deep-links to the Recycling bin screen. */
        const val ACTION_OPEN_RECYCLE_BIN = "com.tanos.inami.action.OPEN_RECYCLE_BIN"
    }
}
