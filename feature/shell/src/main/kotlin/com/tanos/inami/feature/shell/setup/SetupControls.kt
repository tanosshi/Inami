package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.health.FeatureLine
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.connectedButtonShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.FeatureId
import kotlinx.coroutines.delay

internal val SetupContentMaxWidth = 560.dp

private val ScrollEdgeFade = 36.dp

/**
 * Fades content into the top and bottom edges of a scrolling page instead of slicing it off, and only once
 * there is something to scroll back or forward to. Fade strength is read in the draw phase.
 */
@Composable
internal fun Modifier.setupScrollEdges(state: ScrollState): Modifier {
    val motion = InamiMotion.current
    val canBack by remember(state) { derivedStateOf { state.canScrollBackward } }
    val canForward by remember(state) { derivedStateOf { state.canScrollForward } }
    val top = animateFloatAsState(if (canBack) 1f else 0f, motion.fastEffects(), label = "setupTopFade")
    val bottom = animateFloatAsState(if (canForward) 1f else 0f, motion.fastEffects(), label = "setupBottomFade")
    return graphicsLayer {
        compositingStrategy = if (top.value > 0f || bottom.value > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        val fade = ScrollEdgeFade.toPx()
        if (top.value > 0f) {
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Black.copy(alpha = 1f - top.value), 1f to Color.Black, startY = 0f, endY = fade),
                size = Size(size.width, fade),
                blendMode = BlendMode.DstIn,
            )
        }
        if (bottom.value > 0f) {
            val start = size.height - fade
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Black, 1f to Color.Black.copy(alpha = 1f - bottom.value), startY = start, endY = size.height),
                topLeft = Offset(0f, start),
                size = Size(size.width, fade),
                blendMode = BlendMode.DstIn,
            )
        }
    }
}

/** Scrollable page body: hero, emphasized title, short subtitle, then the page's own content. */
@Composable
internal fun SetupPageLayout(
    page: SetupPage,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    hero: (@Composable (compact: Boolean) -> Unit)? = { compact -> DefaultSetupHero(page, compact) },
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val compact = maxHeight < 560.dp
        val scrollState = rememberScrollState()
        RevealColumn(
            modifier = Modifier
                .widthIn(max = SetupContentMaxWidth)
                .fillMaxWidth()
                .setupScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(top = if (compact) 4.dp else 12.dp, bottom = 24.dp),
            spacing = 6.dp,
        ) {
            if (hero != null) {
                Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.CenterStart) {
                    hero(compact)
                }
            }
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.headlineSmallEmphasized else MaterialTheme.typography.headlineMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun DefaultSetupHero(page: SetupPage, compact: Boolean) {
    val size = if (compact) 64.dp else 88.dp
    SetupHeroShape(
        shape = page.heroShape,
        size = size,
        container = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Icon(
            imageVector = page.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(size * 0.42f),
        )
    }
}

@Composable
internal fun SetupGroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp),
    )
}

/** A small tinted badge for row icons; kept smaller than the settings screen's icons. */
@Composable
internal fun SetupIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Box(
        modifier = modifier.size(32.dp).clip(badgeShape).background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun SetupSwitchItem(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticController.current
    val toggle = { value: Boolean ->
        haptic.toggleSwitch()
        onCheckedChange(value)
    }
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics(mergeDescendants = true) { role = Role.Switch },
        onClick = { toggle(!checked) },
        enabled = enabled,
        contentPadding = SetupRowPadding,
    ) {
        SetupIconBadge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        InamiSwitch(
            checked = checked,
            onCheckedChange = toggle,
            enabled = enabled,
        )
    }
}

@Composable
internal fun SetupSegment(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    SegmentedListItem(index = index, count = count, modifier = modifier, contentPadding = SetupRowPadding) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

internal val SetupRowPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)

@Composable
internal fun SetupSegmentedColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    RevealColumn(modifier.fillMaxWidth(), spacing = SegmentedListDefaults.Gap, content = content)
}

/** Which corners of a connected item face outwards and stay large; the corners where items meet stay small. */
data class OuterCorners(
    val topStart: Boolean,
    val topEnd: Boolean,
    val bottomEnd: Boolean,
    val bottomStart: Boolean,
) {
    companion object {
        val Alone = OuterCorners(topStart = true, topEnd = true, bottomEnd = true, bottomStart = true)

        fun stacked(index: Int, count: Int) = OuterCorners(
            topStart = index == 0,
            topEnd = index == 0,
            bottomEnd = index == count - 1,
            bottomStart = index == count - 1,
        )

        fun grid(row: Int, column: Int, rows: Int, columns: Int) = OuterCorners(
            topStart = row == 0 && column == 0,
            topEnd = row == 0 && column == columns - 1,
            bottomEnd = row == rows - 1 && column == columns - 1,
            bottomStart = row == rows - 1 && column == 0,
        )
    }
}

@Composable
@ReadOnlyComposable
internal fun groupShape(corners: OuterCorners, inner: Dp = SegmentedListDefaults.InnerCorner): RoundedCornerShape {
    val outer = SegmentedListDefaults.OuterCorner
    return RoundedCornerShape(
        topStart = if (corners.topStart) outer else inner,
        topEnd = if (corners.topEnd) outer else inner,
        bottomEnd = if (corners.bottomEnd) outer else inner,
        bottomStart = if (corners.bottomStart) outer else inner,
    )
}

/** The group shape whose inner corners open up while the item is pressed, like the segmented settings rows. */
@Composable
internal fun pressMorphShape(corners: OuterCorners, interactionSource: InteractionSource): Shape {
    val motion = InamiMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val inner by animateDpAsState(
        targetValue = if (pressed) SegmentedListDefaults.PressedInnerCorner else SegmentedListDefaults.InnerCorner,
        animationSpec = motion.tuned(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "setupGroupInnerCorner",
    )
    return groupShape(corners, inner.coerceAtLeast(0.dp))
}

/**
 * A large selectable card, usually stacked with others in a connected group. Selecting it fills it with the
 * primary container and morphs its icon badge from a circle into a cookie.
 */
@Composable
fun SetupChoiceCard(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radio: Boolean = false,
    corners: OuterCorners = OuterCorners.Alone,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val container by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainer,
        motion.effects(),
        label = "setupCardContainer",
    )
    val onContainer by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurface,
        motion.effects(),
        label = "setupCardContent",
    )
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        enabled = enabled,
        shape = pressMorphShape(corners, interactionSource),
        color = container,
        contentColor = onContainer,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                this.selected = selected
                role = if (radio) Role.RadioButton else Role.Checkbox
            },
    ) {
        RevealColumn(Modifier.padding(16.dp), spacing = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SetupMorphBadge(selected = selected, icon = icon)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = onContainer.copy(alpha = 0.78f),
                    )
                }
                // The place stays taken, so the text beside it never wraps anew.
                Box(Modifier.size(22.dp)) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = selected,
                        enter = scaleIn(motion.spatial()) + fadeIn(motion.effects()),
                        exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(22.dp))
                    }
                }
            }
            extra?.invoke(this)
        }
    }
}

/** An icon in a shape that morphs from a circle into a cookie and turns a little when selected; the icon stays upright. */
@Composable
internal fun SetupMorphBadge(selected: Boolean, icon: ImageVector, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress by animateFloatAsState(if (selected) 1f else 0f, motion.spatial(), label = "setupBadgeMorph")
    val fill by animateColorAsState(if (selected) colors.primary else colors.secondaryContainer, motion.effects(), label = "setupBadgeFill")
    val tint by animateColorAsState(if (selected) colors.onPrimary else colors.onSecondaryContainer, motion.effects(), label = "setupBadgeTint")
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                shape = MorphShape(morph, progress.coerceIn(0f, 1f))
                clip = true
                rotationZ = progress * 30f
            }
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size / 2).graphicsLayer { rotationZ = -progress * 30f },
        )
    }
}

/**
 * Connected toggle buttons sized for setup: tighter padding than the settings group, so an icon and a
 * one-word label fit three across on a narrow phone.
 */
@Composable
internal fun <T> SetupConnectedChoice(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    icon: (T) -> ImageVector,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val checked = option == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = {
                    if (!checked) {
                        haptic.pillTabSwitch()
                        onSelect(option)
                    }
                },
                shapes = connectedButtonShapes(index, options.lastIndex),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics {
                        role = Role.RadioButton
                        this.selected = checked
                    },
            ) {
                Icon(icon(option), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    label(option),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize),
                )
            }
        }
    }
}

/** Two tiles to a row, one where text is large. An odd first tile takes a whole row, so none hangs alone at the end. */
@Composable
internal fun <T> SetupTileGrid(
    items: List<T>,
    modifier: Modifier = Modifier,
    tile: @Composable (item: T, corners: OuterCorners, wide: Boolean, modifier: Modifier) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val columns = if (maxWidth / LocalDensity.current.fontScale < TileGridMinWidth) 1 else 2
        val rows = remember(items, columns) { tileRows(items, columns) }
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            rows.forEachIndexed { row, tiles ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                    modifier = Modifier.height(IntrinsicSize.Min),
                ) {
                    tiles.forEachIndexed { column, item ->
                        tile(item, OuterCorners.grid(row, column, rows.size, tiles.size), tiles.size == 1, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

internal fun <T> tileRows(items: List<T>, columns: Int): List<List<T>> {
    val first = items.size % columns
    return listOfNotNull(items.take(first).takeIf { it.isNotEmpty() }) + items.drop(first).chunked(columns)
}

private val TileGridMinWidth = 240.dp

/** An option in a [SetupTileGrid]: upright in a pair, its text beside the badge when it has the row to itself. */
@Composable
internal fun SetupOptionTile(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    corners: OuterCorners = OuterCorners.Alone,
    /** Several tiles can be on at once. */
    multiple: Boolean = false,
    wide: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    failed: Boolean = false,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    val container by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainer,
        motion.effects(),
        label = "setupTileContainer",
    )
    val content by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurface,
        motion.effects(),
        label = "setupTileContent",
    )
    val badge = @Composable {
        AnimatedContent(targetState = busy, transitionSpec = motion.crossfade(), label = "setupTileBadge") { working ->
            if (working) LoadingIndicator(Modifier.size(TileBadgeSize)) else SetupMorphBadge(selected = selected, icon = icon, size = TileBadgeSize)
        }
    }
    val text = @Composable {
        Column {
            Text(title, style = if (selected) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.titleSmall)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) colors.error else content.copy(alpha = 0.78f),
            )
        }
    }
    Surface(
        onClick = {
            haptic.pillTabSwitch()
            onClick()
        },
        enabled = enabled,
        shape = pressMorphShape(corners, interactionSource),
        color = container,
        contentColor = content,
        interactionSource = interactionSource,
        modifier = modifier.semantics {
            if (multiple) toggleableState = ToggleableState(selected) else this.selected = selected
            role = if (multiple) Role.Checkbox else Role.RadioButton
        },
    ) {
        val inner = Modifier.padding(14.dp).alpha(if (enabled) 1f else 0.38f)
        if (wide) {
            Row(inner, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                badge()
                text()
            }
        } else {
            Column(inner, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                badge()
                text()
            }
        }
    }
}

private val TileBadgeSize = 40.dp

/** A row that opens to show more about its [title]; the chevron turns with it. */
@Composable
internal fun SetupExpandableRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    summary: String? = null,
    details: @Composable ColumnScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (expanded) 180f else 0f, motion.spatial(), label = "setupChevron")
    SegmentedListItem(
        index = index,
        count = count,
        onClick = {
            haptic.quickClick()
            expanded = !expanded
        },
        onClickLabel = stringResource(if (expanded) R.string.shell_collapse else R.string.shell_expand),
        contentPadding = SetupRowPadding,
        modifier = Modifier.animateContentSize(motion.spatial()),
    ) {
        SetupIconBadge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (summary != null) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (expanded) details()
        }
        Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** What a switch of a connected group still lacks, as a member of that group between two of its rows. */
@Composable
internal fun SetupFeatureNeed(id: FeatureId) {
    FeatureLine(
        id,
        Modifier
            .clip(groupShape(OuterCorners(topStart = false, topEnd = false, bottomEnd = false, bottomStart = false)))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

/** A compact line inside a card: an icon and a label, with an optional note under it. */
@Composable
fun SetupFeatureLine(icon: ImageVector, label: String, note: String? = null) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp).padding(top = 1.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge)
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val NoteCorner = 16.dp
private val NotePadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
private val NoteIconSize = 18.dp
private val NoteIconGap = 10.dp

@Composable
fun SetupNote(icon: ImageVector, text: String, modifier: Modifier = Modifier, tone: Color = MaterialTheme.colorScheme.tertiaryContainer) {
    Surface(
        color = tone,
        shape = cardShape(NoteCorner),
        modifier = modifier.fillMaxWidth(),
    ) {
        SetupNoteRow(icon = icon, text = text)
    }
}

/** One line of a note panel; use it inside [SetupNoteGroup] so several notes share a single surface. */
@Composable
fun SetupNoteRow(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.padding(NotePadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NoteIconGap),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(NoteIconSize))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

/** Separates rows of a [SetupNoteGroup], inset so it starts where the text starts. */
@Composable
fun SetupNoteDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(start = 14.dp + NoteIconSize + NoteIconGap, end = 14.dp),
        color = LocalContentColor.current.copy(alpha = 0.12f),
    )
}

/** Several note rows merged into one panel: one surface, one outer radius, dividers between rows. */
@Composable
fun SetupNoteGroup(
    modifier: Modifier = Modifier,
    tone: Color = MaterialTheme.colorScheme.tertiaryContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = tone,
        shape = cardShape(NoteCorner),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** Back on the left, a dot per page in the middle, Skip on the right. */
@Composable
internal fun SetupTopBar(
    page: SetupPage,
    pages: List<SetupPage>,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            this@Row.AnimatedVisibility(
                visible = page != pages.first(),
                enter = scaleIn(motion.spatial()) + fadeIn(motion.effects()),
                exit = scaleOut(motion.fastEffects()) + fadeOut(motion.fastEffects()),
            ) {
                InamiTooltip(stringResource(R.string.shell_back)) {
                    IconButton(
                        onClick = {
                            haptic.quickClick()
                            onBack()
                        },
                        enabled = enabled,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.shell_back))
                    }
                }
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            SetupPageDots(page, pages)
        }
        Box(Modifier.widthIn(min = 72.dp), contentAlignment = Alignment.CenterEnd) {
            this@Row.AnimatedVisibility(
                visible = page != pages.last(),
                enter = fadeIn(motion.effects()),
                exit = fadeOut(motion.fastEffects()),
            ) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onSkip()
                    },
                    enabled = enabled,
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.setup_skip)) }
            }
        }
    }
}

/** The current page's dot stretches into a pill; dots pop in one after another the first time they show. */
@Composable
private fun SetupPageDots(page: SetupPage, pages: List<SetupPage>) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = "Step ${pages.indexOf(page) + 1} of ${pages.size}: ${page.shortTitle}"
        },
    ) {
        pages.forEachIndexed { dotIndex, dot ->
            val current = dot == page
            val width by animateDpAsState(if (current) 26.dp else 8.dp, motion.spatial(), label = "setupDotWidth")
            val color by animateColorAsState(
                when {
                    current -> colors.primary
                    dotIndex < pages.indexOf(page) -> colors.primary.copy(alpha = 0.45f)
                    else -> colors.outlineVariant
                },
                motion.effects(),
                label = "setupDotColor",
            )
            val appear = remember { Animatable(if (motion.enabled) 0f else 1f) }
            LaunchedEffect(Unit) {
                delay(dotIndex * 45L)
                appear.animateTo(1f, motion.spatial())
            }
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = appear.value
                        scaleY = appear.value
                    }
                    .size(width = width, height = 8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
internal fun SetupPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    Button(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.widthIn(max = SetupContentMaxWidth).fillMaxWidth().heightIn(min = 56.dp),
    ) {
        AnimatedContent(
            targetState = label,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "setupPrimaryLabel",
        ) { text ->
            Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
    }
}
