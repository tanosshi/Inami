package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LocalContentColor

@Composable
fun MorphingPlayPauseIcon(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val progress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "playPauseMorph",
    )
    val color = LocalContentColor.current
    val density = LocalDensity.current

    Canvas(
        modifier = modifier.semantics {
            contentDescription = if (isPlaying) "Pause" else "Play"
        },
    ) {
        fun Path.moveTo(point: Offset) = moveTo(point.x, point.y)
        fun Path.lineTo(point: Offset) = lineTo(point.x, point.y)
        fun point(playX: Float, playY: Float, pauseX: Float, pauseY: Float): Offset = Offset(
            x = with(density) { (playX + (pauseX - playX) * progress).dp.toPx() },
            y = with(density) { (playY + (pauseY - playY) * progress).dp.toPx() },
        )

        val topHalf = Path().apply {
            moveTo(point(9f, 6f, 8f, 6f))
            lineTo(point(21f, 13f, 13f, 6f))
            lineTo(point(9f, 13f, 13f, 20f))
            lineTo(point(9f, 13f, 8f, 20f))
            close()
        }
        val bottomHalf = Path().apply {
            moveTo(point(9f, 13f, 17f, 6f))
            lineTo(point(21f, 13f, 22f, 6f))
            lineTo(point(9f, 20f, 22f, 20f))
            lineTo(point(9f, 13f, 17f, 20f))
            close()
        }

        val origin = Offset(
            (size.width - with(density) { 30.dp.toPx() }) / 2f,
            (size.height - with(density) { 26.dp.toPx() }) / 2f,
        )
        topHalf.translate(origin)
        bottomHalf.translate(origin)
        drawPath(topHalf, color)
        drawPath(bottomHalf, color)
    }
}
