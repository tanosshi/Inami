package com.tanos.inami.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

/** Kept out of [PlayerUiState] so position ticks only recompose the seek bars. */
internal val LocalPlaybackPositionMs = staticCompositionLocalOf<State<Long>?> { null }

val LocalSkippedRanges = compositionLocalOf<List<ClosedFloatingPointRange<Float>>> { emptyList() }

@Composable
@ReadOnlyComposable
internal fun livePlaybackPositionMs(fallbackMs: Long): Long = LocalPlaybackPositionMs.current?.value ?: fallbackMs

internal fun playbackFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
