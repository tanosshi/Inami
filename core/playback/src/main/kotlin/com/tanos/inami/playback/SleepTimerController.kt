package com.tanos.inami.playback

import kotlinx.coroutines.flow.StateFlow

interface SleepTimerController {
    val state: StateFlow<SleepTimerState>

    fun start(durationMs: Long, fadeOut: Boolean = true)

    fun startEndOfTrack()

    fun extend(extraMs: Long)

    fun cancel()
}

sealed interface SleepTimerState {
    data object Inactive : SleepTimerState

    data class Running(val endUptimeMs: Long, val remainingMs: Long) : SleepTimerState

    data object EndOfTrack : SleepTimerState
}
