package com.tanos.inami.feature.player

import androidx.compose.animation.core.Animatable
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin

@Composable
internal fun rememberEasedClock(running: Boolean, wrapSeconds: Float, stopMs: Int = 1_100, startMs: Int = 700): FloatState {
    val clock = remember { mutableFloatStateOf(0f) }
    val moving = running && InamiMotion.current.decorative
    val rate = remember { Animatable(if (moving) 1f else 0f) }
    LaunchedEffect(moving) {
        rate.animateTo(if (moving) 1f else 0f, tween(if (moving) startMs else stopMs, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(rate) {
        snapshotFlow { rate.value > 0f }.distinctUntilChanged().collectLatest { moving ->
            if (!moving) return@collectLatest
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    val step = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f) * rate.value
                    clock.floatValue = (clock.floatValue + step) % wrapSeconds
                    last = now
                }
            }
        }
    }
    return clock
}

@Immutable
class RibbonColors internal constructor(
    val back: Pair<Color, Color>,
    val middle: Pair<Color, Color>,
    val lead: Pair<Color, Color>,
    val thumb: Color,
) {
    companion object {
        fun of(lead: Color, middle: Color = lead, back: Color = lead) = RibbonColors(
            back = back.tone(0.18f).copy(alpha = 0.42f) to back.tone(-0.15f).copy(alpha = 0.32f),
            middle = middle.tone(-0.16f).copy(alpha = 0.72f) to middle.tone(0.18f).copy(alpha = 0.62f),
            lead = lead.tone(0.20f).copy(alpha = 0.98f) to lead.tone(-0.14f).copy(alpha = 0.92f),
            thumb = lead.tone(-0.06f),
        )
    }
}

internal class RibbonPaths {
    val layers = List(3) { Path() }
    val clip = Path()
    private var strokeDensity = 0f
    private var strokes = emptyList<Stroke>()

    fun strokes(density: Float): List<Stroke> {
        if (density != strokeDensity) {
            strokeDensity = density
            strokes = RibbonStrokeWidthsDp.map { Stroke(it * density, cap = StrokeCap.Round, join = StrokeJoin.Round) }
        }
        return strokes
    }

    private var brushColors: RibbonColors? = null
    private var brushEnd = 0f
    private var brushes = emptyList<Brush>()

    fun brushes(colors: RibbonColors, end: Float): List<Brush> {
        val snappedEnd = ceil(end).coerceAtLeast(1f)
        if (colors !== brushColors || snappedEnd != brushEnd) {
            brushColors = colors
            brushEnd = snappedEnd
            fun gradient(first: Color, second: Color) = Brush.horizontalGradient(listOf(first, second), 0f, snappedEnd)
            brushes = listOf(
                gradient(colors.back.first, colors.back.second),
                gradient(colors.middle.first, colors.middle.second),
                gradient(colors.lead.first, colors.lead.second),
                gradient(colors.lead.first.copy(alpha = 1f), colors.lead.second.copy(alpha = 1f)),
            )
        }
        return brushes
    }
}

internal fun DrawScope.drawRibbonWaves(
    paths: RibbonPaths,
    fraction: Float,
    centerY: Float,
    clock: Float,
    amplitude: Float,
    colors: RibbonColors,
    inactive: Color,
    showThumb: Boolean = true,
) {
    val width = size.width
    val track = RibbonTrack.toPx()
    val half = track / 2f
    val thumbX = fraction.coerceIn(0f, 1f) * width
    val top = centerY - half
    val calm = RibbonCalm.toPx()
    drawLine(inactive, Offset(0f, centerY), Offset(width, centerY), track, StrokeCap.Round)
    if (thumbX > 0f) {
        paths.clip.reset()
        paths.clip.addRoundRect(RoundRect(Rect(-half, 0f, thumbX + half, size.height), CornerRadius(half)))
        clipPath(paths.clip) {
            val transitionLength = minOf(44.dp.toPx(), thumbX * 0.48f)
            val step = 1.5.dp.toPx()
            RibbonLayers.forEachIndexed { index, layer ->
                val path = paths.layers[index]
                val waveAmplitude = calm + (layer.amplitude.toPx() - calm) * amplitude
                val phase = clock * TwoPi / layer.periodSeconds + layer.offset
                val k = TwoPi / layer.wavelength.toPx()
                path.reset()
                path.moveTo(0f, top)
                var x = 0f
                while (x < thumbX) {
                    val start = if (transitionLength > 0f) smootherstep(x / transitionLength) else 1f
                    val end = if (transitionLength > 0f) smootherstep((thumbX - x) / transitionLength) else 1f
                    path.lineTo(x, top - (0.5f + 0.5f * sin(x * k - phase)) * waveAmplitude * start * end)
                    x += step
                }
                path.lineTo(thumbX, top)
            }
            val brushes = paths.brushes(colors, thumbX)
            val strokes = paths.strokes(density)
            drawPath(paths.layers[0], brushes[0], style = strokes[0])
            drawPath(paths.layers[1], brushes[1], style = strokes[1])
            drawPath(paths.layers[2], brushes[2], style = strokes[2])
            drawLine(
                brushes[3],
                Offset(0f, centerY),
                Offset(thumbX, centerY),
                track,
                StrokeCap.Round,
            )
        }
    }
    if (showThumb) {
        val radius = RibbonThumb.toPx()
        drawCircle(colors.thumb.copy(alpha = 0.28f), radius + 3.dp.toPx(), Offset(thumbX, centerY))
        drawCircle(colors.thumb, radius, Offset(thumbX, centerY))
    }
}

private class RibbonLayer(val wavelength: Dp, val amplitude: Dp, val periodSeconds: Float, val offset: Float)

private val RibbonLayers = listOf(
    RibbonLayer(160.dp, 13.dp, 2.4f, 2.2f),
    RibbonLayer(125.dp, 10.dp, 1.8f, 1.2f),
    RibbonLayer(95.dp, 7.5.dp, 1.3f, 0f),
)

/** Common period of the three layers (2.4 s, 1.8 s, 1.3 s), so wrapping the clock never jumps. */
internal const val RibbonClockWrap = 93.6f

internal val RibbonRise = 15.dp
private val RibbonTrack = 4.5.dp
private val RibbonCalm = 1.2.dp
private val RibbonThumb = 7.5.dp
private val RibbonStrokeWidthsDp = listOf(1f, 1.2f, 1.6f)
private const val TwoPi = (2 * PI).toFloat()

private fun smootherstep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * c * (c * (c * 6f - 15f) + 10f)
}

private fun Color.hsv(): FloatArray {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(), hsv)
    return hsv
}

internal fun Color.luminous(minBrightness: Float): Color {
    val hsv = hsv()
    if (hsv[2] < minBrightness) hsv[2] = minBrightness
    if (hsv[1] in 0.05f..0.35f) hsv[1] = 0.35f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private fun Color.tone(lightness: Float): Color {
    val hsv = hsv()
    val floor = if (hsv[1] > 0.05f) 0.15f else 0f
    hsv[1] = (hsv[1] * if (lightness > 0f) 0.88f else 1.3f).coerceIn(floor, 1f)
    hsv[2] = (hsv[2] + lightness).coerceIn(floor, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv)).copy(alpha = alpha)
}
