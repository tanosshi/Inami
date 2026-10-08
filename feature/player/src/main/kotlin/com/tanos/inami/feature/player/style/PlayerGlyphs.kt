package com.tanos.inami.feature.player.style

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import kotlin.math.min

@Composable
internal fun PlayPauseGlyph(isPlaying: Boolean, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val progress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playPauseGlyph",
    )
    val path = remember { Path() }
    Canvas(modifier.semantics { contentDescription = if (isPlaying) "Pause" else "Play" }) {
        path.reset()
        quad(path, PlayLeft, PauseLeft, progress)
        quad(path, PlayRight, PauseRight, progress)
        drawRounded(path, color)
    }
}

@Composable
internal fun SeekGlyph(forward: Boolean, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val path = remember { Path() }
    Canvas(modifier) {
        path.reset()
        val first = if (forward) SeekFirst else SeekFirst.map { Offset(1f - it.x, it.y) }
        val second = if (forward) SeekSecond else SeekSecond.map { Offset(1f - it.x, it.y) }
        polygon(path, first)
        polygon(path, second)
        drawRounded(path, color)
    }
}

private fun DrawScope.unit(point: Offset): Offset {
    val side = min(size.width, size.height)
    val left = (size.width - side) / 2f
    val top = (size.height - side) / 2f
    return Offset(left + point.x * side, top + point.y * side)
}

private fun DrawScope.quad(path: Path, from: List<Offset>, to: List<Offset>, fraction: Float) {
    from.indices.forEach { index ->
        val point = unit(androidx.compose.ui.geometry.lerp(from[index], to[index], fraction))
        if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    path.close()
}

private fun DrawScope.polygon(path: Path, points: List<Offset>) {
    points.forEachIndexed { index, raw ->
        val point = unit(raw)
        if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    path.close()
}

private fun DrawScope.drawRounded(path: Path, color: Color) {
    val corner = min(size.width, size.height) * CornerFraction
    drawPath(path, color)
    drawPath(path, color, style = Stroke(width = corner, join = StrokeJoin.Round, cap = StrokeCap.Round))
}

private const val CornerFraction = 0.075f

// Shapes are inset by half the rounding stroke so the visible glyph keeps its nominal size.
private val PlayLeft = listOf(Offset(0.29f, 0.19f), Offset(0.57f, 0.355f), Offset(0.57f, 0.645f), Offset(0.29f, 0.81f))
private val PlayRight = listOf(Offset(0.56f, 0.35f), Offset(0.81f, 0.5f), Offset(0.81f, 0.5f), Offset(0.56f, 0.65f))
private val PauseLeft = listOf(Offset(0.25f, 0.2f), Offset(0.41f, 0.2f), Offset(0.41f, 0.8f), Offset(0.25f, 0.8f))
private val PauseRight = listOf(Offset(0.59f, 0.2f), Offset(0.75f, 0.2f), Offset(0.75f, 0.8f), Offset(0.59f, 0.8f))
private val SeekFirst = listOf(Offset(0.1f, 0.27f), Offset(0.49f, 0.5f), Offset(0.1f, 0.73f))
private val SeekSecond = listOf(Offset(0.5f, 0.27f), Offset(0.89f, 0.5f), Offset(0.5f, 0.73f))

internal object PlayerGlyphs {
    val QuoteBubble: ImageVector by lazy {
        ImageVector.Builder("QuoteBubble", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineJoin = StrokeJoin.Round,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(7.5f, 4f)
                lineTo(16.5f, 4f)
                arcTo(4.5f, 4.5f, 0f, false, true, 21f, 8.5f)
                lineTo(21f, 12.5f)
                arcTo(4.5f, 4.5f, 0f, false, true, 16.5f, 17f)
                lineTo(11.5f, 17f)
                lineTo(7f, 20.5f)
                lineTo(7.3f, 17f)
                arcTo(4.3f, 4.3f, 0f, false, true, 3f, 12.5f)
                lineTo(3f, 8.5f)
                arcTo(4.5f, 4.5f, 0f, false, true, 7.5f, 4f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                quoteMark(9.4f)
                quoteMark(14.6f)
            }
        }.build()
    }

    val AudioOutput: ImageVector by lazy {
        ImageVector.Builder("AudioOutput", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                arc(radius = 9f)
                arc(radius = 5.2f)
            }
            path(
                fill = SolidColor(Color.Black),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.4f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 14.6f)
                lineTo(16.2f, 21f)
                lineTo(7.8f, 21f)
                close()
            }
        }.build()
    }

    private fun androidx.compose.ui.graphics.vector.PathBuilder.quoteMark(centerX: Float) {
        val centerY = 9.6f
        val radius = 1.55f
        moveTo(centerX - radius, centerY)
        arcTo(radius, radius, 0f, true, true, centerX + radius, centerY)
        quadTo(centerX + radius + 0.1f, centerY + 2.8f, centerX - 1.1f, centerY + 4f)
        lineTo(centerX - 1.4f, centerY + 3.3f)
        quadTo(centerX - 0.1f, centerY + 2.4f, centerX + 0.1f, centerY + radius)
        arcTo(radius, radius, 0f, false, true, centerX - radius, centerY)
        close()
    }

    private fun androidx.compose.ui.graphics.vector.PathBuilder.arc(radius: Float) {
        val centerX = 12f
        val centerY = 12.5f
        val diagonal = radius * 0.7071f
        moveTo(centerX - diagonal, centerY + diagonal)
        arcTo(radius, radius, 0f, true, true, centerX + diagonal, centerY + diagonal)
    }
}
