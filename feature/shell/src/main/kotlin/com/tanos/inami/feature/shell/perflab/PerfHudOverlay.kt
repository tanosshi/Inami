package com.tanos.inami.feature.shell.perflab

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.diagnostics.PerfHud
import com.tanos.inami.common.diagnostics.PerfHudSample
import com.tanos.inami.designsystem.component.tabularFigures
import kotlin.math.roundToInt

/** Draggable frame and memory readout from the Performance lab. Renders nothing while the HUD is off. */
@Composable
fun PerfHudOverlay() {
    val visible by PerfHud.visible.collectAsStateWithLifecycle()
    if (!visible) return
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopEnd) {
        Surface(
            modifier = Modifier
                .padding(8.dp)
                .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        offset += drag
                    }
                },
            shape = RoundedCornerShape(12.dp),
            color = Color.Black.copy(alpha = 0.72f),
            contentColor = Color.White,
        ) {
            HudText()
        }
    }
}

/** Only this reads the twice-a-second sample, so nothing above it recomposes. */
@Composable
private fun HudText() {
    val sample by PerfHud.sample.collectAsStateWithLifecycle()
    val style = MaterialTheme.typography.labelSmall.tabularFigures()
    Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        Text("${sample.fps} fps · ${sample.jankPercent}% jank", style = style, color = jankColor(sample))
        Text("worst %.1f · avg %.1f ms".format(sample.worstFrameMs, sample.averageFrameMs), style = style)
        Text("heap ${sample.heapMb}/${sample.heapMaxMb} · native ${sample.nativeMb} MB", style = style)
        if (sample.screen.isNotEmpty()) Text(sample.screen, style = style, color = Color.White.copy(alpha = 0.7f))
    }
}

private fun jankColor(sample: PerfHudSample): Color = when {
    sample.jankPercent >= 10 -> Color(0xFFFF8A80)
    sample.jankPercent >= 3 -> Color(0xFFFFD180)
    else -> Color(0xFFB9F6CA)
}
