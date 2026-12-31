package com.tanos.inami.data.history

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.data.work.tryForeground
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class LastFmHistoryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val engine: LastFmHistoryImportEngine,
    private val notifications: LastFmHistoryNotifications,
    private val autoPlaylists: dagger.Lazy<com.tanos.inami.data.AutoPlaylistRepository>,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val username = inputData.getString(KEY_USERNAME)?.trim().orEmpty()
        if (username.isEmpty()) return Result.failure()
        val policy = runCatching {
            LastFmImportNetworkPolicy.valueOf(inputData.getString(KEY_NETWORK_POLICY).orEmpty())
        }.getOrDefault(LastFmImportNetworkPolicy.ANY)
        val mode = inputData.getString(KEY_MODE) ?: MODE_FULL
        tryForeground(notifications.preparing(username))
        val progress: suspend (com.tanos.inami.database.LastFmHistoryImportEntity) -> Unit = { entity ->
            setProgress(
                workDataOf(
                    KEY_DOWNLOADED to entity.downloadedCount,
                    KEY_EXPECTED to (entity.expectedTotal ?: -1L),
                    KEY_CHUNKS to entity.completedChunkCount,
                ),
            )
            tryForeground(notifications.foregroundInfo(entity))
        }
        val result = if (mode == MODE_INCREMENTAL) {
            engine.runIncrementalImport(username, policy, progress)
        } else {
            engine.runFullImport(username, policy, progress)
        }
        notifications.showFinal(username, result)
        if (result is LastFmImportRunResult.Completed) {
            runCatching { autoPlaylists.get().enableAfterLastFmImport(result.checkpoint.username) }
        }
        return when (result) {
            is LastFmImportRunResult.Completed,
            is LastFmImportRunResult.Partial,
            is LastFmImportRunResult.Paused,
            -> Result.success()
            is LastFmImportRunResult.Failed -> Result.failure(
                workDataOf(KEY_FAILURE to result.failure.name, KEY_CAN_RESUME to result.canResume),
            )
        }
    }

    companion object {
        const val KEY_USERNAME = "username"
        const val KEY_NETWORK_POLICY = "network_policy"
        const val KEY_MODE = "mode"
        const val KEY_DOWNLOADED = "downloaded"
        const val KEY_EXPECTED = "expected"
        const val KEY_CHUNKS = "chunks"
        const val KEY_FAILURE = "failure"
        const val KEY_CAN_RESUME = "can_resume"
        const val MODE_FULL = "full"
        const val MODE_INCREMENTAL = "incremental"
    }
}
