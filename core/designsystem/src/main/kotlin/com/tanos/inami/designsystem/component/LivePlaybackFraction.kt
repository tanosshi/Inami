package com.tanos.inami.designsystem.component

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState

private const val MAX_EXTRAPOLATION_MS = 1_500L
private const val MIN_RATE = 0.25f
private const val MAX_RATE = 4f

/**
 * Playback fraction that advances every frame between the controller's coarse position samples.
 * Read it from draw lambdas only so ticks invalidate drawing, not composition.
 */
@Composable
fun rememberLivePlaybackFraction(
    state: PlaybackState,
    livePosition: State<PlaybackPositionState>?,
): FloatState {
    val durationMs = state.durationMs
    val fraction = remember { mutableFloatStateOf(fractionOf(state.positionMs, durationMs)) }
    val advancing = state.isPlaying && !state.isBuffering
    LaunchedEffect(livePosition, durationMs, advancing, state.positionMs) {
        if (livePosition == null || durationMs <= 0L) {
            fraction.floatValue = fractionOf(state.positionMs, durationMs)
            return@LaunchedEffect
        }
        if (!advancing) {
            snapshotFlow { livePosition.value.positionMs }.collect { fraction.floatValue = fractionOf(it, durationMs) }
            return@LaunchedEffect
        }
        extrapolate(livePosition) { fraction.floatValue = fractionOf(it, durationMs) }
    }
    return fraction
}

/**
 * Playback position in ms that advances every frame while [advancing], for effects finer than the
 * controller's sample rate (word-by-word lyrics). Read it from draw lambdas only.
 */
@Composable
fun rememberLivePlaybackPositionMs(
    livePosition: State<PlaybackPositionState>,
    advancing: Boolean,
): LongState {
    val position = remember { mutableLongStateOf(livePosition.value.positionMs) }
    LaunchedEffect(livePosition, advancing) {
        if (!advancing) {
            snapshotFlow { livePosition.value.positionMs }.collect { position.longValue = it }
            return@LaunchedEffect
        }
        extrapolate(livePosition) { position.longValue = it }
    }
    return position
}

private suspend fun extrapolate(livePosition: State<PlaybackPositionState>, onPosition: (Long) -> Unit): Nothing {
    var anchor = livePosition.value
    // A sample older than the extrapolation window predates resume; count from now instead.
    val startedAt = SystemClock.elapsedRealtime()
    var anchorAt = anchor.sampledAtElapsedRealtimeMs.takeIf { startedAt - it <= MAX_EXTRAPOLATION_MS } ?: startedAt
    var rate = 1f
    while (true) {
        withFrameMillis {
            val sample = livePosition.value
            if (sample.sampledAtElapsedRealtimeMs != anchor.sampledAtElapsedRealtimeMs) {
                val sampleGap = sample.sampledAtElapsedRealtimeMs - anchor.sampledAtElapsedRealtimeMs
                val progressed = sample.positionMs - anchor.positionMs
                rate = if (sampleGap in 1..MAX_EXTRAPOLATION_MS && progressed > 0L) {
                    (progressed.toFloat() / sampleGap).coerceIn(MIN_RATE, MAX_RATE)
                } else {
                    1f
                }
                anchor = sample
                anchorAt = sample.sampledAtElapsedRealtimeMs
            }
            val elapsed = (SystemClock.elapsedRealtime() - anchorAt)
                .coerceIn(0L, MAX_EXTRAPOLATION_MS)
            onPosition(anchor.positionMs + (elapsed * rate).toLong())
        }
    }
}

private fun fractionOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
