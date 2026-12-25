package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.SourceHealthStatus

@Composable
internal fun StreamFallbackStatus(
    source: AdaptiveSourceUi?,
    busy: Boolean,
    onAlwaysUse: () -> Unit,
) {
    val unhealthy = source?.health?.takeIf { it.status != SourceHealthStatus.HEALTHY }
    val health = rememberLastShown(unhealthy)
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = unhealthy != null,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial()),
    ) {
        if (health == null) return@AnimatedVisibility
        val haptic = LocalHapticController.current
        val colors = MaterialTheme.colorScheme
        val off = health.status == SourceHealthStatus.OFF
        val container by animateColorAsState(
            if (off) colors.errorContainer else colors.tertiaryContainer,
            motion.effects(),
            label = "Fallback status",
        )
        val content = if (off) colors.onErrorContainer else colors.onTertiaryContainer
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .background(container, cardShapes.small)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    if (off) Icons.Rounded.DoNotDisturbOn else Icons.Rounded.Schedule,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = content,
                )
                Text(
                    if (off) stringResource(R.string.settings_off_for_now) else stringResource(R.string.settings_waits_its_turn),
                    style = MaterialTheme.typography.labelMedium,
                    color = content,
                )
            }
            TextButton(
                onClick = { haptic.successPulse(); onAlwaysUse() },
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.padding(start = 4.dp),
            ) { Text(stringResource(R.string.settings_always_use)) }
        }
    }
}
