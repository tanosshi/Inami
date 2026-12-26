package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.offset
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupOuterCorner
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class SettingsItemRole {
    CARD,

    CARD_FILL,

    HEADER,

    PLAIN,

    ATTACHED,
}

internal fun Modifier.settingsRole(role: SettingsItemRole): Modifier = layoutId(role)

internal val LocalSettingsGroupTint = staticCompositionLocalOf { SettingsGroupTint.SECONDARY }

@Composable
@ReadOnlyComposable
internal fun settingsToneColors(tint: SettingsGroupTint = LocalSettingsGroupTint.current): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (tint) {
        SettingsGroupTint.PRIMARY -> colors.primaryContainer to colors.onPrimaryContainer
        SettingsGroupTint.SECONDARY -> colors.secondaryContainer to colors.onSecondaryContainer
        SettingsGroupTint.TERTIARY -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
}

private val CardInnerCorner: Dp
    @Composable @ReadOnlyComposable get() = groupInnerCorner(standard = 4.dp)
private val CardGap = 3.dp
private val CardPaddingHorizontal = 16.dp
private val CardPaddingVertical = 14.dp
private val HeaderSpacingTop = 24.dp
private val HeaderSpacingBottom = 10.dp
private val BlockSpacing = 16.dp
private val AttachedGap = 6.dp
private val CollapsingBelow = 16.dp

internal const val SettingsDisabledAlpha = 0.38f
private const val SearchHighlightHoldMs = 1_600L

private enum class GroupSlot { Content }

/** [openTop] and [openBottom] are 1 where the group ends and 0 where a neighbouring card joins on. */
private class CardSpec(val y: Int, val height: Int, val openTop: Float, val openBottom: Float)

private class GroupChild(
    val role: SettingsItemRole,
    val placeable: Placeable,
    val surface: SettingsCardSurface?,
    /** 0 to 1: below 1 while the last bit of the child shrinks away, and its gaps and padding with it. */
    val shown: Float,
) {
    val isCard get() = role == SettingsItemRole.CARD || role == SettingsItemRole.CARD_FILL
}

@Stable
internal class SettingsCardSurface(
    val interactionSource: MutableInteractionSource,
    private val innerCorner: State<Dp>,
    private val outerCorner: Dp,
) {
    internal var grouped by mutableStateOf(false)
    internal var openTop by mutableFloatStateOf(1f)
    internal var openBottom by mutableFloatStateOf(1f)

    internal fun groupedShape(): Shape {
        val top = lerp(innerCorner.value, outerCorner, openTop).coerceAtLeast(0.dp)
        val bottom = lerp(innerCorner.value, outerCorner, openBottom).coerceAtLeast(0.dp)
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

@Composable
internal fun rememberSettingsCardSurface(): SettingsCardSurface {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val innerCorner = animateDpAsState(
        targetValue = if (pressed) groupInnerCorner(pressed = true) else CardInnerCorner,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "settingsCardInnerCorner",
    )
    val outerCorner = groupOuterCorner()
    return remember(interactionSource, innerCorner, outerCorner) { SettingsCardSurface(interactionSource, innerCorner, outerCorner) }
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

/** Scrolls to the row a search result points at and lights it up. A card has its own colour, so that gets an outline. */
@Composable
internal fun searchTargetModifier(
    title: String,
    shape: Shape = cardShapes.large,
    onCard: Boolean = false,
): Modifier {
    val isTarget = title.equals(LocalSettingsSearchTargetTitle.current, ignoreCase = true)
    val requester = remember { BringIntoViewRequester() }
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(isTarget) {
        if (!isTarget) {
            lit = false
            return@LaunchedEffect
        }
        requester.bringIntoView()
        lit = true
        delay(SearchHighlightHoldMs)
        lit = false
    }
    val highlight = if (onCard) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.secondaryContainer
    val fill by animateColorAsState(
        targetValue = if (lit) highlight else highlight.copy(alpha = 0f),
        animationSpec = InamiMotion.current.effects(),
        label = "settingsSearchTarget",
    )
    return Modifier
        .bringIntoViewRequester(requester)
        .then(if (onCard) Modifier.border(3.dp, fill, shape) else Modifier.background(fill, shape))
}

/**
 * Lays out a settings category the same way the settings root lists its categories: consecutive
 * rows become one connected group with large outer and small inner corners. Children that measure
 * to zero height (collapsed [androidx.compose.animation.AnimatedVisibility], empty branches) are
 * skipped so they never leave gaps or empty cards. While a child shrinks to nothing, its gaps, card padding and
 * the corners next to it close with it, so nothing jumps when it is gone.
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
            val shown = (placeable.height / CollapsingBelow.toPx()).coerceAtMost(1f)
            if (placeable.height == 0) null else GroupChild(role, placeable, surface, shown)
        }

        fun gapBetween(above: GroupChild, below: GroupChild): Float = when {
            below.role == SettingsItemRole.HEADER -> HeaderSpacingTop
            above.role == SettingsItemRole.HEADER -> HeaderSpacingBottom
            above.isCard && below.isCard -> CardGap
            above.isCard && below.role == SettingsItemRole.ATTACHED -> AttachedGap
            else -> BlockSpacing
        }.toPx()

        fun gapAbove(index: Int): Float {
            var gap = 0f
            var covered = 0f
            var above = index - 1
            while (above >= 0 && covered < 1f) {
                val share = (1f - covered) * children[above].shown
                gap += share * gapBetween(children[above], children[index])
                covered += share
                above--
            }
            return gap * children[index].shown
        }

        fun openTowards(index: Int, step: Int): Float {
            var joined = 0f
            var covered = 0f
            var other = index + step
            while (other in children.indices && covered < 1f) {
                val share = (1f - covered) * children[other].shown
                if (children[other].isCard) joined += share
                covered += share
                other += step
            }
            return (1f - joined).coerceIn(0f, 1f)
        }

        val positions = IntArray(children.size)
        val cards = ArrayList<CardSpec>()
        var y = 0
        children.forEachIndexed { index, child ->
            val placeable = child.placeable
            y += gapAbove(index).roundToInt()
            when (child.role) {
                SettingsItemRole.CARD -> {
                    val padding = (padV * child.shown).roundToInt()
                    val height = placeable.height + padding * 2
                    cards += CardSpec(y, height, openTowards(index, -1), openTowards(index, 1))
                    positions[index] = y + padding
                    y += height
                }
                SettingsItemRole.CARD_FILL -> {
                    val openTop = openTowards(index, -1)
                    val openBottom = openTowards(index, 1)
                    val surface = child.surface
                    if (surface == null) {
                        cards += CardSpec(y, placeable.height, openTop, openBottom)
                    } else {
                        surface.openTop = openTop
                        surface.openBottom = openBottom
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
                CardBackground(card.openTop, card.openBottom, cardColor)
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
private fun CardBackground(openTop: Float, openBottom: Float, color: Color) {
    val inner = CardInnerCorner
    val outer = groupOuterCorner()
    val top = lerp(inner, outer, openTop)
    val bottom = lerp(inner, outer, openBottom)
    Box(Modifier.background(color, RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)))
}

@Composable
fun SettingsSubheader(text: String, searchTitle: String = text) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .settingsRole(SettingsItemRole.HEADER)
            .then(searchTargetModifier(searchTitle, cardShapes.small))
            .padding(horizontal = 8.dp),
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
            modifier = Modifier.size(28.dp).background(colors.secondaryContainer, badgeShape),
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

private val ExplainerShape: Shape
    @Composable get() = cardShapes.largeIncreased

@Composable
internal fun SettingsRowText(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val alpha = if (enabled) 1f else SettingsDisabledAlpha
    // Whoever needs larger text needs all of it.
    val whole = LocalDensity.current.fontScale > WHOLE_TEXT_FROM_FONT_SCALE
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            maxLines = if (whole) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor.copy(alpha = subtitleColor.alpha * alpha),
                maxLines = if (whole) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: ImageVector? = null,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier.fillMaxWidth().then(searchTargetModifier(title)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon, enabled = enabled)
        SettingsRowText(
            title = title,
            subtitle = subtitle,
            enabled = enabled,
            subtitleColor = subtitleColor,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = {
                haptic.quickClick()
                onClick()
            },
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
        ) {
            AnimatedVisibility(visible = busy) {
                LoadingIndicator(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(16.dp),
                )
            }
            Text(actionLabel)
        }
    }
}

private val IconTileShape: Shape
    @Composable get() = badgeShape

@Composable
fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    iconContainer: Color = settingsToneColors().first,
    iconTint: Color = settingsToneColors().second,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = { SettingsRowChevron() },
) {
    val haptic = LocalHapticController.current
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, RectangleShape)
            .then(searchTargetModifier(title, RectangleShape))
            .clickable(
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
            ) {
                haptic.quickClick()
                onClick()
            }
            .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.alpha(if (enabled) 1f else SettingsDisabledAlpha)) {
            if (leading != null) leading() else SettingsIconTile(icon, iconContainer, iconTint)
        }
        SettingsRowText(title = title, subtitle = subtitle, enabled = enabled, subtitleColor = subtitleColor, modifier = Modifier.weight(1f))
        Box(Modifier.alpha(if (enabled) 1f else SettingsDisabledAlpha)) { trailing() }
    }
}

/** Says that a row opens something. */
@Composable
internal fun SettingsRowChevron() {
    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
internal fun SettingsSliderRow(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: (Float) -> String,
    onValueCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    var draft by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value) { draft = null }
    val ticks = rememberSliderDetentHaptics(valueRange, detents = if (steps > 0) steps + 1 else ContinuousDetents)
    val sameValueTolerance = if (steps > 0) (valueRange.endInclusive - valueRange.start) / (steps + 1) / 2f else 0f
    val shown = draft ?: value.coerceIn(valueRange)
    Column(
        modifier = modifier.fillMaxWidth().then(searchTargetModifier(title)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsRowIcon(title = title, icon = icon, enabled = enabled)
            SettingsRowText(title = title, subtitle = subtitle, enabled = enabled, modifier = Modifier.weight(1f))
            Text(
                text = valueLabel(shown),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else SettingsDisabledAlpha),
            )
        }
        Slider(
            value = shown,
            onValueChange = {
                ticks(it)
                draft = it
            },
            onValueChangeFinished = {
                draft?.let { committed ->
                    if (abs(committed - value) <= sameValueTolerance) draft = null else onValueCommit(committed)
                }
            },
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
        )
    }
}

private const val ContinuousDetents = 20

/**
 * Rows that unfold under a switch while it is on, joined into their own connected group: [SettingsGroupedColumn]
 * only joins its direct children, so rows inside an [AnimatedVisibility] would otherwise sit in a padded card.
 */
@Composable
fun SettingsRevealedRows(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN),
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        SettingsGroupedColumn { content() }
    }
}

/** A card or list of its own shape between the grouped rows, as wide as the page. */
@Composable
fun SettingsPlainItem(content: @Composable () -> Unit) {
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth()) { content() }
}

private const val WHOLE_TEXT_FROM_FONT_SCALE = 1.15f
