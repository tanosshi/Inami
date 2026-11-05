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
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentCategoryProgress
import com.tanos.inami.data.EnrichmentCategoryState
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.work.NetworkWorkPolicies
import com.tanos.inami.data.SkipEnrichmentException
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.providerCategory
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

@HiltWorker
class BatchMetadataWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: MetadataRepository,
    private val settings: EnrichmentSettings,
    private val songSource: EnrichmentSongSource,
) : CoroutineWorker(appContext, params) {

    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)
    @Volatile
    private var activeRunId: String? = null

    @Volatile
    private var completedBeforeStop: Int = 0

    @Volatile
    private var failedBeforeStop: Int = 0

    override suspend fun doWork(): Result {
        val manualRun = inputData.getBoolean(KEY_MANUAL_RUN, false)
        if (!manualRun && !settings.observeAutoEnrichEnabled().first()) return Result.success()
        val runId = inputData.getString(KEY_RUN_ID) ?: id.toString()
        activeRunId = runId
        currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause is CancellationException) finishStoppedRun()
        }
        val categories = inputData.getStringArray(KEY_CATEGORIES)?.mapNotNullTo(mutableSetOf()) { name ->
            runCatching { CustomProviderCategory.valueOf(name) }.getOrNull()
        }
        val options = settings.observeOptions().first()
            .filterTo(mutableSetOf()) { categories == null || it.providerCategory in categories }
        val customProviders = settings.observeCustomProviders().first()
            .filter { it.enabled && (categories == null || it.category in categories) }
        val requestedCategories = (options.map { it.providerCategory.name.lowercase() } +
            customProviders.map { it.category.name.lowercase() }).toSet()
        val candidateTotal = repository.observeCountNeedingEnrichment().first()
        val onlineOnly = settings.observeAutoEnrichOnlineOnly().first()
        val total = candidateTotal
        repository.startEnrichmentRun(runId, requestedCategories, total)
        if (options.isEmpty() && customProviders.isEmpty()) {
            repository.updateEnrichmentStatus(
                EnrichmentStatus.Failed("Choose at least one metadata provider first", runId = runId),
            )
            repository.finishEnrichmentRun(runId, EnrichmentRunState.FAILED, 0, 0)
            clearCursor(runId)
            return Result.success()
        }

        ensureChannels()
        setForeground(foregroundInfo("Preparing your library", "Metadata enrichment is starting", 0, 0))
        var completed = cursorPreferences.getInt(completedKey(runId), 0)
        var failed = cursorPreferences.getInt(failedKey(runId), 0)
        var consecutiveFailures = 0
        var cursor = cursorPreferences.getLong(cursorKey(runId), 0L)
        while (true) {
            val pending = runCatching {
                songSource.songsNeedingEnrichmentAfter(
                    afterSongId = cursor,
                    limit = PAGE_SIZE,
                    onlineOnly = onlineOnly,
                )
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                return handleQueueFailure(error, runId)
            }
            if (pending.isEmpty()) break
            val pageLastSongId = pending.maxOf(PendingEnrichment::songId)
            if (pageLastSongId <= cursor) break
            // Several songs at once: each spends most of its time waiting on providers, and the per-host rate
            // limits keep the combined traffic polite.
            for (chunk in pending.chunked(PARALLEL_SONGS)) {
                val outcomes = try {
                    coroutineScope {
                        chunk.map { item ->
                            async {
                                enrichItem(runId, item, requestedCategories, options, categories, completed, total)
                            }
                        }.awaitAll()
                    }
                } catch (error: CancellationException) {
                    chunk.forEach { updateCategories(runId, it, requestedCategories, EnrichmentCategoryState.CANCELLED) }
                    repository.finishEnrichmentRun(runId, EnrichmentRunState.CANCELLED, completed, failed)
                    activeRunId = null
                    clearCursor(runId)
                    throw error
                }
                for ((item, outcome) in chunk.zip(outcomes)) {
                    when (outcome) {
                        ItemOutcome.ENRICHED -> {
                            completed++
                            completedBeforeStop = completed
                            cursorPreferences.edit().putInt(completedKey(runId), completed).apply()
                            consecutiveFailures = 0
                        }
                        ItemOutcome.SKIPPED -> Unit
                        ItemOutcome.OFFLINE -> {
                            repository.updateEnrichmentStatus(
                                EnrichmentStatus.Waiting("No connection", System.currentTimeMillis(), runId),
                            )
                            showAlert("No connection", "Metadata enrichment will continue when you're online.")
                            return Result.retry()
                        }
                        ItemOutcome.FAILED -> {
                            failed++
                            failedBeforeStop = failed
                            cursorPreferences.edit().putInt(failedKey(runId), failed).apply()
                            consecutiveFailures++
                            showAlert(
                                "Couldn't enrich ${item.input.title}",
                                "Continuing with the next song. Tap to view debug logs.",
                                openLogs = true,
                            )
                            if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                                val message = "Paused after three songs failed in a row"
                                repository.updateEnrichmentStatus(
                                    EnrichmentStatus.Failed(message, runId = runId, failedCount = failed),
                                )
                                repository.finishEnrichmentRun(runId, EnrichmentRunState.FAILED, completed, failed)
                                showAlert("Metadata enrichment paused", "$message. Tap to view debug logs.", true)
                                clearCursor(runId)
                                return Result.failure()
                            }
                        }
                    }
                }
            }
            cursor = pageLastSongId
            cursorPreferences.edit().putLong(cursorKey(runId), cursor).apply()
            setProgress(workDataOf(KEY_CURSOR to cursor, KEY_COMPLETED to completed))
        }

        val stillMissing = repository.observeEnrichmentRetries().first().size
        repository.updateEnrichmentStatus(EnrichmentStatus.Completed(completed, failed, runId))
        repository.finishEnrichmentRun(
            runId = runId,
            state = if (failed > 0 || stillMissing > 0) {
                EnrichmentRunState.COMPLETED_WITH_WARNINGS
            } else {
                EnrichmentRunState.COMPLETED
            },
            completedSongs = completed,
            failedSongs = failed,
        )
        activeRunId = null
        clearCursor(runId)
        notificationManager.notify(
            NOTIFICATION_ID,
            statusNotification(
                "Metadata enrichment complete",
                if (stillMissing == 0) "$completed songs enriched" else "$completed enriched • $stillMissing still need data",
            ),
        )
        return Result.success()
    }

    private val cursorPreferences by lazy {
        appContext.getSharedPreferences(CURSOR_PREFERENCES, Context.MODE_PRIVATE)
    }

    private fun clearCursor(runId: String) {
        cursorPreferences.edit()
            .remove(cursorKey(runId))
            .remove(completedKey(runId))
            .remove(failedKey(runId))
            .apply()
    }

    private fun cursorKey(runId: String) = "$runId:cursor"
    private fun completedKey(runId: String) = "$runId:completed"
    private fun failedKey(runId: String) = "$runId:failed"

    private fun finishStoppedRun() {
        activeRunId?.let { runId ->
            repository.finishEnrichmentRun(
                runId = runId,
                state = EnrichmentRunState.CANCELLED,
                completedSongs = completedBeforeStop,
                failedSongs = failedBeforeStop,
            )
            clearCursor(runId)
        }
        activeRunId = null
    }

    private enum class ItemOutcome { ENRICHED, SKIPPED, OFFLINE, FAILED }

    /** One song's attempt; an overloaded provider waits out its cooldown and tries the same song again. */
    private suspend fun enrichItem(
        runId: String,
        item: PendingEnrichment,
        requestedCategories: Set<String>,
        options: Set<MetadataEnricherOption>,
        categories: Set<CustomProviderCategory>?,
        completed: Int,
        total: Int,
    ): ItemOutcome {
        updateCategories(runId, item, requestedCategories, EnrichmentCategoryState.RUNNING)
        while (true) {
            try {
                val outcome = repository.enrich(
                    songId = item.songId,
                    input = item.input,
                    batchCompleted = completed,
                    batchTotal = total,
                    options = options,
                    customProviderCategories = categories,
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
                repository.recordEnrichmentDiagnostics(
                    songId = item.songId,
                    title = outcome.searchLabel(item.input),
                    attempts = outcome.sourceAttempts,
                    missingFields = outcome.missingFields,
                )
                requestedCategories.forEach { category ->
                    val missing = categoryMissing(category, outcome.missingFields)
                    updateCategory(
                        runId = runId,
                        item = item,
                        category = category,
                        state = if (missing) EnrichmentCategoryState.NO_MATCH else EnrichmentCategoryState.SUCCESSFUL,
                        reason = if (missing) "No matching $category data" else null,
                    )
                }
                return ItemOutcome.ENRICHED
            } catch (error: SkipEnrichmentException) {
                updateCategories(runId, item, requestedCategories, EnrichmentCategoryState.SKIPPED)
                return ItemOutcome.SKIPPED
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to enrich ${item.input.artist} - ${item.input.title}", error)
                when (classify(error)) {
                    FailureKind.OFFLINE -> {
                        updateCategories(
                            runId,
                            item,
                            requestedCategories,
                            EnrichmentCategoryState.RETRYING,
                            reason = "No connection",
                            retrySafe = true,
                        )
                        return ItemOutcome.OFFLINE
                    }
                    FailureKind.OVERLOADED -> {
                        val resumesAt = System.currentTimeMillis() + OVERLOAD_COOLDOWN_MS
                        updateCategories(
                            runId,
                            item,
                            requestedCategories,
                            EnrichmentCategoryState.RETRYING,
                            reason = "Provider overloaded",
                            retrySafe = true,
                        )
                        repository.updateEnrichmentStatus(
                            EnrichmentStatus.Waiting("Overloaded, waiting for a little bit", resumesAt, runId),
                        )
                        notificationManager.notify(
                            NOTIFICATION_ID,
                            statusNotification("Overloaded, waiting for a little bit", "Trying again in one minute"),
                        )
                        delay(OVERLOAD_COOLDOWN_MS)
                    }
                    FailureKind.OTHER -> {
                        updateCategories(
                            runId,
                            item,
                            requestedCategories,
                            EnrichmentCategoryState.FAILED,
                            reason = "Provider request failed",
                        )
                        return ItemOutcome.FAILED
                    }
                }
            }
        }
    }

    private fun updateCategories(
        runId: String,
        item: PendingEnrichment,
        categories: Set<String>,
        state: EnrichmentCategoryState,
        reason: String? = null,
        retrySafe: Boolean = false,
    ) {
        categories.forEach { category ->
            updateCategory(runId, item, category, state, reason, retrySafe)
        }
    }

    private fun updateCategory(
        runId: String,
        item: PendingEnrichment,
        category: String,
        state: EnrichmentCategoryState,
        reason: String? = null,
        retrySafe: Boolean = false,
    ) {
        repository.updateEnrichmentCategory(
            runId,
            EnrichmentCategoryProgress(
                songId = item.songId,
                songTitle = item.input.title,
                category = category,
                state = state,
                reason = reason,
                retrySafe = retrySafe,
                attempt = runAttemptCount + 1,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    private fun categoryMissing(category: String, missingFields: List<String>): Boolean {
        val missing = missingFields.map(String::lowercase)
        return when (category) {
            "lyrics" -> missing.any { "lyric" in it || "translation" in it }
            "artwork" -> missing.any { "artwork" in it || "cover" in it }
            "artist_image" -> missing.any { "artist image" in it || "artist_image" in it }
            "comments" -> missing.any { "comment" in it }
            "tags" -> missing.any {
                "genre" in it || "album" in it || "artist" in it || "release" in it || "title" in it
            }
            else -> missing.any { category in it }
        }
    }

    private fun handleQueueFailure(error: Throwable, runId: String): Result = when (classify(error)) {
        FailureKind.OFFLINE -> {
            repository.finishEnrichmentRun(runId, EnrichmentRunState.WAITING, 0, 0)
            showAlert("No connection", "Metadata enrichment will continue when you're online.")
            Result.retry()
        }
        FailureKind.OVERLOADED -> {
            repository.finishEnrichmentRun(runId, EnrichmentRunState.WAITING, 0, 0)
            Result.retry()
        }
        FailureKind.OTHER -> {
            repository.finishEnrichmentRun(runId, EnrichmentRunState.FAILED, 0, 1)
            clearCursor(runId)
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
        private const val PAGE_SIZE = 250
        private const val TAG = "MetadataEnrichment"
        private const val MAX_CONSECUTIVE_FAILURES = 3
        private const val PARALLEL_SONGS = 4
        private const val OVERLOAD_COOLDOWN_MS = 60_000L
        private const val CHANNEL_PROGRESS = "metadata_enrichment"
        private const val CHANNEL_ALERTS = "metadata_enrichment_alerts"
        private const val NOTIFICATION_ID = 7_201
        private const val ALERT_NOTIFICATION_ID = 7_202

        private const val KEY_MANUAL_RUN = "manual_run"
        private const val KEY_CATEGORIES = "categories"
        private const val KEY_RUN_ID = "run_id"
        private const val KEY_CURSOR = "cursor_song_id"
        private const val KEY_COMPLETED = "completed"
        private const val CURSOR_PREFERENCES = "metadata_enrichment_cursors"

        fun enqueue(
            context: Context,
            manualRun: Boolean = false,
            categories: Set<CustomProviderCategory>? = null,
            runId: String = UUID.randomUUID().toString(),
        ): String {
            val constraints = NetworkWorkPolicies.enrichmentConstraints()
            val inputData = if (categories == null) {
                workDataOf(
                    KEY_MANUAL_RUN to manualRun,
                    KEY_RUN_ID to runId,
                )
            } else {
                workDataOf(
                    KEY_MANUAL_RUN to manualRun,
                    KEY_CATEGORIES to categories.map { it.name }.toTypedArray(),
                    KEY_RUN_ID to runId,
                )
            }
            val request = OneTimeWorkRequestBuilder<BatchMetadataWorker>()
                .setInputData(inputData)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                InamiConstants.WORK_ENRICHMENT,
                NetworkWorkPolicies.enrichmentExistingWorkPolicy,
                request,
            )
            return runId
        }
    }
}

private fun MetadataResult.searchLabel(input: MetadataInput): String {
    val resolvedArtist = (artist?.takeIf { it.isNotBlank() } ?: input.artist).unescapeHtml()
    val resolvedTitle = (title?.takeIf { it.isNotBlank() } ?: input.title).unescapeHtml()
    return if (resolvedArtist.isBlank()) resolvedTitle else "$resolvedArtist — $resolvedTitle"
}
