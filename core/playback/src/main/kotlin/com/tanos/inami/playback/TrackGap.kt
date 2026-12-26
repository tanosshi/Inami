package com.tanos.inami.playback

import android.content.Context
import android.os.PowerManager
import androidx.core.content.getSystemService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The silence before the next song. The player is paused for it, so to everyone else the music looks stopped:
 * whatever pauses for real has to [cancel] the wait, and the app shows [waiting] as playing.
 */
@Singleton
class TrackGap @Inject constructor(@ApplicationContext context: Context) {
    private val _waiting = MutableStateFlow(false)
    val waiting: StateFlow<Boolean> = _waiting.asStateFlow()

    private var job: Job? = null

    /** A paused player lets the phone fall asleep, and the next song would wait with it. */
    private val wakeLock by lazy {
        context.getSystemService<PowerManager>()
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "inami:track-gap")
            ?.apply { setReferenceCounted(false) }
    }

    fun start(scope: CoroutineScope, gapMs: Long, playNext: () -> Unit) {
        job?.cancel()
        _waiting.value = true
        wakeLock?.acquire(gapMs + WAKE_MARGIN_MS)
        job = scope.launch {
            delay(gapMs)
            playNext()
        }
    }

    /** The music goes on. The app hears of it a moment later and must not see a pause in between. */
    fun onPlaying(scope: CoroutineScope) {
        if (!_waiting.value) return
        job?.cancel()
        job = scope.launch {
            delay(PLAYING_REACHES_APP_MS)
            cancel()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        if (!_waiting.value) return
        _waiting.value = false
        wakeLock?.release()
    }

    private companion object {
        const val WAKE_MARGIN_MS = 2_000L
        const val PLAYING_REACHES_APP_MS = 250L
    }
}
