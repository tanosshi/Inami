package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.model.StreamingFallbackSettings

@Composable
internal fun ParallelFallbacksRow(value: Int, onValueChange: (Int) -> Unit) {
    val options = StreamingFallbackSettings.ParallelFallbacksRange.toList()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(
            title = "Parallel fallbacks",
            subtitle = "Start fallbacks with the main source, not after it fails",
        )
        InamiConnectedChoiceGroup(
            options = options,
            selected = value.coerceIn(StreamingFallbackSettings.ParallelFallbacksRange),
            onSelect = onValueChange,
            label = { count -> if (count == options.last()) "All ($count)" else "$count" },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
