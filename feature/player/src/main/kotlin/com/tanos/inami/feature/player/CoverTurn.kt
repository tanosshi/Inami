package com.tanos.inami.feature.player

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.LocalExpandedPlayerVisibilityScope
import com.tanos.inami.model.CoverSpin
import com.tanos.inami.model.CoverSpinDirection
import com.tanos.inami.model.CoverSpinOnPause
import com.tanos.inami.model.CoverSpinPart
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The reach of a round cover: turning it uncovers nothing. */
internal val RoundCoverReach: () -> Float = { 1f }

/** Where the turning cover stands. Read it while drawing only: it changes with every frame. */
@Stable
internal class CoverTurn {
    /** In degrees, from -180 to 180, so easing it towards 0 always takes the short way. */
    var angle by mutableFloatStateOf(0f)
        internal set

    /** False as long as the cover stands upright, so nothing has to be enlarged for it. */
    var turned by mutableStateOf(false)
        internal set

    /** The frame turns and its picture stays upright, instead of the other way round. */
    var outline by mutableStateOf(false)
        internal set

    /** From 0 to 1: how far the cover has made room for standing at any angle. */
    internal val room = Animatable(0f)

    /** Goes to 0 on the way to the mini player: the cover lands on an upright one there. */
    internal var open: State<Float>? by mutableStateOf(null)
    private val share: Float get() = open?.value ?: 1f

    val shownDegrees: Float get() = angle * share
    val shownRoom: Float get() = room.value * share

    internal var speed = 0f
    internal var songId: Long? = null
}

private enum class TurnMode { TURN, REST, UPRIGHT }

/** Null while the cover neither turns nor stands at an angle. [hidden] is for lyrics standing in its place. */
@Composable
internal fun rememberCoverTurn(spin: CoverSpin, part: CoverSpinPart, isPlaying: Boolean, hidden: Boolean, songId: Long?, motion: InamiMotion): CoverTurn? {
    val turn = remember { CoverTurn() }
    val allowed = spin.enabled && motion.decorative
    val wanted = allowed && (isPlaying || spin.onPause == CoverSpinOnPause.KEEP_TURNING)
    val mode = when {
        wanted && !hidden && LocalWindowInfo.current.isWindowFocused -> TurnMode.TURN
        wanted || (allowed && spin.onPause == CoverSpinOnPause.STOP) -> TurnMode.REST
        else -> TurnMode.UPRIGHT
    }
    val degreesPerSecond by rememberUpdatedState(
        spin.turnsPerMinute * 6f * if (spin.direction == CoverSpinDirection.CLOCKWISE) 1f else -1f,
    )
    val open = LocalExpandedPlayerVisibilityScope.current?.transition?.animateFloat({ motion.effects() }, label = "coverTurnOpen") {
        if (it == EnterExitState.Visible) 1f else 0f
    }
    LaunchedEffect(turn.turned) {
        turn.room.animateTo(if (turn.turned) 1f else 0f, motion.tuned(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
    }
    SideEffect {
        turn.open = open
        turn.outline = part == CoverSpinPart.SHAPE
        // A new cover starts upright.
        if (turn.songId != songId) {
            turn.songId = songId
            turn.angle = 0f
            if (mode != TurnMode.TURN) turn.turned = false
        }
    }
    LaunchedEffect(mode) {
        if (mode == TurnMode.UPRIGHT) {
            val speed = turn.speed
            turn.speed = 0f
            if (turn.angle != 0f) animate(turn.angle, 0f, speed, motion.slowSpatial()) { value, _ -> turn.angle = value }
            turn.turned = false
            return@LaunchedEffect
        }
        if (mode == TurnMode.TURN) turn.turned = true
        var last = withFrameNanos { it }
        while (mode == TurnMode.TURN || turn.speed != 0f) {
            withFrameNanos { now ->
                val seconds = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                last = now
                val target = if (mode == TurnMode.TURN) degreesPerSecond else 0f
                turn.speed += (target - turn.speed) * (seconds * SpinUpRate).coerceAtMost(1f)
                if (target == 0f && abs(turn.speed) < StandstillSpeed) turn.speed = 0f
                turn.angle = wrapDegrees(turn.angle + turn.speed * seconds)
            }
        }
    }
    return turn.takeIf { spin.enabled || it.turned }
}

/**
 * Turns the picture inside its frame, for [com.tanos.inami.designsystem.component.ArtworkImage]'s picture. It is
 * enlarged just enough to reach every corner of the frame. [reach] is how far the frame's outline goes, measured
 * against its longer side; null takes the corners of the whole frame.
 */
@Composable
internal fun CoverTurn?.picture(reach: (() -> Float)? = null): Modifier {
    if (this == null || outline) return Modifier
    val corners = remember { mutableFloatStateOf(1f) }
    return Modifier
        .layout { measurable, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val side = maxOf(width, height)
            if (side > 0) corners.floatValue = hypot(width.toFloat(), height.toFloat()) / side
            val placeable = measurable.measure(Constraints.fixed(side, side))
            layout(width, height) { placeable.place((width - side) / 2, (height - side) / 2) }
        }
        .graphicsLayer {
            rotationZ = shownDegrees
            val scale = turningScale(shownDegrees, reach?.invoke() ?: corners.floatValue, shownRoom)
            scaleX = scale
            scaleY = scale
        }
}

/** [frame] as it stands right now when the shape is what turns. Read it inside a `graphicsLayer` block. */
internal fun CoverTurn?.turnedFrame(frame: Shape, reach: Float? = null): Shape =
    if (this == null || !outline || (shownDegrees == 0f && shownRoom == 0f)) frame else TurnedShape(frame, shownDegrees, shownRoom, reach)

/** Clips to the turning [frame], for covers whose own layer has no shape. */
internal fun Modifier.clipToTurning(turn: CoverTurn?, frame: Shape): Modifier =
    if (turn?.outline != true) this else graphicsLayer {
        shape = turn.turnedFrame(frame)
        clip = true
    }

/** [frame] at an angle, made just small enough to stay inside its own bounds: beyond them there is no picture. */
private class TurnedShape(private val frame: Shape, private val degrees: Float, private val room: Float, private val reach: Float?) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val outline = frame.createOutline(size, layoutDirection, density)
        val scale = 1f / turningScale(degrees, reach ?: outline.reach(size), room)
        val path = Path().apply { addOutline(outline) }
        path.transform(
            Matrix().apply {
                translate(size.width / 2f, size.height / 2f)
                rotateZ(degrees)
                scale(scale, scale)
                translate(-size.width / 2f, -size.height / 2f)
            },
        )
        return Outline.Generic(path)
    }
}

private fun Outline.reach(size: Size): Float {
    val corner = (this as? Outline.Rounded)?.roundRect?.run {
        minOf(topLeftCornerRadius.x, topRightCornerRadius.x, bottomLeftCornerRadius.x, bottomRightCornerRadius.x)
    } ?: 0f
    return frameReach(size.width, size.height, corner)
}

/** How far a rounded rectangle goes from its middle, measured against half its shorter side. */
internal fun frameReach(width: Float, height: Float, corner: Float): Float {
    val half = minOf(width, height) / 2f
    if (half <= 0f) return 1f
    val round = corner.coerceIn(0f, half)
    return (hypot(width / 2f - round, height / 2f - round) + round) / half
}

/** How much a square turned by [degrees] has to grow so that an outline reaching [reach] times its side stays filled. */
internal fun turningScale(degrees: Float, reach: Float, enlarged: Float): Float {
    val full = reach.coerceAtLeast(1f)
    val radians = degrees * PI.toFloat() / 180f
    val needed = (abs(cos(radians)) + abs(sin(radians))).coerceAtMost(full)
    return maxOf(lerp(1f, full, enlarged), needed)
}

internal fun wrapDegrees(degrees: Float): Float {
    val turned = degrees % 360f
    return when {
        turned > 180f -> turned - 360f
        turned < -180f -> turned + 360f
        else -> turned
    }
}

/** Per second: a record needs about a second to get up to speed and to run out. */
private const val SpinUpRate = 3f
private const val StandstillSpeed = 0.5f
