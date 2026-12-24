package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.FloatingLyricsSettings
import kotlin.math.roundToInt

/** Shows the card where the window would rest if this composable were the whole screen. */
@Composable
fun FloatingLyricsDock(
    lines: List<FloatingLyricLine>,
    settings: FloatingLyricsSettings,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val placement = settings.layout
    val signedOffset = when (placement.verticalDock) {
        VerticalDock.TOP -> placement.verticalPermille / 1000f
        VerticalDock.MIDDLE -> 0f
        VerticalDock.BOTTOM -> (placement.verticalPermille - 1000) / 1000f
    }
    val sideBias by animateFloatAsState(placement.side.bias, motion.spatial(), label = "dockSide")
    val verticalBias by animateFloatAsState(placement.verticalDock.bias, motion.spatial(), label = "dockEdge")
    val offset by animateFloatAsState(signedOffset, motion.spatial(), label = "dockOffset")
    val opacity by animateFloatAsState(settings.opacityPercent / 100f, motion.effects(), label = "dockOpacity")
    Layout(
        modifier = modifier,
        content = { FloatingLyricsCard(lines, settings, Modifier.graphicsLayer { alpha = opacity }) },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val gap = placement.edgeGapDp.dp.roundToPx()
        val widest = (width * placement.maxWidthPercent / 100).coerceAtMost(width - gap).coerceAtLeast(1)
        val card = measurables.first().measure(Constraints(maxWidth = widest))
        layout(width, height) {
            val left = sideBias * (width - card.width) + gap * (1f - 2f * sideBias)
            val top = verticalBias * (height - card.height) + height * offset
            card.place(
                left.roundToInt().coerceIn(0, (width - card.width).coerceAtLeast(0)),
                top.roundToInt().coerceIn(0, (height - card.height).coerceAtLeast(0)),
            )
        }
    }
}
