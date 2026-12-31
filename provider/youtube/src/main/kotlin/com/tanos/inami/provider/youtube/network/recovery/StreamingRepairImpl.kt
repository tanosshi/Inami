package com.tanos.inami.provider.youtube.network.recovery

import android.content.Context
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.SongSource
import com.tanos.inami.network.StreamingRepair
import com.tanos.inami.network.StreamingRepairState
import com.tanos.inami.network.StreamingRepairStep
import com.tanos.inami.network.YtDlpAutoResult
import com.tanos.inami.network.YtDlpUpdatePhase
import com.tanos.inami.network.YtDlpUpdateState
import com.tanos.inami.network.YtDlpUpdater
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.provider.youtube.network.newpipe.BUNDLED_RECIPE
import com.tanos.inami.provider.youtube.network.newpipe.YouTubeDirectClient
import com.tanos.inami.provider.youtube.network.newpipe.YouTubeRecipe
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Repairs YouTube playback without an app update. When songs keep failing it looks, in this order, for a client list
 * that plays them (the one in use, a newer published one, the one the app shipped) and for a newer yt-dlp. Whatever it
 * finds has to play a real song before it is kept. Once a day it also looks for a newer client list quietly.
 */
@Singleton
class StreamingRepairImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val health: YouTubeHealth,
    private val recipes: YouTubeRecipeStore,
    private val direct: YouTubeDirectClient,
    private val trial: YouTubeTrial,
    private val updater: YtDlpUpdater,
    private val connectivity: ConnectivityMonitor,
    private val player: Lazy<PlayerController>,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : StreamingRepair {
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val mutableState = MutableStateFlow(StreamingRepairState())
    override val state: StateFlow<StreamingRepairState> = mutableState.asStateFlow()
    private val single = Mutex()

    internal fun attach(scope: CoroutineScope) {
        scope.launch {
            health.alarms.collect { alarm ->
                if (System.currentTimeMillis() - prefs.getLong(KEY_REPAIRED_AT, 0L) !in 0 until REPAIR_COOLDOWN_MS) repair(alarm)
            }
        }
        scope.launch {
            delay(STARTUP_DELAY_MS)
            while (true) {
                keepFresh()
                delay(FRESHNESS_INTERVAL_MS)
            }
        }
    }

    override fun start() {
        if (mutableState.value.step.running) return
        appScope.launch {
            val obstacle = obstacleIn(settings.observeSettings().first())
            if (obstacle != null) {
                mutableState.value = StreamingRepairState(StreamingRepairStep.FAILED, message = obstacle)
                return@launch
            }
            publish(StreamingRepairStep.CHECKING)
            repair(YouTubeAlarm.SONGS, wait = true)
        }
    }

    private fun obstacleIn(current: AppSettings): String? = when {
        !current.streamingEnabled -> "Turn on YouTube, then try again"
        current.networking.isOffline -> "Turn off offline mode, then try again"
        !connectivity.isConnected.value -> "No internet connection"
        else -> null
    }

    /** One job at a time. Without [wait], a request while another job runs is dropped: it is about the same problem. */
    private suspend fun exclusively(wait: Boolean = false, job: suspend (AppSettings) -> Unit) {
        val current = settings.observeSettings().first()
        if (obstacleIn(current) != null) {
            if (mutableState.value.step.running && wait) mutableState.value = StreamingRepairState()
            return
        }
        if (wait) single.lock() else if (!single.tryLock()) return
        try {
            job(current)
        } catch (cancel: CancellationException) {
            mutableState.value = StreamingRepairState()
            throw cancel
        } catch (error: Exception) {
            Log.w(TAG, "YouTube upkeep stopped", error)
            if (mutableState.value.step.running) publish(StreamingRepairStep.FAILED, mutableState.value.afterFailures)
        } finally {
            single.unlock()
        }
    }

    internal suspend fun repair(alarm: YouTubeAlarm, wait: Boolean = false) = exclusively(wait) { current ->
        prefs.edit().putLong(KEY_REPAIRED_AT, System.currentTimeMillis()).apply()
        Log.i(TAG, "Repairing YouTube after repeated failures ($alarm)")
        val failed = health.failedSongs
        val song = failed.firstOrNull() ?: health.lastPlayedId ?: YouTubeTrial.REFERENCE_VIDEO
        val mayUpdate = current.ytDlpAutoUpdate.afterFailures
        if (alarm == YouTubeAlarm.TOOL) {
            when {
                mayUpdate && installNewerTool(afterFailures = true) && trial.toolWorks() -> finish(afterFailures = true, failed = emptyList())
                mutableState.value.step.running -> publish(StreamingRepairStep.FAILED)
                // Songs still play and there is nothing newer to install, so there is nothing to tell.
                else -> mutableState.value = StreamingRepairState()
            }
            return@exclusively
        }
        publish(StreamingRepairStep.CHECKING)
        val fixed = findWorkingRecipe(song) || (mayUpdate && installNewerTool(afterFailures = true) && trial.toolPlays(song))
        if (fixed) finish(afterFailures = true, failed) else publish(StreamingRepairStep.FAILED)
    }

    private suspend fun findWorkingRecipe(song: String): Boolean {
        direct.startAsNewVisitor()
        val used = recipes.current
        if (direct.plays(used, song) == true) return true
        val newer = newerRecipe()
        if (newer != null) publish(StreamingRepairStep.TESTING)
        val better = listOfNotNull(newer, BUNDLED_RECIPE.takeIf { it.revision != used.revision })
            .firstOrNull { direct.plays(it, song) == true } ?: return false
        recipes.adopt(better)
        // Going back to the shipped list must not end with the same broken one downloaded again tomorrow.
        if (better.revision < used.revision) recipes.turnDown(used)
        return true
    }

    /** Installs a newer yt-dlp if there is one. The updater tests it and keeps the old copy when the new one is worse. */
    private suspend fun installNewerTool(afterFailures: Boolean): Boolean = coroutineScope {
        val follow = launch { updater.state.collect { follow(it, afterFailures) } }
        try {
            val result = updater.updateAutomatically()
            // Unreachable is not an answer; the schedule asks again in an hour instead of in a day or a week.
            if (result != YtDlpAutoResult.UNREACHABLE) prefs.edit().putLong(KEY_TOOL_CHECKED_AT, System.currentTimeMillis()).apply()
            result == YtDlpAutoResult.UPDATED
        } finally {
            follow.cancel()
        }
    }

    private fun follow(update: YtDlpUpdateState, afterFailures: Boolean) {
        val step = when (update.phase) {
            YtDlpUpdatePhase.DOWNLOADING -> StreamingRepairStep.DOWNLOADING
            YtDlpUpdatePhase.VERIFYING, YtDlpUpdatePhase.INSTALLING -> StreamingRepairStep.INSTALLING
            YtDlpUpdatePhase.TESTING -> StreamingRepairStep.TESTING
            else -> return
        }
        publish(step, afterFailures, update.progress)
    }

    private suspend fun finish(afterFailures: Boolean, failed: List<String>) {
        health.repaired()
        publish(StreamingRepairStep.FIXED, afterFailures)
        if (failed.isNotEmpty()) playAgain(failed)
    }

    /** Only a song this repair was about; any other error on screen is not a reason to start music. */
    private suspend fun playAgain(failed: List<String>) = withContext(Dispatchers.Main) {
        val controller = player.get()
        val playing = controller.state.value
        val address = playing.currentSong?.takeIf { it.source == SongSource.STREAM }?.streamSourceUrl ?: return@withContext
        if (playing.playbackError != null && health.isOneOf(failed, address)) controller.retryCurrent()
    }

    private suspend fun keepFresh() = exclusively { current ->
        val now = System.currentTimeMillis()
        if (now - recipes.lastCheckMs !in 0 until RECIPE_INTERVAL_MS) replaceRecipeIfBetter()
        if (connectivity.isUnmetered.value && current.ytDlpAutoUpdate.isDue(prefs.getLong(KEY_TOOL_CHECKED_AT, 0L), now)) {
            if (installNewerTool(afterFailures = false)) {
                finish(afterFailures = false, failed = emptyList())
            } else if (mutableState.value.step.running) {
                publish(StreamingRepairStep.FAILED, afterFailures = false)
            }
        }
    }

    private suspend fun replaceRecipeIfBetter() {
        val newer = newerRecipe() ?: return
        when (direct.plays(newer, YouTubeTrial.REFERENCE_VIDEO)) {
            true -> recipes.adopt(newer)
            false -> if (direct.plays(recipes.current, YouTubeTrial.REFERENCE_VIDEO) == true) recipes.turnDown(newer)
            null -> Log.i(TAG, "No time to test YouTube recipe ${newer.revision}")
        }
    }

    private suspend fun newerRecipe(): YouTubeRecipe? = try {
        recipes.newer()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Log.i(TAG, "Couldn't look for a newer YouTube recipe: ${error.message}")
        null
    }

    private fun publish(step: StreamingRepairStep, afterFailures: Boolean = true, progress: Float? = null) {
        if (mutableState.value.step != step) PerfDiagnostics.event("stream_repair") { "step=$step afterFailures=$afterFailures" }
        mutableState.value = StreamingRepairState(step, afterFailures, progress)
    }

    private companion object {
        const val TAG = "StreamingRepair"
        const val PREFS = "inami_streaming_repair"
        const val KEY_REPAIRED_AT = "repairedAt"
        const val KEY_TOOL_CHECKED_AT = "toolCheckedAt"
        const val STARTUP_DELAY_MS = 20_000L
        const val FRESHNESS_INTERVAL_MS = 60 * 60_000L
        const val RECIPE_INTERVAL_MS = 24 * 60 * 60_000L
        const val REPAIR_COOLDOWN_MS = 60 * 60_000L
    }
}
