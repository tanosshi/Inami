package com.tanos.inami.data.work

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
import androidx.work.workDataOf
import com.tanos.inami.data.LastFmLibraryImporter
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Runs a Last.fm library import off the UI, so it finishes after settings close and retries when the network drops. */
@HiltWorker
internal class LastFmLibraryImportWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val importer: LastFmLibraryImporter,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = when (importer.runSync(force = inputData.getBoolean(KEY_FORCE, false))) {
        LastFmLibraryImporter.Outcome.DONE -> Result.success()
        LastFmLibraryImporter.Outcome.FAILED -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }

    companion object {
        private const val WORK_NAME = "inami_lastfm_library_import"
        private const val KEY_FORCE = "force"
        private const val MAX_ATTEMPTS = 3

        /** [replace] restarts a running import, for new settings or a manual update; otherwise a running one is kept. */
        fun enqueue(context: Context, force: Boolean, replace: Boolean) {
            val request = OneTimeWorkRequestBuilder<LastFmLibraryImportWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_FORCE to force))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
