package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.InamiMotion

/** A [Morph] frozen at [progress], usable anywhere a [Shape] is. */
class InamiMorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val cubics = morph.asCubics(progress)
        cubics.firstOrNull()?.let { path.moveTo(it.anchor0X * size.width, it.anchor0Y * size.height) }
        cubics.forEach { cubic ->
            path.cubicTo(
                cubic.control0X * size.width,
                cubic.control0Y * size.height,
                cubic.control1X * size.width,
                cubic.control1Y * size.height,
                cubic.anchor1X * size.width,
                cubic.anchor1Y * size.height,
            )
        }
        path.close()
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean =
        other is InamiMorphShape && other.morph === morph && other.progress == progress

    override fun hashCode(): Int = 31 * System.identityHashCode(morph) + progress.hashCode()
}

/**
 * Decorative badge that morphs between two Material shapes on a spatial spring and can turn to [rotation].
 * Shape and rotation are applied in the layer, so a running morph never recomposes [content].
 */
@Composable
fun MorphingShapeBadge(
    from: RoundedPolygon,
    to: RoundedPolygon,
    morphed: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    rotation: Float = 0f,
    content: @Composable () -> Unit = {},
) {
    val motion = InamiMotion.current
    val morph = remember(from, to) { Morph(from, to) }
    val progress = remember { Animatable(if (morphed) 1f else 0f) }
    val turn = remember { Animatable(rotation) }
    LaunchedEffect(morphed) { progress.animateTo(if (morphed) 1f else 0f, motion.spatial()) }
    LaunchedEffect(rotation) { turn.animateTo(rotation, motion.slowSpatial()) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = turn.value
                    shape = InamiMorphShape(morph, progress.value.coerceIn(0f, 1f))
                    clip = true
                }
                .background(color),
        )
        content()
    }
}
