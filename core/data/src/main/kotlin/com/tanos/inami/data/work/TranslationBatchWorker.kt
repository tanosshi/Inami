package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TranslationBatchController
import com.tanos.inami.data.TranslationBatchItem
import com.tanos.inami.data.TranslationItemState
import com.tanos.inami.data.internal.resolveTargetLanguage
import com.tanos.inami.data.pendingTranslationCandidates
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.model.effectiveTranslationProviders
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/** Translates every cached lyric into the target language; cached translations are skipped without any network call. */
@HiltWorker
class TranslationBatchWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val lyricsRepository: LyricsRepository,
    private val settingsRepository: SettingsRepository,
    private val dao: MetadataCacheDao,
    private val controller: TranslationBatchController,
) : CoroutineWorker(appContext, params) {

    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result {
        val runId = inputData.getString(KEY_RUN_ID) ?: return Result.success()
        if (!controller.claimRun(runId)) return Result.success()
        ensureNotificationChannel()
        setForeground(foregroundInfo("Preparing your library", completed = 0, total = 0))
        val settings = settingsRepository.observeSettings().first()
        val providers = effectiveTranslationProviders(
            settings.translationProviderOrder,
            settings.translationProvidersEnabled,
        )
        if (providers.isEmpty()) {
            controller.log("No translation providers enabled — nothing to do.", isError = true)
            controller.complete(translated = 0, skipped = 0, failed = 0)
            return Result.success()
        }
        val target = resolveTargetLanguage(
            settings.translationTargetLanguage,
            deviceLanguageCode(applicationContext),
        )

        val candidates = dao.songsNeedingTranslation()
        // Songs already translated into the target never reach the providers.
        val pending = pendingTranslationCandidates(candidates, target)
        val cached = candidates.size - pending.size
        if (!controller.isCurrentRun(runId)) return Result.success()
        controller.log("Translating ${pending.size} songs to \"$target\" ($cached already saved).")
        controller.begin(
            pending.map { TranslationBatchItem(songId = it.songId, title = it.title, artist = it.artist) },
        )
        setForeground(
            foregroundInfo(
                text = if (pending.isEmpty()) "All translations are already saved" else "0 of ${pending.size} songs processed",
                completed = 0,
                total = pending.size,
            ),
        )
        if (pending.isEmpty()) {
            controller.complete(translated = 0, skipped = cached, failed = 0)
            return Result.success()
        }

        val translated = AtomicInteger()
        val skipped = AtomicInteger()
        val failed = AtomicInteger()
        val completed = AtomicInteger()
        val parallelism = translationSongParallelism(providers.size)
        controller.log("Running up to $parallelism songs at once across ${providers.size} providers.")

        try {
            pending.forEachBounded(parallelism) { item ->
                if (!controller.isCurrentRun(runId) || controller.stopRequested) {
                    throw CancellationException("Translation batch stopped")
                }
                controller.updateItem(item.songId, TranslationItemState.TRANSLATING)
                controller.updateStatus(item.title, done = completed.get(), total = pending.size)
                try {
                    val result = lyricsRepository.translate(item.songId, item.title, item.artist)
                    if (!controller.isCurrentRun(runId)) return@forEachBounded
                    when (result) {
                        is InamiResult.Success -> {
                            translated.incrementAndGet()
                            controller.updateItem(
                                item.songId,
                                TranslationItemState.TRANSLATED,
                                detail = result.data.provider.label,
                            )
                        }
                        is InamiResult.Error -> {
                            val alreadyTranslated = result.throwable.message
                                ?.startsWith("Lyrics are already in") == true
                            if (alreadyTranslated) {
                                skipped.incrementAndGet()
                                controller.updateItem(
                                    item.songId,
                                    TranslationItemState.SKIPPED,
                                    detail = "Lyrics already match the target language",
                                )
                            } else {
                                val message = result.throwable.toUserMessage("Translation failed")
                                failed.incrementAndGet()
                                controller.updateItem(item.songId, TranslationItemState.FAILED, detail = message)
                                controller.log("${item.title}: $message", isError = true)
                            }
                        }
                        InamiResult.Loading -> {
                            failed.incrementAndGet()
                            controller.updateItem(
                                item.songId,
                                TranslationItemState.FAILED,
                                detail = "Translation did not complete",
                            )
                        }
                    }
                } finally {
                    val done = completed.incrementAndGet()
                    if (controller.isCurrentRun(runId) && !controller.stopRequested) {
                        controller.updateStatus(currentTitle = "", done = done, total = pending.size)
                        setForeground(
                            foregroundInfo(
                                text = "$done of ${pending.size} songs processed",
                                completed = done,
                                total = pending.size,
                            ),
                        )
                    }
                }
            }
        } catch (error: CancellationException) {
            if (controller.isCurrentRun(runId)) {
                controller.markStopped()
                controller.log("Stopped after ${completed.get()} of ${pending.size} songs.")
            }
            throw error
        }

        if (!controller.isCurrentRun(runId)) return Result.success()
        controller.complete(translated.get(), skipped.get() + cached, failed.get())
        controller.log(
            "Done — ${translated.get()} translated, ${skipped.get() + cached} skipped, ${failed.get()} failed.",
        )
        return Result.success()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (notificationManager.getNotificationChannel(CHANNEL_ID) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Translation saving",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    private fun foregroundInfo(text: String, completed: Int, total: Int): ForegroundInfo {
        val notification = Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Saving translations")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(total, completed, total <= 0)
            .setContentIntent(openProgressIntent())
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun openProgressIntent(): PendingIntent {
        val launchIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply { action = ACTION_OPEN_PROGRESS }
            ?: Intent()
        return PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val WORK_NAME = "inami_translation_batch"
        const val ACTION_OPEN_PROGRESS = "com.tanos.inami.action.OPEN_TRANSLATION_PROGRESS"
        private const val KEY_RUN_ID = "translation_batch_run_id"
        private const val CHANNEL_ID = "inami_translation_saving"
        private const val NOTIFICATION_ID = 7_203

        fun enqueue(context: Context, runId: String) {
            val request = OneTimeWorkRequestBuilder<TranslationBatchWorker>()
                .setInputData(workDataOf(KEY_RUN_ID to runId))
                .setConstraints(NetworkWorkPolicies.translationConstraints())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}

internal fun translationSongParallelism(providerCount: Int): Int =
    (PROVIDER_REQUEST_BUDGET / providerCount.coerceAtLeast(1))
        .coerceIn(MIN_PARALLEL_SONGS, MAX_PARALLEL_SONGS)

internal suspend fun <T> List<T>.forEachBounded(
    parallelism: Int,
    action: suspend (T) -> Unit,
) = coroutineScope {
    val permits = Semaphore(parallelism.coerceAtLeast(1))
    map { item ->
        async {
            permits.withPermit { action(item) }
        }
    }.awaitAll()
    Unit
}

private const val PROVIDER_REQUEST_BUDGET = 12
private const val MIN_PARALLEL_SONGS = 2
private const val MAX_PARALLEL_SONGS = 4
