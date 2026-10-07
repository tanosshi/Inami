package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController

/** How [SettingsGroupedColumn] treats a direct child; set with [Modifier.settingsRole]. */
internal enum class SettingsItemRole {
    /** Padded inside a connected card. Default for unmarked children. */
    CARD,

    /** Card spanning the full item so its own click ripple reaches the card edges; pads itself. */
    CARD_FILL,

    /** Group label; ends the current card group. */
    HEADER,

    /** Free-standing text or a self-styled block; ends the current card group. */
    PLAIN,
}

internal fun Modifier.settingsRole(role: SettingsItemRole): Modifier = layoutId(role)

private val CardOuterCorner = 28.dp
private val CardInnerCorner = 6.dp
private val CardGap = 3.dp
private val CardPaddingHorizontal = 16.dp
private val CardPaddingVertical = 14.dp
private val HeaderSpacingTop = 24.dp
private val HeaderSpacingBottom = 10.dp
private val BlockSpacing = 16.dp

private enum class GroupSlot { Content }

private data class CardSpec(val y: Int, val height: Int, val first: Boolean, val last: Boolean)

/**
 * Lays out a settings category the same way the settings root lists its categories: consecutive
 * rows become one connected group with large outer and small inner corners. Children that measure
 * to zero height (collapsed [androidx.compose.animation.AnimatedVisibility], empty branches) are
 * skipped so they never leave gaps or empty cards.
 */
@Composable
internal fun SettingsGroupedColumn(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val cardColor = MaterialTheme.colorScheme.surfaceContainer
    SubcomposeLayout(modifier.fillMaxWidth()) { constraints ->
        val width = constraints.maxWidth
        val padH = CardPaddingHorizontal.roundToPx()
        val padV = CardPaddingVertical.roundToPx()
        val children = subcompose(GroupSlot.Content, content).mapNotNull { measurable ->
            val role = measurable.layoutId as? SettingsItemRole ?: SettingsItemRole.CARD
            val childWidth = if (role == SettingsItemRole.CARD) (width - padH * 2).coerceAtLeast(0) else width
            val placeable = measurable.measure(Constraints(maxWidth = childWidth))
            if (placeable.height == 0) null else role to placeable
        }

        fun isCard(index: Int) = children.getOrNull(index)?.first.let {
            it == SettingsItemRole.CARD || it == SettingsItemRole.CARD_FILL
        }

        val positions = IntArray(children.size)
        val cards = ArrayList<CardSpec>()
        var y = 0
        children.forEachIndexed { index, (role, placeable) ->
            val previous = children.getOrNull(index - 1)?.first
            y += when {
                previous == null -> 0
                role == SettingsItemRole.HEADER -> HeaderSpacingTop.roundToPx()
                previous == SettingsItemRole.HEADER -> HeaderSpacingBottom.roundToPx()
                isCard(index) && isCard(index - 1) -> CardGap.roundToPx()
                else -> BlockSpacing.roundToPx()
            }
            when (role) {
                SettingsItemRole.CARD -> {
                    val height = placeable.height + padV * 2
                    cards += CardSpec(y, height, !isCard(index - 1), !isCard(index + 1))
                    positions[index] = y + padV
                    y += height
                }
                SettingsItemRole.CARD_FILL -> {
                    cards += CardSpec(y, placeable.height, !isCard(index - 1), !isCard(index + 1))
                    positions[index] = y
                    y += placeable.height
                }
                SettingsItemRole.HEADER, SettingsItemRole.PLAIN -> {
                    positions[index] = y
                    y += placeable.height
                }
            }
        }

        val backgrounds = cards.mapIndexed { index, card ->
            subcompose("card-$index") {
                CardBackground(card.first, card.last, cardColor)
            }.first().measure(Constraints.fixed(width, card.height))
        }

        layout(width, y) {
            backgrounds.forEachIndexed { index, background -> background.place(0, cards[index].y) }
            children.forEachIndexed { index, (role, placeable) ->
                placeable.place(if (role == SettingsItemRole.CARD) padH else 0, positions[index])
            }
        }
    }
}

@Composable
private fun CardBackground(first: Boolean, last: Boolean, color: Color) {
    val top = if (first) CardOuterCorner else CardInnerCorner
    val bottom = if (last) CardOuterCorner else CardInnerCorner
    Box(
        Modifier.background(
            color,
            RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        ),
    )
}

@Composable
internal fun SettingsSubheader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.settingsRole(SettingsItemRole.HEADER).padding(horizontal = 8.dp),
    )
}

@Composable
internal fun SettingsNote(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).padding(horizontal = 8.dp),
    )
}

@Composable
internal fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
            )
        }
        OutlinedButton(
            onClick = {
                haptic.quickClick()
                onClick()
            },
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
        ) {
            AnimatedVisibility(visible = busy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(16.dp),
                    strokeWidth = 2.dp,
                )
            }
            Text(actionLabel)
        }
    }
}

private const val DisabledContentAlpha = 0.38f

/** Full-bleed tappable row with the same icon tile, text and chevron as the settings root rows. */
@Composable
internal fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    iconContainer: Color = MaterialTheme.colorScheme.secondaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    trailing: @Composable () -> Unit = {
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    },
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier
            .settingsRole(SettingsItemRole.CARD_FILL)
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                haptic.quickClick()
                onClick()
            }
            .alpha(if (enabled) 1f else DisabledContentAlpha)
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsIconTile(icon, iconContainer, iconTint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@Composable
internal fun SettingsIconTile(
    icon: ImageVector,
    container: Color,
    tint: Color,
    size: Dp = 48.dp,
) {
    Surface(modifier = Modifier.size(size), shape = RoundedCornerShape(16.dp), color = container) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = tint)
        }
    }
}
