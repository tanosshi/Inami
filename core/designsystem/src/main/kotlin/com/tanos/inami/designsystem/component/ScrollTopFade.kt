package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion

/**
 * Fades list content into the edge at [topInset] once [state] has scrolled, instead of slicing it.
 * Content above [topInset] (under the top bar) fades out with it, matching a list padded below the bar.
 */
@Composable
fun Modifier.scrollTopFade(
    state: ScrollableState,
    topInset: Dp = 0.dp,
    height: Dp = 24.dp,
): Modifier {
    val scrolled by remember(state) { derivedStateOf { state.canScrollBackward } }
    val strength by animateFloatAsState(
        targetValue = if (scrolled) 1f else 0f,
        animationSpec = InamiMotion.current.fastEffects(),
        label = "scrollTopFade",
    )
    return topFadingEdge(topInset, height) { strength }
}

fun Modifier.topFadingEdge(topInset: Dp, height: Dp, strength: () -> Float): Modifier =
    graphicsLayer {
        compositingStrategy = if (strength() > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        val amount = strength()
        if (amount <= 0f) return@drawWithContent
        val insetPx = topInset.toPx()
        val fadePx = height.toPx()
        val edge = Color.Black.copy(alpha = 1f - amount)
        if (insetPx > 0f) {
            drawRect(color = edge, size = Size(size.width, insetPx), blendMode = BlendMode.DstIn)
        }
        drawRect(
            brush = Brush.verticalGradient(
                0f to edge,
                1f to Color.Black,
                startY = insetPx,
                endY = insetPx + fadePx,
            ),
            topLeft = Offset(0f, insetPx),
            size = Size(size.width, fadePx),
            blendMode = BlendMode.DstIn,
        )
    }
