package com.tanos.inami.feature.widget.studio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.widget.R
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle

/** Everything a widget of this size can look like, the person's own looks first. */
internal fun looksOf(family: WidgetFamily, mine: List<WidgetStyle>): List<WidgetStyle> =
    (mine + WidgetPresets.all).filter { it.layout.family == family }

/** The chosen look as big as the home screen will show it, with the only two things to do about it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun WidgetStage(
    look: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    viewModel: WidgetStudioViewModel,
    onAdd: () -> Unit,
    onCustomize: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val family = look.layout.family
    val stageHeight by animateDpAsState(if (family == WidgetFamily.WIDE) WideStageHeight else StageHeight, motion.spatial(), label = "stageHeight")
    Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = StageShape, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            AnimatedContent(look, contentKey = { it.id }, transitionSpec = motion.crossfade(), label = "stageLook") { shown ->
                Box(Modifier.fillMaxWidth().height(stageHeight), contentAlignment = Alignment.Center) {
                    WidgetPreview(shown, snapshot, viewModel.previewSize(null, shown.layout.family), viewModel.artwork, Modifier.fillMaxSize())
                }
            }
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(look.displayName(), style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(look.layout.description, style = MaterialTheme.typography.bodyMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (onDelete != null) {
                    InamiTooltip(stringResource(R.string.studio_delete)) {
                        IconButton(onClick = { haptic.quickClick(); onDelete() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.studio_delete))
                        }
                    }
                }
            }
            // Side by side, large text would break the labels in the middle of a word.
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = if (LocalDensity.current.fontScale > SIDE_BY_SIDE_MAX_SCALE) 1 else 2,
            ) {
                HeroButton(stringResource(R.string.studio_add), primary = true, modifier = Modifier.weight(1f), onClick = onAdd)
                HeroButton(stringResource(R.string.studio_customize), primary = false, modifier = Modifier.weight(1f), onClick = onCustomize)
            }
        }
    }
}

@Composable
internal fun LookStrip(
    looks: List<WidgetStyle>,
    selected: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    viewModel: WidgetStudioViewModel,
    modifier: Modifier = Modifier,
    onPick: (WidgetStyle) -> Unit,
) {
    key(selected.layout.family) {
        val state = rememberLazyListState(looks.indexOf(selected).coerceAtLeast(0))
        // A look that was just made or brought back sits at the front, out of sight after scrolling.
        LaunchedEffect(selected.id, looks.size) {
            val index = looks.indexOfFirst { it.id == selected.id }
            if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.animateScrollToItem(index)
        }
        LazyRow(
            modifier = modifier,
            state = state,
            contentPadding = PaddingValues(horizontal = PagePadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(looks, key = { it.id }) { look ->
                LookTile(look, snapshot, viewModel, selected = look.id == selected.id, modifier = Modifier.animateItem()) { onPick(look) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LookTile(
    look: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    viewModel: WidgetStudioViewModel,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        when {
            pressed -> 12.dp
            selected -> 32.dp
            else -> 20.dp
        },
        motion.fastSpatial(),
        label = "lookCorner",
    )
    val container by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceContainer, motion.effects(), label = "lookContainer")
    val content by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.onSurface, motion.effects(), label = "lookContent")
    Surface(
        selected = selected,
        onClick = onClick,
        shape = cardShape(corner),
        color = container,
        contentColor = content,
        interactionSource = interaction,
        modifier = modifier.width(if (look.layout.family == WidgetFamily.SQUARE) SquareTileWidth else TileWidth),
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(TilePreviewHeight), contentAlignment = Alignment.Center) {
                WidgetPreview(look, snapshot, look.layout.family.typicalSize(), viewModel.artwork, Modifier.fillMaxSize())
            }
            Text(
                look.displayName(),
                style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                stringResource(if (WidgetPresets.isBuiltIn(look.id)) R.string.studio_built_in else R.string.studio_your_look),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

/** The one odd corner points at the sizes below, the way the widget leaves the stage. */
internal val StageShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 48.dp, topEnd = 48.dp, bottomEnd = 12.dp, bottomStart = 48.dp)
private const val SIDE_BY_SIDE_MAX_SCALE = 1.3f
private val StageHeight = 184.dp
private val WideStageHeight = 112.dp
private val TilePreviewHeight = 80.dp
private val TileWidth = 184.dp
private val SquareTileWidth = 116.dp
