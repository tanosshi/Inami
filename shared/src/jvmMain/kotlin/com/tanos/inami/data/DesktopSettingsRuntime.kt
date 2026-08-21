package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.playback.SleepTimerState
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DesktopSettingsRuntime(
    private val player: DesktopPlaybackController,
    settings: Flow<AppSettings>,
) : SettingsRuntime {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutableSleepTimerState = MutableStateFlow(DesktopSleepTimerRestorationPolicy.stateAfterProcessRestart())
    override val sleepTimerState = mutableSleepTimerState.asStateFlow()

    private var settingsState = AppSettings()
    private var sleepJob: Job? = null
    private var automaticEvaluatorJob: Job? = null
    private var endAtEpochMs = 0L
    private var stopAtEndOfTrack = false
    private var automaticTimer = false

    init {
        player.setEndOfTrackStopHandler {
            if (stopAtEndOfTrack) {
                stopAtEndOfTrack = false
                mutableSleepTimerState.value = SleepTimerState.Inactive
                true
            } else {
                false
            }
        }
        scope.launch {
            settings.collect { value ->
                val old = settingsState
                settingsState = value
                player.applySettings(value)
                val automaticConfigChanged =
                    old.automaticSleepTimerEnabled != value.automaticSleepTimerEnabled ||
                        old.automaticSleepTimerSchedule != value.automaticSleepTimerSchedule ||
                        old.automaticSleepTimerBedtimeMinutes != value.automaticSleepTimerBedtimeMinutes
                if (automaticConfigChanged) {
                    restartAutomaticEvaluator()
                }
            }
        }
    }

    override fun startSleepTimer(durationMs: Long) {
        startTimer(durationMs, automatic = false)
    }

    override fun startSleepTimerAtEndOfTrack() {
        cancelSleepTimer()
        stopAtEndOfTrack = true
        mutableSleepTimerState.value = SleepTimerState.EndOfTrack
    }

    override fun extendSleepTimer(extraMs: Long) {
        val remaining = when (val state = mutableSleepTimerState.value) {
            is SleepTimerState.Running -> (endAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
            is SleepTimerState.Paused -> state.remainingMs
            else -> return
        } + extraMs.coerceAtLeast(0L)
        if (mutableSleepTimerState.value is SleepTimerState.Paused) {
            mutableSleepTimerState.value = SleepTimerState.Paused(remaining)
        } else startTimer(remaining, automaticTimer)
    }

    override fun pauseSleepTimer() {
        val running = mutableSleepTimerState.value as? SleepTimerState.Running ?: return
        sleepJob?.cancel()
        sleepJob = null
        val remaining = (endAtEpochMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
        mutableSleepTimerState.value = SleepTimerState.Paused(minOf(running.remainingMs, remaining))
    }

    override fun resumeSleepTimer() {
        val paused = mutableSleepTimerState.value as? SleepTimerState.Paused ?: return
        startTimer(paused.remainingMs, automaticTimer)
    }

    override fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        endAtEpochMs = 0L
        stopAtEndOfTrack = false
        automaticTimer = false
        mutableSleepTimerState.value = SleepTimerState.Inactive
    }

    override fun close() {
        automaticEvaluatorJob?.cancel()
        automaticEvaluatorJob = null
        cancelSleepTimer()
        player.setEndOfTrackStopHandler(null)
        scope.cancel()
    }

    private fun restartAutomaticEvaluator() {
        automaticEvaluatorJob?.cancel()
        automaticEvaluatorJob = null
        if (!settingsState.automaticSleepTimerEnabled) {
            if (automaticTimer) cancelSleepTimer()
            return
        }
        if (settingsState.automaticSleepTimerSchedule != AutomaticSleepTimerSchedule.MIDNIGHT) return
        automaticEvaluatorJob = scope.launch {
            while (true) {
                evaluateAutomaticBedtime()
                delay(AUTOMATIC_EVALUATION_INTERVAL_MS)
            }
        }
    }

    private fun evaluateAutomaticBedtime(now: ZonedDateTime = ZonedDateTime.now()) {
        if (!player.state.value.isPlaying || mutableSleepTimerState.value != SleepTimerState.Inactive) return
        val nowMinutes = now.hour * 60 + now.minute
        val bedtimeMinutes = settingsState.automaticSleepTimerBedtimeMinutes.coerceIn(0, MINUTES_PER_DAY - 1)
        if (!DesktopAutomaticSleepRules.isWithinBedtimeWindow(nowMinutes, bedtimeMinutes)) return
        val windowKey = DesktopAutomaticSleepRules.bedtimeWindowKey(
            localEpochDay = now.toLocalDate().toEpochDay(),
            nowMinutesOfDay = nowMinutes,
            bedtimeMinutes = bedtimeMinutes,
        )
        if (lastTriggeredBedtimeWindow == windowKey) return
        lastTriggeredBedtimeWindow = windowKey
        startTimer(1_000L, automatic = true)
    }

    private fun startTimer(durationMs: Long, automatic: Boolean) {
        sleepJob?.cancel()
        stopAtEndOfTrack = false
        automaticTimer = automatic
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        endAtEpochMs = System.currentTimeMillis() + safeDuration
        sleepJob = scope.launch {
            while (true) {
                val remaining = endAtEpochMs - System.currentTimeMillis()
                if (remaining <= 0L) break
                mutableSleepTimerState.value = SleepTimerState.Running(endAtEpochMs, remaining)
                delay(1_000L.coerceAtMost(remaining))
            }
            if (settingsState.sleepTimerFadeOut) player.fadeAndPause() else player.pause()
            mutableSleepTimerState.value = SleepTimerState.Inactive
            sleepJob = null
            automaticTimer = false
        }
    }

    private var lastTriggeredBedtimeWindow: Long? = null

    private companion object {
        const val AUTOMATIC_EVALUATION_INTERVAL_MS = 5_000L
        const val MINUTES_PER_DAY = 24 * 60
    }
}

internal object DesktopSleepTimerRestorationPolicy {
    fun stateAfterProcessRestart(): SleepTimerState = SleepTimerState.Inactive
}

internal object DesktopAutomaticSleepRules {
    private const val MINUTES_PER_DAY = 24 * 60
    private const val BEDTIME_WINDOW_MINUTES = 180

    fun isWithinBedtimeWindow(nowMinutesOfDay: Int, bedtimeMinutes: Int): Boolean =
        ((nowMinutesOfDay - bedtimeMinutes + MINUTES_PER_DAY) % MINUTES_PER_DAY) < BEDTIME_WINDOW_MINUTES

    fun bedtimeWindowKey(localEpochDay: Long, nowMinutesOfDay: Int, bedtimeMinutes: Int): Long =
        if (nowMinutesOfDay >= bedtimeMinutes) localEpochDay else localEpochDay - 1
}
