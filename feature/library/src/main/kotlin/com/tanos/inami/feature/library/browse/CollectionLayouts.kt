package com.tanos.inami.feature.library.browse

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.DefaultArtworkFallback
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.model.CollectionLayout

private class AdaptiveAtLeast(private val minSize: Dp, private val minCount: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = maxOf((availableSize + spacing) / (minSize.roundToPx() + spacing), minCount)
        val usable = availableSize - spacing * (count - 1)
        val base = usable / count
        val remainder = usable % count
        return List(count) { base + if (it < remainder) 1 else 0 }
    }

    override fun equals(other: Any?) = other is AdaptiveAtLeast && minSize == other.minSize && minCount == other.minCount

    override fun hashCode() = 31 * minSize.hashCode() + minCount
}

private val CoverGridCells: GridCells = AdaptiveAtLeast(168.dp, minCount = 2)
private val CompactGridCells: GridCells = AdaptiveAtLeast(104.dp, minCount = 3)

internal val CollectionLayout.isGrid: Boolean
    get() = this == CollectionLayout.GRID || this == CollectionLayout.COMPACT_GRID

/**
 * Lays a library tab out as rows, cards or a grid with the matching fast scrollbar. [itemContent] gets the
 * item's position so cards can round only the ends of the run.
 */
@Composable
internal fun <T> LibraryCollection(
    layout: CollectionLayout,
    items: List<T>,
    itemKey: (T) -> Any,
    labelForItem: (item: T, index: Int, totalCount: Int) -> String,
    sortKey: Any,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    fadeInset: Dp = contentPadding.calculateTopPadding(),
    testTag: String? = null,
    contentType: (T) -> Any? = { null },
    /** For lists the user moves single entries in; a new order of everything only fades and slides what is on screen. */
    animateMoves: Boolean = false,
    itemContent: @Composable (item: T, index: Int) -> Unit,
) {
    val motion = InamiMotion.current
    val tagged = if (testTag != null) Modifier.fillMaxSize().testTag(testTag) else Modifier.fillMaxSize()
    if (layout.isGrid) {
        val gridState = rememberLazyGridState()
        ScrollToTopOnSortChange(sortKey, items, gridState)
        val gridPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
        )
        InamiFastGridScrollbar(
            gridState = gridState,
            items = items,
            labelForItem = labelForItem,
            contentPadding = gridPadding,
            modifier = modifier.then(tagged),
        ) {
            LazyVerticalGrid(
                columns = if (layout == CollectionLayout.GRID) CoverGridCells else CompactGridCells,
                state = gridState,
                modifier = Modifier.fillMaxSize().scrollTopFade(gridState, fadeInset),
                contentPadding = gridPadding,
            ) {
                itemsIndexed(items, key = { _, item -> itemKey(item) }, contentType = { _, item -> contentType(item) }) { index, item ->
                    val moves = if (animateMoves) Modifier.animateItem(motion.effects(), motion.spatial(), motion.effects()) else Modifier
                    Box(moves.padding(4.dp)) { itemContent(item, index) }
                }
            }
        }
    } else {
        val listState = rememberLazyListState()
        ScrollToTopOnSortChange(sortKey, items, listState)
        val cards = layout == CollectionLayout.CARDS
        val listPadding = if (cards) {
            PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 12.dp,
            )
        } else {
            contentPadding
        }
        InamiFastScrollbar(
            listState = listState,
            items = items,
            labelForItem = labelForItem,
            contentPadding = listPadding,
            modifier = modifier.then(tagged),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().scrollTopFade(listState, fadeInset),
                contentPadding = listPadding,
                verticalArrangement = if (cards) Arrangement.spacedBy(SegmentedListDefaults.Gap) else Arrangement.Top,
            ) {
                itemsIndexed(items, key = { _, item -> itemKey(item) }, contentType = { _, item -> contentType(item) }) { index, item ->
                    if (animateMoves) {
                        Box(Modifier.animateItem(motion.effects(), motion.spatial(), motion.effects())) { itemContent(item, index) }
                    } else {
                        itemContent(item, index)
                    }
                }
            }
        }
    }
}

/**
 * A large row in a connected run: the run's ends take the big outer corner and pressing opens the inner ones,
 * read in the layer so presses never recompose the content.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CollectionCard(
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val inner by animateDpAsState(
        if (pressed) SegmentedListDefaults.PressedInnerCorner else SegmentedListDefaults.InnerCorner,
        InamiMotion.current.fastSpatial(),
        label = "collectionCardCorner",
    )
    val outerCorner = SegmentedListDefaults.OuterCorner
    val first = index == 0
    val last = index == count - 1
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .graphicsLayer {
                val between = inner.coerceAtLeast(0.dp)
                val top = if (first) outerCorner else between
                val bottom = if (last) outerCorner else between
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
                clip = true
            }
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    haptic.microDialPrecision()
                    onClick()
                },
                onLongClick = {
                    haptic.screenTransition()
                    onLongClick()
                },
            )
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun CollectionCardText(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CaptionedCoverTile(
    artwork: Any?,
    title: String,
    subtitle: String?,
    circle: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    artShape: Shape? = null,
    fallbackIcon: @Composable () -> Unit = { DefaultArtworkFallback() },
) {
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape: Shape = artShape ?: if (circle) CircleShape else InamiArtworkShapes.tile
    Column(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interactionSource)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.microDialPrecision()
                    onClick()
                },
                onLongClick = {
                    haptic.screenTransition()
                    onLongClick()
                },
            ),
        horizontalAlignment = if (circle) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        ArtworkImage(
            model = artwork,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            shape = shape,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            crossfade = false,
            fallbackIcon = fallbackIcon,
        )
        Text(
            text = title,
            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (circle) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (circle) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

/** Square cover with the title on a dark fade along its bottom edge, the album grid's look. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OverlayCoverTile(
    artwork: Any?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: ImageVector? = null,
    badgeDescription: String? = null,
    fallbackIcon: @Composable () -> Unit = { DefaultArtworkFallback() },
) {
    val haptic = LocalHapticController.current
    val shape = InamiArtworkShapes.tile
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pressScale(interactionSource)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    haptic.microDialPrecision()
                    onClick()
                },
                onLongClick = {
                    haptic.screenTransition()
                    onLongClick()
                },
            ),
    ) {
        ArtworkImage(
            model = artwork,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            shape = shape,
            modifier = Modifier.fillMaxSize(),
            crossfade = false,
            fallbackIcon = fallbackIcon,
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, badgeShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    badge,
                    contentDescription = badgeDescription,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CardArtwork(artwork: Any?, circle: Boolean, fallbackIcon: @Composable () -> Unit = { DefaultArtworkFallback() }) {
    ArtworkImage(
        model = artwork,
        contentDescription = null,
        shape = if (circle) CircleShape else InamiArtworkShapes.thumbnail,
        modifier = Modifier.size(64.dp),
        crossfade = false,
        fallbackIcon = fallbackIcon,
    )
}
