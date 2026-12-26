package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.ScrollItemHaptics
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.feature.library.insight.InsightFormat
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.Song
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal val HighlightSections = setOf(
    HomeSection.YOUR_WEEK,
    HomeSection.LINE_FOR_TODAY,
    HomeSection.FORGOTTEN_FAVOURITES,
    HomeSection.ALMOST_THERE,
    HomeSection.MATCH_MY_PACE,
    HomeSection.STILL_UNHEARD,
)

/** The sections built from this phone's own history. A section without content isn't put on Home at all. */
@Composable
internal fun HighlightSection(section: HomeSection, state: HomeHighlightsState, actions: HomeHighlightActions) {
    when (section) {
        HomeSection.YOUR_WEEK -> state.week.content { week ->
            HomeSection(title = "Your week") {
                WeekSection(week, state.starting == section, actions.onReplayDay)
            }
        }
        HomeSection.LINE_FOR_TODAY -> state.line.content { line -> LineForTodayCard(line, { actions.onPlayLine(line) }) }
        HomeSection.FORGOTTEN_FAVOURITES -> state.forgotten.content { songs ->
            HomeSection(
                title = "Forgotten favourites",
                subtitle = "You used to play these a lot",
                trailing = { RedrawButton(state.redrawing, actions.onRedrawForgotten) },
            ) { ForgottenSection(songs, actions.onPlayForgotten) }
        }
        HomeSection.ALMOST_THERE -> state.milestones.content { items ->
            HomeSection(title = "Almost there") { AlmostThereSection(items, actions.onPlayMilestone) }
        }
        HomeSection.MATCH_MY_PACE -> state.pace.content { library ->
            HomeSection(title = "Match my pace") {
                PaceSection(library, state.paceBpm, state.starting == section, actions.onPaceChange, actions.onPlayPace)
            }
        }
        HomeSection.STILL_UNHEARD -> state.unheard.content { unheard ->
            HomeSection(
                title = "Still unheard",
                trailing = { PlayAllButton(state.starting == section) { actions.onPlayUnheard(null) } },
            ) { UnheardSection(unheard, actions.onPlayUnheard) }
        }
        else -> Unit
    }
}

@Composable
private inline fun <T> UiState<T>.content(show: @Composable (T) -> Unit) {
    if (this is UiState.Content) show(data)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayAllButton(busy: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    FilledTonalButton(
        onClick = {
            if (!busy) {
                haptic.successPulse()
                onClick()
            }
        },
        shapes = ButtonDefaults.shapes(),
    ) {
        Crossfade(busy, animationSpec = InamiMotion.current.fastEffects(), label = "playAllBusy") { loading ->
            Box(contentAlignment = Alignment.Center) {
                // Keeps the width of its label while it is busy.
                Text("Play all", modifier = Modifier.alpha(if (loading) 0f else 1f))
                if (loading) LoadingIndicator(Modifier.size(24.dp))
            }
        }
    }
}

/** Play for a whole section. While its songs are gathered it shows that instead of taking another tap. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomePlayButton(
    label: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    busy: Boolean = false,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticController.current
    InamiTooltip(label) {
        FilledIconButton(
            onClick = {
                if (!busy) {
                    haptic.successPulse()
                    onClick()
                }
            },
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(shape = cardShapes.large, pressedShape = cardShapes.small),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = content),
            modifier = modifier.size(size),
        ) {
            Crossfade(busy, animationSpec = InamiMotion.current.fastEffects(), label = "homePlayBusy") { loading ->
                if (loading) {
                    LoadingIndicator(Modifier.size(size * 0.5f), color = content)
                } else {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = label, modifier = Modifier.size(size * 0.5f))
                }
            }
        }
    }
}

/** Covers that shrink towards the edge. The one in front says how much it was loved and when that ended. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ForgottenSection(songs: List<ForgottenSong>, onPlay: (Long) -> Unit) {
    // A new draw starts at its first song again.
    key(songs.first().song.id) {
        val itemCount by rememberUpdatedState(songs.size)
        val state = rememberCarouselState { itemCount }
        ScrollItemHaptics(state)
        val shape = cardShapes.extraLargeIncreased
        Column(Modifier.padding(horizontal = HomeEdgePadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 600.dp
                HorizontalMultiBrowseCarousel(
                    state = state,
                    preferredItemWidth = if (wide) 220.dp else maxWidth * 0.52f,
                    itemSpacing = 8.dp,
                    modifier = Modifier.fillMaxWidth().height(if (wide) 200.dp else 188.dp),
                ) { index ->
                    val song = songs.getOrNull(index)?.song ?: return@HorizontalMultiBrowseCarousel
                    ArtworkImage(
                        song.artworkUri,
                        null,
                        Modifier
                            .fillMaxSize()
                            .maskClip(shape)
                            .semantics { contentDescription = "${song.title} by ${song.artist}" }
                            .homeSongClickable(song, onClick = { onPlay(song.id) }),
                        RectangleShape,
                    )
                }
            }
            val front = songs[state.currentItem.coerceIn(songs.indices)]
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedContent(
                    front,
                    transitionSpec = InamiMotion.current.crossfade(),
                    modifier = Modifier.weight(1f),
                    contentKey = { it.song.id },
                    label = "forgottenFront",
                ) { shown ->
                    Column(Modifier.fillMaxWidth()) {
                        Text(shown.song.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${shown.song.artist} · ${forgottenLine(shown.plays, shown.lastPlayed, LocalDate.now())}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HomePlayButton(
                    label = "Play forgotten favourites",
                    container = MaterialTheme.colorScheme.tertiary,
                    content = MaterialTheme.colorScheme.onTertiary,
                    onClick = { onPlay(front.song.id) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RedrawButton(busy: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    InamiTooltip("Pick other songs") {
        IconButton(
            onClick = {
                if (!busy) {
                    haptic.quickClick()
                    onClick()
                }
            },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Crossfade(busy, animationSpec = InamiMotion.current.fastEffects(), label = "redrawBusy") { loading ->
                if (loading) LoadingIndicator(Modifier.size(24.dp)) else Icon(Icons.Rounded.Refresh, contentDescription = "Pick other songs")
            }
        }
    }
}

internal fun forgottenLine(plays: Int, last: LocalDate, today: LocalDate): String {
    val month = last.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val time = if (last.isAfter(today.minusMonths(11))) month else last.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    return "${InsightFormat.count(plays)} plays, last one in $time"
}

/** How many songs still wait for their first play, and the newest of them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UnheardSection(unheard: UnheardUi, onPlay: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = HomeEdgePadding).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            Modifier.width(112.dp).fillMaxHeight(),
            shape = cardShapes.extraExtraLarge,
            color = colors.primary,
            contentColor = colors.onPrimary,
        ) {
            Column(
                Modifier.padding(horizontal = 14.dp).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val figure = MaterialTheme.typography.displayMediumEmphasized.tabularFigures()
                Text(
                    InsightFormat.count(unheard.count),
                    style = figure,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = figure.fontSize),
                )
                Text(if (unheard.count == 1) "song to go" else "songs to go", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            unheard.newest.forEachIndexed { index, song ->
                SongRow(song, song.artist, index == 0, index == unheard.newest.lastIndex) { onPlay(song.id) }
            }
        }
    }
}

@Composable
private fun SongRow(song: Song, supporting: String, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val shape = groupRowShape(first, last)
    Surface(
        Modifier.fillMaxWidth().clip(shape).homeSongClickable(song, onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(song.artworkUri, null, Modifier.size(48.dp), InamiArtworkShapes.compact)
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The song closest to a round number of plays, with the next ones below it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AlmostThereSection(items: List<MilestoneUi>, onPlay: (Song) -> Unit) {
    val lead = items.first()
    val interaction = remember { MutableInteractionSource() }
    Column(Modifier.padding(horizontal = HomeEdgePadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressScale(interaction, pressedScale = 0.98f)
                .semantics(mergeDescendants = true) {}
                .homeSongClickable(lead.song, onClick = { onPlay(lead.song) }, interactionSource = interaction),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(lead.song.artworkUri, null, Modifier.size(148.dp), MaterialShapes.Cookie9Sided.toShape())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    InsightFormat.count(lead.plays),
                    style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text("plays of ${lead.song.title}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Surface(
                    Modifier.padding(top = 8.dp),
                    shape = cardShapes.extraLarge,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        milestoneLine(lead),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
        val next = items.drop(1)
        if (next.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                next.forEachIndexed { index, item ->
                    SongRow(item.song, milestoneLine(item), index == 0, index == next.lastIndex) { onPlay(item.song) }
                }
            }
        }
    }
}

internal fun milestoneLine(item: MilestoneUi): String = "${item.remaining} more to ${InsightFormat.count(item.target)}"

/** One line out of a song that is on repeat these days, set like a quote. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LineForTodayCard(line: LineUi, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val arrange = LocalArrangeSection.current
    val play = if (line.startMs == null) "Play ${line.song.title}" else "Play from this line"
    Surface(
        modifier = modifier
            .padding(horizontal = HomeEdgePadding)
            .pressScale(interaction, pressedScale = 0.98f)
            .clip(cardShapes.extraLarge)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClickLabel = play,
                onLongClickLabel = ARRANGE_LABEL.takeIf { arrange != null },
                onLongClick = arrange,
            ) {
                haptic.quickClick()
                onPlay()
            },
        shape = cardShapes.extraLarge,
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("A line for today", style = MaterialTheme.typography.labelLargeEmphasized)
                Text(
                    line.text,
                    style = MaterialTheme.typography.headlineLargeEmphasized,
                    modifier = Modifier.widthIn(max = 640.dp),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ArtworkImage(line.song.artworkUri, null, Modifier.size(56.dp), InamiArtworkShapes.thumbnail)
                Column(Modifier.weight(1f)) {
                    Text(line.song.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(line.song.artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HomePlayButton(label = play, container = colors.tertiary, content = colors.onTertiary, onClick = onPlay)
            }
        }
    }
}
