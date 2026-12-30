package com.tanos.inami.feature.library.home.styles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.home.icon

/** One giant button that picks for you, with the sections as connected blocks below it. */
@Composable
internal fun BigButtonHome(frame: HomeStyleFrame, modifier: Modifier = Modifier) {
    val columns = if (LocalDensity.current.fontScale >= LargeTextScale) 2 else 3
    val rows = remember(frame.blocks, columns) {
        packRows(frame.blocks.mapIndexed { index, block -> bigButtonSpan(block, index, columns) }, columns)
    }
    HeroList(frame, modifier, hero = { BigButtonHero(frame) }) {
        items(rows.size, key = { frame.blocks[rows[it].first().index].key }) { rowIndex ->
            Box(Modifier.homeItem(this)) { BlockRow(frame, rows[rowIndex], columns, rowIndex == 0, rowIndex == rows.lastIndex) }
        }
    }
}

internal const val LargeTextScale = 1.5f

private fun bigButtonSpan(block: HomeBlock, index: Int, columns: Int): Int = when {
    block.quote != null || block.links.isNotEmpty() -> columns
    block.bars.isNotEmpty() || block.words.isNotEmpty() -> 2
    block.covers.size >= 3 && index % 3 == 0 -> 2
    else -> 1
}

@Composable
private fun BigButtonHero(frame: HomeStyleFrame) {
    val colors = MaterialTheme.colorScheme
    val covers = frame.mix.take(2)
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BlockGrid(columns = 7, rows = 2, squareRows = 5) {
            when (covers.size) {
                0 -> GiantPlay(BlockCell(1, 0, 5, 2), frame::playMix)
                1 -> {
                    GiantPlay(BlockCell(0, 0, 5, 2), frame::playMix)
                    CoverTile(covers[0], CircleShape, BlockCell(5, 0, 2, 2))
                }
                else -> {
                    GiantPlay(BlockCell(0, 0, 5, 2), frame::playMix)
                    CoverTile(covers[0], CircleShape, BlockCell(5, 0, 2, 1))
                    CoverTile(covers[1], CoverForm.ARCH.shape(), BlockCell(5, 1, 2, 1))
                }
            }
        }
        Column(Modifier.padding(horizontal = 8.dp).semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.home_big_button_title), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                stringResource(R.string.home_big_button_line),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GiantPlay(modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val label = stringResource(R.string.home_big_button_title)
    MorphingShapeBadge(
        from = MaterialShapes.Cookie12Sided,
        to = MaterialShapes.Circle,
        morphed = pressed,
        color = colors.primary,
        rotation = if (pressed) 30f else 0f,
        modifier = modifier
            .clip(CircleShape)
            .clickable(interaction, indication = null, role = Role.Button) {
                haptic.successPulse()
                onClick()
            }
            .semantics { contentDescription = label },
    ) { Icon(Icons.Rounded.PlayArrow, null, Modifier.fillMaxSize(0.34f), tint = colors.onPrimary) }
}

/** One closed row. Corners on the outside of the whole group are round, the ones between blocks are tight. */
@Composable
private fun BlockRow(frame: HomeStyleFrame, row: List<IndexedValue<Int>>, columns: Int, first: Boolean, last: Boolean) {
    val outer = 32.dp
    val inner = 8.dp
    @Composable
    fun shape(start: Boolean, end: Boolean) = cardShape(
        topStart = if (first && start) outer else inner,
        topEnd = if (first && end) outer else inner,
        bottomEnd = if (last && end) outer else inner,
        bottomStart = if (last && start) outer else inner,
    )
    val single = frame.blocks[row.first().index].takeIf { row.size == 1 && (it.quote != null || it.links.isNotEmpty()) }
    if (single != null) {
        val tone = frame.tones[row.first().index].tone()
        frame.scope.Arranged(single, Modifier.fillMaxWidth()) {
            if (single.links.isNotEmpty()) {
                BlockLinks(single)
            } else {
                BlockSurface({ frame.scope.onOpen(single.part) }, openLabel(single), shape(start = true, end = true), tone) {
                    BlockQuote(single, tone, Modifier.fillMaxWidth())
                }
            }
        }
        return
    }
    BlockGrid(columns = columns, rows = 1, minHeight = fontScaledHeight(140.dp, 64.sp)) {
        var column = 0
        row.forEachIndexed { place, (index, span) ->
            val block = frame.blocks[index]
            val tone = frame.tones[index].tone()
            val shape = shape(start = place == 0, end = place == row.lastIndex)
            frame.scope.Arranged(block, BlockCell(column, 0, span)) {
                BlockSurface({ frame.scope.onOpen(block.part) }, openLabel(block), shape, tone) {
                    if (span == 1) SmallBlock(block) else WideBlock(block, tone, covers = span - 1)
                }
            }
            column += span
        }
    }
}

@Composable
private fun SmallBlock(block: HomeBlock) {
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            if (block.figure != null) {
                BlockFigure(block.figure, Modifier.weight(1f), MaterialTheme.typography.headlineLargeEmphasized)
            } else {
                Icon(block.icon, null, Modifier.size(28.dp))
                Spacer(Modifier.weight(1f))
                block.covers.firstOrNull()?.let { CoverPicture(it, coverForm(it, 0).shape(12.dp), Modifier.size(40.dp)) }
            }
        }
        Text(block.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WideBlock(block: HomeBlock, tone: BlockTone, covers: Int) {
    if (block.bars.isNotEmpty()) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(block.title, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                block.figure?.let { BlockFigure(it, Modifier.alignByBaseline(), MaterialTheme.typography.headlineSmallEmphasized) }
            }
            BlockWeekBars(block, tone, Modifier.weight(1f).fillMaxWidth())
        }
        return
    }
    Row(Modifier.fillMaxSize()) {
        BlockInfo(block, tone, Modifier.weight(1f).fillMaxHeight(), playSize = 44.dp)
        block.covers.take(covers).forEachIndexed { index, cover ->
            CoverPicture(
                cover,
                (if (index == 0) CoverForm.ARCH else CoverForm.SOFT).takeUnless { cover.round }.let { it ?: CoverForm.CIRCLE }.shape(20.dp),
                Modifier.weight(0.7f).fillMaxHeight().padding(top = 12.dp, end = 12.dp, bottom = 12.dp),
            )
        }
    }
}

/** The four shortcuts as chunky buttons; two in a row once their names need the room. */
@Composable
internal fun BlockLinks(block: HomeBlock, modifier: Modifier = Modifier, columns: Int = if (LocalDensity.current.fontScale >= 1.3f) 2 else 4) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BlockGap)) {
        block.links.chunked(columns).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(BlockGap)) {
                row.forEachIndexed { index, link ->
                    val place = rowIndex * columns + index + if (columns == 2) rowIndex else 0
                    val tone = linkTone(rowIndex * columns + index)
                    BlockButton(
                        link, tone.container, tone.content,
                        Modifier.weight(1f).height(fontScaledHeight(100.dp, 32.sp)),
                        corner = linkCorner(place),
                        caption = link.label,
                    )
                }
            }
        }
    }
}
