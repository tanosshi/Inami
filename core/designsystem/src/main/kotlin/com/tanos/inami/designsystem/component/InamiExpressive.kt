package com.tanos.inami.designsystem.component

import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Artwork shapes follow the active preset's shape scale so Sharp/Soft/Pill presets stay coherent:
 * small list artwork is calmer than grid tiles, and the hero artwork is the roundest surface on screen.
 */
object InamiArtworkShapes {
    val thumbnail: Shape @Composable get() = MaterialTheme.shapes.medium
    val tile: Shape @Composable get() = MaterialTheme.shapes.large
    val hero: Shape @Composable get() = MaterialTheme.shapes.extraLarge
}

/** Decorative cookie used behind empty/error illustrations; never on text containers. */
val InamiDecorativeShape: Shape
    @Composable get() = MaterialShapes.Cookie9Sided.toShape()

fun TextStyle.tabularFigures(): TextStyle = copy(fontFeatureSettings = "tnum")

/** Press feedback for large tappable media (tiles, artwork): scales down on a fast spatial spring. */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.94f): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Three-bar equalizer marking the current track. Bars animate only while [playing]; heights are read
 * in the draw phase so the animation never recomposes the row.
 */
@Immutable
data class NowPlayingInfo(val songId: Long? = null, val isPlaying: Boolean = false)

val LocalNowPlaying = compositionLocalOf { NowPlayingInfo() }

@Composable
fun NowPlayingBars(
    playing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val nowPlaying = LocalNowPlaying.current
    val animate = (if (nowPlaying.songId != null) nowPlaying.isPlaying else playing) && InamiMotion.current.decorative
    val heights: List<State<Float>> = if (animate) {
        val transition = rememberInfiniteTransition(label = "nowPlayingBars")
        NowPlayingBarPeriods.mapIndexed { index, period ->
            transition.animateFloat(
                initialValue = NowPlayingBarRest[index],
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Reverse),
                label = "nowPlayingBar$index",
            )
        }
    } else {
        remember { NowPlayingBarRest.map { mutableFloatStateOf(it) } }
    }
    Canvas(modifier.size(16.dp)) {
        val barWidth = size.width * 0.22f
        val gap = size.width * 0.12f
        val start = (size.width - barWidth * 3f - gap * 2f) / 2f
        val radius = CornerRadius(barWidth / 2f)
        heights.forEachIndexed { index, height ->
            val barHeight = size.height * height.value.coerceIn(0.2f, 1f)
            drawRoundRect(
                color = color,
                topLeft = Offset(start + index * (barWidth + gap), (size.height - barHeight) / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = radius,
            )
        }
    }
}

private val NowPlayingBarPeriods = listOf(420, 560, 360)
private val NowPlayingBarRest = listOf(0.45f, 0.8f, 0.6f)

/**
 * Artwork with a scrim and [NowPlayingBars] on top, used by every list that marks the current track
 * so the "playing" signal looks the same in songs, queue and collections.
 */
@Composable
fun NowPlayingArtworkOverlay(playing: Boolean, shape: Shape, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.clip(shape).background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
    ) {
        NowPlayingBars(playing = playing, color = Color.White, modifier = Modifier.size(20.dp))
    }
}

/**
 * Connected button group for mutually exclusive options; replaces the segmented button, which
 * M3 Expressive no longer recommends. Selected items morph to a square and fill with secondary.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun <T> InamiConnectedChoiceGroup(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector)? = null,
    iconOnly: Boolean = false,
    disabledReason: (T) -> String? = { null },
    containerColor: Color? = null,
) {
    val haptic = LocalHapticController.current
    // A long label needs room: past four options the group takes more lines instead of eliding every label.
    val perLine = if (options.size <= 4) options.size else 3
    val lineCount = (options.size + perLine - 1) / perLine
    val baseCount = options.size / lineCount
    val extraCount = options.size % lineCount
    var cursor = 0
    val lines = (0 until lineCount).map { line ->
        val count = baseCount + if (line < extraCount) 1 else 0
        options.subList(cursor, cursor + count).also { cursor += count }
    }
    val labelSize = MaterialTheme.typography.labelLarge.fontSize
    Column(
        modifier = modifier.widthIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        lines.forEach { line ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                line.forEachIndexed { index, option ->
                    val reason = disabledReason(option)
                    ToggleButton(
                        checked = option == selected,
                        onCheckedChange = {
                            if (option != selected) {
                                haptic.pillTabSwitch()
                                onSelect(option)
                            }
                        },
                        enabled = reason == null,
                        colors = containerColor?.let { ToggleButtonDefaults.colors(containerColor = it) }
                            ?: ToggleButtonDefaults.colors(),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        shapes = when {
                            index == 0 && index == line.lastIndex ->
                                ButtonGroupDefaults.connectedLeadingButtonShapes()
                            index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            index == line.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = (if (iconOnly) Modifier else Modifier.weight(1f)).semantics {
                            role = Role.RadioButton
                            this.selected = option == selected
                            if (reason != null) stateDescription = "Unavailable: $reason"
                        },
                    ) {
                        if (icon != null) {
                            Icon(
                                icon(option),
                                contentDescription = if (iconOnly) label(option) else null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        }
                        if (!iconOnly) {
                            if (icon != null) Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(
                                label(option),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = labelSize),
                            )
                        }
                    }
                }
            }
        }
    }
}
