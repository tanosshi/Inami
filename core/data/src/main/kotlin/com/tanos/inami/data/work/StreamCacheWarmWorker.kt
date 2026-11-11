package com.tanos.inami.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.data.impl.AdaptiveRepositoryImpl
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Saves the user's favourite online songs from their slow hours to the stream cache, an hour before those
 * hours and only on unmetered networks, then books the next run.
 */
@HiltWorker
internal class StreamCacheWarmWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val adaptive: AdaptiveRepositoryImpl,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        adaptive.runCacheWarm()?.let { delayMs ->
            schedule(WorkManager.getInstance(applicationContext), delayMs, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }

    companion object {
        const val UNIQUE = "inami_stream_cache_warm"
        private const val MAX_ATTEMPTS = 3

        fun schedule(workManager: WorkManager, delayMs: Long, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<StreamCacheWarmWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .setRequiresBatteryNotLow(true)
                        .setRequiresStorageNotLow(true)
                        .build(),
                )
                .build()
            workManager.enqueueUniqueWork(UNIQUE, policy, request)
        }
    }
}
