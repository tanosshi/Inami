package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.rememberFeatureStatus
import com.tanos.inami.designsystem.health.thumbIcon
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.FeatureId
import kotlinx.coroutines.delay

/**
 * With a [feature], turning the switch on first asks for whatever that feature still lacks, and a line under the row
 * says what is missing if it breaks later.
 */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    optimistic: Boolean = true,
    icon: ImageVector? = null,
    feature: FeatureId? = null,
) {
    val haptic = LocalHapticController.current
    val health = LocalFeatureHealth.current
    val status = feature?.let { rememberFeatureStatus(it).value }
    var pending by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(checked) {
        if (pending == checked) pending = null
    }
    LaunchedEffect(pending) {
        if (pending != null) {
            delay(PendingSwitchTimeoutMillis)
            pending = null
        }
    }
    val shown = pending ?: checked
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, SwitchRowStandaloneShape)
            .then(searchTargetModifier(title, SwitchRowStandaloneShape))
            .toggleable(
                value = shown,
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Switch,
            ) { value ->
                haptic.toggleSwitch()
                if (optimistic && (feature == null || !value)) pending = value
                health.toggle(feature, value) { onCheckedChange(value) }
            }
            .settingsCardPadding(surface),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon, enabled = enabled)
        SettingsRowText(title = title, subtitle = subtitle, enabled = enabled, modifier = Modifier.weight(1f))
        InamiSwitch(
            checked = shown,
            onCheckedChange = null,
            enabled = enabled,
            checkedIcon = status.thumbIcon,
        )
    }
    if (feature != null) SettingsFeatureLine(feature)
}

private val SwitchRowStandaloneShape: Shape
    @Composable get() = cardShapes.small

private const val PendingSwitchTimeoutMillis = 2_000L
