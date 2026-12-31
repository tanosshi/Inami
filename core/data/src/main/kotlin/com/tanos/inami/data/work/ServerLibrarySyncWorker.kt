package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.data.impl.ServerLibraryRepositoryImpl
import com.tanos.inami.model.ServerLibraryStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

internal class ServerLibrarySyncScheduler @Inject constructor(@param:ApplicationContext private val context: Context) {
    /** [afterRunning] queues behind an update that is reading a server now; one that waits to try again gives way. */
    fun request(afterRunning: Boolean) {
        // No network rule: Android calls a home network without internet "not connected", and the server may be on it.
        val request = OneTimeWorkRequestBuilder<ServerLibrarySyncWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            if (afterRunning) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private companion object {
        const val WORK_NAME = "inami_server_library"
    }
}

/** Keeps an update of the library from the user's servers going when the app leaves the screen. */
@HiltWorker
internal class ServerLibrarySyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val library: ServerLibraryRepositoryImpl,
) : CoroutineWorker(appContext, params) {

    private val notifications = appContext.getSystemService(NotificationManager::class.java)

    /** WorkManager asks for this before [doWork] starts on Android 11 and older, so the channel must exist here. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        createChannel()
        val notification = notification(null)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    @OptIn(FlowPreview::class)
    override suspend fun doWork(): Result = coroutineScope {
        try {
            setForeground(getForegroundInfo())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Not allowed from the background on this Android version; the update still runs, only unprotected.
        }
        val progress = launch {
            library.observeAll()
                .mapNotNull { all -> all.values.firstOrNull(ServerLibraryStatus::running) }
                .distinctUntilChanged { old, new -> old.checked == new.checked && old.total == new.total }
                .sample(NOTIFICATION_INTERVAL_MS)
                .collect { notifications.notify(NOTIFICATION_ID, notification(it)) }
        }
        val complete = library.runDue()
        progress.cancel()
        when {
            complete -> Result.success()
            runAttemptCount < MAX_ATTEMPTS -> Result.retry()
            // Success on purpose: a failed work would take an update that was queued behind it down too.
            else -> Result.success()
        }
    }

    private fun createChannel() {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Music from your servers", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun notification(status: ServerLibraryStatus?): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(applicationContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(applicationContext)
        }
        val checked = status?.checked ?: 0
        val total = status?.total ?: 0
        return builder
            .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
            .setContentTitle("Adding music from your servers")
            .setContentText(
                when {
                    checked <= 0 -> "Reading the list of songs"
                    total > 0 -> "$checked of $total"
                    else -> "$checked songs so far"
                },
            )
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(total, checked, total <= 0)
            .setContentIntent(
                applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)?.let {
                    PendingIntent.getActivity(
                        applicationContext, NOTIFICATION_ID, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                },
            )
            .build()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val CHANNEL_ID = "server_library"
        const val NOTIFICATION_ID = 7_304
        const val NOTIFICATION_INTERVAL_MS = 1_000L
    }
}
