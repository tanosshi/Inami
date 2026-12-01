package com.tanos.inami.data.work

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import com.tanos.inami.data.analysis.AudioIndexProbe
import com.tanos.inami.data.analysis.LoudnessProbe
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
    private val loudnessProbe: LoudnessProbe,
) : CoroutineWorker(appContext, params) {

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
        // Battery saver is a preference, not a stop: the pass keeps going one song at a time instead of four.
        val slots = if (isPowerSaveMode()) Semaphore(1) else decodeSlots
        while (!isStopped && measured < MAX_SONGS_PER_RUN) {
            val batch = attempt {
                smartShuffleDao.audioIndexTargets(version, MAX_ATTEMPTS, AudioIndexProbe.MIN_DURATION_MS, BATCH_SIZE)
            }.orEmpty()
            if (batch.isEmpty()) break
            val previous = attempt {
                smartShuffleDao.tempoRows(batch.map { it.songId }).associateBy { it.songId }
            }.orEmpty()
            val loudness = loudnessFor(batch)
            val measuredLoudness = batch.mapNotNull { target -> loudness[target.songId]?.let { target.songId to it } }
            if (measuredLoudness.isNotEmpty()) attempt {
                val now = System.currentTimeMillis()
                smartShuffleDao.recordLoudness(
                    measuredLoudness.map { (songId, lufs) -> SongLoudnessEntity(songId, lufs, now) },
                )
            }
            val rows = batch.mapMeasured { target ->
                measureSong(target, previous[target.songId], version, loudness.containsKey(target.songId), slots)
            }
            val done = rows.filterNotNull()
            // A refused write is not the songs' fault: ending the run lets the retry budget decide, instead of counting
            // three failures against files that decoded fine.
            if (done.isNotEmpty() && attempt { smartShuffleDao.recordTempo(done) } == null) {
                writeFailed = true
                break
            }
            val measuredIds = done.mapTo(mutableSetOf()) { it.songId }
            batch.filter { it.songId !in measuredIds }.forEach { target ->
                failed++
                recordFailure(target, previous[target.songId])
            }
            measured += done.size
            // Nothing in this batch could be read: their attempts are counted, so move on instead of spinning.
            if (done.isEmpty()) break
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
        // A run that settled songs hands the rest straight back: the budget is wide enough for a library of any size, so a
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
        return if (retry) Result.retry() else Result.success()
    }

    private suspend fun progressOrNull() =
        attempt { smartShuffleDao.audioIndexProgress(AudioIndexVersion.CURRENT, MAX_ATTEMPTS, AudioIndexProbe.MIN_DURATION_MS).first() }

    /**
     * One song, one codec session. A song without a loudness value is not settled: it would rank on tempo and texture
     * alone, so the attempt is counted and the song comes back on a later run rather than being stamped complete.
     */
    private suspend fun measureSong(
        target: MediaTargetRow,
        previous: SongTempoEntity?,
        version: Int,
        hasLoudness: Boolean,
        slots: Semaphore,
    ): SongTempoEntity? {
        if (!hasLoudness) return null
        val uri = uriOf(target) ?: return null
        val analysis = attempt {
            // The slot is taken before the timeout starts: queueing behind other decodes is not a slow file.
            slots.withPermit {
                withTimeoutOrNull(ANALYSIS_TIMEOUT_MS) { audioIndexProbe.measure(uri, target.durationMs) }
            }
        } ?: return null
        return SongTempoEntity(
            songId = target.songId,
            bpm = analysis.bpm,
            confidence = analysis.confidence,
            measuredAtEpochMs = System.currentTimeMillis(),
            impact = analysis.impact,
            brightness = analysis.brightness,
            density = analysis.density,
            analysisVersion = version,
            analysisAttempts = 0,
        )
    }

    /**
     * Loudness already in the database is final: only a song without a row is decoded for it, one at a time because the
     * probe shares one persisted cache and one lock.
     */
    private suspend fun loudnessFor(batch: List<MediaTargetRow>): Map<Long, Double> {
        val known = LinkedHashMap<Long, Double>(batch.size)
        attempt { smartShuffleDao.loudnessRows(batch.map { it.songId }) }
            .orEmpty()
            .forEach { row -> known[row.songId] = row.lufs }
        val missing = batch
            .filter { it.songId !in known }
            .mapNotNull { target -> uriOf(target)?.let { uri -> LoudnessProbe.Target(target.songId, uri) } }
        if (missing.isEmpty()) return known
        if (attempt { loudnessProbe.measure(missing) } == null) return known
        missing.forEach { target ->
            loudnessProbe.cached(target.songId, target.uri)?.let { known[target.songId] = it }
        }
        return known
    }

    /** Counts a failed song, so a file that never decodes cannot keep the whole index busy. */
    private suspend fun recordFailure(target: MediaTargetRow, previous: SongTempoEntity?) {
        val base = previous ?: SongTempoEntity(
            songId = target.songId,
            bpm = 0.0,
            confidence = 0.0,
            measuredAtEpochMs = 0L,
        )
        attempt { smartShuffleDao.recordTempo(listOf(base.copy(analysisAttempts = base.analysisAttempts + 1))) }
    }

    private fun uriOf(target: MediaTargetRow): Uri? = runCatching { Uri.parse(target.mediaUri) }.getOrNull()

    private fun isPowerSaveMode(): Boolean =
        applicationContext.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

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

    private val decodeSlots = Semaphore(MAX_PARALLEL_DECODES)

    companion object {
        const val WORK_NAME = "audio-index"

        private const val TAG = "AudioIndex"
        private const val BATCH_SIZE = 8
        private const val MAX_SONGS_PER_RUN = 96
        private const val MAX_PARALLEL_DECODES = 4
        const val MAX_ATTEMPTS = 3
        private const val ANALYSIS_TIMEOUT_MS = 45_000L

        /** One request may hand the rest back this many times: 96 songs each, so a whole large library fits in one chain. */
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
