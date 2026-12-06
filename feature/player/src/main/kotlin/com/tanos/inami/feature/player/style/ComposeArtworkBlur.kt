package com.tanos.inami.feature.player.style

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion

/**
 * The cover kept sharp, with Compose 1.13's progressive blur spreading from the top edge down: the
 * image reads as itself up top and dissolves into a deep wash behind the controls.
 */
@Composable
internal fun ProgressiveArtworkBlurBackdrop(
    image: ImageBitmap?,
    blurPercent: Int,
    modifier: Modifier = Modifier,
) {
    val fade = animateFloatAsState(
        targetValue = if (image != null) 1f else 0f,
        animationSpec = InamiMotion.current.effects(),
        label = "progressiveBlurFade",
    )
    val strength = blurPercent.coerceIn(0, 100) / 100f
    Box(modifier.fillMaxSize().background(FallbackBackdrop)) {
        if (image != null) {
            Image(
                painter = remember(image) { BitmapPainter(image) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur {
                        // Read at draw time, so neither the fade nor the gradient recomposes the player.
                        alpha = fade.value
                        val reach = minOf(size.width.value, size.height.value).dp * (0.012f + 0.05f * strength)
                        blurRadiusSpec = BlurRadiusSpec.verticalGradient(
                            stops = listOf(
                                BlurStop(fraction = 0f, radius = reach * 0.15f),
                                BlurStop(fraction = 0.45f, radius = reach * 0.65f),
                                BlurStop(fraction = 1f, radius = reach),
                            ),
                        )
                    },
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.34f),
                    0.55f to Color.Black.copy(alpha = 0.48f),
                    1f to Color.Black.copy(alpha = 0.64f),
                ),
            )
        }
    }
}
