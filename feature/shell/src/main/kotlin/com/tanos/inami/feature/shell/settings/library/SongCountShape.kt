package com.tanos.inami.feature.shell.settings.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.graphics.shapes.Morph
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.InamiMorphShape

internal enum class CountMood { CALM, READING, FAILED }

/**
 * The cookie behind the song count. It drifts round while it can be seen, speeds up and grows spikes while music is
 * being read, and settles with a small bounce afterwards. The angle is only read in the layer, so a turning shape
 * never draws again, and [content] stays upright.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SongCountShape(mood: CountMood, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val morph = remember { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.SoftBurst) }
    val spikes = remember { Animatable(if (mood == CountMood.CALM) 0f else 1f) }
    val speed = remember { Animatable(mood.degreesPerSecond) }
    val scale = remember { Animatable(1f) }
    var angle by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(true) }
    var last by remember { mutableStateOf(mood) }
    val color = animateColorAsState(
        targetValue = if (mood == CountMood.FAILED) colors.error else colors.primary,
        animationSpec = motion.effects(),
        label = "songCountShape",
    )

    LaunchedEffect(mood) { spikes.animateTo(if (mood == CountMood.CALM) 0f else 1f, motion.slowSpatial()) }
    LaunchedEffect(mood) { speed.animateTo(mood.degreesPerSecond, motion.slowSpatial()) }
    LaunchedEffect(mood) {
        val settles = last == CountMood.READING && mood != CountMood.READING
        last = mood
        if (settles && motion.enabled) {
            scale.animateTo(PRESSED_IN, motion.fastSpatial())
            scale.animateTo(1f, motion.tuned(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
        }
    }
    LaunchedEffect(motion.decorative, visible) {
        if (!motion.decorative || !visible) return@LaunchedEffect
        var before = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                angle = (angle + speed.value * (now - before) / NANOS_PER_SECOND) % FULL_TURN
                before = now
            }
        }
    }

    Box(modifier.onVisibilityChanged(minFractionVisible = 0.05f) { visible = it }, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = angle
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .drawWithCache {
                    val outline = InamiMorphShape(morph, spikes.value.coerceIn(0f, 1f)).createOutline(size, layoutDirection, this)
                    onDrawBehind { drawOutline(outline, color.value) }
                },
        )
        content()
    }
}

private val CountMood.degreesPerSecond: Float
    get() = when (this) {
        CountMood.CALM -> 7f
        CountMood.READING -> 80f
        CountMood.FAILED -> 0f
    }

private const val PRESSED_IN = 0.9f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val FULL_TURN = 360f
