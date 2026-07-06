package com.tanos.inami.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.deviceLanguageCode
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
import kotlinx.coroutines.flow.first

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

    override suspend fun doWork(): Result {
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
        controller.log("Translating ${pending.size} songs to \"$target\" ($cached already saved).")
        controller.begin(
            pending.map { TranslationBatchItem(songId = it.songId, title = it.title, artist = it.artist) },
        )
        if (pending.isEmpty()) {
            controller.complete(translated = 0, skipped = cached, failed = 0)
            return Result.success()
        }

        var translated = 0
        var skipped = 0
        var failed = 0
        pending.forEachIndexed { index, item ->
            if (controller.stopRequested) {
                controller.markStopped()
                controller.log("Stopped after ${translated + skipped + failed} of ${pending.size} songs.")
                return Result.success()
            }
            controller.updateStatus(item.title, done = index, total = pending.size)
            controller.updateItem(item.songId, TranslationItemState.TRANSLATING)
            try {
                when (val result = lyricsRepository.translate(item.songId, item.title, item.artist)) {
                    is InamiResult.Success -> {
                        translated++
                        controller.updateItem(
                            item.songId,
                            TranslationItemState.TRANSLATED,
                            detail = result.data.provider.label,
                        )
                    }
                    is InamiResult.Error -> {
                        val message = result.throwable.message ?: "Translation failed"
                        if (message.startsWith("Lyrics are already in")) {
                            skipped++
                            controller.updateItem(item.songId, TranslationItemState.SKIPPED, detail = message)
                        } else {
                            failed++
                            controller.updateItem(item.songId, TranslationItemState.FAILED, detail = message)
                            controller.log("${item.title}: $message", isError = true)
                        }
                    }
                    InamiResult.Loading -> Unit
                }
            } catch (error: CancellationException) {
                controller.markStopped()
                throw error
            }
        }

        controller.complete(translated, skipped + cached, failed)
        controller.log("Done — $translated translated, ${skipped + cached} skipped, $failed failed.")
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "inami_translation_batch"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<TranslationBatchWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
