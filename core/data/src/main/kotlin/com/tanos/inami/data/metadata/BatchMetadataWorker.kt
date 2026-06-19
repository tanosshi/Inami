package com.tanos.inami.data.metadata

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.SkipEnrichmentException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.concurrent.TimeUnit

@HiltWorker
class BatchMetadataWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: MetadataRepository,
    private val settings: EnrichmentSettings,
    private val songSource: EnrichmentSongSource,
) : CoroutineWorker(appContext, params) {

    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result {
        if (!settings.observeAutoEnrichEnabled().first()) return Result.success()

        ensureChannels()
        setForeground(foregroundInfo("Preparing your library", "Metadata enrichment is starting", 0, 0))
        val total = repository.observeCountNeedingEnrichment().first()
        var completed = 0
        var failed = 0
        var consecutiveFailures = 0
        val deferredSourceRetries = linkedMapOf<Long, PendingEnrichment>()

        while (true) {
            val pending = runCatching { songSource.songsNeedingEnrichment(PAGE_SIZE) }
                .getOrElse { error ->
                    if (error is CancellationException) throw error
                    return handleQueueFailure(error)
                }
            if (pending.isEmpty()) break

            for (item in pending) {
                var processed = false
                while (!processed) {
                    try {
                        val outcome = repository.enrich(
                            songId = item.songId,
                            input = item.input,
                            batchCompleted = completed,
                            batchTotal = total,
                        ) { song, step ->
                            notificationManager.notify(
                                NOTIFICATION_ID,
                                progressNotification(
                                    title = song.title,
                                    artist = song.artist,
                                    step = step,
                                    completed = completed,
                                    total = total,
                                ),
                            )
                        }.first
                        if (MetadataFetcher.DEFERRED_SOURCE_RETRY_NOTE in outcome.notes) {
                            deferredSourceRetries[item.songId] = item
                        }
                        repository.recordEnrichmentDiagnostics(
                            songId = item.songId,
                            title = outcome.searchLabel(item.input),
                            attempts = outcome.sourceAttempts,
                            missingFields = outcome.missingFields,
                        )
                        completed++
                        consecutiveFailures = 0
                        processed = true
                    } catch (error: SkipEnrichmentException) {
                        processed = true
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        Log.e(TAG, "Failed to enrich ${item.input.artist} - ${item.input.title}", error)
                        when (classify(error)) {
                            FailureKind.OFFLINE -> {
                                repository.updateEnrichmentStatus(
                                    EnrichmentStatus.Waiting("No connection", System.currentTimeMillis()),
                                )
                                showAlert("No connection", "Metadata enrichment will continue when you're online.")
                                return Result.retry()
                            }
                            FailureKind.OVERLOADED -> {
                                val resumesAt = System.currentTimeMillis() + OVERLOAD_COOLDOWN_MS
                                repository.updateEnrichmentStatus(
                                    EnrichmentStatus.Waiting("Overloaded, waiting for a bite", resumesAt),
                                )
                                notificationManager.notify(
                                    NOTIFICATION_ID,
                                    statusNotification(
                                        "Overloaded, waiting for a bite",
                                        "Trying again in one minute",
                                    ),
                                )
                                delay(OVERLOAD_COOLDOWN_MS)
                            }
                            FailureKind.OTHER -> {
                                failed++
                                consecutiveFailures++
                                processed = true
                                showAlert(
                                    "Couldn't enrich ${item.input.title}",
                                    "Continuing with the next song. Tap to view debug logs.",
                                    openLogs = true,
                                )
                                if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                                    val message = "Paused after three songs failed in a row"
                                    repository.updateEnrichmentStatus(EnrichmentStatus.Failed(message))
                                    showAlert("Metadata enrichment paused", "$message. Tap to view debug logs.", true)
                                    return Result.failure()
                                }
                            }
                        }
                    }
                }
            }

            if (pending.size < PAGE_SIZE) break
        }

        retryDeferredSources(deferredSourceRetries.values.toList(), completed, total)
        val stillMissing = repository.observeEnrichmentRetries().first().size
        repository.updateEnrichmentStatus(EnrichmentStatus.Completed(completed, failed))
        notificationManager.notify(
            NOTIFICATION_ID,
            statusNotification(
                "Metadata enrichment complete",
                if (stillMissing == 0) "$completed songs enriched" else "$completed enriched • $stillMissing still need data",
            ),
        )
        return Result.success()
    }

    private suspend fun retryDeferredSources(
        retries: List<PendingEnrichment>,
        completed: Int,
        total: Int,
    ) {
        if (retries.isEmpty()) return
        notificationManager.notify(
            NOTIFICATION_ID,
            statusNotification("Redoing missing metadata", "${retries.size} songs moved to the end of the queue"),
        )
        retries.forEachIndexed { index, item ->
            runCatching {
                val outcome = repository.enrich(
                    songId = item.songId,
                    input = item.input,
                    batchCompleted = completed,
                    batchTotal = total,
                ) { song, step ->
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        progressNotification(
                            song.title,
                            song.artist,
                            "Retrying sources • $step",
                            index,
                            retries.size,
                        ),
                    )
                }.first
                repository.recordEnrichmentDiagnostics(
                    songId = item.songId,
                    title = outcome.searchLabel(item.input),
                    attempts = outcome.sourceAttempts,
                    missingFields = outcome.missingFields,
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Cooldown retry failed for ${item.input.title}", error)
            }
        }
    }

    private fun handleQueueFailure(error: Throwable): Result = when (classify(error)) {
        FailureKind.OFFLINE -> {
            showAlert("No connection", "Metadata enrichment will continue when you're online.")
            Result.retry()
        }
        FailureKind.OVERLOADED -> Result.retry()
        FailureKind.OTHER -> {
            showAlert("Metadata enrichment failed", "Tap to view debug logs.", openLogs = true)
            Result.failure()
        }
    }

    private fun classify(error: Throwable): FailureKind = when {
        error is MetadataNetworkException || error is IOException -> FailureKind.OFFLINE
        error is MetadataOverloadedException || error.message.orEmpty().contains("429") ||
            error.message.orEmpty().contains("too many", ignoreCase = true) ||
            error.message.orEmpty().contains("overload", ignoreCase = true) -> FailureKind.OVERLOADED
        else -> FailureKind.OTHER
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Metadata enrichment", NotificationManager.IMPORTANCE_LOW),
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Metadata enrichment alerts", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun foregroundInfo(title: String, text: String, completed: Int, total: Int): ForegroundInfo {
        val notification = Notification.Builder(applicationContext, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(total, completed, total <= 0)
            .setContentIntent(openAppIntent(false))
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun progressNotification(
        title: String,
        artist: String,
        step: String,
        completed: Int,
        total: Int,
    ): Notification = Notification.Builder(applicationContext, CHANNEL_PROGRESS)
        .setSmallIcon(android.R.drawable.stat_notify_sync)
        .setContentTitle(title)
        .setContentText("$artist • $step")
        .setSubText(if (total > 0) "${completed + 1} of $total" else "Metadata enrichment")
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .setProgress(total, completed, total <= 0)
        .setContentIntent(openAppIntent(false))
        .build()

    private fun statusNotification(title: String, text: String): Notification =
        Notification.Builder(applicationContext, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(false))
            .build()

    private fun showAlert(title: String, text: String, openLogs: Boolean = false) {
        notificationManager.notify(
            ALERT_NOTIFICATION_ID,
            Notification.Builder(applicationContext, CHANNEL_ALERTS)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent(openLogs))
                .build(),
        )
    }

    private fun openAppIntent(openLogs: Boolean): PendingIntent {
        val launchIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply { action = if (openLogs) ACTION_OPEN_LOGS else ACTION_OPEN_ENRICHMENT }
            ?: Intent()
        return PendingIntent.getActivity(
            applicationContext,
            if (openLogs) 2 else 1,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private enum class FailureKind { OFFLINE, OVERLOADED, OTHER }

    companion object {
        const val ACTION_OPEN_ENRICHMENT = "com.tanos.inami.action.OPEN_ENRICHMENT"
        const val ACTION_OPEN_LOGS = "com.tanos.inami.action.OPEN_LOGS"
        private const val PAGE_SIZE = 50
        private const val TAG = "MetadataEnrichment"
        private const val MAX_CONSECUTIVE_FAILURES = 3
        private const val OVERLOAD_COOLDOWN_MS = 60_000L
        private const val CHANNEL_PROGRESS = "metadata_enrichment"
        private const val CHANNEL_ALERTS = "metadata_enrichment_alerts"
        private const val NOTIFICATION_ID = 7_201
        private const val ALERT_NOTIFICATION_ID = 7_202

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = OneTimeWorkRequestBuilder<BatchMetadataWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                InamiConstants.WORK_ENRICHMENT,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}

private fun MetadataResult.searchLabel(input: MetadataInput): String {
    val resolvedArtist = artist?.takeIf { it.isNotBlank() } ?: input.artist
    val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: input.title
    return if (resolvedArtist.isBlank()) resolvedTitle else "$resolvedArtist — $resolvedTitle"
}
