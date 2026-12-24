package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.feature.shell.settings.SettingsRowText
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.provider.ui.ServiceStatus
import com.tanos.inami.provider.ui.ServiceStep
import com.tanos.inami.provider.ui.ServiceTone

/** One service: how it is doing, and the one thing left to do before it works. Its badge leaves the circle once it is on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ServiceRow(status: ServiceStatus, onOpen: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val surface = rememberSettingsCardSurface()
    val switch = status.switch
    val (container, content) = when (status.tone) {
        ServiceTone.OFF -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        ServiceTone.ON -> colors.primaryContainer to colors.onPrimaryContainer
        ServiceTone.ATTENTION -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    val badge by animateColorAsState(container, motion.effects(), label = "serviceBadge")
    val logo by animateColorAsState(content, motion.effects(), label = "serviceLogo")
    val action = if (switch != null) {
        Modifier.toggleable(
            value = switch.checked,
            interactionSource = surface.interactionSource,
            indication = LocalIndication.current,
            role = Role.Switch,
        ) {
            haptic.toggleSwitch()
            switch.onCheckedChange(it)
        }
    } else {
        Modifier.clickable(
            interactionSource = surface.interactionSource,
            indication = LocalIndication.current,
            role = Role.Button,
        ) {
            haptic.quickClick()
            onOpen()
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainer, RectangleShape)
            .then(searchTargetModifier(status.title, RectangleShape))
            .then(action)
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MorphingShapeBadge(
            from = MaterialShapes.Circle,
            to = if (status.tone == ServiceTone.ATTENTION) MaterialShapes.Cookie4Sided else MaterialShapes.Cookie9Sided,
            morphed = status.tone != ServiceTone.OFF,
            color = badge,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(status.icon, contentDescription = null, tint = logo, modifier = Modifier.size(24.dp))
        }
        SettingsRowText(title = status.title, subtitle = status.line, modifier = Modifier.weight(1f))
        if (switch != null) {
            InamiSwitch(checked = switch.checked, onCheckedChange = null)
        } else {
            AnimatedContent(
                targetState = status.busy to status.step,
                contentKey = { (busy, step) -> busy to step?.label },
                transitionSpec = motion.crossfade(),
                label = "serviceStep",
            ) { (busy, step) ->
                when {
                    busy -> LoadingIndicator(Modifier.size(40.dp))
                    step != null -> StepButton(step, urgent = status.tone == ServiceTone.ATTENTION)
                    else -> Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** Only a service that is on and can't work yet asks for attention; the others offer their step quietly. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepButton(step: ServiceStep, urgent: Boolean) {
    val haptic = LocalHapticController.current
    val onClick = {
        haptic.quickClick()
        step.onClick()
    }
    if (urgent) {
        FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(step.label, maxLines = 1) }
    } else {
        TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(step.label, maxLines = 1) }
    }
}
