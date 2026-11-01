package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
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

    /** Self-styled block that sits close under the card above it; ends the current card group. */
    ATTACHED,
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
private val AttachedGap = 6.dp

private val PressedInnerCorner = 20.dp

private enum class GroupSlot { Content }

private data class CardSpec(val y: Int, val height: Int, val first: Boolean, val last: Boolean)

private class GroupChild(
    val role: SettingsItemRole,
    val placeable: Placeable,
    val surface: SettingsCardSurface?,
)

@Stable
internal class SettingsCardSurface(
    val interactionSource: MutableInteractionSource,
    private val innerCorner: State<Dp>,
) {
    internal var grouped by mutableStateOf(false)
    internal var first by mutableStateOf(true)
    internal var last by mutableStateOf(true)

    internal fun groupedShape(): Shape {
        val top = if (first) CardOuterCorner else innerCorner.value
        val bottom = if (last) CardOuterCorner else innerCorner.value
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

@Composable
internal fun rememberSettingsCardSurface(): SettingsCardSurface {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val innerCorner = animateDpAsState(
        targetValue = if (pressed) PressedInnerCorner else CardInnerCorner,
        animationSpec = spring(dampingRatio = InamiMotion.current.damping(0.6f), stiffness = Spring.StiffnessMediumLow),
        label = "settingsCardInnerCorner",
    )
    return remember(interactionSource, innerCorner) { SettingsCardSurface(interactionSource, innerCorner) }
}

/**
 * Shape and card fill are read at draw time, so press morphs and regrouping never recompose the row.
 * The clip is a canvas path rather than a layer outline: the first and last rows have uneven corners,
 * which a layer can only clip as a path outline, and that clip got dropped once the row was redrawn
 * inside a lazy list's item placement layer, leaving square ends.
 */
internal fun Modifier.settingsCardSurface(
    surface: SettingsCardSurface,
    color: Color,
    standaloneShape: Shape,
): Modifier = this
    .layoutId(surface)
    .drawWithCache {
        val grouped = surface.grouped
        val shape = if (grouped) surface.groupedShape() else standaloneShape
        val outline = shape.createOutline(size, layoutDirection, this)
        val clip = Path().apply { addOutline(outline) }
        onDrawWithContent {
            clipPath(clip) {
                if (grouped) drawRect(color)
                this@onDrawWithContent.drawContent()
            }
        }
    }

internal fun Modifier.settingsCardPadding(surface: SettingsCardSurface): Modifier =
    layout { measurable, constraints ->
        val horizontal = if (surface.grouped) CardPaddingHorizontal.roundToPx() else 0
        val vertical = if (surface.grouped) CardPaddingVertical.roundToPx() else 0
        val placeable = measurable.measure(constraints.offset(-horizontal * 2, -vertical * 2))
        layout(
            constraints.constrainWidth(placeable.width + horizontal * 2),
            constraints.constrainHeight(placeable.height + vertical * 2),
        ) { placeable.place(horizontal, vertical) }
    }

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
            val surface = measurable.layoutId as? SettingsCardSurface
            val role = when {
                surface != null -> SettingsItemRole.CARD_FILL
                else -> measurable.layoutId as? SettingsItemRole ?: SettingsItemRole.CARD
            }
            surface?.grouped = true
            val childWidth = if (role == SettingsItemRole.CARD) (width - padH * 2).coerceAtLeast(0) else width
            val placeable = measurable.measure(Constraints(maxWidth = childWidth))
            if (placeable.height == 0) null else GroupChild(role, placeable, surface)
        }

        fun isCard(index: Int) = children.getOrNull(index)?.role.let {
            it == SettingsItemRole.CARD || it == SettingsItemRole.CARD_FILL
        }

        val positions = IntArray(children.size)
        val cards = ArrayList<CardSpec>()
        var y = 0
        children.forEachIndexed { index, child ->
            val role = child.role
            val placeable = child.placeable
            val previous = children.getOrNull(index - 1)?.role
            y += when {
                previous == null -> 0
                role == SettingsItemRole.HEADER -> HeaderSpacingTop.roundToPx()
                previous == SettingsItemRole.HEADER -> HeaderSpacingBottom.roundToPx()
                isCard(index) && isCard(index - 1) -> CardGap.roundToPx()
                role == SettingsItemRole.ATTACHED && isCard(index - 1) -> AttachedGap.roundToPx()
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
                    val first = !isCard(index - 1)
                    val last = !isCard(index + 1)
                    val surface = child.surface
                    if (surface == null) {
                        cards += CardSpec(y, placeable.height, first, last)
                    } else {
                        surface.first = first
                        surface.last = last
                    }
                    positions[index] = y
                    y += placeable.height
                }
                SettingsItemRole.HEADER, SettingsItemRole.PLAIN, SettingsItemRole.ATTACHED -> {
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
            children.forEachIndexed { index, child ->
                child.placeable.place(if (child.role == SettingsItemRole.CARD) padH else 0, positions[index])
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

/** Explains what a setting above it does, so the row itself can stay short. */
@Composable
internal fun SettingsExplainer(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .settingsRole(SettingsItemRole.ATTACHED)
            .fillMaxWidth()
            .background(colors.surfaceContainerLow, ExplainerShape)
            .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(28.dp).background(colors.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colors.onSecondaryContainer,
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(top = 5.dp),
        )
    }
}

private val ExplainerShape = RoundedCornerShape(20.dp)

@Composable
internal fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: ImageVector? = null,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon, enabled = enabled)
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
private val IconTileShape = RoundedCornerShape(16.dp)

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
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, RectangleShape)
            .clickable(
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
            ) {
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
    Box(
        modifier = Modifier.size(size).background(container, IconTileShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = tint)
    }
}
