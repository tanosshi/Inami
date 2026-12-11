package com.tanos.inami.playback

import kotlinx.coroutines.flow.StateFlow

interface SleepTimerController {
    val state: StateFlow<SleepTimerState>

    fun start(durationMs: Long, fadeOut: Boolean = true)

    /** Pauses now, never waiting for the song to end; used by the automatic sleep timer. */
    fun pauseNow(fadeOut: Boolean = true)

    fun startEndOfTrack()

    fun extend(extraMs: Long)

    fun pause()

    fun resume()

    fun cancel()
}
