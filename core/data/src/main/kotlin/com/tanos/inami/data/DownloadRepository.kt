package com.tanos.inami.data

import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import kotlinx.coroutines.flow.Flow

data class DownloadRecord(
    val id: String,
    val title: String,
    val state: DownloadState,
)

interface DownloadRepository {
    suspend fun enqueue(request: DownloadRequest): String

    fun observeDownload(downloadId: String): Flow<DownloadState>

    fun observeAllDownloads(): Flow<List<DownloadRecord>>

    suspend fun cancel(downloadId: String)

    suspend fun updateYtDlp(): DownloadState
}
