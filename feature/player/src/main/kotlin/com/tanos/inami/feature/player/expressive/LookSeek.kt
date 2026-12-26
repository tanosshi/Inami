package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiHapticFeedback
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ReportScrub
import com.tanos.inami.feature.player.LocalPlaybackPositionMs
import com.tanos.inami.feature.player.formatTime
import com.tanos.inami.feature.player.playbackFraction
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Seeking for controls that aren't a bar. While a finger is down, and until the player reports the new position, the
 * chosen value wins, so nothing flicks back. Read [shown] while drawing; it moves many times a second.
 */
@Stable
internal class LookSeek(
    val enabled: Boolean,
    val durationMs: Long,
    private val live: State<Float>,
    private val smooth: Animatable<Float, *>,
    private val haptic: InamiHapticFeedback,
    private val commit: State<(Float) -> Unit>,
) {
    var held by mutableStateOf<Float?>(null)
        private set
    var dragging by mutableStateOf(false)
        private set
    private var lastTick = -1

    val shown: Float get() = (held ?: smooth.value).coerceIn(0f, 1f)
    val liveFraction: Float get() = live.value

    /** Whole seconds, so text built from it changes once a second. */
    val shownSeconds: Long by derivedStateOf { ((held ?: live.value) * durationMs / 1000f).toLong() }

    fun hold(fraction: Float) {
        val next = fraction.coerceIn(0f, 1f)
        dragging = true
        held = next
        val tick = (next * HapticSteps).toInt()
        if (tick != lastTick) {
            if (lastTick >= 0) haptic.microDialPrecision()
            lastTick = tick
        }
    }

    fun release() {
        if (!dragging) return
        dragging = false
        lastTick = -1
        held?.let { commit.value(it) }
    }

    fun cancel() {
        dragging = false
        lastTick = -1
        held = null
    }

    fun jumpTo(fraction: Float) {
        hold(fraction)
        release()
    }

    suspend fun settle() {
        snapshotFlow { held.takeIf { !dragging } }.collectLatest { chosen ->
            if (chosen == null) return@collectLatest
            withTimeoutOrNull(AckTimeoutMs) { snapshotFlow { live.value }.first { abs(it - chosen) <= AckTolerance } }
            smooth.snapTo(live.value)
            held = null
        }
    }

    suspend fun follow() {
        var last = live.value
        snapshotFlow { live.value }.collectLatest { target ->
            val jumped = target < last || target - last >= JumpThreshold
            last = target
            if (jumped) smooth.snapTo(target) else smooth.animateTo(target, tween(FollowMs, easing = LinearEasing))
        }
    }

    private companion object {
        const val HapticSteps = 40
        const val AckTimeoutMs = 2_000L
        const val AckTolerance = 0.01f
        const val JumpThreshold = 0.015f
        const val FollowMs = 420
    }
}

@Composable
internal fun rememberLookSeek(songId: Long, positionMs: Long, durationMs: Long, onSeekFraction: (Float) -> Unit): LookSeek {
    val position = LocalPlaybackPositionMs.current
    val fallback by rememberUpdatedState(positionMs)
    val live = remember(position, durationMs) { derivedStateOf { playbackFraction(position?.value ?: fallback, durationMs) } }
    val commit = rememberUpdatedState(onSeekFraction)
    val enabled = LocalBackendUiPolicy.current.playback && durationMs > 0L
    val haptic = LocalHapticController.current
    val seek = remember(songId, live, enabled, haptic) {
        LookSeek(enabled, durationMs, live, Animatable(live.value), haptic, commit)
    }
    LaunchedEffect(seek) { seek.settle() }
    LaunchedEffect(seek) { seek.follow() }
    ScrubReport(seek)
    return seek
}

/** On its own so a drag recomposes nothing else. */
@Composable
private fun ScrubReport(seek: LookSeek) = ReportScrub(seek.held.takeIf { seek.dragging })

internal fun Modifier.seekSemantics(seek: LookSeek): Modifier = semantics {
    contentDescription = "Playback position"
    stateDescription = "${formatTime(seek.shownSeconds * 1000L)} of ${formatTime(seek.durationMs)}"
    progressBarRangeInfo = ProgressBarRangeInfo(current = seek.liveFraction, range = 0f..1f)
    if (seek.enabled) {
        setProgress { target ->
            seek.jumpTo(target)
            true
        }
    }
}
