package com.tanos.inami.feature.shell.headgestures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.playback.headgesture.HeadGestureSensitivity
import kotlin.math.roundToInt

/** Saved once the drag ends, not per frame; [onPreview] drives the Stage's trigger band meanwhile. */
@Composable
internal fun HeadSensitivityCard(
    sensitivity: Float,
    onPreview: (Float?) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    var value by remember { mutableFloatStateOf(sensitivity) }
    LaunchedEffect(sensitivity) { value = sensitivity }
    val position = (value * (HeadGestureSensitivity.POSITIONS - 1)).roundToInt()
    val trigger = HeadGestureSensitivity.triggerDegrees(value).roundToInt()
    val description = SENSITIVITY_DESCRIPTIONS[position]
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sensitivity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Past $trigger°",
                    style = MaterialTheme.typography.titleMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                description.second,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = value,
                onValueChange = { next ->
                    val nextPosition = (next * (HeadGestureSensitivity.POSITIONS - 1)).roundToInt()
                    if (nextPosition != position) haptic.microDialPrecision()
                    value = next
                    onPreview(next)
                },
                onValueChangeFinished = {
                    onPreview(null)
                    onCommit(value)
                },
                steps = HeadGestureSensitivity.POSITIONS - 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { stateDescription = "${description.first}, triggers past $trigger degrees" },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Relaxed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Precise", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val SENSITIVITY_DESCRIPTIONS = listOf(
    "Relaxed" to "Small moves count. Easiest, but the odd head-bop may skip a song.",
    "Easy" to "Light tilts and nods count. Good if gestures feel stiff.",
    "Balanced" to "A clear but comfortable move. Right for most people.",
    "Firm" to "Needs a deliberate move. Fewer surprises while you vibe.",
    "Precise" to "Only big, clean moves count. Hardly ever fires by accident.",
)
