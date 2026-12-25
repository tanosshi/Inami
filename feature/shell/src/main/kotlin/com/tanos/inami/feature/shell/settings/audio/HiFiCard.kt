package com.tanos.inami.feature.shell.settings.audio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.health.SheetButtons
import com.tanos.inami.feature.shell.health.SheetHeader
import com.tanos.inami.feature.shell.settings.SettingsIconTile
import com.tanos.inami.feature.shell.settings.SettingsItemRole
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsRole
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.HiFiChange
import com.tanos.inami.model.UsbVolumeMode
import com.tanos.inami.model.hiFiChanges
import com.tanos.inami.model.isHiFi
import kotlinx.coroutines.launch

internal const val HI_FI_TITLE = "Hi-Fi"

/** One button for everything a DAC owner sets by hand otherwise. It says what it changes before it does. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HiFiCard(
    settings: ExternalAudioSettings,
    unavailableReason: String?,
    dacName: String?,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val on = settings.isHiFi
    var asking by rememberSaveable { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        modifier = Modifier
            .settingsRole(SettingsItemRole.PLAIN)
            .fillMaxWidth()
            .then(searchTargetModifier(HI_FI_TITLE, shape, onCard = true)),
        shape = shape,
        color = colors.surfaceContainer,
    ) {
        Column(
            Modifier.padding(20.dp).animateContentSize(motion.spatial()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SettingsIconTile(
                    icon = if (on) Icons.Rounded.Check else Icons.Rounded.HighQuality,
                    container = if (on) colors.primaryContainer else colors.secondaryContainer,
                    tint = if (on) colors.onPrimaryContainer else colors.onSecondaryContainer,
                )
                Column(Modifier.weight(1f)) {
                    Text(HI_FI_TITLE, style = MaterialTheme.typography.titleMediumEmphasized)
                    AnimatedContent(
                        targetState = unavailableReason ?: hiFiLine(on, dacName),
                        transitionSpec = motion.crossfade(),
                        label = "hiFiLine",
                    ) { line ->
                        Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                if (on) {
                    TextButton(
                        onClick = {
                            haptic.toggleSwitch()
                            onTurnOff()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_turn_off)) }
                }
            }
            if (!on) {
                Button(
                    onClick = {
                        haptic.quickClick()
                        asking = true
                    },
                    enabled = unavailableReason == null,
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_set_up_hi_fi)) }
            }
        }
    }
    if (asking) {
        HiFiSheet(
            settings = settings,
            onConfirm = {
                haptic.successPulse()
                onTurnOn()
            },
            onDismiss = { asking = false },
        )
    }
}

private fun hiFiLine(on: Boolean, dacName: String?): String = when {
    !on -> "Sends your music to a USB DAC exactly as it is in the file"
    dacName == null -> "On. It starts when you plug in a DAC"
    else -> "On for $dacName"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HiFiSheet(settings: ExternalAudioSettings, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit = {}) {
        scope.launch { state.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        HiFiSheetContent(
            changes = settings.hiFiChanges,
            needsConfirmation = !settings.fixedOutputWarningAccepted,
            fixedVolume = settings.volumeMode == UsbVolumeMode.FIXED,
            onConfirm = { close(onConfirm) },
            onDecline = { close() },
        )
    }
}

@Composable
internal fun HiFiSheetContent(
    changes: List<HiFiChange>,
    needsConfirmation: Boolean,
    fixedVolume: Boolean,
    onConfirm: () -> Unit,
    onDecline: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SheetHeader(
            icon = Icons.Rounded.HighQuality,
            title = if (needsConfirmation) stringResource(R.string.settings_turn_your_amplifier_down_first) else stringResource(R.string.settings_turn_on_hi_fi),
            body = stringResource(R.string.settings_your_dac_gets_the_music_at_full),
        )
        if (changes.isNotEmpty()) HiFiList(stringResource(R.string.settings_what_changes), Icons.Rounded.Check, changes.map(HiFiChange::label))
        HiFiList(
            stringResource(R.string.settings_what_pauses_while_a_dac_plays),
            Icons.Rounded.Pause,
            listOfNotNull(stringResource(R.string.settings_equalizer), stringResource(R.string.shell_volume_normalization), stringResource(R.string.settings_skip_silence), stringResource(R.string.settings_crossfade), stringResource(R.string.settings_inamis_volume_control).takeUnless { fixedVolume }),
        )
        SheetButtons(
            confirm = if (needsConfirmation) stringResource(R.string.settings_ive_turned_it_down) else stringResource(R.string.shell_turn_on),
            decline = stringResource(R.string.shell_not_now),
            enabled = true,
            busy = false,
            onConfirm = onConfirm,
            onDecline = onDecline,
        )
    }
}

@Composable
private fun HiFiList(title: String, icon: ImageVector, lines: List<String>) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmallEmphasized, color = colors.primary)
        lines.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant)
                Text(line, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

private val HiFiChange.label: String
    get() = when (this) {
        HiFiChange.DIRECT_OUTPUT -> "Music goes straight to the DAC"
        HiFiChange.BIT_PERFECT -> "No sample is changed on the way"
        HiFiChange.FULL_LEVEL -> "Full level instead of software volume"
        HiFiChange.SOURCE_RATE -> "Every song plays at its own sample rate"
        HiFiChange.NO_RATE_LIMIT -> "No limit on the sample rate"
        HiFiChange.FULL_RESOLUTION -> "24-bit files keep all their detail"
    }
