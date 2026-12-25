package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.delay
import kotlin.math.abs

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

private val CardOuterCorner = 28.dp
private val CardInnerCorner = 4.dp
private val CardGap = 3.dp
private val CardPaddingHorizontal = 16.dp
private val CardPaddingVertical = 14.dp
private val HeaderSpacingTop = 24.dp
private val HeaderSpacingBottom = 10.dp
private val BlockSpacing = 16.dp
private val AttachedGap = 6.dp

private val PressedInnerCorner = 20.dp
internal const val SettingsDisabledAlpha = 0.38f
private const val SearchHighlightHoldMs = 1_600L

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
        animationSpec = InamiMotion.current.fastSpatial(),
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

/** Scrolls to the row a search result points at and lights it up. A card has its own colour, so that gets an outline. */
@Composable
internal fun searchTargetModifier(
    title: String,
    shape: Shape = MaterialTheme.shapes.large,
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
fun SettingsSubheader(text: String, searchTitle: String = text) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .settingsRole(SettingsItemRole.HEADER)
            .then(searchTargetModifier(searchTitle, MaterialTheme.shapes.small))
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

private val ExplainerShape: Shape
    @Composable get() = MaterialTheme.shapes.largeIncreased

@Composable
internal fun SettingsRowText(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val alpha = if (enabled) 1f else SettingsDisabledAlpha
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor.copy(alpha = subtitleColor.alpha * alpha),
                maxLines = 3,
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
    @Composable get() = MaterialTheme.shapes.large

@Composable
fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    iconContainer: Color = settingsToneColors().first,
    iconTint: Color = settingsToneColors().second,
    leading: (@Composable () -> Unit)? = null,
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
        SettingsRowText(title = title, subtitle = subtitle, enabled = enabled, modifier = Modifier.weight(1f))
        Box(Modifier.alpha(if (enabled) 1f else SettingsDisabledAlpha)) { trailing() }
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

private val AdvancedRestCorner = 28.dp
private val AdvancedPressedCorner = 20.dp

/**
 * Folds the expert half of a page behind one row. It opens by itself when settings search jumps to
 * one of [titles], and stays open per page across rotation and process death. The folded rows get
 * their own grouped column, because [SettingsGroupedColumn] only joins its direct children into cards.
 */
@Composable
internal fun SettingsAdvancedSection(
    stateKey: String,
    titles: Set<String>,
    title: String = stringResource(R.string.settings_advanced),
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Tune,
    content: @Composable () -> Unit,
) {
    val target = LocalSettingsSearchTargetTitle.current
    val holdsTarget = target != null && titles.any { it.equals(target, ignoreCase = true) }
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }
    LaunchedEffect(holdsTarget) { if (holdsTarget) expanded = true }
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) AdvancedPressedCorner else AdvancedRestCorner,
        animationSpec = motion.fastSpatial(),
        label = "advancedCorner",
    )
    val chevronTurn by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.fastSpatial(),
        label = "advancedChevron",
    )
    val countLabel = subtitle ?: if (titles.size == 1) stringResource(R.string.settings_1_more_setting) else stringResource(R.string.settings_more_settings, titles.size)
    Column(Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth()) {
        Surface(
            onClick = {
                haptic.quickClick()
                expanded = !expanded
            },
            shape = RoundedCornerShape(corner),
            color = colors.surfaceContainer,
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsIconTile(icon, colors.tertiaryContainer, colors.onTertiaryContainer)
                SettingsRowText(title = title, subtitle = countLabel, modifier = Modifier.weight(1f))
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronTurn },
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            SettingsGroupedColumn(Modifier.padding(top = 16.dp)) { content() }
        }
    }
}
