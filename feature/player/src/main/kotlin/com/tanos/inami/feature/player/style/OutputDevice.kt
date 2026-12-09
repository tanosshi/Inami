package com.tanos.inami.feature.player.style

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.OutputDeviceLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.playback.audio.AndroidOutputRoute

/** [PlayerStyle.outputDeviceOnlyWithDevices] for every skin's output device, provided around the player. */
internal val LocalOutputDeviceOnlyWithDevices = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Replaces the output panel opener; the look editor points at the sheet instead of the system switcher. */
internal val LocalOutputOpener = androidx.compose.runtime.staticCompositionLocalOf<((OutputDevicePosition?) -> Unit)?> { null }

/** Opens the device panel while other Inami devices are around, otherwise the system's output switcher. */
@Composable
internal fun rememberOutputOpener(): () -> Unit {
    val context = LocalContext.current
    val remote = com.tanos.inami.app.rememberRemoteOutputChip()
    return remember(context, remote) {
        {
            val system = { context.openOutputSwitcher() }
            if (remote?.available == true) remote.open(system) else system()
        }
    }
}

internal fun AndroidOutputRoute?.placedAt(style: PlayerStyle, position: OutputDevicePosition): AndroidOutputRoute? =
    this?.takeIf { style.showOutputDevice && style.outputDevicePosition == position }

internal fun PlayerStyle.outputCaptionUnderBottomRow(): Boolean =
    showOutputDevice && outputDevicePosition == OutputDevicePosition.BOTTOM && resolvedOutputDeviceLook == OutputDeviceLook.MATCH_BUTTONS

internal val PlayerStyle.outputDeviceUsesButton: Boolean
    get() = resolvedOutputDeviceLook.let { it == OutputDeviceLook.MATCH_BUTTONS || it == OutputDeviceLook.ICON }

@Composable
internal fun OutputDevice(
    route: AndroidOutputRoute,
    look: OutputDeviceLook,
    iconButton: @Composable (onClick: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    position: OutputDevicePosition? = null,
) {
    val haptic = LocalHapticController.current
    val remote = com.tanos.inami.app.rememberRemoteOutputChip()
    if (LocalOutputDeviceOnlyWithDevices.current && remote?.available != true) return
    // With other Inami devices around, the chip is where devices, handover and this phone's output all live.
    val systemOpener = rememberOutputOpener()
    val openTarget: (OutputDevicePosition?) -> Unit = LocalOutputOpener.current ?: { systemOpener() }
    val open = {
        haptic.raindropSplashClean()
        openTarget(position)
    }
    if (look == OutputDeviceLook.MATCH_BUTTONS || look == OutputDeviceLook.ICON) {
        // Skin buttons give their own press feedback.
        iconButton { openTarget(position) }
        return
    }
    val motion = InamiMotion.current
    val glass = look == OutputDeviceLook.GLASS
    val text = look == OutputDeviceLook.TEXT
    val chip = look == OutputDeviceLook.CHIP
    val colors = MaterialTheme.colorScheme
    val ink = if (chip) colors.onSecondaryContainer else colors.onSurface
    val caption = remote?.deviceName ?: route.caption()
    Row(
        modifier = modifier
            .widthIn(max = 220.dp)
            .then(
                when (look) {
                    OutputDeviceLook.GLASS -> Modifier.glass(CircleShape)
                    OutputDeviceLook.CHIP -> Modifier.clip(CircleShape).background(colors.secondaryContainer, CircleShape)
                    else -> Modifier.clip(CircleShape)
                },
            )
            .clickable(role = Role.Button, onClick = open)
            .padding(
                horizontal = if (text) 6.dp else if (glass || chip) 14.dp else 10.dp,
                vertical = if (glass || chip) 8.dp else 5.dp,
            )
            .semantics { contentDescription = "Playing on $caption. Change output or device" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            remote?.icon ?: route.icon(),
            contentDescription = null,
            tint = ink.copy(alpha = if (text) 0.7f else 1f),
            modifier = Modifier.size(if (glass || chip) 18.dp else 16.dp),
        )
        AnimatedContent(
            targetState = caption,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "outputDeviceName",
        ) { caption ->
            Text(
                text = caption,
                style = if (glass || chip) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                fontWeight = if (text) FontWeight.Medium else FontWeight.SemiBold,
                color = ink.copy(alpha = if (text) 0.7f else 1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
