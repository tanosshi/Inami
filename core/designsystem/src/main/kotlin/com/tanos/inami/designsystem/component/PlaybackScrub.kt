package com.tanos.inami.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Where a finger on a seek bar currently points, before it lets go, so other views can follow along. */
@Stable
class PlaybackScrub {
    private var owner: Any? = null

    /** Fraction of the song, or null while nobody is scrubbing. */
    var fraction by mutableStateOf<Float?>(null)
        private set

    internal fun report(bar: Any, value: Float?) {
        if (value != null) {
            owner = bar
            fraction = value
        } else if (owner === bar) {
            owner = null
            fraction = null
        }
    }
}

/** There is one playback, so every player shares the default instance without having to provide it. */
val LocalPlaybackScrub = staticCompositionLocalOf { PlaybackScrub() }

@Composable
fun ReportScrub(fraction: Float?) {
    val scrub = LocalPlaybackScrub.current
    val bar = remember { Any() }
    SideEffect { scrub.report(bar, fraction) }
    DisposableEffect(scrub, bar) { onDispose { scrub.report(bar, null) } }
}
