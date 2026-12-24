package com.tanos.inami.data.work

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.data.analysis.AudioIndexProbe
import com.tanos.inami.data.SoundPlaylistRepository
import com.tanos.inami.data.analysis.SongAnalysisRepository
import com.tanos.inami.data.analysis.UnsupportedAudioException
import com.tanos.inami.database.AudioIndexVersion
import com.tanos.inami.database.MediaTargetRow
import com.tanos.inami.database.SmartShuffleDao
import com.tanos.inami.database.SongLoudnessEntity
import com.tanos.inami.database.SongTempoEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Measures the audio of every song that is missing a measurement, or whose measurement predates
 * [AudioIndexVersion.CURRENT]. Loudness, tempo, impact, brightness and density of one song are written together and
 * stamped with the version they were computed under, so a song is analysed once and never again until the indexer
 * changes. A run that cannot finish hands the rest back to WorkManager, and a song that never decodes is given up on
 * after [MAX_ATTEMPTS] instead of holding the index hostage.
 */
@HiltWorker
class AudioIndexWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val smartShuffleDao: SmartShuffleDao,
    private val audioIndexProbe: AudioIndexProbe,
    private val songAnalysisRepository: SongAnalysisRepository,
    private val soundPlaylists: SoundPlaylistRepository,
) : CoroutineWorker(appContext, params) {

    private val notificationManager =
        applicationContext.getSystemService(NotificationManager::class.java)

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo("Preparing audio index", 0, 0)

    override suspend fun doWork(): Result {
        val version = AudioIndexVersion.CURRENT
        val start = progressOrNull() ?: run {
            Log.w(TAG, "could not read the index")
            return if (runAttemptCount < TRANSIENT_ATTEMPTS) Result.retry() else Result.success()
        }
        val startedAt = System.currentTimeMillis()
        var measured = 0
        var failed = 0
        var writeFailed = false
        var foreground = false
        // Battery saver is a preference, not a stop: the pass keeps going one song at a time instead of four.
        val slots = if (isPowerSaveMode()) Semaphore(1) else decodeSlots
        val runStarted = SystemClock.elapsedRealtime()
        while (!isStopped && SystemClock.elapsedRealtime() - runStarted < RUN_TIME_BUDGET_MS) {
            val batch = attempt {
                smartShuffleDao.audioIndexTargets(version, MAX_ATTEMPTS, AudioIndexProbe.MIN_DURATION_MS, BATCH_SIZE)
            }.orEmpty()
            if (batch.isEmpty()) break
            foreground = enterForeground(start.songs, start.done + measured) || foreground
            val previous = attempt {
                smartShuffleDao.tempoRows(batch.map { it.songId }).associateBy { it.songId }
            }.orEmpty()
            val knownLoudness = attempt { smartShuffleDao.loudnessRows(batch.map { it.songId }) }
                .orEmpty()
                .associate { it.songId to it.lufs }
            // of memory, and a batch written only at its end lost every song in it, so the index never moved.
            val outcomes = batch.mapMeasured { target ->
                indexSong(target, previous[target.songId], version, knownLoudness[target.songId], slots)
            }
            measured += outcomes.count { it == SongOutcome.MEASURED }
            failed += outcomes.count { it == SongOutcome.FAILED }
            // A refused write is not the songs' fault: ending the run lets the retry budget decide.
            if (SongOutcome.WRITE_FAILED in outcomes) {
                writeFailed = true
                break
            }
            // Nothing in this batch could be read: their attempts are counted, so move on instead of spinning.
            if (SongOutcome.MEASURED !in outcomes) break
        }
        val end = progressOrNull() ?: run {
            Log.w(TAG, "could not read the index after measuring")
            return Result.success()
        }
        val progressed = end.done > start.done
        Log.d(
            TAG,
            "measured=$measured failed=$failed in ${System.currentTimeMillis() - startedAt} ms, " +
                "done=${end.done}/${end.songs} skipped=${end.skipped}",
        )
        // big import is never abandoned at a fixed count. A run that only burned attempts (files that cannot be read) gets
        // the stall budget instead, and its songs drop out after MAX_ATTEMPTS, so that chain always ends.
        val workLeft = end.done < end.songs
        val retry = !isStopped && workLeft && when {
            progressed -> runAttemptCount < LIBRARY_RUN_BUDGET
            writeFailed -> runAttemptCount < TRANSIENT_ATTEMPTS
            failed > 0 || measured > 0 -> runAttemptCount < STALL_RUN_BUDGET
            else -> runAttemptCount < TRANSIENT_ATTEMPTS
        }
        if (workLeft && !retry) Log.w(TAG, "stopped with ${end.songs - end.done} songs left; the next scan or launch resumes")
        if (measured > 0 && !retry) soundPlaylists.refreshInBackground()
        return if (retry) Result.retry() else Result.success()
    }

    private suspend fun progressOrNull() =
        attempt { smartShuffleDao.audioIndexProgress(AudioIndexVersion.CURRENT, MAX_ATTEMPTS, AudioIndexProbe.MIN_DURATION_MS).first() }

    private enum class SongOutcome { MEASURED, FAILED, WRITE_FAILED }

    private suspend fun indexSong(
        target: MediaTargetRow,
        previous: SongTempoEntity?,
        version: Int,
        knownLoudness: Double?,
        slots: Semaphore,
    ): SongOutcome {
        val uri = uriOf(target) ?: return failed(target, previous, giveUp = true, "unparseable uri", 0L)
        val startedAt = SystemClock.elapsedRealtime()
        val outcome: kotlin.Result<AudioIndexProbe.Measurement?>? = slots.withPermit {
            withTimeoutOrNull(ANALYSIS_TIMEOUT_MS) {
                try {
                    kotlin.Result.success(audioIndexProbe.measure(uri, target.durationMs))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    kotlin.Result.failure(failure)
                }
            }
        }
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        val analysis = outcome?.getOrNull() ?: return failed(
            target,
            previous,
            giveUp = outcome?.exceptionOrNull() is UnsupportedAudioException,
            when {
                outcome == null -> "timed out after ${ANALYSIS_TIMEOUT_MS / 1_000} s"
                outcome.isFailure -> outcome.exceptionOrNull().toString()
                else -> "too little audio decoded"
            },
            elapsed,
        )
        val now = System.currentTimeMillis()
        val row = SongTempoEntity(
            songId = target.songId,
            bpm = analysis.bpm,
            confidence = analysis.confidence,
            measuredAtEpochMs = now,
            impact = analysis.impact,
            brightness = analysis.brightness,
            density = analysis.density,
            levels = analysis.levels,
            introLevels = analysis.introLevels,
            outroLevels = analysis.outroLevels,
            beatAnchors = analysis.beatAnchors,
            analysisVersion = version,
            analysisAttempts = 0,
        )
        val written = attempt {
            if (knownLoudness == null) {
                smartShuffleDao.recordLoudness(listOf(SongLoudnessEntity(target.songId, analysis.loudnessDbfs, now)))
            }
            smartShuffleDao.recordTempo(listOf(row))
            if (target.durationMs <= 0L) smartShuffleDao.fillUnknownDuration(target.songId, analysis.durationMs)
        }
        songAnalysisRepository.invalidate(target.songId)
        Log.d(TAG, "song=${target.songId} ${target.durationMs / 1_000} s audio indexed in $elapsed ms")
        return if (written == null) SongOutcome.WRITE_FAILED else SongOutcome.MEASURED
    }

    /** [giveUp] skips the remaining attempts for a file that will never be readable, so it cannot cost more runs. */
    private suspend fun failed(
        target: MediaTargetRow,
        previous: SongTempoEntity?,
        giveUp: Boolean,
        reason: String,
        elapsedMs: Long,
    ): SongOutcome {
        Log.w(TAG, "song=${target.songId} failed after $elapsedMs ms (attempt ${(previous?.analysisAttempts ?: 0) + 1}): $reason")
        recordFailure(target, previous, giveUp)
        return SongOutcome.FAILED
    }


    /** Counts a failed song, so a file that never decodes cannot keep the whole index busy. */
    private suspend fun recordFailure(target: MediaTargetRow, previous: SongTempoEntity?, giveUp: Boolean) {
        val base = previous ?: SongTempoEntity(
            songId = target.songId,
            bpm = 0.0,
            confidence = 0.0,
            measuredAtEpochMs = 0L,
        )
        val attempts = if (giveUp) MAX_ATTEMPTS else base.analysisAttempts + 1
        attempt { smartShuffleDao.recordTempo(listOf(base.copy(analysisAttempts = attempts))) }
    }

    private fun uriOf(target: MediaTargetRow): Uri? = runCatching { Uri.parse(target.mediaUri) }.getOrNull()

    private suspend fun enterForeground(total: Int, done: Int): Boolean = try {
        setForeground(foregroundInfo("Indexing audio", done, total))
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "could not enter the foreground", error)
        false
    }

    private fun foregroundInfo(title: String, done: Int, total: Int): ForegroundInfo {
        ensureChannel()
        val builder = Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
            .setContentTitle(title)
            .setContentText(if (total > 0) "$done of $total songs" else "Preparing")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
        if (total > 0) {
            builder.setProgress(total, done.coerceIn(0, total), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        launchIntent()?.let(builder::setContentIntent)
        builder.addAction(
            Notification.Action.Builder(
                null,
                "Cancel",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
            ).build(),
        )
        val notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Audio index", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun launchIntent(): PendingIntent? =
        applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
            ?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                PendingIntent.getActivity(
                    applicationContext,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }

    private fun isPowerSaveMode(): Boolean =
        applicationContext.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    private fun isLowRamDevice(): Boolean =
        applicationContext.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true

    private suspend fun <T, R : Any> List<T>.mapMeasured(block: suspend (T) -> R?): List<R?> = coroutineScope {
        map { item -> async { block(item) } }.awaitAll()
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private val decodeSlots = Semaphore(
        Runtime.getRuntime().availableProcessors().coerceAtLeast(1).let { cores ->
            if (isLowRamDevice()) minOf(cores, LOW_RAM_DECODES)
            else minOf(cores, MAX_PARALLEL_DECODES)
        },
    )

    companion object {
        const val WORK_NAME = "audio-index"

        private const val TAG = "AudioIndex"
        private const val BATCH_SIZE = 8
        /**
         * A run hands the rest back before JobScheduler's ten-minute limit, which applies whenever Android refuses the
         * foreground service. A song count capped runs instead, and each hand-back can wait minutes for the job's turn.
         */
        private const val RUN_TIME_BUDGET_MS = 8 * 60_000L
        private const val CHANNEL_ID = "audio_index"
        private const val NOTIFICATION_ID = 0x4149
        private const val MAX_PARALLEL_DECODES = 4
        private const val LOW_RAM_DECODES = 2
        const val MAX_ATTEMPTS = 3
        private const val ANALYSIS_TIMEOUT_MS = 45_000L

        /** One request may hand the rest back this many times, so a whole large library fits in one chain. */
        private const val LIBRARY_RUN_BUDGET = 200
        private const val STALL_RUN_BUDGET = 4
        private const val TRANSIENT_ATTEMPTS = 2

        fun request(delaySeconds: Long = 0L): OneTimeWorkRequest {
            val builder = OneTimeWorkRequestBuilder<AudioIndexWorker>()
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            if (delaySeconds > 0L) builder.setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            return builder.build()
        }
    }
}
