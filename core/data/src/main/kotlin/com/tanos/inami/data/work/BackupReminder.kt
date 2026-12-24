package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.data.PhoneMemory
import dagger.Lazy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** A notification once the last backup is a month old, for people who asked for it. Without them nothing is planned. */
@Singleton
class BackupReminder @Inject constructor(
    private val phone: PhoneMemory,
    private val workManager: Lazy<WorkManager>,
) {
    val on: Flow<Boolean> = phone.backupReminder

    suspend fun turn(on: Boolean) {
        phone.remindOfBackups(on)
        if (on) plan(phone.lastBackupAtMs.first()) else workManager.get().cancelUniqueWork(WORK)
    }

    suspend fun backupWritten(atMs: Long = System.currentTimeMillis()) {
        phone.wroteBackup(atMs)
        if (phone.backupReminder.first()) plan(atMs)
    }

    private fun plan(lastBackupAtMs: Long?) {
        val wait = reminderDelayMs(lastBackupAtMs, System.currentTimeMillis())
        workManager.get().enqueueUniqueWork(
            WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupReminderWorker>().setInitialDelay(wait, TimeUnit.MILLISECONDS).build(),
        )
    }

    companion object {
        const val ACTION_OPEN_BACKUP = "com.tanos.inami.action.OPEN_BACKUP"
        internal const val WORK = "inami_backup_reminder"
    }
}

/** Never sooner than a day, because the page where it is switched on already says how old the last backup is. */
internal fun reminderDelayMs(lastBackupAtMs: Long?, nowMs: Long): Long =
    ((lastBackupAtMs ?: 0L) + REMIND_AFTER_MS - nowMs).coerceIn(DAY_MS, REMIND_AFTER_MS)

private const val DAY_MS = 24 * 60 * 60_000L
private const val REMIND_AFTER_MS = 30 * DAY_MS

@HiltWorker
internal class BackupReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val phone: PhoneMemory,
    private val workManager: Lazy<WorkManager>,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (!phone.backupReminder.first()) return Result.success()
        notifyBackupDue(phone.lastBackupAtMs.first() != null)
        workManager.get().enqueueUniqueWork(
            BackupReminder.WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<BackupReminderWorker>().setInitialDelay(REMIND_AFTER_MS, TimeUnit.MILLISECONDS).build(),
        )
        return Result.success()
    }

    private fun notifyBackupDue(hasBackup: Boolean) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Backup reminder", NotificationManager.IMPORTANCE_DEFAULT))
        val open = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
            ?.setAction(BackupReminder.ACTION_OPEN_BACKUP)
            ?: Intent()
        manager.notify(
            NOTIFICATION_ID,
            Notification.Builder(applicationContext, CHANNEL)
                .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
                .setContentTitle("Time for a backup")
                .setContentText(if (hasBackup) "Your last one is a month old" else "Settings, playlists and stats in one file")
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        applicationContext,
                        NOTIFICATION_ID,
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                .build(),
        )
    }

    private companion object {
        const val CHANNEL = "backup_reminder"
        const val NOTIFICATION_ID = 7_401
    }
}
