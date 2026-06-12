package com.tanos.inami.playback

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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SleepTimerControllerImpl @Inject constructor(
    @param:Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    @param:Dispatcher(InamiDispatcher.Main) private val mainDispatcher: CoroutineDispatcher,
) : SleepTimerController {

    private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private var job: Job? = null

    @Volatile private var player: Player? = null
    @Volatile private var endAtUptimeMs: Long = 0L
    @Volatile private var fadeOut: Boolean = true
    @Volatile private var pauseAtEndOfTrack: Boolean = false

    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Inactive)
    override val state = _state.asStateFlow()

    fun attach(player: Player) {
        this.player = player
        player.addListener(endOfTrackListener)
    }

    override fun start(durationMs: Long, fadeOut: Boolean) {
        cancel()
        this.fadeOut = fadeOut
        endAtUptimeMs = System.currentTimeMillis() + durationMs
        job = scope.launch {
            while (isActive) {
                val remaining = endAtUptimeMs - System.currentTimeMillis()
                if (remaining <= 0) break
                _state.value = SleepTimerState.Running(endAtUptimeMs, remaining)
                delay(TICK_MS)
            }
            withContext(mainDispatcher) {
                if (fadeOut) fadeAndPause() else player?.pause()
            }
            _state.value = SleepTimerState.Inactive
        }
    }

    override fun startEndOfTrack() {
        cancel()
        pauseAtEndOfTrack = true
        _state.value = SleepTimerState.EndOfTrack
    }

    override fun extend(extraMs: Long) {
        val current = _state.value
        if (current is SleepTimerState.Running) {
            endAtUptimeMs += extraMs
            _state.value = SleepTimerState.Running(
                endAtUptimeMs,
                endAtUptimeMs - System.currentTimeMillis(),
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
            if (pauseAtEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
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

    private suspend fun fadeAndPause() {
        val p = player ?: return
        var v = p.volume
        while (v > FADE_STEP) {
            v -= FADE_STEP
            p.volume = v.coerceAtLeast(0f)
            delay(FADE_INTERVAL_MS)
        }
        p.pause()
        p.volume = 1f // restore for the next play
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val FADE_STEP = 0.05f
        const val FADE_INTERVAL_MS = 100L
    }
}
