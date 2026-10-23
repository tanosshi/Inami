package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.InamiMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

internal data class OrbitSatellite(val icon: ImageVector, val shape: RoundedPolygon)

private val satelliteAngles = floatArrayOf(-58f, 32f, 148f, 212f)

/**
 * A main shape with up to four small shapes around it, each carrying an icon. The satellites pop in one by one,
 * then bob gently on their own phase; all motion is read in the draw phase.
 */
@Composable
internal fun SetupOrbitHero(
    mainShape: RoundedPolygon,
    mainSize: Dp,
    satellites: List<OrbitSatellite>,
    modifier: Modifier = Modifier,
    mainColor: Color = MaterialTheme.colorScheme.primaryContainer,
    center: @Composable BoxScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val satelliteSize = mainSize * 0.3f
    val orbit = mainSize * 0.66f
    val bob = if (motion.decorative) {
        rememberInfiniteTransition(label = "orbitBob").animateFloat(
            initialValue = 0f,
            targetValue = 2f * PI.toFloat(),
            animationSpec = infiniteRepeatable(tween(5_200, easing = LinearEasing), RepeatMode.Restart),
            label = "orbitBobPhase",
        )
    } else {
        null
    }
    val satelliteTints = listOf(colors.tertiaryContainer, colors.secondaryContainer, colors.primary, colors.tertiary)
    val satelliteContent = listOf(colors.onTertiaryContainer, colors.onSecondaryContainer, colors.onPrimary, colors.onTertiary)

    val glow = colors.primary.copy(alpha = 0.22f)
    Box(
        modifier = modifier
            .size(mainSize + satelliteSize * 1.6f)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(listOf(glow, Color.Transparent), center = this.center, radius = size.minDimension / 2f),
                    radius = size.minDimension / 2f,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        SetupHeroShape(
            shape = mainShape,
            size = mainSize,
            container = mainColor,
            modifier = Modifier.graphicsLayer {
                val breath = if (bob != null) 1f + sin(bob.value) * 0.025f else 1f
                scaleX = breath
                scaleY = breath
            },
            content = center,
        )
        satellites.take(satelliteAngles.size).forEachIndexed { index, satellite ->
            val appear = remember { Animatable(if (motion.enabled) 0f else 1f) }
            LaunchedEffect(Unit) {
                delay(220L + index * 110L)
                appear.animateTo(1f, motion.spatial())
            }
            val radians = satelliteAngles[index] * PI.toFloat() / 180f
            val shape = satellite.shape.toShape()
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val phase = (bob?.value ?: 0f) + index * 1.3f
                        val wobble = if (bob != null) sin(phase) * 5.dp.toPx() else 0f
                        translationX = cos(radians) * orbit.toPx()
                        translationY = sin(radians) * orbit.toPx() + wobble
                        scaleX = appear.value
                        scaleY = appear.value
                        rotationZ = if (bob != null) sin(phase * 0.5f) * 10f else 0f
                    }
                    .size(satelliteSize)
                    .background(satelliteTints[index % satelliteTints.size], shape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    satellite.icon,
                    contentDescription = null,
                    tint = satelliteContent[index % satelliteContent.size],
                    modifier = Modifier.size(satelliteSize * 0.46f),
                )
            }
        }
    }
}

internal val defaultSatelliteShapes = listOf(
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Pill,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Gem,
)

internal val HeroMainSize = 168.dp
internal val HeroMainSizeCompact = 116.dp
