package com.tanos.inami.data.impl

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.workDataOf
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.DownloadRecord
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.YtDlpAutoUpdater
import com.tanos.inami.data.work.DownloadCancellations
import com.tanos.inami.data.work.DownloadWorker
import com.tanos.inami.data.work.NetworkWorkPolicies
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

internal fun DownloadRequest.toWorkerInputData() = workDataOf(
    DownloadWorker.KEY_SOURCE_URL to track.sourceUrl,
    DownloadWorker.KEY_DEST_TREE to destTreeUri,
    DownloadWorker.KEY_FORMAT to format.name,
    DownloadWorker.KEY_TITLE to track.title,
    DownloadWorker.KEY_ARTIST to track.artist.orEmpty(),
    DownloadWorker.KEY_ALBUM to track.album.orEmpty(),
    DownloadWorker.KEY_EMBED_THUMB to embedThumbnail,
)

@Singleton
internal class DownloadRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val workManager: WorkManager,
    private val ytDlpEngine: YtDlpEngine,
    private val settingsRepository: SettingsRepository,
    private val ytDlpUpdater: YtDlpAutoUpdater,
    private val cancellations: DownloadCancellations,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : DownloadRepository {

    private val historyPreferences = context.getSharedPreferences(HISTORY_PREFERENCES, Context.MODE_PRIVATE)
    private val clearedIds by lazy {
        MutableStateFlow(
            historyPreferences.getStringSet(KEY_CLEARED_IDS, emptySet()).orEmpty().toSet(),
        )
    }

    override suspend fun enqueue(request: DownloadRequest): String = withContext(ioDispatcher) {
        val downloadId = UUID.randomUUID().toString()
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(NetworkWorkPolicies.downloadConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(request.toWorkerInputData())
            .apply { downloadListTags(downloadId, request.track.title).forEach { addTag(it) } }
            .build()
        val maxConcurrentDownloads = settingsRepository.observeSettings().first().maxConcurrentDownloads
        val lane = nextDownloadLane(maxConcurrentDownloads)
        workManager.beginUniqueWork(
            downloadQueueName(lane),
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            work,
        ).enqueue()
        downloadId
    }

    override fun observeDownload(downloadId: String): Flow<DownloadState> =
        combine(workManager.getWorkInfosByTagFlow(downloadTag(downloadId)), cancellations.cancelled) { infos, cancelled ->
            infos.firstOrNull()?.toDownloadState(cancelled) ?: DownloadState.Queued
        }.distinctUntilChanged()

    override fun observeAllDownloads(): Flow<List<DownloadRecord>> =
        combine(
            workManager.getWorkInfosByTagFlow(ALL_DOWNLOADS_TAG),
            clearedIds,
            cancellations.cancelled,
        ) { infos, hiddenIds, cancelled ->
            infos.filterNot { info -> info.inamiDownloadId() in hiddenIds }.map { info ->
                val id = info.inamiDownloadId()
                val title = info.tags.firstOrNull { it.startsWith(DOWNLOAD_TITLE_TAG_PREFIX) }
                    ?.removePrefix(DOWNLOAD_TITLE_TAG_PREFIX)
                    ?.takeIf(String::isNotBlank)
                    ?: "Previous download"
                DownloadRecord(id = id, title = title, state = info.toDownloadState(cancelled))
            }
        }

    override fun observeActiveDownloadCount(): Flow<Int> =
        workManager.getWorkInfosFlow(
            WorkQuery.Builder.fromTags(listOf(ALL_DOWNLOADS_TAG))
                .addStates(
                    listOf(
                        WorkInfo.State.ENQUEUED,
                        WorkInfo.State.RUNNING,
                        WorkInfo.State.BLOCKED,
                    ),
                )
                .build(),
        ).combine(cancellations.cancelled) { infos, cancelled ->
            infos.count { it.inamiDownloadId() !in cancelled }
        }.distinctUntilChanged()

    // Never cancelled through WorkManager: that would also cancel every download queued behind it in its lane.
    override suspend fun cancel(downloadId: String) = withContext(ioDispatcher) {
        val works = workManager.getWorkInfosByTag(downloadTag(downloadId)).get()
        if (works.all { it.state.isFinished }) return@withContext
        cancellations.cancel(downloadId)
        works.filter { it.state == WorkInfo.State.RUNNING }
            .forEach { work -> ytDlpEngine.cancel(work.id.toString()) }
    }

    override suspend fun clearCompleted() = withContext(ioDispatcher) {
        val completedIds = workManager.getWorkInfosByTag(ALL_DOWNLOADS_TAG).get()
            .filter { it.state.isFinished }
            .map { it.inamiDownloadId() }
            .toSet()
        if (completedIds.isNotEmpty()) {
            val updated = clearedIds.value + completedIds
            historyPreferences.edit().putStringSet(KEY_CLEARED_IDS, updated).apply()
            clearedIds.value = updated
        }
    }

    override suspend fun updateYtDlp(): DownloadState = withContext(ioDispatcher) {
        when (val result = ytDlpUpdater.update()) {
            is YtDlpResult.Ok -> DownloadState.Completed(libraryUri = result.value)
            is YtDlpResult.Err -> DownloadState.Failed(result.message)
        }
    }

    private fun WorkInfo.toDownloadState(cancelled: Set<String>): DownloadState = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
            if (inamiDownloadId() in cancelled) DownloadState.Cancelled else DownloadState.Queued
        WorkInfo.State.RUNNING -> if (inamiDownloadId() in cancelled) DownloadState.Cancelled else DownloadState.Running(
            progress = progress.getFloat(DownloadWorker.KEY_PROGRESS, 0f),
            etaSeconds = progress.getLong(DownloadWorker.KEY_ETA, -1L),
            line = progress.getString(DownloadWorker.KEY_LINE).orEmpty(),
            phase = progress.getString(DownloadWorker.KEY_PHASE)
                ?.let { value -> runCatching { DownloadPhase.valueOf(value) }.getOrNull() }
                ?: DownloadPhase.PREPARING,
            bytesReceived = progress.getLong(DownloadWorker.KEY_BYTES_RECEIVED, 0L),
            totalBytes = progress.getLong(DownloadWorker.KEY_TOTAL_BYTES, -1L).takeIf { it >= 0L },
            bytesPerSecond = progress.getLong(DownloadWorker.KEY_BYTES_PER_SECOND, 0L),
        )
        WorkInfo.State.SUCCEEDED -> when {
            outputData.getBoolean(DownloadWorker.KEY_CANCELLED, false) -> DownloadState.Cancelled
            outputData.getString(DownloadWorker.KEY_FAILURE) != null -> outputData.toFailedDownloadState()
            else -> DownloadState.Completed(libraryUri = outputData.getString(DownloadWorker.KEY_LIBRARY_URI).orEmpty())
        }
        WorkInfo.State.FAILED -> outputData.toFailedDownloadState()
        WorkInfo.State.CANCELLED -> DownloadState.Cancelled
    }

    private fun Data.toFailedDownloadState(): DownloadState {
        val reason = getString(DownloadWorker.KEY_FAILURE)
            ?: "The download stopped before a failure reason was recorded."
        val kind = getString(DownloadWorker.KEY_FAILURE_KIND)
            ?.let { value -> runCatching { DownloadFailureKind.valueOf(value) }.getOrNull() }
            ?: DownloadFailureKind.UNKNOWN
        val recoveryAction = getString(DownloadWorker.KEY_RECOVERY_ACTION)?.takeIf(String::isNotBlank)
        return if (kind == DownloadFailureKind.DESTINATION_PERMISSION) {
            DownloadState.WaitingForPermission(
                reason = reason,
                recoveryAction = recoveryAction ?: "Choose download folder",
            )
        } else {
            DownloadState.Failed(reason, kind, recoveryAction)
        }
    }

    private fun nextDownloadLane(maxConcurrentDownloads: Int): Int = synchronized(historyPreferences) {
        val cursor = historyPreferences.getInt(KEY_NEXT_QUEUE_LANE, 0)
        val lane = downloadQueueLane(cursor, maxConcurrentDownloads)
        historyPreferences.edit().putInt(KEY_NEXT_QUEUE_LANE, cursor + 1).apply()
        lane
    }

    private fun downloadQueueName(lane: Int): String = "$DOWNLOAD_QUEUE_PREFIX$lane"

    private fun WorkInfo.inamiDownloadId(): String =
        tags.firstOrNull { it.startsWith(DOWNLOAD_TAG_PREFIX) }
            ?.removePrefix(DOWNLOAD_TAG_PREFIX)
            ?: id.toString()

    internal companion object {
        fun downloadListTags(id: String, title: String): List<String> = listOf(
            downloadTag(id),
            "$DOWNLOAD_TITLE_TAG_PREFIX${title.trim().take(MAX_TITLE_TAG_LENGTH)}",
            ALL_DOWNLOADS_TAG,
        )

        private fun downloadTag(id: String) = "$DOWNLOAD_TAG_PREFIX$id"

        const val ALL_DOWNLOADS_TAG = "inami_download"
        const val DOWNLOAD_TAG_PREFIX = "inami_download_id:"
        const val DOWNLOAD_TITLE_TAG_PREFIX = "inami_download_title:"
        const val MAX_TITLE_TAG_LENGTH = 180
        const val HISTORY_PREFERENCES = "download_history"
        const val KEY_CLEARED_IDS = "cleared_ids"
        const val KEY_NEXT_QUEUE_LANE = "next_queue_lane"
        const val DOWNLOAD_QUEUE_PREFIX = "inami_download_queue:"
    }
}
