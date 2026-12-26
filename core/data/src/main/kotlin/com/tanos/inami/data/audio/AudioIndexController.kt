package com.tanos.inami.data.audio

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.countOf
import com.tanos.inami.data.analysis.AudioIndexProbe
import com.tanos.inami.data.analysis.LoudnessProbe
import com.tanos.inami.data.work.AudioIndexWorker
import com.tanos.inami.database.AudioIndexVersion
import com.tanos.inami.database.SmartShuffleDao
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Singleton
class AudioIndexController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val smartShuffleDao: SmartShuffleDao,
    private val loudnessProbe: LoudnessProbe,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** Builds on first collection: WorkManager initialises on demand, and Application.onCreate must not pay for it. */
    val status: Flow<AudioIndexStatus> by lazy {
        combine(
            smartShuffleDao.audioIndexProgress(
                AudioIndexVersion.CURRENT,
                AudioIndexWorker.MAX_ATTEMPTS,
                AudioIndexProbe.MIN_DURATION_MS,
            ),
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(AudioIndexWorker.WORK_NAME),
        ) { progress, infos ->
            val state = infos.lastOrNull { !it.state.isFinished }?.state ?: infos.lastOrNull()?.state
            AudioIndexStatus(
                total = progress.songs,
                done = progress.done,
                skipped = progress.skipped,
                loudness = progress.loudness,
                tempoImpact = progress.tempo,
                brightness = progress.brightness,
                density = progress.density,
                running = state == WorkInfo.State.RUNNING,
                queued = state == WorkInfo.State.ENQUEUED || state == WorkInfo.State.BLOCKED,
            )
        }.distinctUntilChanged()
    }

    /**
     * The one way work is queued: startup waits for the app to settle, a scan and the button ask for an immediate run.
     * A settled library queues nothing, so no pass can sit "waiting" on songs that are already measured. `KEEP` means a
     * queued or running pass is never restarted.
     */
    suspend fun schedule(delaySeconds: Long = 0L) {
        if (pendingSongs() == 0) return
        enqueue(ExistingWorkPolicy.KEEP, delaySeconds)
    }

    /** Startup has no coroutine to wait on, and a broken queue must never crash the launch. */
    fun ensureScheduled() {
        scope.launch {
            runCatching { schedule(AUTO_DELAY_SECONDS) }
        }
    }

    private suspend fun pendingSongs(): Int {
        retryGivenUpOnceAfterUpgrade()
        return smartShuffleDao.audioIndexPending(
            AudioIndexVersion.CURRENT,
            AudioIndexWorker.MAX_ATTEMPTS,
            AudioIndexProbe.MIN_DURATION_MS,
        )
    }

    /** Once per analyzer version, so files it still cannot read are given up on again instead of looping. */
    private suspend fun retryGivenUpOnceAfterUpgrade() {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (preferences.getInt(KEY_RETRIED_VERSION, 0) >= AudioIndexVersion.CURRENT) return
        smartShuffleDao.clearStaleAnalysisAttempts(AudioIndexVersion.CURRENT)
        preferences.edit().putInt(KEY_RETRIED_VERSION, AudioIndexVersion.CURRENT).apply()
    }

    fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(AudioIndexWorker.WORK_NAME)
    }

    /**
     * Drops every measurement and the loudness cache, then queues the pass that fills them again. One owner, one call: a
     * screen that closes between the two steps cannot leave a cleared index with nothing scheduled.
     */
    suspend fun reset() {
        smartShuffleDao.clearTempoIndex()
        smartShuffleDao.clearLoudnessIndex()
        loudnessProbe.forgetAll()
        runCatching { schedule() }
    }

    private companion object {
        const val AUTO_DELAY_SECONDS = 20L
        const val PREFERENCES = "audio_index"
        const val KEY_RETRIED_VERSION = "retried_version"
    }

    private fun enqueue(policy: ExistingWorkPolicy, delaySeconds: Long) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(AudioIndexWorker.WORK_NAME, policy, AudioIndexWorker.request(delaySeconds))
    }

}

data class AudioIndexStatus(
    val total: Int,
    val done: Int,
    val skipped: Int,
    val loudness: Int,
    val tempoImpact: Int,
    val brightness: Int,
    val density: Int,
    val running: Boolean,
    val queued: Boolean,
) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    val remaining: Int get() = (total - done).coerceAtLeast(0)
    val isComplete: Boolean get() = total > 0 && done >= total
    val isWorking: Boolean get() = running || queued

    /** True only when a pass is in flight *and* songs are behind it: a queued no-op is not worth a row or a bar. */
    val passActive: Boolean get() = isWorking && remaining > 0

    val queuedLabel: String get() = "${countOf(remaining, "song")} to measure"
}
