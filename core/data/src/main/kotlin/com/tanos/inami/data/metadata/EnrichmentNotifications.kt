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
import com.tanos.inami.data.FileWriteEnd
import com.tanos.inami.data.work.FileWriteWorker
import java.util.concurrent.atomic.AtomicLong

/** One quiet entry while a run works, and at most one message when it is over. */
internal class EnrichmentNotifications(private val context: Context, private val subject: Subject = Subject.SONGS) {
    /** [action] opens the page the message is about. */
    enum class Subject(val progressTitle: String, val action: String, val progressId: Int, val resultId: Int) {
        SONGS("Enriching your songs", BatchMetadataWorker.ACTION_OPEN_ENRICHMENT, 7_201, 7_202),
        FILES("Writing info into your music files", FileWriteWorker.ACTION_OPEN_FILE_WRITE, 7_203, 7_204),
    }

    private val manager = context.getSystemService(NotificationManager::class.java)
    private val progressShownAt = AtomicLong()

    fun createChannels() {
        manager.deleteNotificationChannel(RETIRED_FILE_CHANNEL)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_PROGRESS, "Song info", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_ALERTS, "Song info problems", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    fun foregroundInfo(done: Int, total: Int): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(subject.progressId, progress(done, total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(subject.progressId, progress(done, total))
        }

    fun showProgress(done: Int, total: Int) {
        val now = SystemClock.elapsedRealtime()
        val last = progressShownAt.get()
        if (now - last < PROGRESS_INTERVAL_MS || !progressShownAt.compareAndSet(last, now)) return
        manager.notify(subject.progressId, progress(done, total))
    }

    fun hideProgress() = manager.cancel(subject.progressId)

    fun showFinished(songs: Int, lacking: Int) {
        val lookedUp = if (songs == 1) "1 song looked up" else "$songs songs looked up"
        show(
            channel = CHANNEL_PROGRESS,
            title = "Your songs are enriched",
            text = if (lacking == 0) lookedUp else "$lookedUp, $lacking still lack something",
        )
    }

    fun showFiles(end: FileWriteEnd.Finished) {
        if (end.applied + end.failed == 0) return
        val files = if (end.applied == 1) "1 file" else "${end.applied} files"
        show(
            channel = CHANNEL_PROGRESS,
            title = if (end.restoring) "The old info is back in $files" else "Info written into $files",
            text = if (end.failed == 0) "Every file worked" else "${end.failed} couldn't be changed",
        )
    }

    fun showNeedsAccess() = show(CHANNEL_ALERTS, "Android needs your OK", "Tap to let Inami change your music files.")

    fun showStopped(reason: String) {
        createChannels()
        show(CHANNEL_ALERTS, "Enriching stopped", reason)
    }

    private fun show(channel: String, title: String, text: String) =
        manager.notify(subject.resultId, builder(channel, title, text).setAutoCancel(true).build())

    private fun progress(done: Int, total: Int): Notification =
        builder(CHANNEL_PROGRESS, subject.progressTitle, if (total > 0) "$done of $total" else "Getting ready")
            .setOngoing(true)
            .setProgress(total, done, total == 0)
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
        subject.progressId,
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply { action = subject.action }
            ?: Intent(),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val PROGRESS_INTERVAL_MS = 1_000L
        const val CHANNEL_PROGRESS = "metadata_enrichment"
        const val CHANNEL_ALERTS = "metadata_enrichment_alerts"
        const val RETIRED_FILE_CHANNEL = "metadata_file_access"
    }
}
