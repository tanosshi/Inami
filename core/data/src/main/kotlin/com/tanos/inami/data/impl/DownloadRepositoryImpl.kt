package com.tanos.inami.data.impl

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.DownloadRecord
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.work.DownloadWorker
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DownloadRepositoryImpl @Inject constructor(
    private val workManager: WorkManager,
    private val ytDlpEngine: YtDlpEngine,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : DownloadRepository {

    override suspend fun enqueue(request: DownloadRequest): String = withContext(ioDispatcher) {
        val downloadId = UUID.randomUUID().toString()
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_SOURCE_URL to request.track.sourceUrl,
                    DownloadWorker.KEY_DEST_TREE to request.destTreeUri,
                    DownloadWorker.KEY_FORMAT to request.format.name,
                    DownloadWorker.KEY_TITLE to request.track.title,
                    DownloadWorker.KEY_ARTIST to (request.track.artist ?: ""),
                    DownloadWorker.KEY_EMBED_THUMB to request.embedThumbnail,
                ),
            )
            .addTag(downloadTag(downloadId))
            .addTag(downloadTitleTag(request.track.title))
            .addTag(ALL_DOWNLOADS_TAG)
            .build()
        workManager.enqueueUniqueWork(downloadId, ExistingWorkPolicy.KEEP, work)
        downloadId
    }

    override fun observeDownload(downloadId: String): Flow<DownloadState> =
        workManager.getWorkInfosByTagFlow(downloadTag(downloadId)).map { infos ->
            infos.firstOrNull()?.toDownloadState() ?: DownloadState.Queued
        }

    override fun observeAllDownloads(): Flow<List<DownloadRecord>> =
        workManager.getWorkInfosByTagFlow(ALL_DOWNLOADS_TAG).map { infos ->
            infos.map { info ->
                val id = info.tags.firstOrNull { it.startsWith(DOWNLOAD_TAG_PREFIX) }
                    ?.removePrefix(DOWNLOAD_TAG_PREFIX)
                    ?: info.id.toString()
                val title = info.tags.firstOrNull { it.startsWith(DOWNLOAD_TITLE_TAG_PREFIX) }
                    ?.removePrefix(DOWNLOAD_TITLE_TAG_PREFIX)
                    ?.takeIf(String::isNotBlank)
                    ?: "Previous download"
                DownloadRecord(id = id, title = title, state = info.toDownloadState())
            }
        }

    override suspend fun cancel(downloadId: String) = withContext(ioDispatcher) {
        ytDlpEngine.cancel(downloadId)
        workManager.cancelUniqueWork(downloadId)
        Unit
    }

    override suspend fun updateYtDlp(): DownloadState = withContext(ioDispatcher) {
        when (val result = ytDlpEngine.selfUpdate()) {
            is YtDlpResult.Ok -> {
                val version = runCatching { ytDlpEngine.version() }.getOrNull()
                settingsRepository.setYtDlpEngineInfo(version, System.currentTimeMillis())
                DownloadState.Completed(libraryUri = result.value)
            }
            is YtDlpResult.Err -> DownloadState.Failed(result.message)
        }
    }

    private fun WorkInfo.toDownloadState(): DownloadState = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadState.Queued
        WorkInfo.State.RUNNING -> DownloadState.Running(
            progress = progress.getFloat(DownloadWorker.KEY_PROGRESS, 0f),
            etaSeconds = progress.getLong(DownloadWorker.KEY_ETA, -1L),
            line = progress.getString(DownloadWorker.KEY_LINE).orEmpty(),
        )
        WorkInfo.State.SUCCEEDED -> DownloadState.Completed(
            libraryUri = outputData.getString(DownloadWorker.KEY_LIBRARY_URI).orEmpty(),
        )
        WorkInfo.State.FAILED -> DownloadState.Failed(
            reason = outputData.getString(DownloadWorker.KEY_FAILURE)
                ?: "Download worker failed before it could report a reason. Check Logcat for DownloadWorker.",
        )
        WorkInfo.State.CANCELLED -> DownloadState.Cancelled
    }

    private fun downloadTag(id: String) = "$DOWNLOAD_TAG_PREFIX$id"

    private fun downloadTitleTag(title: String) =
        "$DOWNLOAD_TITLE_TAG_PREFIX${title.trim().take(MAX_TITLE_TAG_LENGTH)}"

    private companion object {
        const val ALL_DOWNLOADS_TAG = "inami_download"
        const val DOWNLOAD_TAG_PREFIX = "inami_download_id:"
        const val DOWNLOAD_TITLE_TAG_PREFIX = "inami_download_title:"
        const val MAX_TITLE_TAG_LENGTH = 180
    }
}
