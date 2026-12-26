package com.tanos.inami.designsystem.component

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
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
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playPauseMorph",
    )
    val color = LocalContentColor.current
    val path = remember { Path() }

    Canvas(
        modifier = modifier.semantics {
            contentDescription = if (isPlaying) "Pause" else "Play"
        },
    ) {
        val left = (size.width - 30.dp.toPx()) / 2f
        val top = (size.height - 26.dp.toPx()) / 2f
        fun corner(playX: Float, playY: Float, pauseX: Float, pauseY: Float, first: Boolean = false) {
            val x = left + (playX + (pauseX - playX) * progress).dp.toPx()
            val y = top + (playY + (pauseY - playY) * progress).dp.toPx()
            if (first) path.moveTo(x, y) else path.lineTo(x, y)
        }

        // One path, and halves that overlap: two separately smoothed edges on the same line leave a hairline.
        path.reset()
        corner(9f, 6f, 8f, 6f, first = true)
        corner(21f, 13f, 13f, 6f)
        corner(9f, 13f, 13f, 20f)
        corner(9f, 13f, 8f, 20f)
        path.close()
        corner(9f, 12.5f, 17f, 6f, first = true)
        corner(21f, 13f, 22f, 6f)
        corner(9f, 20f, 22f, 20f)
        corner(9f, 13f, 17f, 20f)
        path.close()
        drawPath(path, color)
    }
}
