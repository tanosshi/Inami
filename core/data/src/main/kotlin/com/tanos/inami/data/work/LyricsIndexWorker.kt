package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.internal.LyricsIndexer
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

@HiltWorker
class LyricsIndexWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val lyricsIndexer: LyricsIndexer,
) : CoroutineWorker(appContext, params) {

    private val notificationManager =
        appContext.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result {
        if (inputData.getBoolean(PARAM_CANCEL, false)) {
            lyricsIndexer.cancelIndexing()
            return Result.success()
        }

        val rebuild = inputData.getBoolean(PARAM_REBUILD, false)
        // Every launch enqueues this worker (KEEP). Once the library is fully processed there is
        // nothing to do — return without a foreground service / notification so idle launches are
        // a true no-op (also the publisher-safe behaviour for the dataSync FGS).
        val pending = lyricsIndexer.pendingCount()
        if (!rebuild && pending == 0) {
            return Result.success()
        }
        if (!rebuild && pending <= QUIET_SONGS) {
            lyricsIndexer.runIndexing(clearFirst = false, quiet = true)
            return if (lyricsIndexer.snapshotState() is IndexState.Error) Result.failure() else Result.success()
        }

        ensureChannel()
        setForeground(
            foregroundInfo(
                title = "Indexing lyrics...",
                text = "Preparing",
                progress = 0,
                max = 100,
            ),
        )

        return try {
            lyricsIndexer.runIndexing(clearFirst = rebuild) { state ->
                setForeground(
                    foregroundInfo(
                        title = "Indexing lyrics...",
                        text = buildProgressText(state),
                        progress = (state.progress * 100).toInt().coerceIn(0, 100),
                        max = 100,
                    ),
                )
                notificationManager.notify(
                    NOTIFICATION_ID,
                    progressNotification(
                        title = "Indexing lyrics...",
                        text = buildProgressText(state),
                        currentSong = state.currentSong,
                        progress = (state.progress * 100).toInt().coerceIn(0, 100),
                    ),
                )
            }
            when (val finalState = lyricsIndexer.snapshotState()) {
                is IndexState.Completed -> {
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        statusNotification(
                            title = "Lyrics index complete",
                            text = "${finalState.indexedCount} songs indexed",
                        ),
                    )
                    Result.success()
                }
                is IndexState.Error -> Result.failure()
                else -> Result.success()
            }
        } catch (error: CancellationException) {
            Result.success()
        }
    }

    private fun buildProgressText(state: IndexState.Indexing): String {
        val eta = formatDuration(state.estimatedTimeRemainingMs)
        return "Processing ${state.indexedCount} of ${state.totalCount} songs • Est. $eta remaining"
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Lyrics indexing",
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun foregroundInfo(
        title: String,
        text: String,
        progress: Int,
        max: Int,
    ): ForegroundInfo {
        val notification = progressNotification(title, text, currentSong = null, progress = progress, max = max)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun progressNotification(
        title: String,
        text: String,
        currentSong: String?,
        progress: Int,
        max: Int = 100,
    ): Notification {
        val builder = Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(max, progress, max <= 0)
        if (!currentSong.isNullOrBlank()) {
            builder.setSubText("Current: $currentSong")
        }
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        builder.addAction(
            Notification.Action.Builder(null, "Cancel", cancelIntent).build(),
        )
        return builder.build()
    }

    private fun statusNotification(title: String, text: String): Notification =
        Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .build()

    companion object {
        const val WORK_NAME = "inami_lyrics_index"
        const val PARAM_REBUILD = "rebuild"
        const val PARAM_CANCEL = "cancel"
        const val OUTPUT_PROGRESS = "progress"
        const val OUTPUT_CURRENT_SONG = "current_song"
        const val OUTPUT_INDEXED_COUNT = "indexed_count"
        const val OUTPUT_TOTAL_COUNT = "total_count"

        /** So few songs take a moment; a notification would only flash. */
        private const val QUIET_SONGS = 25
        private const val CHANNEL_ID = "lyrics_index"
        private const val NOTIFICATION_ID = 0x4C79

        fun enqueue(
            context: Context,
            rebuild: Boolean = false,
            policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
        ) {
            val data = androidx.work.Data.Builder()
                .putBoolean(PARAM_REBUILD, rebuild)
                .build()
            val request = OneTimeWorkRequestBuilder<LyricsIndexWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                policy,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        private fun formatDuration(durationMs: Long): String {
            val totalSeconds = (durationMs / 1000).coerceAtLeast(0)
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            return when {
                minutes > 0 -> "${minutes}m ${seconds}s"
                else -> "${seconds}s"
            }
        }
    }
}
