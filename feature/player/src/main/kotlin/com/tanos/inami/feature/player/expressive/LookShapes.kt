package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.ExpressiveShape
import com.tanos.inami.model.ExpressiveStyle

/** A shape from the Material library and the turn after which it looks the same again. */
private class TurningShape(val polygon: RoundedPolygon, val notchDegrees: Float)

private val ExpressiveStyle.resolvedShape: ExpressiveShape
    get() = when {
        shape != ExpressiveShape.AUTO -> shape
        layout == ExpressiveLayout.BIG_BUTTON -> ExpressiveShape.SCALLOP
        layout == ExpressiveLayout.RING -> ExpressiveShape.CIRCLE
        layout == ExpressiveLayout.HEADLINE -> ExpressiveShape.SQUARE
        else -> ExpressiveShape.COOKIE
    }

private fun roundedSquare(corner: Float) =
    RoundedPolygon.rectangle(width = 1f, height = 1f, rounding = CornerRounding(corner), centerX = 0.5f, centerY = 0.5f)

private fun ExpressiveShape.turning(): TurningShape = when (this) {
    ExpressiveShape.AUTO, ExpressiveShape.COOKIE -> TurningShape(MaterialShapes.Cookie9Sided, 40f)
    ExpressiveShape.SCALLOP -> TurningShape(MaterialShapes.Cookie12Sided, 30f)
    ExpressiveShape.CLOVER -> TurningShape(MaterialShapes.Clover4Leaf, 90f)
    ExpressiveShape.FLOWER -> TurningShape(MaterialShapes.Flower, 45f)
    ExpressiveShape.SUNNY -> TurningShape(MaterialShapes.Sunny, 45f)
    ExpressiveShape.CIRCLE -> TurningShape(MaterialShapes.Circle, 0f)
    ExpressiveShape.SQUARE -> TurningShape(roundedSquare(PlayingSquareCorner), 0f)
}

private class MorphedShape(private val morph: Morph, private val progress: Float, private val degrees: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        // A fresh path each time: the layer compares outlines by path and would keep the old clip.
        val path = morph.toPath(progress.coerceIn(0f, 1f), Path())
        path.transform(
            Matrix().apply {
                translate(size.width / 2f, size.height / 2f)
                rotateZ(degrees)
                scale(size.width, size.height)
                translate(-0.5f, -0.5f)
            },
        )
        return Outline.Generic(path)
    }
}

/**
 * The outline of a layout's main picture: the chosen shape while playing, a calm rounded square while paused, and one
 * notch of a turn for every new song. [current] is meant to be read inside a `graphicsLayer` block.
 */
@Stable
internal class LookShape(
    private val morph: Morph,
    private val playing: State<Float>,
    private val turn: Animatable<Float, *>,
) {
    val current: Shape get() = MorphedShape(morph, 1f - playing.value, turn.value)
}

@Composable
internal fun rememberLookShape(style: ExpressiveStyle, playing: State<Float>, songId: Long, pausedCorner: Float = PausedSquareCorner): LookShape {
    val turning = remember(style.layout, style.shape) { style.resolvedShape.turning() }
    val turn = remember(turning) { Animatable(0f) }
    val lastSong = remember { mutableStateOf(songId) }
    val motion = InamiMotion.current
    LaunchedEffect(songId, turning) {
        if (lastSong.value == songId) return@LaunchedEffect
        lastSong.value = songId
        if (turning.notchDegrees == 0f || !style.morph) return@LaunchedEffect
        turn.snapTo(turn.value - turning.notchDegrees)
        turn.animateTo(0f, motion.slowSpatial())
    }
    return remember(turning, turn, playing, pausedCorner) {
        LookShape(Morph(turning.polygon, roundedSquare(pausedCorner)), playing, turn)
    }
}

/** 1 while playing, 0 while paused. Stays at 1 for listeners who switched the morphing off. */
@Composable
internal fun rememberPlayingMorph(isPlaying: Boolean, style: ExpressiveStyle): State<Float> = animateFloatAsState(
    targetValue = if (isPlaying || !style.morph) 1f else 0f,
    animationSpec = InamiMotion.current.spatial(),
    label = "playingMorph",
)

/** A rounded rectangle that leaves [inset] pixels free above and below, so a picture gets shorter without being squashed. */
internal class InsetRounded(private val inset: Float, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, inset, size.width, size.height - inset, CornerRadius(corner)))
}

private const val PlayingSquareCorner = 0.22f
private const val PausedSquareCorner = 0.15f

/** The outline [style] shows while playing, for pickers outside the player. */
@Composable
fun expressiveShapeSample(style: ExpressiveStyle): Shape {
    val polygon = remember(style.layout, style.shape) { style.resolvedShape.turning().polygon }
    return polygon.toShape()
}
