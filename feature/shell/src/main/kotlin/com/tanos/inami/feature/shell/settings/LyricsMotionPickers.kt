package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.LyricsAnimation
import com.tanos.inami.model.LyricsBackground
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.LyricsWordStyle
import kotlinx.coroutines.delay

internal const val LEFT_SHIFT_STEP_DP = 4

/** True when nothing is drawn behind the lyrics, the only case where they may run past the card's edge. */
internal fun LyricsStyle.hasNoBackground(look: LyricsLook): Boolean = when (background) {
    LyricsBackground.NONE -> true
    LyricsBackground.PRESET -> look == LyricsLook.FADED || look == LyricsLook.SCROLLING || look == LyricsLook.STATIC
    else -> false
}

/**
 * Two-column tiles, each showing its motion live: the selected one fills with the secondary container and rounds
 * its corners further, the way connected Expressive buttons do.
 */
@Composable
internal fun <T> MotionChoiceGrid(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    description: (T) -> String,
    preview: @Composable (T, Modifier) -> Unit,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    previewHeight: Dp = 28.dp,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { option ->
                    MotionTile(
                        title = label(option),
                        description = description(option),
                        selected = option == selected,
                        onClick = { if (option != selected) onSelect(option) },
                        preview = { previewModifier -> preview(option, previewModifier) },
                        previewHeight = previewHeight,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MotionTile(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    preview: @Composable (Modifier) -> Unit,
    previewHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val corner by animateDpAsState(if (selected) 24.dp else 12.dp, motion.fastSpatial(), label = "motionTileCorner")
    val fill by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "motionTileFill",
    )
    val ink = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(fill)
            .selectable(selected = selected, role = Role.RadioButton) {
                haptic.quickClick()
                onClick()
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        preview(Modifier.fillMaxWidth().height(previewHeight))
        Text(title, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 1)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = ink.copy(alpha = 0.75f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A highlight hopping between two lines with the spring the option uses for the lyrics view. */
@Composable
internal fun LineMotionPreview(animation: LyricsAnimation, modifier: Modifier) {
    val motion = InamiMotion.current
    val position = remember(animation) { Animatable(0f) }
    LaunchedEffect(animation, motion) {
        if (!motion.decorative) return@LaunchedEffect
        val spec: androidx.compose.animation.core.AnimationSpec<Float> = when (animation) {
            LyricsAnimation.NONE -> snap()
            LyricsAnimation.BOUNCY, LyricsAnimation.PRESET -> spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)
            LyricsAnimation.SNAPPY -> spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessHigh)
            LyricsAnimation.SMOOTH -> spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)
        }
        while (true) {
            delay(PREVIEW_HOLD_MS)
            position.animateTo(if (position.targetValue < 0.5f) 1f else 0f, spec)
        }
    }
    val active = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier.drawBehind {
            val barHeight = size.height * 0.28f
            val gap = size.height - barHeight * 2f
            val shift = (barHeight + gap) * position.value
            drawRoundRect(idle, topLeft = Offset(0f, 0f), size = Size(size.width * 0.9f, barHeight), cornerRadius = CornerRadius(barHeight / 2f))
            drawRoundRect(idle, topLeft = Offset(0f, barHeight + gap), size = Size(size.width * 0.7f, barHeight), cornerRadius = CornerRadius(barHeight / 2f))
            drawRoundRect(active, topLeft = Offset(0f, shift), size = Size(size.width * 0.55f, barHeight), cornerRadius = CornerRadius(barHeight / 2f))
        },
    )
}

internal fun LyricsAnimation.description(): String = when (this) {
    LyricsAnimation.PRESET -> "Whatever suits the look"
    LyricsAnimation.SMOOTH -> "A calm glide"
    LyricsAnimation.BOUNCY -> "Overshoots, then settles"
    LyricsAnimation.SNAPPY -> "Quick and firm"
    LyricsAnimation.NONE -> "Jumps straight there"
}

internal fun LyricsWordStyle.label(): String = when (this) {
    LyricsWordStyle.SWEEP -> "Sweep"
    LyricsWordStyle.BOUNCE -> "Bounce"
    LyricsWordStyle.POP -> "Pop"
    LyricsWordStyle.FADE -> "Fade"
}

internal fun LyricsWordStyle.description(): String = when (this) {
    LyricsWordStyle.SWEEP -> "A soft edge glides through the words"
    LyricsWordStyle.BOUNCE -> "Letters hop up in a wave"
    LyricsWordStyle.POP -> "Held notes swell letter by letter"
    LyricsWordStyle.FADE -> "Letters light up one after another"
}

private const val PREVIEW_HOLD_MS = 900L
