package com.tanos.inami.data.metadata

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.work.ForegroundInfo
import com.tanos.inami.common.R
import java.util.concurrent.atomic.AtomicLong

/** One quiet entry while a run works, and at most one message when it is over. */
internal class EnrichmentNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val progressShownAt = AtomicLong()

    fun createChannels() {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_PROGRESS, "Song info", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_ALERTS, "Song info problems", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    fun foregroundInfo(done: Int, total: Int): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(PROGRESS_ID, progress(done, total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(PROGRESS_ID, progress(done, total))
        }

    fun showProgress(done: Int, total: Int) {
        val now = SystemClock.elapsedRealtime()
        val last = progressShownAt.get()
        if (now - last < PROGRESS_INTERVAL_MS || !progressShownAt.compareAndSet(last, now)) return
        manager.notify(PROGRESS_ID, progress(done, total))
    }

    fun hideProgress() = manager.cancel(PROGRESS_ID)

    fun showFinished(songs: Int, lacking: Int) {
        val lookedUp = if (songs == 1) "1 song looked up" else "$songs songs looked up"
        show(
            channel = CHANNEL_PROGRESS,
            title = "Your songs are enriched",
            text = if (lacking == 0) lookedUp else "$lookedUp, $lacking still lack something",
        )
    }

    fun showStopped(reason: String) {
        createChannels()
        show(CHANNEL_ALERTS, "Enriching stopped", reason)
    }

    private fun show(channel: String, title: String, text: String) =
        manager.notify(RESULT_ID, builder(channel, title, text).setAutoCancel(true).build())

    private fun progress(done: Int, total: Int): Notification =
        builder(CHANNEL_PROGRESS, "Enriching your songs", "$done of $total")
            .setOngoing(true)
            .setProgress(total, done, false)
            .build()

    private fun builder(channel: String, title: String, text: String): Notification.Builder =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification_app)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPageIntent())

    private fun openPageIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        1,
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply { action = BatchMetadataWorker.ACTION_OPEN_ENRICHMENT }
            ?: Intent(),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val PROGRESS_INTERVAL_MS = 1_000L
        const val CHANNEL_PROGRESS = "metadata_enrichment"
        const val CHANNEL_ALERTS = "metadata_enrichment_alerts"
        const val PROGRESS_ID = 7_201
        const val RESULT_ID = 7_202
    }
}
