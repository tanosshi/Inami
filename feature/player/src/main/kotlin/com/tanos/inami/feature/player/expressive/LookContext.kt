package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.LocalPlayerDragLock
import com.tanos.inami.feature.player.SkinCallbacks
import com.tanos.inami.feature.player.SkinModel
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.ExpressiveStyle
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.QualityBadgePosition
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Pieces the player screen already knows how to draw and that only depend on where they stand. */
internal class LookSlots(
    val topBar: @Composable () -> Unit,
    val lyrics: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    val loudLyrics: LoudLyricsSlot,
    val outputDevice: @Composable (OutputDevicePosition) -> Unit,
    val qualityBadge: @Composable (QualityBadgePosition) -> Unit,
)

/** Draws the line being sung in large letters, or `fallback` while the song has no timed lyrics. */
internal typealias LoudLyricsSlot = @Composable (
    modifier: Modifier,
    ink: Color,
    accent: Color,
    scale: Float,
    fallback: @Composable () -> Unit,
) -> Unit

internal class LookContext(
    val model: SkinModel,
    val callbacks: SkinCallbacks,
    val slots: LookSlots,
    val seek: LookSeek,
    val playing: State<Float>,
    val swipe: LookSwipe,
    /** Scales button heights to the screen and the listener's choice. */
    val controlScale: Float,
    /** Picture on one side, everything else on the other. */
    val wide: Boolean,
) {
    /** Sliding up and down belongs to the tide while it seeks by touch. */
    val upOpensQueue: Boolean get() = style.layout != ExpressiveLayout.TIDE || !style.touchSeek

    val style: ExpressiveStyle get() = model.style.expressive
    val song get() = model.song
    val state get() = model.state

    fun controlHeight(designed: Dp): Dp = (designed * controlScale).coerceAtLeast(MinTouch)

    fun at(position: PlayerActionPosition): List<PlayerCustomAction> = model.at(position)

    /** What the Text size and Title size settings make of a layout's huge type. */
    val hugePercent: Int
        get() = style.textSizePercent * when (model.style.titleSize) {
            PlayerTitleSize.COMPACT -> 85
            PlayerTitleSize.REGULAR -> 100
            PlayerTitleSize.LARGE -> 115
        } / 100

    val besideTitle: List<PlayerCustomAction>
        get() = at(PlayerActionPosition.TRACK_INFO_START) + at(PlayerActionPosition.TRACK_INFO)

    val besidePlay: List<PlayerCustomAction>
        get() = at(PlayerActionPosition.TRANSPORT_START) + at(PlayerActionPosition.TRANSPORT_END)
}

internal val LocalLook = compositionLocalOf<LookContext> { error("No expressive player") }

/** Sideways drag of the picture, shared by whatever moves along with the finger. */
@Stable
internal class LookSwipe(val offset: Animatable<Float, *>)

@Composable
internal fun rememberLookSwipe(songId: Long): LookSwipe = remember(songId) { LookSwipe(Animatable(0f)) }

/**
 * Sideways skips, up opens the queue, a tap shows the lyrics where that is on. A child that handles the touch itself,
 * like a button or a seek area, keeps it.
 */
@Composable
internal fun Modifier.lookGestures(
    model: SkinModel,
    callbacks: SkinCallbacks,
    swipe: LookSwipe,
    tapShowsLyrics: Boolean = model.artworkTapShowsLyrics,
    enabled: Boolean = !model.showLyrics,
    /** Also follow touches that start on a button; the button then only gets the ones that stay still. */
    overButtons: Boolean = false,
    /** Off for pictures that bring their own sideways drag. */
    sideways: Boolean = true,
    /** Off where sliding up already means something else. */
    upwards: Boolean = true,
): Modifier {
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { SwipeThreshold.toPx() }
    val current = rememberUpdatedState(callbacks)
    val canSkip = rememberUpdatedState(LocalBackendUiPolicy.current.playback)
    val seekLock = rememberUpdatedState(LocalPlayerDragLock.current)
    val hasNext = rememberUpdatedState(model.state.hasNext)
    val hasPrevious = rememberUpdatedState(model.state.hasPrevious)
    val tapLyrics = rememberUpdatedState(tapShowsLyrics && model.lyricsAvailable)
    val back = InamiMotion.current.tuned<Float>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
    return pointerInput(swipe, enabled, overButtons, sideways, upwards) {
        if (!enabled) return@pointerInput
        var follow: Job? = null
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = !overButtons)
            // A seek bar below has taken this touch; a slanted scrub must not skip or open the queue.
            if (seekLock.value?.isHeld == true) return@awaitEachGesture
            var horizontal: Boolean? = null
            var lifted = false
            var dx = 0f
            var dy = 0f
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    lifted = horizontal != null || !change.isConsumed
                    break
                }
                if (horizontal == null && change.isConsumed) break
                dx = change.position.x - down.position.x
                dy = change.position.y - down.position.y
                if (horizontal == null && (abs(dx) > viewConfiguration.touchSlop || abs(dy) > viewConfiguration.touchSlop)) {
                    horizontal = abs(dx) > abs(dy)
                    // Downwards belongs to the player itself, which closes that way.
                    if (horizontal == false && (dy > 0f || !upwards)) break
                    if (horizontal == true && !sideways) break
                }
                if (horizontal != null) {
                    change.consume()
                    if (horizontal == true && canSkip.value) {
                        // Towards a song that isn't there the picture only gives a little.
                        val reachable = if (dx < 0f) hasNext.value else hasPrevious.value
                        follow = scope.launch { swipe.offset.snapTo(if (reachable) dx else dx * DeadEndPull) }
                    }
                }
            }
            if (lifted) {
                when {
                    horizontal == true && !canSkip.value -> Unit
                    horizontal == true && dx < -threshold && hasNext.value -> {
                        haptic.raindropSplashClean()
                        current.value.onSkipNext()
                    }
                    horizontal == true && dx > threshold && hasPrevious.value -> {
                        haptic.raindropSplashClean()
                        current.value.onSkipPrevious()
                    }
                    horizontal == false && dy < -threshold -> {
                        haptic.quickClick()
                        current.value.onOpenQueue()
                    }
                    horizontal == null && tapLyrics.value -> {
                        haptic.quickClick()
                        current.value.onToggleLyrics()
                    }
                }
            }
            if (horizontal == true && sideways) {
                follow?.cancel()
                scope.launch { swipe.offset.animateTo(0f, back) }
            }
        }
    }
}

private val SwipeThreshold = 88.dp
private const val DeadEndPull = 0.25f
internal val MinTouch = 48.dp
