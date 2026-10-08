package com.tanos.inami.data.scrobble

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
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LastFmRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class ScrobbleSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val lastFmRepository: LastFmRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = when (lastFmRepository.flushPendingScrobbles()) {
        is InamiResult.Success -> Result.success()
        is InamiResult.Error -> if (runAttemptCount < MaxAttempts) Result.retry() else Result.failure()
        InamiResult.Loading -> Result.retry()
    }

    companion object {
        private const val MaxAttempts = 8

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ScrobbleSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(InamiConstants.WORK_SCROBBLE_SYNC, ExistingWorkPolicy.KEEP, request)
        }
    }
}
