package com.tanos.inami.designsystem.component

import com.tanos.inami.designsystem.InamiMotion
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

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
@Composable
fun NowPlayingBars(
    playing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val heights: List<State<Float>> = if (playing) {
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
        val gap = size.width / 7f
        val barWidth = gap * 5f / 3f
        val radius = CornerRadius(barWidth / 2f)
        heights.forEachIndexed { index, height ->
            val barHeight = size.height * height.value.coerceIn(0.2f, 1f)
            drawRoundRect(
                color = color,
                topLeft = Offset(gap + index * (barWidth + gap / 2f), size.height - barHeight),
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
@Composable
fun <T> InamiConnectedChoiceGroup(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.widthIn(max = 480.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { if (option != selected) onSelect(option) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(1f).semantics {
                    role = Role.RadioButton
                    this.selected = option == selected
                },
            ) {
                Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
