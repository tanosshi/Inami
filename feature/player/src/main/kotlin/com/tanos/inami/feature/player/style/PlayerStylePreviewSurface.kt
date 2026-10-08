package com.tanos.inami.feature.player.style

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerStyle

@Composable
fun PlayerStylePreviewSurface(
    style: PlayerStyle,
    artworkUri: String?,
    palette: ArtworkPalette?,
    shape: Shape,
    modifier: Modifier = Modifier,
    coverBottomFraction: Float = 1.05f,
    content: @Composable () -> Unit,
) {
    val colors = rememberBackdropColors(palette)
    BoxWithConstraints(modifier.clip(shape)) {
        val heroBottom: Dp = if (style.coverStyle == PlayerCoverStyle.FULL_BLEED) maxWidth * coverBottomFraction else 0.dp
        if (style.backdrop == PlayerBackdrop.THEME && style.coverStyle != PlayerCoverStyle.FULL_BLEED) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceContainer))
        } else {
            PlayerBackdropLayer(
                style = style,
                artworkUri = artworkUri,
                colors = colors,
                focusLyrics = false,
                animate = false,
                heroBottom = heroBottom,
                modifier = Modifier.matchParentSize(),
            )
        }
        PlayerStyleTheme(style, forceImmersive = style.coverStyle == PlayerCoverStyle.FULL_BLEED) { content() }
    }
}

@Composable
fun Modifier.playerGlass(shape: Shape, active: Boolean = false): Modifier = glass(shape, active)
