package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.runtime.remember
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.customFontFamily
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.FloatingLyricAnimation

@Composable
fun FloatingLyricsOverlayContent(
    lines: List<String>,
    activeIndex: Int,
    style: FloatingLyricsStyle,
    modifier: Modifier = Modifier,
) {
    val background = when {
        style.noBackground -> Color.Transparent
        style.bgColor != null -> Color(style.bgColor)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
    }
    val darkSystem = isSystemInDarkTheme()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val textColor = if (style.autoContrast) {
        val behind = if (background == Color.Transparent) {
            if (darkSystem) Color.Black else Color.White
        } else {
            background
        }
        if (behind.luminance() > 0.5f) Color.Black else Color.White
    } else {
        style.textColor?.let { Color(it) } ?: onSurface
    }
    val customFamily = remember(style.customFont) { style.customFont?.let(::customFontFamily) }
    val fontFamily = if (style.font == AppFont.CUSTOM && customFamily != null) customFamily else appFontFamily(style.font)
    val lineCount = style.lineCount.coerceAtLeast(1)
    val overlayAlpha = style.opacity.coerceIn(0, 100) / 100f

    val window = if (lines.isEmpty()) {
        emptyList()
    } else {
        val start = activeIndex.coerceIn(0, lines.lastIndex)
        lines.subList(start, minOf(start + lineCount, lines.size))
    }

    val motion = InamiMotion.current
    Column(
        modifier = modifier
            .widthIn(max = 320.dp)
            .alpha(overlayAlpha)
            .clip(RoundedCornerShape(style.cornerRadiusDp.dp))
            .background(background)
            .padding(style.paddingDp.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AnimatedContent(
            targetState = window,
            // Snap the container to the new size so a short→long line change doesn't
            // morph the bounds and overlap the incoming text mid-animation.
            transitionSpec = {
                transitionFor(style.animation, motion).using(
                    androidx.compose.animation.SizeTransform(clip = false) { _, _ ->
                        androidx.compose.animation.core.snap()
                    },
                )
            },
            label = "floating-lyrics",
        ) { current ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (current.isEmpty()) {
                    LyricLine("♪", textColor, fontFamily, style.fontSizeSp, active = true)
                } else {
                    current.forEachIndexed { index, text ->
                        LyricLine(
                            text = text.ifBlank { "♪" },
                            color = if (index == 0) textColor else textColor.copy(alpha = 0.6f),
                            fontFamily = fontFamily,
                            fontSizeSp = style.fontSizeSp,
                            active = index == 0,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricLine(
    text: String,
    color: Color,
    fontFamily: FontFamily,
    fontSizeSp: Int,
    active: Boolean,
) {
    Text(
        text = text,
        color = color,
        fontFamily = fontFamily,
        fontSize = fontSizeSp.sp,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center,
    )
}

private fun transitionFor(animation: FloatingLyricAnimation, motion: InamiMotion): ContentTransform {
    val spec = motion.effects<Float>()
    return when (animation) {
        FloatingLyricAnimation.NONE ->
            EnterTransition.None togetherWith ExitTransition.None
        FloatingLyricAnimation.FADE ->
            fadeIn(spec) togetherWith fadeOut(spec)
        FloatingLyricAnimation.CAROUSEL ->
            (slideInVertically(motion.spatial()) { it } + fadeIn(spec)) togetherWith
                (slideOutVertically(motion.spatial()) { -it } + fadeOut(spec))
        FloatingLyricAnimation.MORPH ->
            (scaleIn(motion.spatial(), initialScale = 0.92f) + fadeIn(spec)) togetherWith
                (scaleOut(motion.spatial(), targetScale = 1.08f) + fadeOut(spec))
        FloatingLyricAnimation.APPEAR ->
            (scaleIn(motion.spatial(), initialScale = 0.8f) + fadeIn(spec)) togetherWith fadeOut(spec)
        FloatingLyricAnimation.BLOCKY ->
            (expandVertically(motion.spatial()) + fadeIn(spec)) togetherWith
                (shrinkVertically(motion.spatial()) + fadeOut(spec))
    }
}
