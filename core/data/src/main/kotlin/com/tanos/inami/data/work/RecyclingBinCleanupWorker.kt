package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

@HiltWorker
internal class RecyclingBinCleanupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val recyclingBin: RecyclingBinRepository,
    private val settingsRepository: SettingsRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val retentionDays = settingsRepository.observeSettings().first().recycleBinRetentionDays
        val result = recyclingBin.emptyExpired(retentionDays)
        if (result.pendingMediaStoreCount > 0) {
            notifyPendingDeletions(result.pendingMediaStoreCount)
        }
        Result.success()
    }.getOrElse { Result.retry() }

    /** Deleting MediaStore files needs a consent prompt, which a worker cannot show — nudge the user. */
    private fun notifyPendingDeletions(count: Int) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notificationManager =
            applicationContext.getSystemService(NotificationManager::class.java) ?: return
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Recycling bin", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val openBinIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply { action = RecyclingBinRepository.ACTION_OPEN_RECYCLE_BIN }
            ?: Intent()
        val contentIntent = PendingIntent.getActivity(
            applicationContext,
            3,
            openBinIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val label = if (count == 1) "1 song is" else "$count songs are"
        notificationManager.notify(
            NOTIFICATION_ID,
            Notification.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
                .setContentTitle("Recycling bin needs confirmation")
                .setContentText("$label waiting to be deleted. Open the recycling bin to confirm.")
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .build(),
        )
    }

    companion object {
        const val UNIQUE_PERIODIC = "inami_recycling_bin_cleanup"
        private const val CHANNEL_ID = "recycling_bin"
        private const val NOTIFICATION_ID = 7_301
    }
}
