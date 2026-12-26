package com.tanos.inami.feature.shell.uipresets

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.artworkBlur

private val LightPaper = Color(0xFFFCFCFC)

@Composable
@ReadOnlyComposable
private fun isLightPlayer(): Boolean = MaterialTheme.colorScheme.surface.luminance() > 0.5f

/** Text and icons straight on the backdrop. */
@Composable
@ReadOnlyComposable
internal fun discodInk(): Color = if (isLightPlayer()) MaterialTheme.colorScheme.onSurface else Color.White

@Composable
internal fun DiscodBackdrop(artworkUri: String?, colors: CoverColors?, landscape: Boolean) {
    if (isLightPlayer()) {
        LightBackdrop(colors, landscape)
    } else {
        DarkBackdrop(artworkUri, colors?.tint ?: Color.Black, landscape)
    }
}

@Composable
private fun LightBackdrop(colors: CoverColors?, landscape: Boolean) {
    val spec = InamiMotion.current.slowEffects<Color>()
    val start by animateColorAsState(colors?.startGlow ?: NeutralGlow, spec, label = "discodStartGlow")
    val end by animateColorAsState(colors?.endGlow ?: NeutralGlow, spec, label = "discodEndGlow")
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            drawRect(LightPaper)
            if (landscape) {
                glow(start, Offset(size.width * 0.70f, size.height), size.width * 0.50f)
                glow(end, Offset(size.width, size.height * 0.75f), size.width * 0.30f)
            } else {
                glow(start, Offset(size.width * 0.10f, size.height * 0.82f), size.height * 0.46f)
                glow(end, Offset(size.width * 0.92f, size.height), size.height * 0.30f)
            }
        },
    )
}

private fun DrawScope.glow(color: Color, center: Offset, radius: Float) = drawRect(
    Brush.radialGradient(
        0f to color,
        0.35f to color.copy(alpha = 0.85f),
        0.70f to color.copy(alpha = 0.30f),
        1f to color.copy(alpha = 0f),
        center = center,
        radius = radius,
    ),
)

@Composable
private fun DarkBackdrop(artworkUri: String?, tint: Color, landscape: Boolean) {
    Box(
        Modifier.fillMaxSize().background(
            discodGradient(landscape, 0.0f to Color.Black, 0.48f to Color.Black, 1.0f to lerp(tint, Color.Black, 0.58f)),
        ),
    )
    AsyncImage(
        model = artworkUri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = 1.22f
                scaleY = 1.22f
            }
            .artworkBlur(92.dp)
            .alpha(0.36f),
    )
    Box(
        Modifier.fillMaxSize().background(
            discodGradient(
                landscape,
                0.0f to Color.Black,
                (if (landscape) 0.2f else 0.48f) to Color.Black,
                0.64f to Color.Black.copy(alpha = 0.72f),
                1.0f to Color.Black.copy(alpha = 0.38f),
            ),
        ),
    )
}

/** The cover's colour comes in from below upright, and from behind the controls on its side. */
private fun discodGradient(landscape: Boolean, vararg stops: Pair<Float, Color>): Brush =
    if (landscape) Brush.horizontalGradient(*stops) else Brush.verticalGradient(*stops)
