package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.tanos.inami.model.CrossfadeCurve
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@UnstableApi
class CrossfadeController(
    private val primary: ExoPlayer,
    private val secondary: ExoPlayer,
    private val scope: CoroutineScope,
) {
    @Volatile private var enabled = false
    @Volatile private var durationMs = 6_000L
    @Volatile private var curve = CrossfadeCurve.EQUAL_POWER

    private var tickerJob: Job? = null
    private var fadeJob: Job? = null
    private var fading = false

    fun configure(enabled: Boolean, durationMs: Int, curve: CrossfadeCurve) {
        this.enabled = enabled
        this.durationMs = durationMs.toLong().coerceIn(500L, 20_000L)
        this.curve = curve
        if (enabled) startTicker() else { stopTicker(); resetFade() }
    }

    fun onPrimaryTransition(reason: Int) {
        if (!fading) return
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            val pos = secondary.currentPosition
            primary.volume = 1f
            if (pos > 0L) runCatching { primary.seekTo(pos) }
        }
        resetFade()
    }

    fun release() {
        stopTicker()
        resetFade()
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                tick()
                delay(TICK_MS)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun tick() {
        if (!enabled) return
        if (fading) {
            if (!primary.playWhenReady) resetFade()
            return
        }
        if (!primary.isPlaying || !primary.hasNextMediaItem()) return
        val duration = primary.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return
        val remaining = duration - primary.currentPosition
        if (remaining in 1L..durationMs) startFade()
    }

    private fun startFade() {
        val nextIndex = primary.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val nextItem = primary.getMediaItemAt(nextIndex)
        fading = true
        val prepared = runCatching {
            secondary.volume = 0f
            secondary.setMediaItem(nextItem)
            secondary.prepare()
            secondary.playWhenReady = true
        }.isSuccess
        if (!prepared) {
            resetFade()
            return
        }
        val total = durationMs
        fadeJob = scope.launch {
            var elapsed = 0L
            while (isActive && fading && elapsed <= total) {
                val f = (elapsed.toFloat() / total).coerceIn(0f, 1f)
                primary.volume = fadeOutVolume(curve, f)
                secondary.volume = fadeInVolume(curve, f)
                delay(STEP_MS)
                elapsed += STEP_MS
            }
        }
    }

    private fun resetFade() {
        fadeJob?.cancel()
        fadeJob = null
        fading = false
        runCatching {
            secondary.stop()
            secondary.clearMediaItems()
            secondary.volume = 0f
        }
        primary.volume = 1f
    }

    private companion object {
        const val TICK_MS = 200L
        const val STEP_MS = 40L
    }
}

private fun fadeOutVolume(curve: CrossfadeCurve, f: Float): Float = when (curve) {
    CrossfadeCurve.LINEAR -> 1f - f
    CrossfadeCurve.EQUAL_POWER -> cos(f * (Math.PI / 2.0)).toFloat()
    CrossfadeCurve.SMOOTH -> 1f - smoothstep(f)
}

private fun fadeInVolume(curve: CrossfadeCurve, f: Float): Float = when (curve) {
    CrossfadeCurve.LINEAR -> f
    CrossfadeCurve.EQUAL_POWER -> sin(f * (Math.PI / 2.0)).toFloat()
    CrossfadeCurve.SMOOTH -> smoothstep(f)
}

private fun smoothstep(f: Float): Float = f * f * (3f - 2f * f)
