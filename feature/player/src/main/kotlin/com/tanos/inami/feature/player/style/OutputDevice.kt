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

internal fun AndroidOutputRoute?.placedAt(style: PlayerStyle, position: OutputDevicePosition): AndroidOutputRoute? =
    this?.takeIf { style.showOutputDevice && style.outputDevicePosition == position }

internal fun PlayerStyle.outputCaptionUnderBottomRow(): Boolean =
    showOutputDevice && outputDevicePosition == OutputDevicePosition.BOTTOM && outputDeviceLook == OutputDeviceLook.MATCH_BUTTONS

internal val PlayerStyle.outputDeviceUsesButton: Boolean
    get() = outputDeviceLook == OutputDeviceLook.MATCH_BUTTONS || outputDeviceLook == OutputDeviceLook.ICON

@Composable
internal fun OutputDevice(
    route: AndroidOutputRoute,
    look: OutputDeviceLook,
    iconButton: @Composable (onClick: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val open = {
        haptic.raindropSplashClean()
        context.openOutputSwitcher()
    }
    if (look == OutputDeviceLook.MATCH_BUTTONS || look == OutputDeviceLook.ICON) {
        // Skin buttons give their own press feedback.
        iconButton { context.openOutputSwitcher() }
        return
    }
    val motion = InamiMotion.current
    val glass = look == OutputDeviceLook.GLASS
    val text = look == OutputDeviceLook.TEXT
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .widthIn(max = 220.dp)
            .then(
                when (look) {
                    OutputDeviceLook.GLASS -> Modifier.glass(CircleShape)
                    OutputDeviceLook.CHIP -> Modifier.clip(CircleShape).background(ink.copy(alpha = 0.12f), CircleShape)
                    else -> Modifier.clip(CircleShape)
                },
            )
            .clickable(role = Role.Button, onClick = open)
            .padding(horizontal = if (text) 6.dp else if (glass) 14.dp else 10.dp, vertical = if (glass) 8.dp else 5.dp)
            .semantics { contentDescription = "Audio output: ${route.caption()}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            route.icon(),
            contentDescription = null,
            tint = ink.copy(alpha = if (text) 0.7f else 1f),
            modifier = Modifier.size(if (glass) 18.dp else 16.dp),
        )
        AnimatedContent(
            targetState = route.caption(),
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "outputDeviceName",
        ) { caption ->
            Text(
                text = caption,
                style = if (glass) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                fontWeight = if (text) FontWeight.Medium else FontWeight.SemiBold,
                color = ink.copy(alpha = if (text) 0.7f else 1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
