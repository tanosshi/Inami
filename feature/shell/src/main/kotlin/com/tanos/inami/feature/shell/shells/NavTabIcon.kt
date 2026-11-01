package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.nav.RouteMeta
import kotlinx.coroutines.launch

private const val PressedScale = 0.82f
private const val SelectPopVelocity = 6f
private const val DeselectDipVelocity = -3.5f

/** Half the icon's diagonal, so the fill circle covers the corners when complete. */
private const val FillRadiusFactor = 0.71f

/**
 * Navigation icon that fills in from its centre as [fill] goes from 0 to 1 and drains back to its
 * outline, pops on selection and squashes while pressed. [fill] is driven by the bar so it tracks
 * a swipe frame by frame. Every animated value is read in the layer or draw phase, so the icon
 * never recomposes while it moves.
 */
@Composable
internal fun NavTabIcon(
    meta: RouteMeta,
    selected: Boolean,
    interactionSource: InteractionSource,
    tint: ColorProducer,
    fill: () -> Float,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val outlined = rememberVectorPainter(meta.outlinedIcon)
    val filled = rememberVectorPainter(meta.icon)
    val pop = remember { Animatable(1f) }
    val press = rememberPressScale(interactionSource, PressedScale)
    val fillClip = remember { Path() }
    val lastSelected = remember { booleanArrayOf(selected) }

    LaunchedEffect(selected) {
        if (lastSelected[0] == selected) return@LaunchedEffect
        lastSelected[0] = selected
        if (motion.decorative) {
            pop.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium),
                initialVelocity = if (selected) SelectPopVelocity else DeselectDipVelocity,
            )
        }
    }

    Spacer(
        modifier
            .size(24.dp)
            .graphicsLayer {
                val scale = press.value * pop.value
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val filter = ColorFilter.tint(tint())
                val progress = fill().coerceIn(0f, 1f)
                if (progress < 1f) {
                    with(outlined) { draw(size, alpha = 1f - progress * progress, colorFilter = filter) }
                }
                when {
                    progress >= 1f -> with(filled) { draw(size, colorFilter = filter) }
                    progress > 0f -> {
                        fillClip.rewind()
                        fillClip.addOval(Rect(center, size.maxDimension * FillRadiusFactor * progress))
                        clipPath(fillClip) { with(filled) { draw(size, colorFilter = filter) } }
                    }
                }
            },
    )
}

/** Scale that squashes to [pressedScale] while pressed and springs back with a little bounce on release. */
@Composable
internal fun rememberPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = PressedScale,
): Animatable<Float, AnimationVector1D> {
    val motion = InamiMotion.current
    val press = remember { Animatable(1f) }
    LaunchedEffect(interactionSource, motion.enabled, motion.calm) {
        val pressSpec: AnimationSpec<Float> = if (motion.enabled) motion.fastSpatial() else snap()
        val releaseSpec: AnimationSpec<Float> = if (motion.enabled) {
            spring(dampingRatio = motion.damping(0.42f), stiffness = Spring.StiffnessMedium)
        } else {
            snap()
        }
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> launch { press.animateTo(pressedScale, pressSpec) }
                is PressInteraction.Release, is PressInteraction.Cancel -> launch { press.animateTo(1f, releaseSpec) }
            }
        }
    }
    return press
}
