@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R

private val TileCorner = 16.dp
private val TileSelectedCorner = 8.dp
private val TilePressedCorner = 12.dp
private val TilePadding = 6.dp
internal val LookGridGap = 8.dp

/** Upright phones fit three looks across; stills of a landscape player need more width. */
@Composable
internal fun lookTileWidth(): Dp = if (playerReferenceSize().isLandscape) 200.dp else PresetTileMin

/** Every look as a still, in a grid that scrolls and flings the way the page does. */
@Composable
internal fun LookGrid(
    choices: List<LookChoice>,
    chosenKey: String,
    thumbs: Map<String, LookStill>,
    onSelect: (LookChoice) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
) {
    val chosenIndex = choices.indexOfFirst { it.key == chosenKey }
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = chosenIndex.coerceAtLeast(0))
    var tapped by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chosenKey) {
        val info = state.layoutInfo
        val inView = info.visibleItemsInfo.any {
            it.index == chosenIndex && it.offset.y >= 0 && it.offset.y + it.size.height <= info.viewportEndOffset
        }
        // A tapped look is already under the finger; only undo and redo choose one that may be out of sight.
        if (chosenIndex >= 0 && chosenKey != tapped && info.visibleItemsInfo.isNotEmpty() && !inView) state.animateScrollToItem(chosenIndex)
    }
    val reference = playerReferenceSize()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(lookTileWidth()),
        state = state,
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(LookGridGap),
        verticalArrangement = Arrangement.spacedBy(LookGridGap),
    ) {
        itemsIndexed(choices, key = { _, choice -> choice.key }) { index, choice ->
            LookTile(
                label = choice.label,
                description = stringResource(R.string.settings_look_and_its_place, choice.label, index + 1, choices.size),
                selected = choice.key == chosenKey,
                saved = choice.kind == LookKind.SAVED,
                aspect = reference.width / reference.height,
                onClick = {
                    tapped = choice.key
                    onSelect(choice)
                },
            ) { StillPicture(thumbs[choice.key]) }
        }
    }
}

@Composable
private fun StillPicture(still: LookStill?) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = still,
        contentKey = { it?.bitmap },
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
        label = "lookStill",
        modifier = Modifier.fillMaxSize(),
    ) { shown ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val bitmap = shown?.bitmap
            when {
                bitmap != null -> Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                shown == null -> LoadingIndicator(Modifier.size(32.dp))
                else -> Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** One look: its picture and its name. The chosen one squares off, fills and gets a check. */
@Composable
internal fun LookTile(
    label: String,
    description: String,
    selected: Boolean,
    aspect: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    saved: Boolean = false,
    picture: @Composable BoxScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        when {
            selected -> TileSelectedCorner
            pressed -> TilePressedCorner
            else -> TileCorner
        },
        motion.fastSpatial(),
        label = "lookTileCorner",
    )
    val container by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "lookTileColor",
    )
    val check by animateFloatAsState(if (selected) 1f else 0f, motion.spatial(), label = "lookTileCheck")
    Surface(
        onClick = onClick,
        shape = cardShape(corner),
        color = container,
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            role = Role.RadioButton
            this.selected = selected
            contentDescription = description
        },
    ) {
        Column(
            Modifier.padding(TilePadding),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .clip(cardShape((corner - TilePadding).coerceAtLeast(4.dp)))
                    .background(colors.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
            ) {
                picture()
                if (check > 0f) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(24.dp)
                            .graphicsLayer {
                                scaleX = check
                                scaleY = check
                            }
                            .clip(badgeShape)
                            .background(colors.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            val ink = if (selected) colors.onSecondaryContainer else colors.onSurface
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (saved) Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
                Text(
                    label,
                    style = if (selected) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** All looks at a size that shows what sets them apart. */
@Composable
internal fun LookPickerSheet(count: Int, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.settings_looks),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Text(stringResource(R.string.settings_look_count, count), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

/** A grid of tiles that draw their own stills, for places without the Simple editor's renderer. */
@Composable
internal fun PresetGrid(modifier: Modifier = Modifier, contentPadding: PaddingValues, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(PresetTileMin),
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(LookGridGap),
        verticalArrangement = Arrangement.spacedBy(LookGridGap),
        content = content,
    )
}

internal val PresetTileMin = 104.dp
