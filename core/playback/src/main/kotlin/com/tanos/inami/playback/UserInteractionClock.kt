package com.tanos.inami.playback

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserInteractionClock @Inject constructor() {
    @Volatile var lastInteractionMs: Long = 0L
        private set

    fun mark() {
        lastInteractionMs = SystemClock.elapsedRealtime()
    }
}
