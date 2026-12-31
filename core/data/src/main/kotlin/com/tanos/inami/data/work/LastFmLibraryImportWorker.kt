package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.data.LastFmImportStage
import com.tanos.inami.data.LastFmImportStatus
import com.tanos.inami.data.LastFmLibraryImporter
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * Runs a Last.fm library import as a foreground job with a progress notification: a plain background job was
 * stopped by the system as soon as the app left the screen, so imports restarted and never finished.
 */
@HiltWorker
internal class LastFmLibraryImportWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val importer: LastFmLibraryImporter,
) : CoroutineWorker(appContext, params) {

    private val notifications = appContext.getSystemService(NotificationManager::class.java)

    /** WorkManager asks for this before [doWork] starts on Android 11 and older, so the channel must exist here. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureChannel()
        return foregroundInfo(LastFmImportStatus(running = true))
    }

    override suspend fun doWork(): Result = coroutineScope {
        try {
            setForeground(getForegroundInfo())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Not allowed from the background on this Android version; the import still runs, just unprotected.
        }
        val progress = launch {
            importer.status
                .filter { it.running }
                .distinctUntilChanged { old, new -> old.stage == new.stage && old.checked == new.checked && old.total == new.total }
                .collect { notifications.notify(NOTIFICATION_ID, notification(it)) }
        }
        val outcome = importer.runSync(force = inputData.getBoolean(KEY_FORCE, false))
        progress.cancel()
        when (outcome) {
            LastFmLibraryImporter.Outcome.DONE -> Result.success()
            LastFmLibraryImporter.Outcome.FAILED -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Last.fm favourites", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun foregroundInfo(status: LastFmImportStatus): ForegroundInfo {
        val notification = notification(status)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun notification(status: LastFmImportStatus): Notification {
        val text = when {
            status.total <= 0 -> "Reading your Last.fm chart"
            status.stage == LastFmImportStage.DETAILS -> "Getting covers and lyrics · ${status.checked} of ${status.total}"
            else -> "Finding songs · ${status.checked} of ${status.total}"
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(applicationContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(applicationContext)
        }
        return builder
            .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
            .setContentTitle("Adding your Last.fm favourites")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(status.total, status.checked, status.total <= 0)
            .setContentIntent(
                applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)?.let {
                    android.app.PendingIntent.getActivity(
                        applicationContext,
                        NOTIFICATION_ID,
                        it,
                        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                },
            )
            .build()
    }

    companion object {
        private const val WORK_NAME = "inami_lastfm_library_import"
        private const val KEY_FORCE = "force"
        private const val MAX_ATTEMPTS = 3
        private const val CHANNEL_ID = "lastfm_library_import"
        private const val NOTIFICATION_ID = 7_301

        /** [replace] restarts a running import, for new settings or a manual update; otherwise a running one is kept. */
        fun enqueue(context: Context, force: Boolean, replace: Boolean) {
            val request = OneTimeWorkRequestBuilder<LastFmLibraryImportWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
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
