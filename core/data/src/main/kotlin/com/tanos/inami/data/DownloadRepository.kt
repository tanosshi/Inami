package com.tanos.inami.data

import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import kotlinx.coroutines.flow.Flow

const val ACTION_OPEN_DOWNLOADS = "com.tanos.inami.OPEN_DOWNLOADS"

data class DownloadRecord(
    val id: String,
    val title: String,
    val state: DownloadState,
    /** Queued, but held back by "Download on Wi-Fi only" while on mobile data. */
    val waitsForWifi: Boolean = false,
)

interface DownloadRepository {
    /** Throws [DownloadFolderException] when nothing could be saved, so no song is downloaded in vain. */
    suspend fun enqueue(request: DownloadRequest): String

    /**
     * For a user's tap: returns the id of the same song already queued, running or paused into the same folder and
     * format instead of downloading it twice. Batch callers that track each id separately use [enqueue].
     */
    suspend fun enqueueOnce(request: DownloadRequest): String = enqueue(request)

    fun observeDownload(downloadId: String): Flow<DownloadState>

    fun observeAllDownloads(): Flow<List<DownloadRecord>>

    fun observeActiveDownloadCount(): Flow<Int>

    suspend fun cancel(downloadId: String)

    /** Stops all of them at once; one by one, the queue would start the next song before its turn to be stopped. */
    suspend fun cancel(downloadIds: Collection<String>) = downloadIds.forEach { cancel(it) }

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

    /** Starts what waits for Wi-Fi now, on mobile data. Later downloads keep following the setting. */
    suspend fun useMobileData() = Unit

    fun observeMeteredNetwork(): Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)
}
