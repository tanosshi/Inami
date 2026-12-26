package com.tanos.inami.feature.lyrics

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.LyricsAlignment
import com.tanos.inami.model.LyricsAnimation
import com.tanos.inami.model.LyricsBackground
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsSpacing
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.LyricsTextColor
import com.tanos.inami.model.LyricsWeight
import com.tanos.inami.model.WordTiming
import kotlin.math.abs
import kotlin.math.min

@Immutable
internal class LyricsPresentation(
    val look: LyricsLook,
    val activeStyle: TextStyle,
    val inactiveStyle: TextStyle,
    val nextLineStyle: TextStyle,
    /** For the small lines above a lyric. */
    val noteStyle: TextStyle,
    val textAlign: TextAlign,
    val anchorFraction: Float,
    val lineGap: Dp,
    val inactiveAlpha: Float,
    val textColor: Color,
    val sungColor: Color,
    val unsungColor: Color,
    val surfaceColor: Color,
    val scrollSpec: AnimationSpec<Float>,
    /** Quicker than [scrollSpec], so the list keeps up with a finger on the seek bar. */
    val scrubSpec: AnimationSpec<Float>,
    val emphasisSpec: AnimationSpec<Float>,
    val animation: LyricsAnimation,
    val growActiveLine: Boolean,
    val blurPassed: Boolean,
    val blurUpcoming: Boolean,
    val maxBlur: Dp,
    val blurReachLines: Int,
    val wordStyle: com.tanos.inami.model.LyricsWordStyle,
    val leftShift: Dp,
) {
    val noteColor: Color get() = textColor.copy(alpha = textColor.alpha * NOTE_ALPHA)
    val fadeEdges: Boolean get() = surfaceColor.alpha == 0f
    val wheel: Boolean get() = look == LyricsLook.CIRCLE
    val fillsLines: Boolean get() = look == LyricsLook.KARAOKE
    val continuousScroll: Boolean get() = look == LyricsLook.SCROLLING

    val transformOrigin: TransformOrigin
        get() = when (textAlign) {
            TextAlign.Center -> TransformOrigin.Center
            TextAlign.End, TextAlign.Right -> TransformOrigin(1f, 0.5f)
            else -> TransformOrigin(0f, 0.5f)
        }

    fun blurFor(distance: Int): Dp {
        val blurred = (distance < 0 && blurPassed) || (distance > 0 && blurUpcoming)
        if (!blurred) return 0.dp
        return maxBlur * min(1f, abs(distance).toFloat() / blurReachLines)
    }

    fun alphaFor(distance: Int): Float {
        if (distance == 0) return 1f
        return if (wheel) min(inactiveAlpha, (1f - abs(distance) * 0.14f).coerceAtLeast(0.2f)) else inactiveAlpha
    }
}

@Composable
internal fun rememberLyricsPresentation(
    look: LyricsLook,
    style: LyricsStyle,
    fontScale: Float,
    textColor: Color,
    accentColor: Color,
    containerColor: Color,
): LyricsPresentation {
    val typography = MaterialTheme.typography
    val cardFallback = MaterialTheme.colorScheme.surfaceContainerHigh
    val motion = InamiMotion.current
    return remember(look, style, fontScale, textColor, accentColor, containerColor, typography, cardFallback, motion) {
        val base = when (look) {
            LyricsLook.FADED, LyricsLook.KARAOKE -> typography.headlineMedium
            LyricsLook.STATIC -> typography.headlineLarge
            else -> typography.headlineSmall
        }.scaledLyrics(fontScale)
        val align = when (style.alignment) {
            LyricsAlignment.START -> TextAlign.Start
            LyricsAlignment.CENTER -> TextAlign.Center
            LyricsAlignment.END -> TextAlign.End
            LyricsAlignment.PRESET -> when (look) {
                LyricsLook.FADED, LyricsLook.KARAOKE, LyricsLook.STATIC -> TextAlign.Center
                else -> TextAlign.Start
            }
        }
        val (presetActiveWeight, presetInactiveWeight) = when (look) {
            LyricsLook.KARAOKE -> FontWeight.ExtraBold to FontWeight.ExtraBold
            LyricsLook.SCROLLING -> FontWeight.Bold to FontWeight.Bold
            LyricsLook.STATIC -> FontWeight.Bold to FontWeight.Medium
            else -> FontWeight.Bold to FontWeight.Normal
        }
        val activeWeight = style.weight.fontWeight() ?: presetActiveWeight
        val inactiveWeight = style.inactiveWeight.fontWeight() ?: presetInactiveWeight
        val baseColor = when (style.textColor) {
            LyricsTextColor.PLAYER -> textColor
            LyricsTextColor.ACCENT -> accentColor
            LyricsTextColor.CUSTOM -> style.customTextColor?.let { Color(it) } ?: textColor
        }
        val sung = if (look == LyricsLook.KARAOKE) {
            if (style.textColor == LyricsTextColor.ACCENT) textColor else accentColor
        } else {
            baseColor
        }
        val unsung = if (look == LyricsLook.KARAOKE) baseColor else baseColor.copy(alpha = 0.45f)
        val opacity = style.backgroundOpacityPercent / 100f
        val surface = when (style.background) {
            LyricsBackground.NONE -> Color.Transparent
            LyricsBackground.CARD -> (if (containerColor.alpha > 0f) containerColor else cardFallback).copy(alpha = opacity)
            LyricsBackground.TINTED -> lerp(cardFallback, accentColor, 0.28f).copy(alpha = opacity)
            LyricsBackground.PRESET -> when (look) {
                LyricsLook.FADED, LyricsLook.SCROLLING, LyricsLook.STATIC -> Color.Transparent
                else -> containerColor
            }
        }
        val animation = if (style.animation == LyricsAnimation.PRESET) {
            when (look) {
                LyricsLook.CIRCLE, LyricsLook.STATIC -> LyricsAnimation.BOUNCY
                LyricsLook.KARAOKE -> LyricsAnimation.SNAPPY
                else -> LyricsAnimation.SMOOTH
            }
        } else {
            style.animation
        }
        val scrollSpec: AnimationSpec<Float> = when {
            !motion.enabled || animation == LyricsAnimation.NONE -> snap()
            animation == LyricsAnimation.BOUNCY && motion.decorative ->
                motion.tuned(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
            animation == LyricsAnimation.SNAPPY -> motion.fastSpatial()
            else -> motion.slowSpatial()
        }
        val emphasisSpec: AnimationSpec<Float> = when {
            !motion.enabled || animation == LyricsAnimation.NONE -> snap()
            animation == LyricsAnimation.SNAPPY -> motion.fastEffects()
            else -> motion.effects()
        }
        val gap = when (style.spacing) {
            LyricsSpacing.COMPACT -> 2.dp
            LyricsSpacing.REGULAR -> 10.dp
            LyricsSpacing.RELAXED -> 22.dp
        } + if (look == LyricsLook.CIRCLE) 4.dp else 0.dp
        LyricsPresentation(
            look = look,
            activeStyle = base.copy(fontWeight = activeWeight, textAlign = align),
            inactiveStyle = base.copy(fontWeight = inactiveWeight, textAlign = align),
            nextLineStyle = typography.titleLarge.scaledLyrics(fontScale).copy(fontWeight = inactiveWeight, textAlign = align),
            noteStyle = when (look) {
                LyricsLook.FADED, LyricsLook.KARAOKE, LyricsLook.STATIC -> typography.titleMedium
                else -> typography.titleSmall
            }.scaledLyrics(fontScale.coerceAtLeast(SMALLEST_NOTE_SCALE)).copy(textAlign = align),
            textAlign = align,
            anchorFraction = style.anchor.fraction,
            lineGap = gap,
            inactiveAlpha = style.inactiveOpacityPercent / 100f,
            textColor = baseColor,
            sungColor = sung,
            unsungColor = unsung,
            surfaceColor = surface,
            scrollSpec = scrollSpec,
            scrubSpec = if (motion.enabled) motion.spatial() else snap(),
            emphasisSpec = emphasisSpec,
            animation = animation,
            growActiveLine = style.growActiveLine,
            blurPassed = style.blurPassed,
            blurUpcoming = style.blurUpcoming,
            maxBlur = MaxLyricBlur * (style.blurStrengthPercent / 100f),
            blurReachLines = style.blurReachLines.coerceAtLeast(1),
            wordStyle = style.wordStyle,
            leftShift = if (surface.alpha == 0f) style.leftShiftDp.coerceIn(0, com.tanos.inami.model.LYRICS_LEFT_SHIFT_MAX_DP).dp else 0.dp,
        )
    }
}

private fun LyricsWeight.fontWeight(): FontWeight? = when (this) {
    LyricsWeight.PRESET -> null
    LyricsWeight.REGULAR -> FontWeight.Normal
    LyricsWeight.MEDIUM -> FontWeight.Medium
    LyricsWeight.BOLD -> FontWeight.Bold
    LyricsWeight.EXTRA_BOLD -> FontWeight.ExtraBold
    LyricsWeight.BLACK -> FontWeight.Black
}

internal fun TextStyle.scaledLyrics(scale: Float): TextStyle {
    val safeScale = scale.coerceIn(0.7f, 1.6f)
    return copy(
        fontSize = fontSize * safeScale,
        lineHeight = lineHeight * safeScale,
    )
}

internal fun lineEndMs(lines: List<LyricLine>, index: Int): Long {
    val line = lines[index]
    val cap = line.startMs + MinLineFillMs + line.text.length * FillMsPerChar
    val next = lines.getOrNull(index + 1)?.startMs ?: cap
    return min(next, cap).coerceAtLeast(line.startMs + 1)
}

internal fun LyricLine.withEvenWordTiming(endMs: Long): LyricLine {
    if (words.isNotEmpty() || text.isBlank()) return this
    val tokens = WordToken.findAll(text).map { it.value }.toList()
    if (tokens.isEmpty()) return this
    val weights = tokens.map { token -> token.count { !it.isWhitespace() }.coerceAtLeast(1) }
    val total = weights.sum().toFloat()
    val duration = (endMs - startMs).coerceAtLeast(1)
    var cursor = startMs
    var consumed = 0
    val timed = tokens.mapIndexed { index, token ->
        consumed += weights[index]
        val end = if (index == tokens.lastIndex) endMs else startMs + (duration * (consumed / total)).toLong()
        WordTiming(startMs = cursor, endMs = end, text = token).also { cursor = end }
    }
    return copy(words = timed, wordsEstimated = true)
}

internal val WordToken = Regex("\\s*\\S+\\s*")
private val MaxLyricBlur = 14.dp
private const val NOTE_ALPHA = 0.78f
private const val SMALLEST_NOTE_SCALE = 0.9f
private const val MinLineFillMs = 900L
private const val FillMsPerChar = 260L
