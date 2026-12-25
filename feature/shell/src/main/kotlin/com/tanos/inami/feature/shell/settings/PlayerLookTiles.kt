@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardShape

private val TileCorner = 20.dp
private val TileSelectedCorner = 12.dp
private val TilePressedCorner = 8.dp
private val TileMinHeight = 56.dp
private val TileMaxHeight = 76.dp
private val TileRoomyHeight = 96.dp
private val GroupHeaderHeight = 20.dp
internal val TileGroupGap = 12.dp
private val TileGap = 8.dp
private val TileRowBleed = 16.dp

private const val DisabledAlpha = 0.38f

/** One picture choice. [apply] runs only when the option is not already the one in use. */
internal data class TileSpec(
    val label: String,
    val selected: Boolean,
    val apply: () -> Unit,
    val art: @Composable () -> Unit,
)

/**
 * A row of picture choices under a label; [note] explains why a disabled row cannot be used now.
 * A [scroll] row keeps tiles at a fixed width and swipes sideways instead of squeezing every option in.
 */
internal data class TileGroup(
    val label: String,
    val options: List<TileSpec>,
    val enabled: Boolean = true,
    val note: String? = null,
    val scroll: Boolean = false,
)

@Composable
internal fun OptionGroups(
    groups: List<TileGroup>,
    compact: Boolean,
    footer: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val count = groups.size.coerceAtLeast(1)
        val labels = (GroupHeaderHeight + 6.dp) * count
        val tileHeight = ((maxHeight - 20.dp - labels - TileGroupGap * (count - 1)) / count)
            .coerceIn(TileMinHeight, if (compact) 64.dp else if (count <= 2) TileRoomyHeight else TileMaxHeight)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(TileGroupGap),
        ) {
            groups.forEach { group ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = GroupHeaderHeight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            group.label,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        group.note?.let { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (group.scroll) {
                        ScrollingTiles(group = group, height = tileHeight)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                            group.options.forEach { option ->
                                OptionTile(
                                    option = option,
                                    enabled = group.enabled,
                                    height = tileHeight,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            footer?.invoke()
        }
    }
}

@Composable
private fun ScrollingTiles(group: TileGroup, height: Dp) {
    val selected = group.options.indexOfFirst { it.selected }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 1).coerceAtLeast(0))
    LaunchedEffect(selected) {
        if (selected < 0) return@LaunchedEffect
        val info = state.layoutInfo
        val inView = info.visibleItemsInfo.any {
            it.index == selected && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset
        }
        if (!inView) state.animateScrollToItem((selected - 1).coerceAtLeast(0))
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val bleed = TileRowBleed.roundToPx()
                val width = constraints.maxWidth + bleed * 2
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
            },
    ) {
        val tileWidth = (maxWidth - TileRowBleed - TileGap * 3) / 3.4f
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = TileRowBleed),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(group.options, key = { it.label }) { option ->
                OptionTile(
                    option = option,
                    enabled = group.enabled,
                    height = height,
                    modifier = Modifier.width(tileWidth),
                )
            }
        }
    }
}

@Composable
private fun OptionTile(
    option: TileSpec,
    enabled: Boolean,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        when {
            pressed -> TilePressedCorner
            option.selected -> TileSelectedCorner
            else -> TileCorner
        },
        motion.fastSpatial(),
        label = "tileCorner",
    )
    val container by animateColorAsState(
        if (option.selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "tileColor",
    )
    val ink by animateColorAsState(
        if (option.selected) colors.onSecondaryContainer else colors.onSurface,
        motion.effects(),
        label = "tileInk",
    )
    val artSide = (height - 38.dp).coerceIn(18.dp, 48.dp)
    Surface(
        onClick = { if (!option.selected) option.apply() },
        enabled = enabled,
        shape = cardShape(corner),
        color = container,
        contentColor = ink,
        interactionSource = interaction,
        modifier = modifier
            .height(height)
            .graphicsLayer { alpha = if (enabled) 1f else DisabledAlpha }
            .semantics {
                role = Role.RadioButton
                selected = option.selected
                if (!enabled) stateDescription = "Unavailable"
            },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(artSide), contentAlignment = Alignment.Center) { option.art() }
            Text(
                option.label,
                style = if (option.selected) {
                    MaterialTheme.typography.labelMediumEmphasized
                } else {
                    MaterialTheme.typography.labelMedium
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
