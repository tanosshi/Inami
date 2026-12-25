package com.tanos.inami.data

import kotlinx.coroutines.flow.StateFlow

interface LastFmHistoryRepository {
    val importState: StateFlow<LastFmHistoryImportState>

    suspend fun getSummary(username: String): LastFmHistorySummary?
    suspend fun prepareFullImport(username: String): LastFmImportEstimate
    suspend fun startFullImport(username: String, networkPolicy: LastFmImportNetworkPolicy)
    suspend fun startIncrementalSync(username: String, networkPolicy: LastFmImportNetworkPolicy)
    suspend fun pauseImport(username: String)
    suspend fun resumeImport(username: String)
    suspend fun cancelImport(username: String)
    suspend fun restartImport(username: String, networkPolicy: LastFmImportNetworkPolicy)
    suspend fun repairMissingData(username: String)
    suspend fun deleteHistory(username: String)
}

enum class LastFmImportNetworkPolicy {
    ANY,
    UNMETERED,
}

data class LastFmImportEstimate(
    val username: String,
    val reportedScrobbles: Long?,
    val estimatedRequests: Int?,
    val estimatedStoredBytes: Long?,
)

data class LastFmHistorySummary(
    val username: String,
    val state: LastFmHistoryImportState,
    val downloaded: Long,
    val expectedTotal: Long?,
    val chunks: Int,
    val storedBytes: Long,
    val oldestScrobbleEpochSec: Long?,
    val newestScrobbleEpochSec: Long?,
)

sealed interface LastFmHistoryImportState {
    data object NotDownloaded : LastFmHistoryImportState
    data class Preparing(val username: String) : LastFmHistoryImportState
    data class WaitingForNetwork(val username: String, val requiresUnmetered: Boolean) : LastFmHistoryImportState
    data class Building(
        val username: String,
        val downloaded: Long,
        val completedChunks: Int,
    ) : LastFmHistoryImportState

    data class Downloading(
        val username: String,
        val downloaded: Long,
        val expectedTotal: Long?,
        val completedChunks: Int,
        val currentChunkRecords: Int,
        val estimatedRemainingRequests: Int?,
        val connectionLabel: String,
    ) : LastFmHistoryImportState

    data class Paused(val username: String, val downloaded: Long, val expectedTotal: Long?) : LastFmHistoryImportState
    data class Retrying(
        val username: String,
        val reason: LastFmImportFailure,
        val retryAtEpochMs: Long?,
    ) : LastFmHistoryImportState

    data class Partial(
        val username: String,
        val downloaded: Long,
        val expectedTotal: Long?,
        val missingRanges: Int,
    ) : LastFmHistoryImportState

    data class Completed(
        val username: String,
        val downloaded: Long,
        val chunks: Int,
        val storedBytes: Long,
        val oldestScrobbleEpochSec: Long?,
        val newestScrobbleEpochSec: Long?,
    ) : LastFmHistoryImportState

    data class Failed(
        val username: String,
        val failure: LastFmImportFailure,
        val canResume: Boolean,
    ) : LastFmHistoryImportState
}

enum class LastFmImportFailure {
    OFFLINE,
    TIMEOUT,
    RATE_LIMITED,
    INVALID_API_KEY,
    SUSPENDED_API_KEY,
    PRO_REQUIRED,
    ACCOUNT_NOT_FOUND,
    ACCOUNT_CHANGED,
    STORAGE_LOW,
    STORAGE_CAP_REACHED,
    CORRUPT_RESPONSE,
    CORRUPT_CHECKPOINT,
    PERMISSION_OR_FILE_FAILURE,
    CANCELLED,
    UNKNOWN_RECOVERABLE,
    UNKNOWN_PERMANENT,
}
