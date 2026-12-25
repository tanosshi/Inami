package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup

/** One setting with a few answers that exclude each other. [subtitle] says what the chosen answer does. */
@Composable
internal fun <T> SettingsChoiceCard(
    title: String,
    subtitle: String?,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    subtitleColor: Color = Color.Unspecified,
    icon: ImageVector? = null,
    optionIcon: ((T) -> ImageVector)? = null,
    disabledReason: (T) -> String? = { null },
    maxPerLine: Int = 4,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsTitleRow(title = title, subtitle = subtitle, icon = icon, subtitleColor = subtitleColor)
        InamiConnectedChoiceGroup(
            options = options,
            selected = selected,
            onSelect = onSelect,
            label = label,
            icon = optionIcon,
            disabledReason = disabledReason,
            maxPerLine = maxPerLine,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
