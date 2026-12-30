package com.tanos.inami.feature.library.home.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.library.home.HomeEdgePadding
import com.tanos.inami.feature.library.home.icon

/** Uneven columns where every section is one block with its own height and shape. */
@Composable
internal fun ColumnsHome(frame: HomeStyleFrame, modifier: Modifier = Modifier) {
    val state = rememberLazyStaggeredGridState()
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxSize().padding(top = frame.contentPadding.calculateTopPadding()), contentAlignment = Alignment.TopCenter) {
        val columns = columnCount(maxWidth, fontScale).coerceAtMost(frame.blocks.size.coerceAtLeast(1))
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(columns),
            modifier = Modifier.widthIn(max = MaxColumnWidth * columns).fillMaxSize().scrollTopFade(state),
            state = state,
            contentPadding = PaddingValues(
                start = HomeEdgePadding,
                top = 8.dp,
                end = HomeEdgePadding,
                bottom = frame.contentPadding.calculateBottomPadding() + 32.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(BlockGap),
            verticalItemSpacing = BlockGap,
        ) {
            extras(frame.before)
            items(frame.blocks.size, key = { frame.blocks[it].key }) { index ->
                val block = frame.blocks[index]
                frame.scope.Arranged(block, Modifier.columnItem(this)) { ColumnBlock(frame, block, frame.tones[index], index) }
            }
            extras(frame.after)
        }
    }
}

private fun LazyStaggeredGridScope.extras(items: List<HomeExtra>) = items.forEach { extra ->
    item(key = extra.key, span = StaggeredGridItemSpan.FullLine) {
        Box(Modifier.columnItem(this), contentAlignment = Alignment.Center) { extra.content() }
    }
}

@Composable
private fun Modifier.columnItem(scope: LazyStaggeredGridItemScope): Modifier {
    val motion = InamiMotion.current
    return with(scope) {
        animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects())
    }.fillMaxWidth()
}

/** Large text needs wider blocks, so it takes a column away. */
internal fun columnCount(width: Dp, fontScale: Float): Int = (width.value / (190f * fontScale.coerceAtLeast(1f)).coerceAtMost(300f)).toInt().coerceIn(1, 4)

private val MaxColumnWidth = 420.dp

@Composable
private fun ColumnBlock(frame: HomeStyleFrame, block: HomeBlock, kind: ToneKind, index: Int) {
    val tone = kind.tone()
    val open = { frame.scope.onOpen(block.part) }
    when {
        block.links.isNotEmpty() -> BlockLinks(block, columns = 2)
        block.quote != null -> BlockSurface(open, openLabel(block), cardShape(32.dp), tone) {
            BlockQuote(block, tone, Modifier.fillMaxWidth(), large = false)
        }
        block.words.isNotEmpty() -> WordsBlock(block, tone, open)
        block.bars.isNotEmpty() -> BlockSurface(open, openLabel(block), cardShape(32.dp), tone) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text(block.title, style = MaterialTheme.typography.titleMediumEmphasized)
                block.figure?.let { BlockFigure(it) }
                BlockWeekBars(block, tone, Modifier.fillMaxWidth().padding(top = 16.dp).height(96.dp))
            }
        }
        block.figure != null -> FigureBlock(block, tone, open)
        block.covers.isEmpty() -> BlockSurface(open, openLabel(block), cardShape(32.dp), tone) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.size(72.dp).background(tone.accent, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                    Icon(block.icon, null, Modifier.size(32.dp), tint = tone.onAccent)
                }
                BlockCaption(block)
            }
        }
        block.covers.first().round -> PersonBlock(block, tone, open)
        // Two layouts for covers take turns, so neighbours never look alike.
        block.covers.size >= 4 && index % 2 == 1 -> QuadBlock(block, tone, open)
        else -> ArchBlock(block, tone, open)
    }
}

@Composable
private fun BlockCaption(block: HomeBlock, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(block.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (block.line != null) Text(block.line, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Half of the outer width is the arch; the cover inside follows it at the distance of the padding. */
@Composable
private fun ArchBlock(block: HomeBlock, tone: BlockTone, onOpen: () -> Unit) {
    val arch = CornerSize(50)
    BoxWithConstraints {
        val outer = CornerSize(maxWidth / 2)
        val base = CornerSize(cardCorner(32.dp))
        BlockSurface(onOpen, openLabel(block), RoundedCornerShape(outer, outer, base, base), tone) {
            Column(Modifier.fillMaxWidth()) {
                val inner = CornerSize(cardCorner(24.dp))
                CoverTile(
                    block.covers.first(),
                    RoundedCornerShape(arch, arch, inner, inner),
                    Modifier.padding(BlockGap).fillMaxWidth().aspectRatio(0.88f),
                    large = true,
                )
                Row(
                    Modifier.padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BlockCaption(block, Modifier.weight(1f))
                    if (block.play != null) BlockButton(block.play, tone.accent, tone.onAccent, Modifier.size(48.dp), corner = 20.dp)
                }
            }
        }
    }
}

@Composable
private fun QuadBlock(block: HomeBlock, tone: BlockTone, onOpen: () -> Unit) {
    BlockSurface(onOpen, openLabel(block), cardShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 8.dp, bottomStart = 32.dp), tone) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(block.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (block.play != null) BlockButton(block.play, tone.accent, tone.onAccent, Modifier.size(48.dp), corner = 20.dp)
            }
            BlockGrid(columns = 2, rows = 2) {
                block.covers.take(4).forEachIndexed { index, cover ->
                    CoverTile(cover, (if (index == 1 || index == 2) CoverForm.CIRCLE else CoverForm.SOFT).shape(16.dp), BlockCell(index % 2, index / 2))
                }
            }
        }
    }
}

/** The one in front as a large round picture, with the name across its lower edge. */
@Composable
private fun PersonBlock(block: HomeBlock, tone: BlockTone, onOpen: () -> Unit) {
    val lead = block.covers.first()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(BlockGap)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            CoverTile(lead, CircleShape, Modifier.padding(bottom = 12.dp).fillMaxWidth().aspectRatio(1f), large = true)
            Surface(shape = CircleShape, color = tone.accent, contentColor = tone.onAccent, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(
                    lead.title,
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp).clearAndSetSemantics {},
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        BlockSurface(onOpen, openLabel(block), cardShape(24.dp), tone, Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(block.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                CoverStack(block.covers.drop(1).take(3))
            }
        }
    }
}

@Composable
private fun CoverStack(covers: List<BlockCover>) {
    Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
        covers.forEach { cover -> CoverPicture(cover, CircleShape, Modifier.size(32.dp)) }
    }
}

@Composable
private fun FigureBlock(block: HomeBlock, tone: BlockTone, onOpen: () -> Unit) {
    BlockSurface(onOpen, openLabel(block), cardShape(32.dp), tone) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(block.title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            block.figure?.let { BlockFigure(it, style = MaterialTheme.typography.displayLargeEmphasized) }
            if (block.unit != null) Text(block.unit, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    if (block.covers.isNotEmpty()) {
                        CoverStack(block.covers.take(3))
                    } else if (block.line != null) {
                        Text(block.line, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (block.play != null) BlockButton(block.play, tone.accent, tone.onAccent, Modifier.size(48.dp), corner = 20.dp)
            }
        }
    }
}

@Composable
private fun WordsBlock(block: HomeBlock, tone: BlockTone, onOpen: () -> Unit) {
    val style = MaterialTheme.typography.headlineLargeEmphasized
    BlockSurface(onOpen, openLabel(block), cardShape(topStart = 32.dp, topEnd = 8.dp, bottomEnd = 32.dp, bottomStart = 32.dp), tone) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(block.title, style = MaterialTheme.typography.titleSmallEmphasized)
            Text(
                block.words.first().text,
                style = style,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = style.fontSize),
            )
            block.words.drop(1).take(3).forEach { word ->
                Text(word.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
