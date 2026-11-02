package com.tanos.inami.feature.player.style

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.designsystem.LocalHapticController

@Composable
internal fun PlainPlayButton(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    playStyle: PlayButtonStyle,
    shapeCorner: Dp,
    shapeWide: Boolean,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.9f else 1f,
        spring(dampingRatio = motion.damping(Spring.DampingRatioMediumBouncy), stiffness = Spring.StiffnessMediumLow),
        label = "plainPlayScale",
    )
    val resting = ShapeHeight / 2 * (shapeCorner.value.coerceIn(0f, 36f) / 36f)
    val corner by animateDpAsState(
        if (pressed) resting * 0.55f else resting,
        spring(dampingRatio = motion.damping(Spring.DampingRatioMediumBouncy), stiffness = Spring.StiffnessMediumLow),
        label = "plainPlayCorner",
    )
    val shapeWidth by animateDpAsState(if (shapeWide) ShapeHeight * 1.5f else ShapeHeight, motion.spatial(), label = "plainPlayWidth")
    val shape: Shape = when (playStyle) {
        PlayButtonStyle.SHAPE -> RoundedCornerShape(corner.coerceAtLeast(0.dp))
        else -> CircleShape
    }
    val size = when (playStyle) {
        PlayButtonStyle.PILL -> Modifier.width(PillWidth).height(PillHeight)
        PlayButtonStyle.SHAPE -> Modifier.width(shapeWidth).height(ShapeHeight)
        else -> Modifier.size(CircleSize)
    }
    Box(
        modifier = Modifier
            .then(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(playerInk, shape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = { haptic.raindropSplashClean(); onPlayPause() })
            .semantics { contentDescription = if (isPlaying) "Pause" else "Play" },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            val glyphDamping = motion.damping(0.7f)
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (fadeIn(tween(120)) + scaleIn(spring(dampingRatio = glyphDamping, stiffness = 500f), initialScale = 0.7f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.7f))
                },
                label = "plainPlayGlyph",
            ) { playing ->
                Icon(
                    if (playing) ReferenceIcons.Pause else ReferenceIcons.Play,
                    contentDescription = null,
                    tint = playerPaper,
                    modifier = Modifier.size(if (playStyle == PlayButtonStyle.PILL) 26.dp else 38.dp),
                )
            }
            if (playStyle == PlayButtonStyle.PILL) {
                Spacer(Modifier.width(8.dp))
                MorphingText(
                    text = if (isPlaying) "Pause" else "Play",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = playerPaper,
                )
            }
        }
    }
}

private val CircleSize = 62.dp
private val ShapeHeight = 66.dp
private val PillWidth = 136.dp
private val PillHeight = 54.dp
