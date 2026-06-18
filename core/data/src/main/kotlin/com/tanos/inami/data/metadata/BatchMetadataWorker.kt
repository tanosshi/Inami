package com.tanos.inami.data.metadata

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.MetadataRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

@HiltWorker
class BatchMetadataWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: MetadataRepository,
    private val settings: EnrichmentSettings,
    private val songSource: EnrichmentSongSource,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!settings.observeAutoEnrichEnabled().first()) {
            return Result.success()
        }

        while (true) {
            val pending = runCatching { songSource.songsNeedingEnrichment(PAGE_SIZE) }
                .getOrElse { return Result.retry() }
            if (pending.isEmpty()) break

            for (item in pending) {
                val outcome = runCatching {
                    repository.enrich(item.songId, item.input)
                }
                if (outcome.isFailure) {
                    val exception = outcome.exceptionOrNull()
                    if (exception is kotlinx.coroutines.CancellationException) {
                        // This was likely a manual skip via repository.skipCurrent().
                        // We continue to the next song instead of retrying the whole batch.
                        continue
                    }
                    return Result.retry()
                }
            }

            if (pending.size < PAGE_SIZE) break
        }

        return Result.success()
    }

    companion object {
        private const val PAGE_SIZE = 50

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = OneTimeWorkRequestBuilder<BatchMetadataWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(
                    InamiConstants.WORK_ENRICHMENT,
                    ExistingWorkPolicy.REPLACE, // Use REPLACE to allow force-restart to take effect immediately
                    request,
                )
        }
    }
}
