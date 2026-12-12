package com.tanos.inami.feature.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.playback.analysis.WaveformData
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/** Kept out of [PlayerUiState] so position ticks only recompose the seek bars. */
internal val LocalPlaybackPositionMs = staticCompositionLocalOf<State<Long>?> { null }

/**
 * Jumps the current song by a signed offset from its live position. Taps inside [SeekStackWindowMs] build on the
 * previous target, because the position tick lags the seek and would otherwise swallow rapid presses.
 */
@Composable
internal fun rememberSeekBy(positionMs: Long, durationMs: Long, onSeekFraction: (Float) -> Unit): (Long) -> Unit {
    val live = LocalPlaybackPositionMs.current
    val fallback by rememberUpdatedState(positionMs)
    val duration by rememberUpdatedState(durationMs)
    val seek by rememberUpdatedState(onSeekFraction)
    return remember(live) {
        var pendingTarget = -1L
        var pendingAt = 0L
        var pendingDuration = 0L
        val seekBy: (Long) -> Unit = { deltaMs ->
            val total = duration
            if (total > 0L) {
                val now = SystemClock.uptimeMillis()
                val stacked = pendingTarget >= 0L && pendingDuration == total && now - pendingAt < SeekStackWindowMs
                val base = if (stacked) pendingTarget else live?.value ?: fallback
                val target = (base + deltaMs).coerceIn(0L, total)
                pendingTarget = target
                pendingAt = now
                pendingDuration = total
                seek(target.toFloat() / total)
            }
        }
        seekBy
    }
}

private const val SeekStackWindowMs = 700L

val LocalSkippedRanges = compositionLocalOf<List<ClosedFloatingPointRange<Float>>> { emptyList() }

/** Every seek bar inside a player host reads this, so a look or preset can't forget to pass the envelope. */
val LocalPlaybackWaveform = compositionLocalOf<WaveformData?> { null }

@Composable
fun ProvidePlayerSeekData(viewModel: PlayerViewModel, content: @Composable () -> Unit) {
    val waveform by viewModel.waveform.collectAsStateWithLifecycle()
    val skippedRanges by viewModel.skippedRanges.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        LocalPlaybackWaveform provides waveform,
        LocalSkippedRanges provides skippedRanges,
        content = content,
    )
}

@Composable
@ReadOnlyComposable
internal fun livePlaybackPositionMs(fallbackMs: Long): Long = LocalPlaybackPositionMs.current?.value ?: fallbackMs

internal fun playbackFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

/**
 * Held while a gesture that started on a seek control is down. The player's drag-to-dismiss reads it
 * so a scrub, even a diagonal one, never slides the player away.
 */
class PlayerDragLock {
    @Volatile
    var isHeld: Boolean = false
        private set

    fun hold() {
        isHeld = true
    }

    fun release() {
        isHeld = false
    }
}

val LocalPlayerDragLock = compositionLocalOf<PlayerDragLock?> { null }

/**
 * Marks a seek control, labels included, as an area the player's drag-to-dismiss ignores from the
 * first touch. Nothing is consumed, so the bar keeps seeking and horizontal paging still works.
 */
@Composable
fun Modifier.blocksPlayerDrag(): Modifier {
    val lock = LocalPlayerDragLock.current ?: return this
    return pointerInput(lock) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            lock.hold()
            try {
                while (true) {
                    if (awaitPointerEvent().changes.none { it.pressed }) break
                }
            } finally {
                lock.release()
            }
        }
    }
}
