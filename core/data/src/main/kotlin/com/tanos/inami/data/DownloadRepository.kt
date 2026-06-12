package com.tanos.inami.data

import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import kotlinx.coroutines.flow.Flow

interface DownloadRepository {
    suspend fun enqueue(request: DownloadRequest): String

    fun observeDownload(downloadId: String): Flow<DownloadState>

    fun observeAllDownloads(): Flow<Map<String, DownloadState>>

    suspend fun cancel(downloadId: String)

    suspend fun updateYtDlp(): DownloadState
}
