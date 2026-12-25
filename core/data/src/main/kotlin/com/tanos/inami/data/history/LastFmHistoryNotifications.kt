package com.tanos.inami.data.history

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.ForegroundInfo
import com.tanos.inami.database.LastFmHistoryImportEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LastFmHistoryNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun preparing(username: String): ForegroundInfo = foregroundInfo(
        username,
        build(
            username = username,
            title = "Preparing Last.fm history",
            text = "Checking saved progress",
            ongoing = true,
        ),
    )

    fun foregroundInfo(entity: LastFmHistoryImportEntity): ForegroundInfo = foregroundInfo(
        entity.username,
        buildProgress(entity, ongoing = entity.state in ACTIVE_STATES),
    )

    fun notification(entity: LastFmHistoryImportEntity): Notification =
        buildProgress(entity, ongoing = entity.state in ACTIVE_STATES)

    fun showFinal(username: String, result: LastFmImportRunResult) {
        val notification = when (result) {
            is LastFmImportRunResult.Completed -> buildProgress(result.checkpoint, ongoing = false)
            is LastFmImportRunResult.Partial -> buildProgress(result.checkpoint, ongoing = false)
            is LastFmImportRunResult.Paused -> buildProgress(result.checkpoint, ongoing = false)
            is LastFmImportRunResult.Failed -> build(
                username = username,
                title = "Last.fm history failed",
                text = result.failure.userMessage(),
                ongoing = false,
                allowResume = result.canResume,
            )
        }
        manager.notify(notificationId(username), notification)
    }

    private fun buildProgress(entity: LastFmHistoryImportEntity, ongoing: Boolean): Notification {
        val title = when (entity.state) {
            LastFmHistoryImportEngine.STATE_RETRYING -> "Retrying Last.fm history"
            LastFmHistoryImportEngine.STATE_BUILDING -> "Building Music Mercy"
            LastFmHistoryImportEngine.STATE_PAUSED -> "Last.fm history paused"
            LastFmHistoryImportEngine.STATE_COMPLETED -> "Last.fm history complete"
            LastFmHistoryImportEngine.STATE_PARTIAL -> "Completed with missing data"
            LastFmHistoryImportEngine.STATE_FAILED -> "Last.fm history failed"
            else -> "Downloading listening history"
        }
        val expected = entity.expectedTotal
        val text = buildString {
            append(entity.username)
            append(" • ")
            append(entity.downloadedCount)
            if (expected != null) append(" / ").append(expected)
            append(" • chunk ").append(entity.completedChunkCount + 1)
            if (entity.networkPolicy == "UNMETERED") append(" • Wi-Fi required")
        }
        return build(
            username = entity.username,
            title = title,
            text = text,
            ongoing = ongoing,
            downloaded = entity.downloadedCount,
            expected = expected,
            allowPause = entity.state == LastFmHistoryImportEngine.STATE_DOWNLOADING,
            allowResume = entity.state == LastFmHistoryImportEngine.STATE_PAUSED,
            allowCancel = entity.state in ACTIVE_STATES,
        )
    }

    private fun build(
        username: String,
        title: String,
        text: String,
        ongoing: Boolean,
        downloaded: Long = 0,
        expected: Long? = null,
        allowPause: Boolean = false,
        allowResume: Boolean = false,
        allowCancel: Boolean = false,
    ): Notification {
        ensureChannel()
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(username))
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setCategory(Notification.CATEGORY_PROGRESS)
        if (expected != null && expected > 0) {
            val progress = ((downloaded.coerceAtMost(expected) * PROGRESS_MAX) / expected).toInt()
            builder.setProgress(PROGRESS_MAX, progress, false)
        } else if (ongoing) {
            builder.setProgress(0, 0, true)
        }
        if (allowPause) builder.addAction(action(android.R.drawable.ic_media_pause, "Pause", ACTION_PAUSE, username))
        if (allowResume) builder.addAction(action(android.R.drawable.ic_media_play, "Resume", ACTION_RESUME, username))
        if (allowCancel) builder.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", ACTION_CANCEL, username))
        return builder.build()
    }

    private fun action(icon: Int, title: String, action: String, username: String): Notification.Action =
        Notification.Action.Builder(icon, title, actionIntent(action, username)).build()

    private fun actionIntent(action: String, username: String): PendingIntent {
        val intent = Intent(context, LastFmHistoryActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_USERNAME, username)
        return PendingIntent.getBroadcast(
            context,
            31 * username.lowercase().hashCode() + action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openAppIntent(username: String): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            ?.putExtra(EXTRA_USERNAME, username)
        return intent?.let {
            PendingIntent.getActivity(
                context,
                notificationId(username),
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }

    private fun foregroundInfo(username: String, notification: Notification): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId(username),
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(notificationId(username), notification)
        }

    private fun ensureChannel() {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Last.fm history", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Listening history download progress"
                setShowBadge(false)
            },
        )
    }

    fun dismiss(username: String) {
        manager.cancel(notificationId(username))
    }

    fun notificationId(username: String): Int = NOTIFICATION_ID_BASE + (username.lowercase().hashCode() and 0x3ff)

    companion object {
        const val CHANNEL_ID = "lastfm_history_import"
        const val EXTRA_USERNAME = "lastfm_history_username"
        const val ACTION_PAUSE = "com.tanos.inami.lastfm.history.PAUSE"
        const val ACTION_RESUME = "com.tanos.inami.lastfm.history.RESUME"
        const val ACTION_CANCEL = "com.tanos.inami.lastfm.history.CANCEL"
        private const val NOTIFICATION_ID_BASE = 7_400
        private const val PROGRESS_MAX = 1_000
        private val ACTIVE_STATES = setOf(
            LastFmHistoryImportEngine.STATE_DOWNLOADING,
            LastFmHistoryImportEngine.STATE_BUILDING,
            LastFmHistoryImportEngine.STATE_RETRYING,
            LastFmHistoryImportEngine.STATE_PAUSED,
        )
    }
}

private fun com.tanos.inami.data.LastFmImportFailure.userMessage(): String = when (this) {
    com.tanos.inami.data.LastFmImportFailure.OFFLINE -> "Connection lost. Saved progress can be resumed."
    com.tanos.inami.data.LastFmImportFailure.TIMEOUT -> "Last.fm did not respond. Saved progress can be resumed."
    com.tanos.inami.data.LastFmImportFailure.RATE_LIMITED -> "Last.fm asked Inami to wait. Try again later."
    com.tanos.inami.data.LastFmImportFailure.INVALID_API_KEY -> "Last.fm rejected the API key. Add your own in Settings › Accounts & sources › Last.fm."
    com.tanos.inami.data.LastFmImportFailure.SUSPENDED_API_KEY -> "Last.fm suspended the API key. Add your own in Settings › Accounts & sources › Last.fm."
    com.tanos.inami.data.LastFmImportFailure.PRO_REQUIRED -> "Last.fm only shares history with API keys that have Last.fm Pro. Saved progress was preserved."
    com.tanos.inami.data.LastFmImportFailure.ACCOUNT_NOT_FOUND -> "Last.fm account was not found."
    com.tanos.inami.data.LastFmImportFailure.ACCOUNT_CHANGED -> "Connected Last.fm account changed. Saved data was preserved."
    com.tanos.inami.data.LastFmImportFailure.STORAGE_LOW -> "Not enough device storage. Saved progress was preserved."
    com.tanos.inami.data.LastFmImportFailure.STORAGE_CAP_REACHED -> "Last.fm storage safety limit reached."
    com.tanos.inami.data.LastFmImportFailure.CORRUPT_RESPONSE -> "Last.fm returned invalid history data."
    com.tanos.inami.data.LastFmImportFailure.CORRUPT_CHECKPOINT -> "Saved history progress needs repair."
    com.tanos.inami.data.LastFmImportFailure.PERMISSION_OR_FILE_FAILURE -> "History storage could not be accessed."
    com.tanos.inami.data.LastFmImportFailure.CANCELLED -> "History download was cancelled."
    com.tanos.inami.data.LastFmImportFailure.UNKNOWN_RECOVERABLE -> "Temporary Last.fm failure. Saved progress can be resumed."
    com.tanos.inami.data.LastFmImportFailure.UNKNOWN_PERMANENT -> "Last.fm history could not be downloaded."
}
