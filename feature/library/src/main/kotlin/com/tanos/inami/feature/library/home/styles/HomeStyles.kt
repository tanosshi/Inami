package com.tanos.inami.feature.library.home.styles

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.home.GrowthNoteFor
import com.tanos.inami.feature.library.home.HomeArrangeActions
import com.tanos.inami.feature.library.home.HomeArranger
import com.tanos.inami.feature.library.home.HomeDashboardActions
import com.tanos.inami.feature.library.home.HomeData
import com.tanos.inami.feature.library.home.HomeEdgePadding
import com.tanos.inami.feature.library.home.HomePart
import com.tanos.inami.feature.library.home.HomePartContent
import com.tanos.inami.feature.library.home.LastFmHomeActions
import com.tanos.inami.feature.library.home.LocalHomeSongMenu
import com.tanos.inami.feature.library.home.homeParts
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.HomeStyle
import kotlinx.coroutines.launch

/** Styles that draw the sections themselves. The others are the standard list under a top of their own. */
internal val HomeStyle.drawsSections: Boolean
    get() = this == HomeStyle.BIG_BUTTON || this == HomeStyle.TWO_COLUMNS || this == HomeStyle.TITLE

/** Home in the styles that draw the sections themselves. Only called once there is a library to show. */
@Composable
internal fun StyledHome(
    style: HomeStyle,
    data: HomeData,
    shown: List<HomeSection>,
    allHidden: Boolean,
    fresh: HomeSection?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    rangeChip: (@Composable () -> Unit)? = null,
    credit: (@Composable () -> Unit)? = null,
) {
    val resources = LocalResources.current
    val actions by rememberUpdatedState(data.actions)
    val builder = remember(data.state, data.lastFm, data.lastFmActions, data.memories, data.highlights, resources) {
        HomeBlockBuilder(data, resources) { actions }
    }
    val blocks = remember(builder, shown) { homeParts(shown, data.lastFm).mapNotNull(builder::build) }
    var open by remember { mutableStateOf<HomePart?>(null) }
    val arranger = remember { HomeArranger() }
    val scope = remember(shown, arranger, data.actions.arrange) { HomeStyleScope(shown, arranger, data.actions.arrange) { open = it } }
    val frame = HomeStyleFrame(
        top = remember(builder, data) { HomeTop(data, builder) },
        blocks = blocks,
        tones = remember(blocks) { blockTones(blocks) },
        scope = scope,
        contentPadding = contentPadding,
        before = buildList {
            rangeChip?.let { add(HomeExtra("home-range-override", it)) }
            val arrange = data.actions.arrange
            if (fresh != null && fresh in shown && arrange != null) {
                add(HomeExtra("home-growth") { GrowthNoteFor(fresh, arrange) })
            }
        },
        after = buildList {
            if (blocks.isEmpty()) add(HomeExtra("home-no-sections") { NoSections(allHidden, data.actions.arrange) })
            credit?.let { add(HomeExtra("home-audioscrobbler", it)) }
        },
    )
    when (style) {
        HomeStyle.BIG_BUTTON -> BigButtonHome(frame, modifier)
        HomeStyle.TWO_COLUMNS -> ColumnsHome(frame, modifier)
        HomeStyle.TITLE -> TitleHome(frame, modifier)
        HomeStyle.STANDARD, HomeStyle.SENTENCE, HomeStyle.CHART -> Unit
    }
    // Follows the section, so a sheet closes by itself when its section has nothing left to show.
    open?.takeIf { part -> blocks.any { it.part == part } }?.let { part -> SectionSheet(part, data) { open = null } }
}

/** An item all styles share, like the credit for Last.fm. */
@Immutable
internal class HomeExtra(val key: String, val content: @Composable () -> Unit)

/** What the top of a style is made of: the song Home leads with, and others to put around it. */
@Immutable
internal class HomeTop(val data: HomeData, builder: HomeBlockBuilder) {
    val lead: BlockCover? = data.state.leadSong?.let(builder::song)
    val mix: List<BlockCover> = data.state.mix.distinctBy { it.artworkUri ?: it.id }.take(MixCovers).map(builder::song)

    fun playMix() = data.actions.playAll(data.state.mix.shuffled())
}

@Composable
internal fun rememberHomeTop(data: HomeData): HomeTop {
    val resources = LocalResources.current
    val actions by rememberUpdatedState(data.actions)
    return remember(data.state, data.highlights, resources) { HomeTop(data, HomeBlockBuilder(data, resources) { actions }) }
}

/** What every style that draws the sections itself gets. */
@Immutable
internal class HomeStyleFrame(
    val top: HomeTop,
    val blocks: List<HomeBlock>,
    val tones: List<ToneKind>,
    val scope: HomeStyleScope,
    val contentPadding: PaddingValues,
    val before: List<HomeExtra>,
    val after: List<HomeExtra>,
) {
    val data get() = top.data
    val lead get() = top.lead
    val mix get() = top.mix

    fun playMix() = top.playMix()
}

private fun LazyListScope.extras(items: List<HomeExtra>) = items.forEach { extra ->
    item(key = extra.key) { Box(Modifier.homeItem(this), contentAlignment = Alignment.Center) { extra.content() } }
}

/** A list under its [hero]. On wide windows the hero stands beside the list instead of filling the screen. */
@Composable
internal fun HeroList(
    frame: HomeStyleFrame,
    modifier: Modifier = Modifier,
    spacing: Dp = BlockGap,
    hero: @Composable () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val bottom = frame.contentPadding.calculateBottomPadding() + 32.dp
    BoxWithConstraints(modifier.fillMaxSize().padding(top = frame.contentPadding.calculateTopPadding()), contentAlignment = Alignment.TopCenter) {
        if (maxWidth >= SideBySideWidth && frame.blocks.isNotEmpty()) {
            Row(
                Modifier.widthIn(max = MaxStyledWidth).fillMaxSize().padding(horizontal = HomeEdgePadding),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = bottom)) { hero() }
                LazyColumn(
                    Modifier.weight(1.1f).fillMaxHeight().scrollTopFade(listState),
                    state = listState,
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    extras(frame.before)
                    content()
                    extras(frame.after)
                }
            }
        } else {
            LazyColumn(
                Modifier.widthIn(max = MaxSingleWidth).fillMaxSize().scrollTopFade(listState),
                state = listState,
                contentPadding = PaddingValues(start = HomeEdgePadding, top = 8.dp, end = HomeEdgePadding, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                extras(frame.before)
                item(key = "home-hero") { Box(Modifier.homeItem(this)) { hero() } }
                content()
                extras(frame.after)
            }
        }
    }
}

@Composable
internal fun Modifier.homeItem(scope: LazyItemScope): Modifier {
    val motion = InamiMotion.current
    return with(scope) {
        animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects())
    }.fillMaxWidth()
}

/** Every section is switched off, or none of the chosen ones has anything to show yet. */
@Composable
internal fun NoSections(allHidden: Boolean, arrange: HomeArrangeActions?, modifier: Modifier = Modifier) {
    InamiEmptyState(
        message = stringResource(if (allHidden) R.string.home_all_hidden else R.string.home_none_ready),
        hint = stringResource(if (allHidden) R.string.home_all_hidden_hint else R.string.home_none_ready_hint),
        icon = if (allHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Dashboard,
        actionLabel = stringResource(R.string.home_choose_sections).takeIf { arrange != null },
        onAction = arrange?.onEditHome ?: {},
        modifier = modifier,
        compact = true,
    )
}

/** The section as the standard style shows it, with everything it can do. */
@Composable
private fun SectionSheet(part: HomePart, data: HomeData, onClosed: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutines = rememberCoroutineScope()
    val close: () -> Unit = { coroutines.launch { sheet.hide() }.invokeOnCompletion { onClosed() } }
    val closing = remember(data) { data.closing(close) }
    val openSong = LocalHomeSongMenu.current
    ModalBottomSheet(onDismissRequest = onClosed, sheetState = sheet) {
        CompositionLocalProvider(LocalHomeSongMenu provides openSong?.let { open -> { menu -> close(); open(menu) } }) {
            Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
                HomePartContent(part, closing)
            }
        }
    }
}

/** The same data, but whatever leads away from Home or starts music closes the sheet it was tapped in. */
private fun HomeData.closing(close: () -> Unit): HomeData {
    fun then(act: () -> Unit): () -> Unit = { close(); act() }
    fun <T> then(act: (T) -> Unit): (T) -> Unit = { close(); act(it) }
    val old = actions
    return HomeData(
        state = state,
        actions = HomeDashboardActions(
            onSongClick = then(old.onSongClick),
            onArtistClick = then(old.onArtistClick),
            onOpenRecentlyAdded = then(old.onOpenRecentlyAdded),
            onOpenRecentlyPlayed = then(old.onOpenRecentlyPlayed),
            onOpenMostPlayed = then(old.onOpenMostPlayed),
            onOpenFavourites = then(old.onOpenFavourites),
            onGenreClick = { id, name -> close(); old.onGenreClick(id, name) },
            onOpenGenres = then(old.onOpenGenres),
            onOpenPlaylist = then(old.onOpenPlaylist),
            onRefresh = old.onRefresh,
            onPlaySongs = { songs, id -> close(); old.onPlaySongs(songs, id) },
            onOpenOnThisDay = then(old.onOpenOnThisDay),
            onOpenRelease = then(old.onOpenRelease),
            onDismissReleases = then(old.onDismissReleases),
            onOpenArtistByName = then(old.onOpenArtistByName),
            onOpenAmbience = then(old.onOpenAmbience),
        ),
        lastFm = lastFm,
        lastFmActions = lastFmActions?.let { LastFmHomeActions({ title, artist, ms, cover -> close(); it.onPlay(title, artist, ms, cover) }, then(it.onOpenArtist), it.onRefresh) },
        memories = memories,
        highlights = highlights,
        highlightActions = highlightActions,
        relaxingSounds = relaxingSounds,
    )
}

/** Stands in for a style until its songs are known: a hero, then blocks. */
@Composable
internal fun StyledHomeSkeleton(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val pulse = if (!InamiMotion.current.decorative) null else rememberInfiniteTransition(label = "styledSkeleton").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 850), RepeatMode.Reverse),
        label = "styledSkeletonPulse",
    )
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    val label = stringResource(R.string.home_loading)
    Box(modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = MaxSingleWidth)
                .verticalScroll(rememberScrollState(), enabled = false)
                .padding(horizontal = HomeEdgePadding, vertical = 8.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                }
                .graphicsLayer { alpha = pulse?.value ?: 0.75f },
            verticalArrangement = Arrangement.spacedBy(BlockGap),
        ) {
            BlockGrid(columns = 4, rows = 3) {
                Box(BlockCell(0, 0, 3, 3).background(color, CoverForm.LEAF.shape()))
                Box(BlockCell(3, 0, 1, 1).background(color, CircleShape))
                Box(BlockCell(3, 1, 1, 2).background(color, CoverForm.SOFT.shape()))
            }
            BlockGrid(columns = 4, rows = 2) {
                Box(BlockCell(0, 0, 2, 2).background(color, CoverForm.SOFT.shape()))
                Box(BlockCell(2, 0, 1, 2).background(color, CoverForm.ARCH.shape()))
                Box(BlockCell(3, 0, 1, 1).background(color, CoverForm.SOFT.shape()))
                Box(BlockCell(3, 1, 1, 1).background(color, CircleShape))
            }
        }
    }
}

private const val MixCovers = 6
internal val SideBySideWidth = 720.dp
private val MaxStyledWidth = 1080.dp
internal val MaxSingleWidth = 600.dp
