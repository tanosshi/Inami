package com.tanos.inami.feature.lyrics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.LyricsAnimation

@Composable
internal fun StaticLyricsPanel(
    lines: List<LyricLine>,
    notes: LyricNotes?,
    notesAlpha: () -> Float,
    activeIndex: Int,
    livePosition: () -> Long,
    presentation: LyricsPresentation,
    onSeek: (Long) -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val nextBlurPx = with(LocalDensity.current) { presentation.blurFor(1).toPx() }
    val forward = remember(presentation.animation, motion) { staticLineTransition(presentation.animation, motion, direction = 1) }
    val back = remember(presentation.animation, motion) { staticLineTransition(presentation.animation, motion, direction = -1) }
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        AnimatedContent(
            targetState = activeIndex,
            transitionSpec = { if (targetState < initialState) back else forward },
            contentAlignment = BiasAlignment(0f, -1f),
            modifier = Modifier
                .fillMaxWidth()
                .align(BiasAlignment(0f, presentation.anchorFraction * 2.4f - 1f)),
            label = "staticLyric",
        ) { index ->
            val line = lines.getOrNull(index) ?: return@AnimatedContent
            val next = lines.getOrNull(index + 1)
            Column(Modifier.fillMaxWidth()) {
                LyricNotesText(notes?.get(index).orEmpty(), presentation.noteStyle, presentation.noteColor, notesAlpha)
                val timed = when {
                    line.words.isNotEmpty() -> line
                    presentation.fillsLines -> remember(line, lines) { line.withEvenWordTiming(lineEndMs(lines, index)) }
                    else -> null
                }
                val currentModifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.microDialPrecision()
                        onSeek(line.startMs)
                    }
                if (timed != null && line.text.isNotBlank()) {
                    WordSyncedLyricLine(
                        line = timed,
                        positionMs = livePosition,
                        style = presentation.activeStyle,
                        sungColor = presentation.sungColor,
                        unsungColor = presentation.unsungColor,
                        modifier = currentModifier,
                        wordStyle = presentation.wordStyle,
                    )
                } else {
                    Text(
                        text = line.text.ifBlank { "♪" },
                        style = presentation.activeStyle,
                        color = presentation.textColor,
                        modifier = currentModifier,
                    )
                }
                if (next != null) {
                    Spacer(Modifier.height(presentation.lineGap + 8.dp))
                    Text(
                        text = next.text.ifBlank { "♪" },
                        style = presentation.nextLineStyle,
                        color = presentation.textColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = presentation.inactiveAlpha
                                renderEffect = if (nextBlurPx > 0.5f) {
                                    BlurEffect(nextBlurPx, nextBlurPx, TileMode.Decal)
                                } else {
                                    null
                                }
                            }
                            .clickable {
                                haptic.microDialPrecision()
                                onSeek(next.startMs)
                            },
                    )
                }
            }
        }
    }
}

private fun staticLineTransition(animation: LyricsAnimation, motion: InamiMotion, direction: Int): ContentTransform {
    val (enter, exit) = when {
        !motion.enabled || animation == LyricsAnimation.NONE -> EnterTransition.None to ExitTransition.None
        animation == LyricsAnimation.SNAPPY -> fadeIn(motion.fastEffects()) to fadeOut(motion.fastEffects())
        animation == LyricsAnimation.BOUNCY -> {
            val bounce: FiniteAnimationSpec<IntOffset> = if (motion.decorative) {
                motion.tuned(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
            } else {
                motion.spatial()
            }
            (slideInVertically(bounce) { direction * it / 2 } + scaleIn(motion.spatial(), initialScale = 0.9f) + fadeIn(motion.effects())) to
                (slideOutVertically(motion.spatial()) { -direction * it / 3 } + fadeOut(motion.fastEffects()))
        }
        else -> (slideInVertically(motion.spatial()) { direction * it / 3 } + fadeIn(motion.effects())) to
            (slideOutVertically(motion.spatial()) { -direction * it / 3 } + fadeOut(motion.fastEffects()))
    }
    return ContentTransform(enter, exit, sizeTransform = SizeTransform(clip = false))
}
