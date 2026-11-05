package com.tanos.inami.feature.shell.shells

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.IconButtonDefaults
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tanos.inami.designsystem.LocalHapticController

@Composable
internal fun DownloadsAction(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val haptic = LocalHapticController.current
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(InamiMotion.current.effects()) + scaleIn(InamiMotion.current.spatial()),
        exit = fadeOut(InamiMotion.current.effects()) + scaleOut(InamiMotion.current.spatial()),
    ) {
        BadgedBox(badge = { Badge() }) {
            InamiTooltip("Open downloads") {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = { haptic.quickClick(); onClick() },
                    modifier = Modifier.testTag("downloads_action"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "Open downloads",
                        tint = tint,
                    )
                }
            }
        }
    }
}
