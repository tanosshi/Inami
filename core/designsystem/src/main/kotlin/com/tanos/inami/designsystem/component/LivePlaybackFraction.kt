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
import kotlin.math.abs
import kotlinx.coroutines.flow.first

private const val MAX_EXTRAPOLATION_MS = 1_500L
private const val SNAP_THRESHOLD_MS = 350L
private const val DRIFT_CORRECTION_WINDOW_MS = 500.0
private const val MAX_DRIFT_CORRECTION = 0.3
private const val MAX_FRAME_STEP_MS = 100L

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
    val songId = state.currentSong?.id
    // Starts over with each song, so the last one's progress isn't drawn on the next until the effect below runs.
    val fraction = remember(songId) {
        mutableFloatStateOf(fractionOf(livePosition?.value?.positionIn(songId) ?: state.positionMs, durationMs))
    }
    val advancing = state.isPlaying && !state.isBuffering
    LaunchedEffect(songId, livePosition, durationMs, advancing, state.positionMs) {
        if (livePosition == null || durationMs <= 0L) {
            fraction.floatValue = fractionOf(state.positionMs, durationMs)
            return@LaunchedEffect
        }
        if (!advancing) {
            snapshotFlow { livePosition.value.positionIn(songId) }.collect { fraction.floatValue = fractionOf(it, durationMs) }
            return@LaunchedEffect
        }
        // Until the first sample of this song there is nothing to count on from.
        snapshotFlow { livePosition.value.songId }.first { it == null || songId == null || it == songId }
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

/**
 * Never steps backwards: new samples only nudge the pace until drift is absorbed, since snapping to every
 * poll made word fills stutter. Seeks and jumps past [SNAP_THRESHOLD_MS] (track change) snap directly.
 */
private suspend fun extrapolate(livePosition: State<PlaybackPositionState>, onPosition: (Long) -> Unit): Nothing {
    var anchor = livePosition.value
    // A sample older than the extrapolation window predates resume; count from now instead.
    val startedAt = SystemClock.elapsedRealtime()
    var anchorAt = anchor.sampledAtElapsedRealtimeMs.takeIf { startedAt - it <= MAX_EXTRAPOLATION_MS } ?: startedAt
    var shown = Double.NaN
    var lastFrameMs = 0L
    while (true) {
        withFrameMillis { frameMs ->
            val sample = livePosition.value
            // Without this a seek shorter than the snap threshold is taken for drift and approached at a crawl.
            if (sample.seekCount != anchor.seekCount) shown = Double.NaN
            if (sample.sampledAtElapsedRealtimeMs != anchor.sampledAtElapsedRealtimeMs) {
                anchor = sample
                anchorAt = sample.sampledAtElapsedRealtimeMs
            }
            val sinceAnchor = SystemClock.elapsedRealtime() - anchorAt
            val target = (anchor.positionMs + sinceAnchor.coerceIn(0L, MAX_EXTRAPOLATION_MS)).toDouble()
            val error = target - shown
            shown = if (shown.isNaN() || abs(error) > SNAP_THRESHOLD_MS) {
                target
            } else {
                val pace = 1.0 + (error / DRIFT_CORRECTION_WINDOW_MS).coerceIn(-MAX_DRIFT_CORRECTION, MAX_DRIFT_CORRECTION)
                val next = shown + (frameMs - lastFrameMs).coerceIn(0L, MAX_FRAME_STEP_MS) * pace
                if (sinceAnchor > MAX_EXTRAPOLATION_MS) minOf(next, maxOf(shown, target)) else next
            }
            lastFrameMs = frameMs
            onPosition(shown.toLong())
        }
    }
}

private fun fractionOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
