package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Personality of the badge: each state cycles through its own family of M3 Expressive shapes. */
internal enum class BadgeMood { IDLE, PHONE, DIRECT }

/**
 * Decorative output badge that behaves like M3 Expressive shapes: it morphs between MaterialShapes
 * on spatial springs, keeps a slow rotation while music plays, swells with the live loudness and
 * spins down to rest when playback stops. Tapping it skips to the next shape. Everything animated is
 * read in the draw phase, so the badge never recomposes per frame. Animation speed "None" freezes it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MorphingOutputBadge(
    icon: ImageVector,
    mood: BadgeMood,
    active: Boolean,
    container: Color,
    iconTint: Color,
    level: () -> Float,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    description: String = stringResource(R.string.settings_output_shape),
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val shapes = remember(mood) { shapeFamily(mood) }
    // Indices belong to one shape family; a new mood starts a fresh pair so they can never point
    // past the end of a shorter family, even for the frame before effects run.
    var shapeIndex by remember(shapes) { mutableIntStateOf(0) }
    var from by remember(shapes) { mutableIntStateOf(0) }
    val progress = remember { Animatable(1f) }
    val morphs = remember(shapes) {
        shapes.indices.associateWith { start ->
            shapes.indices.associateWith { end -> Morph(shapes[start], shapes[end]) }
        }
    }
    val path = remember { Path() }
    val rotation = remember { mutableFloatStateOf(0f) }
    val swell = remember { mutableFloatStateOf(0f) }
    val currentLevel by rememberUpdatedState(level)
    val spin by animateFloatAsState(
        targetValue = if (active && motion.decorative) DEGREES_PER_SECOND else 0f,
        animationSpec = motion.slowSpatial(),
        label = "badgeSpin",
    )
    val currentSpin by rememberUpdatedState(spin)

    fun morphTo(next: Int) {
        if (next == shapeIndex && progress.value == 1f) return
        from = shapeIndex
        shapeIndex = next
        scope.launch {
            progress.snapTo(0f)
            progress.animateTo(1f, motion.spatial())
        }
    }

    LaunchedEffect(shapes) {
        progress.snapTo(1f)
    }
    LaunchedEffect(active, shapes, motion.decorative) {
        if (!active || !motion.decorative || shapes.size < 2) return@LaunchedEffect
        while (true) {
            delay(MORPH_INTERVAL_MS)
            morphTo((shapeIndex + 1) % shapes.size)
        }
    }
    LaunchedEffect(active, motion.decorative) {
        if (!motion.decorative) return@LaunchedEffect
        var last = 0L
        // Frame loop runs while playing and until the spin and swell have settled afterwards.
        while (active || currentSpin > 0.01f || swell.floatValue > 0.001f) {
            withFrameNanos { now ->
                val seconds = if (last == 0L) 0f else (now - last) / 1_000_000_000f
                last = now
                val target = currentLevel().coerceIn(0f, 1f)
                // Fast attack, slow release, like a VU needle.
                val coefficient = if (target > swell.floatValue) 0.5f else seconds * 3f
                swell.floatValue += (target - swell.floatValue) * coefficient.coerceIn(0f, 1f)
                rotation.floatValue = (rotation.floatValue + currentSpin * seconds * (1f + swell.floatValue)) % 360f
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.elasticBounce()
                    morphTo((shapeIndex + 1) % shapes.size)
                },
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = rotation.floatValue
                    val scale = 1f + SWELL_SCALE * swell.floatValue
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            val morph = morphs.getValue(from.coerceIn(0, shapes.lastIndex))
                .getValue(shapeIndex.coerceIn(0, shapes.lastIndex))
            path.rewind()
            val cubics = morph.asCubics(progress.value)
            cubics.firstOrNull()?.let { path.moveTo(it.anchor0X * this.size.width, it.anchor0Y * this.size.height) }
            cubics.forEach { cubic ->
                path.cubicTo(
                    cubic.control0X * this.size.width,
                    cubic.control0Y * this.size.height,
                    cubic.control1X * this.size.width,
                    cubic.control1Y * this.size.height,
                    cubic.anchor1X * this.size.width,
                    cubic.anchor1Y * this.size.height,
                )
            }
            path.close()
            drawPath(path, container)
        }
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f)) togetherWith
                    fadeOut(motion.fastEffects())
            },
            label = "badgeIcon",
        ) { target ->
            Icon(target, contentDescription = null, tint = iconTint, modifier = Modifier.size(size * 0.42f))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun shapeFamily(mood: BadgeMood): List<RoundedPolygon> = when (mood) {
    BadgeMood.IDLE -> listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Cookie12Sided)
    BadgeMood.PHONE -> listOf(
        MaterialShapes.Cookie9Sided,
        MaterialShapes.SoftBurst,
        MaterialShapes.Clover8Leaf,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Flower,
    )
    BadgeMood.DIRECT -> listOf(
        MaterialShapes.Sunny,
        MaterialShapes.VerySunny,
        MaterialShapes.Burst,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.SoftBoom,
    )
}.map { it.normalized() }

private const val MORPH_INTERVAL_MS = 2_600L
private const val DEGREES_PER_SECOND = 28f
private const val SWELL_SCALE = 0.14f
