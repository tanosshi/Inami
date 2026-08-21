package com.tanos.inami.playback

sealed interface SleepTimerState {
    data object Inactive : SleepTimerState

    data class Running(val endUptimeMs: Long, val remainingMs: Long) : SleepTimerState

    data class Paused(val remainingMs: Long) : SleepTimerState

    data object EndOfTrack : SleepTimerState
}
