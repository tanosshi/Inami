package com.tanos.inami.data

import com.tanos.inami.playback.SleepTimerState
import kotlinx.coroutines.flow.StateFlow

interface SettingsRuntime : AutoCloseable {
    val sleepTimerState: StateFlow<SleepTimerState>

    fun startSleepTimer(durationMs: Long)

    fun startSleepTimerAtEndOfTrack()

    fun extendSleepTimer(extraMs: Long)

    fun pauseSleepTimer()

    fun resumeSleepTimer()

    fun cancelSleepTimer()

    override fun close()
}
