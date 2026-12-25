package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.StreamingFallbackSettings

@Composable
internal fun ParallelFallbacksRow(value: Int, enabled: Boolean, onValueChange: (Int) -> Unit) {
    val options = StreamingFallbackSettings.ParallelFallbacksRange.toList()
    val offReason = stringResource(R.string.settings_other_sources_are_off).takeUnless { enabled }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(
            title = stringResource(R.string.settings_parallel_fallbacks),
            subtitle = stringResource(R.string.settings_start_fallbacks_with_the_main_source_not),
            enabled = enabled,
        )
        InamiConnectedChoiceGroup(
            options = options,
            selected = value.coerceIn(StreamingFallbackSettings.ParallelFallbacksRange),
            onSelect = onValueChange,
            label = { count -> if (count == options.last()) "All ($count)" else "$count" },
            modifier = Modifier.fillMaxWidth(),
            disabledReason = { offReason },
        )
    }
}
