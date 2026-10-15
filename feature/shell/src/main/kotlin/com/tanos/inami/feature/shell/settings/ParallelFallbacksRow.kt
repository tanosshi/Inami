package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.StreamingFallbackSettings

@Composable
internal fun ParallelFallbacksRow(value: Int, onValueChange: (Int) -> Unit) {
    val haptic = LocalHapticController.current
    val options = StreamingFallbackSettings.ParallelFallbacksRange.toList()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Fallbacks racing from the start", style = MaterialTheme.typography.bodyLarge)
        Text(
            "Stand-ins start at the same moment as the song's own sources instead of after they fail. " +
                "The song's own source still plays if it answers within two seconds of a stand-in.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, count ->
                SegmentedButton(
                    selected = value.coerceIn(StreamingFallbackSettings.ParallelFallbacksRange) == count,
                    onClick = {
                        haptic.toggleSwitch()
                        onValueChange(count)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    label = { Text(if (count == options.last()) "All ($count)" else "$count") },
                )
            }
        }
    }
}
