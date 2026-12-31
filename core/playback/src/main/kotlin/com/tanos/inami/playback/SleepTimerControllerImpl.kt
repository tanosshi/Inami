package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import android.os.SystemClock

@Singleton
class SleepTimerControllerImpl @Inject constructor(
    @param:Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    @param:Dispatcher(InamiDispatcher.Main) private val mainDispatcher: CoroutineDispatcher,
) : SleepTimerController {

    /** Not the clock on the screen: that one jumps when the time is changed. */
    internal var now: () -> Long = SystemClock::elapsedRealtime

    private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private var job: Job? = null

    @Volatile private var player: Player? = null
    @Volatile private var endAtUptimeMs: Long = 0L
    @Volatile private var fadeOut: Boolean = true
    @Volatile private var pauseAtEndOfTrack: Boolean = false
    @Volatile private var pausing: Boolean = false

    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Inactive)
    override val state = _state.asStateFlow()

    fun attach(player: Player) {
        this.player = player
        player.addListener(endOfTrackListener)
    }

    override fun start(durationMs: Long, fadeOut: Boolean) {
        cancel()
        this.fadeOut = fadeOut
        endAtUptimeMs = now() + durationMs
        job = scope.launch {
            while (true) {
                countDown()
                val finishingSong = withContext(mainDispatcher) {
                    if (shouldFinishSong()) {
                        pauseAtEndOfTrack = true
                        _state.value = SleepTimerState.EndOfTrack
                        true
                    } else {
                        if (fadeOut) fadeAndPause(isExtended = { endAtUptimeMs > now() }) else player?.pause()
                        false
                    }
                }
                if (finishingSong) return@launch
                // Time added during the fade keeps the music going.
                if (endAtUptimeMs <= now()) break
            }
            _state.value = SleepTimerState.Inactive
        }
    }

    private suspend fun countDown() {
        while (true) {
            val remaining = endAtUptimeMs - now()
            if (remaining <= 0) return
            _state.value = SleepTimerState.Running(endAtUptimeMs, remaining)
            delay(TICK_MS)
        }
    }


    override fun pauseNow(fadeOut: Boolean) {
        if (pausing) return
        cancel()
        this.fadeOut = fadeOut
        job = scope.launch {
            withContext(mainDispatcher) { if (fadeOut) fadeAndPause() else player?.pause() }
        }
    }

    /** A song that ends within a few minutes is played to its end instead of being cut off mid-phrase. */
    private fun shouldFinishSong(): Boolean {
        val active = player ?: return false
        if (!active.isPlaying || active.repeatMode == Player.REPEAT_MODE_ONE) return false
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: return false
        val leftMs = ((duration - active.currentPosition) / active.playbackParameters.speed).toLong()
        return leftMs in 1L..FINISH_SONG_WITHIN_MS
    }

    override fun startEndOfTrack() {
        cancel()
        pauseAtEndOfTrack = true
        _state.value = SleepTimerState.EndOfTrack
    }

    override fun pause() {
        if (_state.value !is SleepTimerState.Running) return
        job?.cancel()
        job = null
        _state.value = SleepTimerState.Paused((endAtUptimeMs - now()).coerceAtLeast(0L))
    }

    override fun resume() {
        val paused = _state.value as? SleepTimerState.Paused ?: return
        start(paused.remainingMs, fadeOut)
    }

    override fun extend(extraMs: Long) {
        val current = _state.value
        if (current is SleepTimerState.Paused) {
            _state.value = SleepTimerState.Paused(current.remainingMs + extraMs)
        } else if (current is SleepTimerState.Running) {
            endAtUptimeMs += extraMs
            _state.value = SleepTimerState.Running(
                endAtUptimeMs,
                endAtUptimeMs - now(),
            )
        }
    }

    override fun cancel() {
        job?.cancel()
        job = null
        pauseAtEndOfTrack = false
        _state.value = SleepTimerState.Inactive
    }

    fun release() {
        cancel()
        player?.removeListener(endOfTrackListener)
        player = null
    }

    val endOfTrackListener: Player.Listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // With "repeat one" the end of a song is a repeat, not an automatic step to another one.
            val songEnded = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (pauseAtEndOfTrack && songEnded) {
                player?.pause()
                pauseAtEndOfTrack = false
                _state.value = SleepTimerState.Inactive
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (pauseAtEndOfTrack && playbackState == Player.STATE_ENDED) {
                player?.pause()
                pauseAtEndOfTrack = false
                _state.value = SleepTimerState.Inactive
            }
        }
    }

    private suspend fun fadeAndPause(isExtended: () -> Boolean = { false }) {
        val p = player ?: return
        pausing = true
        try {
            var v = p.volume
            while (v > FADE_STEP) {
                v -= FADE_STEP
                p.volume = v.coerceAtLeast(0f)
                delay(FADE_INTERVAL_MS)
                if (isExtended()) return
            }
            p.pause()
        } finally {
            p.volume = 1f
            pausing = false
        }
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val FINISH_SONG_WITHIN_MS = 3 * 60_000L
        const val FADE_STEP = 0.05f
        const val FADE_INTERVAL_MS = 100L
    }
}
