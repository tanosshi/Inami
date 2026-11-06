package com.tanos.inami.data

import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import kotlinx.coroutines.flow.Flow

const val ACTION_OPEN_DOWNLOADS = "com.tanos.inami.OPEN_DOWNLOADS"

data class DownloadRecord(
    val id: String,
    val title: String,
    val state: DownloadState,
)

interface DownloadRepository {
    suspend fun enqueue(request: DownloadRequest): String

    fun observeDownload(downloadId: String): Flow<DownloadState>

    fun observeAllDownloads(): Flow<List<DownloadRecord>>

    fun observeActiveDownloadCount(): Flow<Int>

    suspend fun cancel(downloadId: String)

    suspend fun clearCompleted()

    /** False when the download can't be paused, such as one queued by an older version without a saved request. */
    suspend fun pause(downloadId: String): Boolean = false

    suspend fun resume(downloadId: String) = Unit

    suspend fun pauseAll() = Unit

    suspend fun resumeAll() = Unit

    suspend fun cancelAll() = Unit

    /** Starts [downloadId] again under the same id, optionally into another folder. False when nothing is saved to retry. */
    suspend fun retry(downloadId: String, destTreeUri: String? = null): Boolean = false

    suspend fun retryFailed(): Int = 0

    fun observeMeteredNetwork(): Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)
}
