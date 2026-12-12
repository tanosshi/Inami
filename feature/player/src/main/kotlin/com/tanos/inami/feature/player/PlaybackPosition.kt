package com.tanos.inami.feature.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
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
