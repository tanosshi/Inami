package com.tanos.inami.data.history

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tanos.inami.data.LastFmImportNetworkPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LastFmHistoryScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun enqueueFull(username: String, policy: LastFmImportNetworkPolicy, estimatedBytes: Long? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            enqueueUserInitiatedJob(username, policy, estimatedBytes)
        } else {
            enqueueWorker(username, policy, LastFmHistoryWorker.MODE_FULL)
        }
    }

    fun enqueueIncremental(username: String, policy: LastFmImportNetworkPolicy) {
        enqueueWorker(username, policy, LastFmHistoryWorker.MODE_INCREMENTAL)
    }

    fun cancel(username: String) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(username))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.getSystemService(JobScheduler::class.java).cancel(jobId(username))
        }
    }

    private fun enqueueWorker(username: String, policy: LastFmImportNetworkPolicy, mode: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (policy == LastFmImportNetworkPolicy.UNMETERED) NetworkType.UNMETERED else NetworkType.CONNECTED,
            )
            .build()
        val request = OneTimeWorkRequestBuilder<LastFmHistoryWorker>()
            .setInputData(
                workDataOf(
                    LastFmHistoryWorker.KEY_USERNAME to username,
                    LastFmHistoryWorker.KEY_NETWORK_POLICY to policy.name,
                    LastFmHistoryWorker.KEY_MODE to mode,
                ),
            )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(uniqueWorkName(username))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(username),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun enqueueUserInitiatedJob(
        username: String,
        policy: LastFmImportNetworkPolicy,
        estimatedBytes: Long?,
    ) {
        val extras = PersistableBundle().apply {
            putString(LastFmHistoryWorker.KEY_USERNAME, username)
            putString(LastFmHistoryWorker.KEY_NETWORK_POLICY, policy.name)
        }
        val builder = JobInfo.Builder(jobId(username), ComponentName(context, LastFmHistoryJobService::class.java))
            .setExtras(extras)
            .setRequiredNetworkType(
                if (policy == LastFmImportNetworkPolicy.UNMETERED) {
                    JobInfo.NETWORK_TYPE_UNMETERED
                } else {
                    JobInfo.NETWORK_TYPE_ANY
                },
            )
            .setUserInitiated(true)
        estimatedBytes?.takeIf { it > 0 }?.let { bytes ->
            builder.setEstimatedNetworkBytes(bytes, 0L)
        }
        check(context.getSystemService(JobScheduler::class.java).schedule(builder.build()) == JobScheduler.RESULT_SUCCESS) {
            "Unable to schedule Last.fm history import"
        }
    }

    companion object {
        private const val JOB_ID_BASE = 32_000

        internal fun uniqueWorkName(username: String): String =
            "lastfm-history-${LastFmHistoryArchive.accountHash(username)}"

        internal fun jobId(username: String): Int =
            JOB_ID_BASE + (LastFmHistoryArchive.accountHash(username).hashCode() and 0x3fff)
    }
}
