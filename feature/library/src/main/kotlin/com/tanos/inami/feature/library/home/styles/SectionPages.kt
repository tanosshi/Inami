package com.tanos.inami.feature.library.home.styles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.home.ARRANGE_LABEL
import com.tanos.inami.feature.library.home.HomeEdgePadding
import com.tanos.inami.feature.library.home.HomeSongMenu
import com.tanos.inami.feature.library.home.LocalArrangeSection
import com.tanos.inami.feature.library.home.LocalHomeSongMenu
import com.tanos.inami.feature.library.home.PaceSection
import com.tanos.inami.feature.library.home.SONG_MENU_LABEL
import com.tanos.inami.feature.library.home.WeekSection
import com.tanos.inami.feature.library.home.icon
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.HomeSection

/** The open section: the picked one, or the first while the picked one has nothing to show. */
@Composable
private fun rememberOpenSection(blocks: List<HomeBlock>): Pair<HomeBlock?, (HomeBlock) -> Unit> {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    return (blocks.firstOrNull { it.key == picked } ?: blocks.firstOrNull()) to { picked = it.key }
}

/** One section at a time, with its name as the switch. */
@Composable
internal fun TitleHome(frame: HomeStyleFrame, modifier: Modifier = Modifier) {
    val (open, pick) = rememberOpenSection(frame.blocks)
    if (open == null) {
        HeroList(frame, modifier, hero = { MixPage(frame) }) {}
        return
    }
    SectionPager(open.key, modifier.fillMaxSize()) { key ->
        val block = frame.blocks.firstOrNull { it.key == key } ?: open
        HeroList(frame, hero = { TitleHero(frame, block, pick) }) {
            sectionPage(frame, block)
        }
    }
}

@Composable
private fun SectionPager(key: String, modifier: Modifier, page: @Composable (String) -> Unit) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = key,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 16 }) togetherWith fadeOut(motion.fastEffects())
        },
        label = "homeSectionPage",
    ) { page(it) }
}

/** Pages that are nothing but covers put them in the hero; the others bring their own layout. */
private val HomeBlock.isCoverPage: Boolean
    get() = covers.isNotEmpty() && bars.isEmpty() && quote == null && figure == null

/** The week, a lyric and the pace show their own totals and play button, so the head of the page only names them. */
private val HomeBlock.speaksForItself: Boolean
    get() = bars.isNotEmpty() || quote != null || part.section == HomeSection.MATCH_MY_PACE

@Composable
private fun PageTitle(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.displayMediumEmphasized
    Text(
        text,
        modifier,
        style = style.copy(lineHeight = 1.08.em),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = style.fontSize),
    )
}

@Composable
private fun CoverMosaic(covers: List<BlockCover>, mirrored: Boolean, lead: Boolean) {
    val cells = mosaicCells(covers.size, mirrored, lead)
    BlockGrid(columns = 3, rows = cells.maxOf { it.row + it.rows }) {
        covers.forEachIndexed { index, cover ->
            val cell = cells[index]
            val large = cell.columns > 1
            val form = if (large && index == 0) (if (cover.round) CoverForm.CIRCLE else CoverForm.LEAF) else coverForm(cover, index + 1)
            // People, playlists and releases are looked for by name.
            CoverTile(cover, form.shape(), cell, large = large, named = cover.song == null)
        }
    }
}

/** What the section can do besides playing: its own page, and things like drawing other songs. */
@Composable
private fun PageActions(block: HomeBlock) {
    val actions = listOfNotNull(block.seeAll, block.extra)
    if (actions.isEmpty()) return
    val haptic = LocalHapticController.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { action ->
            FilledTonalButton(
                onClick = {
                    if (!action.busy) {
                        haptic.quickClick()
                        action.onClick()
                    }
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Crossfade(action.busy, animationSpec = InamiMotion.current.fastEffects(), label = "pageActionBusy") { busy ->
                    if (busy) LoadingIndicator(Modifier.size(ButtonDefaults.IconSize)) else Icon(action.icon, null, Modifier.size(ButtonDefaults.IconSize))
                }
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(action.label)
            }
        }
    }
}

@Composable
private fun TitleHero(frame: HomeStyleFrame, block: HomeBlock, onPick: (HomeBlock) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        frame.scope.Arranged(block) {
            Column(Modifier.fillMaxWidth()) {
                TitleSwitch(frame.blocks, block, onPick)
                if (block.line != null && !block.speaksForItself) {
                    Text(
                        block.line,
                        Modifier.padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (block.isCoverPage) {
            val lead = block.covers.first()
            val leadShape = if (lead.round) CircleShape else CoverForm.LEAF.shape()
            if (block.play == null) {
                CoverMosaic(block.covers.take(3), mirrored = false, lead = true)
            } else {
                // Five rows over the height of two covers: three for play, two for shuffle.
                BlockGrid(columns = 3, rows = 5, squareRows = 2) {
                    CoverTile(lead, leadShape, BlockCell(0, 0, 2, 5), large = true)
                    val shuffle = block.shuffle
                    BlockButton(block.play, colors.primary, colors.onPrimary, BlockCell(2, 0, 1, if (shuffle == null) 5 else 3), corner = 40.dp, iconSize = 40.dp)
                    if (shuffle != null) {
                        val label = stringResource(R.string.home_block_shuffle, block.title)
                        BlockButton(BlockAction(label, Icons.Rounded.Shuffle, onClick = shuffle), colors.secondaryContainer, colors.onSecondaryContainer, BlockCell(2, 3, 1, 2), corner = 28.dp)
                    }
                }
            }
        }
        PageActions(block)
        if (block.links.isNotEmpty()) BlockLinks(block, columns = 2)
    }
}

@Composable
private fun TitleSwitch(blocks: List<HomeBlock>, open: HomeBlock, onPick: (HomeBlock) -> Unit) {
    val haptic = LocalHapticController.current
    val arrange = LocalArrangeSection.current
    val several = blocks.size > 1
    var expanded by remember { mutableStateOf(false) }
    val turn = animateFloatAsState(if (expanded) 180f else 0f, InamiMotion.current.spatial(), label = "titleSwitch")
    val switchLabel = stringResource(R.string.home_title_switch)
    Box {
        Row(
            Modifier
                .clip(cardShape(20.dp))
                .combinedClickable(
                    enabled = several || arrange != null,
                    role = Role.DropdownList,
                    onClickLabel = switchLabel.takeIf { several },
                    onLongClickLabel = ARRANGE_LABEL.takeIf { arrange != null },
                    onLongClick = arrange,
                ) {
                    if (several) {
                        haptic.sectionOpen()
                        expanded = true
                    }
                }
                .semantics { heading() }
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PageTitle(open.title, Modifier.weight(1f, fill = false))
            if (several) Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(36.dp).graphicsLayer { rotationZ = turn.value })
        }
        InamiDropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            blocks.forEach { block ->
                InamiDropdownMenuItem(
                    text = block.title,
                    selected = block.key == open.key,
                    onClick = {
                        haptic.pillTabSwitch()
                        expanded = false
                        onPick(block)
                    },
                    leadingIcon = { Icon(block.icon, null) },
                )
            }
        }
    }
}

/** What follows under the hero of an open section, whatever the section is made of. */
private fun LazyListScope.sectionPage(frame: HomeStyleFrame, block: HomeBlock) {
    val data = frame.data
    when {
        block.words.isNotEmpty() -> itemsIndexed(block.words, key = { _, word -> "page-${word.key}" }) { index, word ->
            WordRow(word, index, block.words.size, Modifier.homeItem(this))
        }
        block.quote != null -> item(key = "page-quote") {
            val tone = ToneKind.TERTIARY.tone()
            Surface(
                Modifier.homeItem(this),
                shape = cardShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 8.dp, bottomStart = 32.dp),
                color = tone.container,
                contentColor = tone.content,
            ) { BlockQuote(block, tone) }
        }
        block.bars.isNotEmpty() -> item(key = "page-week") {
            val week = (data.highlights?.week as? UiState.Content)?.data
            val act = data.highlightActions
            if (week != null && act != null) {
                EdgeToEdge(Modifier.homeItem(this)) { WeekSection(week, data.highlights.starting == block.part.section, act.onReplayDay) }
            }
        }
        block.part.section == HomeSection.MATCH_MY_PACE -> item(key = "page-pace") {
            val library = (data.highlights?.pace as? UiState.Content)?.data
            val act = data.highlightActions
            if (library != null && act != null) {
                EdgeToEdge(Modifier.homeItem(this)) {
                    PaceSection(library, data.highlights.paceBpm, data.highlights.starting == block.part.section, act.onPaceChange, act.onPlayPace)
                }
            }
        }
        block.part.section == HomeSection.RELAXING_SOUNDS -> item(key = "page-sounds") {
            EdgeToEdge(Modifier.homeItem(this)) { data.relaxingSounds(PaddingValues(horizontal = HomeEdgePadding)) }
        }
        block.figure != null -> item(key = "page-figure") {
            val tone = ToneKind.PRIMARY.tone()
            Surface(Modifier.homeItem(this), shape = cardShape(32.dp), color = tone.container, contentColor = tone.content) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp).semantics(mergeDescendants = true) {}) {
                    BlockFigure(block.figure, style = MaterialTheme.typography.displayLargeEmphasized)
                    if (block.unit != null) Text(block.unit, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    if (block.words.isEmpty() && (block.covers.isEmpty() || block.quote != null)) {
        item(key = "page-mix") { MixPage(frame, Modifier.homeItem(this)) }
        return
    }
    val covers = block.covers
    if (covers.isEmpty()) return
    item(key = "rows-gap") { Spacer(Modifier.height(4.dp)) }
    item(key = "rows") {
        Column(Modifier.homeItem(this), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            covers.forEachIndexed { index, cover -> CoverRow(cover, index == 0, index == covers.lastIndex) }
        }
    }
}

/** Songs to start with, on pages that would otherwise be a few controls above nothing. */
@Composable
private fun MixPage(frame: HomeStyleFrame, modifier: Modifier = Modifier) {
    if (frame.mix.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Column(modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val label = stringResource(R.string.home_big_button_title)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                Text(label, style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(stringResource(R.string.home_big_button_line), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            BlockButton(BlockAction(label, Icons.Rounded.PlayArrow) { frame.playMix() }, colors.primary, colors.onPrimary, Modifier.size(64.dp), corner = 24.dp)
        }
        CoverMosaic(frame.mix.take(MosaicSize), mirrored = true, lead = false)
    }
}

/** Sections of the standard style keep the page edge themselves, so they get back the edge this list took. */
@Composable
internal fun EdgeToEdge(modifier: Modifier = Modifier, edge: Dp = HomeEdgePadding, content: @Composable () -> Unit) {
    Box(
        modifier.layout { measurable, constraints ->
            val extra = edge.roundToPx()
            val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + extra * 2))
            layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-extra, 0) }
        },
    ) { content() }
}

@Composable
private fun WordRow(word: BlockWord, index: Int, count: Int, modifier: Modifier) {
    val tone = (if (index == 0) ToneKind.SOLID else if (index < 3) ToneKind.PRIMARY else ToneKind.QUIET).tone()
    val style = if (index == 0) MaterialTheme.typography.displaySmallEmphasized else MaterialTheme.typography.headlineSmallEmphasized
    BlockSurface(
        word.onClick, word.text,
        cardShape(topStart = if (index == 0) 32.dp else 8.dp, topEnd = if (index == 0) 32.dp else 8.dp, bottomEnd = if (index == count - 1) 32.dp else 8.dp, bottomStart = if (index == count - 1) 32.dp else 8.dp),
        tone, modifier,
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = if (index == 0) 20.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(word.text, Modifier.weight(1f).alignByBaseline(), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(word.line, Modifier.alignByBaseline(), style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
}

@Composable
internal fun CoverRow(cover: BlockCover, first: Boolean, last: Boolean) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val inner by animateDpAsState(groupInnerCorner(pressed), InamiMotion.current.fastSpatial(), label = "coverRowCorner")
    val shape = groupRowShape(first, last, inner = inner)
    val haptic = LocalHapticController.current
    val openMenu = LocalHomeSongMenu.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .coverClickable(cover, interaction, LocalIndication.current)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverPicture(cover, if (cover.round) CircleShape else InamiArtworkShapes.thumbnail, Modifier.size(56.dp))
        Column(Modifier.weight(1f)) {
            Text(cover.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (cover.subtitle.isNotEmpty()) {
                Text(cover.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (cover.song != null && openMenu != null) {
            IconButton(
                onClick = {
                    haptic.sectionOpen()
                    openMenu(HomeSongMenu(cover.song, cover.onClick))
                },
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Rounded.MoreVert, contentDescription = SONG_MENU_LABEL, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
