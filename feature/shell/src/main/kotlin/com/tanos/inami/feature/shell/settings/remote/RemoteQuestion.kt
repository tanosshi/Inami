package com.tanos.inami.feature.shell.settings.remote

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController

/** The first question of the Remote page: who is in charge, this device or the other one. */
@Composable
internal fun RemoteQuestion(selected: RemotePane, onSelect: (RemotePane) -> Unit) {
    val stacked = LocalDensity.current.fontScale >= STACK_FONT_SCALE
    if (stacked) {
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RemotePane.entries.forEach { pane -> Answer(pane, pane == selected, { onSelect(pane) }, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RemotePane.entries.forEach { pane ->
                Answer(pane, pane == selected, { onSelect(pane) }, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun Answer(pane: RemotePane, selected: Boolean, onSelect: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val container by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surfaceContainer,
        motion.effects(),
        label = "remoteAnswerContainer",
    )
    val corner by animateDpAsState(if (selected) 32.dp else 20.dp, motion.fastSpatial(), label = "remoteAnswerCorner")
    Surface(
        selected = selected,
        onClick = {
            if (!selected) haptic.quickClick()
            onSelect()
        },
        modifier = modifier.semantics { role = Role.RadioButton },
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AnswerPicture(pane, selected)
            Text(
                pane.label,
                style = if (selected) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
            )
        }
    }
}

/** This device keeps the strong colour in both pictures; the arrow runs from the one in charge to the one that plays. */
@Composable
private fun AnswerPicture(pane: RemotePane, selected: Boolean) {
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val reach by animateFloatAsState(if (selected) 1f else 0f, InamiMotion.current.spatial(), label = "remoteAnswerArrow")
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val colors = MaterialTheme.colorScheme
        val thisDevice: @Composable () -> Unit = {
            DeviceTile(Icons.Rounded.Smartphone, MaterialShapes.Cookie9Sided.toShape(), colors.primary, colors.onPrimary)
        }
        val otherDevice: @Composable () -> Unit = {
            DeviceTile(Icons.Rounded.TabletAndroid, CircleShape, colors.surfaceContainerHighest, colors.onSurfaceVariant)
        }
        if (pane == RemotePane.USE) thisDevice() else otherDevice()
        Icon(
            Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(20.dp).graphicsLayer { translationX = reach * towardsEnd * ArrowReach.toPx() },
        )
        if (pane == RemotePane.USE) otherDevice() else thisDevice()
    }
}

@Composable
private fun DeviceTile(icon: ImageVector, shape: Shape, container: Color, content: Color) {
    Box(Modifier.size(48.dp).background(container, shape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
    }
}

private const val STACK_FONT_SCALE = 1.3f
private val ArrowReach = 4.dp
