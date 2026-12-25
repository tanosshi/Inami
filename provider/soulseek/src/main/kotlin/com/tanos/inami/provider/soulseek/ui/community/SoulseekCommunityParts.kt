package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.provider.soulseek.presence.PresencePhase
import com.tanos.inami.provider.soulseek.share.SharePhase
import com.tanos.inami.provider.soulseek.share.ShareState
import java.text.NumberFormat
import kotlin.math.abs

internal val CommunityContentMaxWidth = 720.dp
internal val BadgeSize = 40.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun presenceShape(phase: PresencePhase, locked: Boolean): Shape = when {
    locked -> MaterialShapes.Square.toShape()
    phase == PresencePhase.ONLINE -> MaterialShapes.Cookie9Sided.toShape()
    phase == PresencePhase.CONNECTING -> MaterialShapes.Pentagon.toShape()
    else -> MaterialShapes.Circle.toShape()
}

@Composable
internal fun ShapeBadge(
    shape: Shape,
    container: Color,
    modifier: Modifier = Modifier,
    size: Dp = BadgeSize,
    content: @Composable () -> Unit,
) {
    val fill by animateColorAsState(container, InamiMotion.current.effects(), label = "badgeFill")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .background(fill, shape),
    ) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PeerAvatar(name: String, modifier: Modifier = Modifier, size: Dp = BadgeSize) {
    val shapes = listOf(
        MaterialShapes.Cookie6Sided,
        MaterialShapes.Clover4Leaf,
        MaterialShapes.Sunny,
        MaterialShapes.Pill,
        MaterialShapes.SoftBurst,
        MaterialShapes.Gem,
    )
    val colors = MaterialTheme.colorScheme
    val index = abs(name.lowercase().hashCode()) % shapes.size
    val (container, content) = when (index % 3) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    ShapeBadge(shapes[index].toShape(), container, modifier, size) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = content,
        )
    }
}

@Composable
internal fun RowTexts(title: String, supporting: String?, modifier: Modifier = Modifier, supportingColor: Color? = null) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = supportingColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SwitchListRow(
    index: Int,
    count: Int,
    title: String,
    supporting: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val haptic = LocalHapticController.current
    val toggle = {
        haptic.toggleSwitch()
        onCheckedChange(!checked)
    }
    SegmentedListItem(index = index, count = count, onClick = toggle, enabled = enabled) {
        if (icon != null) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        RowTexts(title, supporting, Modifier.weight(1f))
        InamiSwitch(checked = checked, onCheckedChange = { toggle() }, enabled = enabled)
    }
}

@Composable
internal fun BackButton(onClick: () -> Unit) {
    InamiTooltip("Back") {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
    }
}

@Composable
internal fun RowScope.TrailingCount(count: Int) {
    if (count <= 0) return
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .background(MaterialTheme.colorScheme.primary, cardShapes.extraLarge),
    ) {
        Text(
            if (count > 99) "99+" else count.toString(),
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

internal fun formatCount(value: Int): String = NumberFormat.getIntegerInstance().format(value)

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "${bytes shr 10} KB"
    else -> "$bytes B"
}

internal fun presenceLine(phase: PresencePhase, share: ShareState, sharingOn: Boolean): String = when {
    !sharingOn -> "Locked while sharing is off"
    phase == PresencePhase.SIGNED_OUT -> "Signed out"
    phase == PresencePhase.ELSEWHERE -> "Signed in on another device"
    phase == PresencePhase.CONNECTING -> "Connecting"
    share.phase == SharePhase.SCANNING -> "Counting your shared songs"
    share.files == 0 -> if (phase == PresencePhase.ONLINE) "Online, sharing nothing yet" else "Offline, sharing nothing yet"
    phase == PresencePhase.ONLINE -> "Online, sharing ${songCount(share.files)}"
    else -> "Offline, sharing ${songCount(share.files)} when Inami is open"
}

internal fun songCount(count: Int): String = if (count == 1) "1 song" else "${formatCount(count)} songs"

internal fun sharedSongsLine(share: ShareState): String {
    val leftOut = share.skipped + share.excluded
    return when {
        share.files + leftOut == 0 -> "Nothing shared yet"
        leftOut == 0 -> "${formatCount(share.files)} shared"
        else -> "${formatCount(share.files)} shared · ${formatCount(leftOut)} left out"
    }
}

internal fun relativeTime(at: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = (now - at) / 60_000L
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 60 * 24 -> "${minutes / 60}h"
        minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)}d"
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).format(java.util.Date(at))
    }
}
