package com.tanos.inami.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tanos.inami.data.analysis.SongBeats
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.delay

/**
 * Taps each beat of the playing song while the player is on screen. The next beat is re-read from the live position
 * every time, so a seek, a stall or a song change lands on the new grid within one beat instead of drifting.
 */
@Composable
internal fun BeatHaptics(grid: BeatGrid?, livePositionMs: () -> Long) {
    val haptic = LocalHapticController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val position by rememberUpdatedState(livePositionMs)
    LaunchedEffect(grid, lifecycleOwner) {
        if (grid == null) return@LaunchedEffect
        val periodMs = 60_000.0 / grid.bpm
        if (periodMs < MIN_PERIOD_MS) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = position()
                val next = SongBeats.nextBeatMs(grid.anchorsMs, grid.bpm, now + LEAD_MS) ?: break
                delay((next - now - LEAD_MS).coerceAtLeast(1L))
                if (kotlin.math.abs(position() + LEAD_MS - next) <= periodMs / 4) haptic.beatTick()
            }
        }
    }
}

private const val LEAD_MS = 12L

private const val MIN_PERIOD_MS = 200.0
