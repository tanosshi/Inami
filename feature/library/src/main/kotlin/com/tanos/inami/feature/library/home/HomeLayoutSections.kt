package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HearingDisabled
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.PagerSwipeHaptics
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.delayedBy
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource

/** Whether a Home section has something to show with the data collected so far. */
@Immutable
data class HomeSectionAvailability(val ready: Boolean, val hint: String, val checking: Boolean = false)

private fun UiState<*>?.availability(hint: String) = HomeSectionAvailability(
    ready = this is UiState.Content,
    hint = (this as? UiState.Error)?.message ?: hint,
    checking = this is UiState.Loading,
)

fun homeSectionAvailability(
    section: HomeSection,
    state: HomeUiState,
    lastFm: LastFmHomeUiState?,
    memories: HomeMemoriesState? = null,
    highlights: HomeHighlightsState? = null,
): HomeSectionAvailability = when (section) {
    HomeSection.SHORTCUTS, HomeSection.RELAXING_SOUNDS -> HomeSectionAvailability(true, "Always available")
    HomeSection.NEW_RELEASES -> HomeSectionAvailability(
        state.newReleases.releases.isNotEmpty(),
        newReleaseHint(state.newReleases, state.newReleases.windowDays),
    )
    HomeSection.ON_THIS_DAY -> HomeSectionAvailability(
        memories?.onThisDay is UiState.Content,
        "What you play today comes back here on the same date next year.",
    )
    HomeSection.YOUR_WEEK -> highlights?.week.availability("Fills in with the first song you play.")
    HomeSection.LINE_FOR_TODAY -> highlights?.line.availability(
        "Finish a newer song at least five times within five days. It also needs lyrics.",
    )
    HomeSection.FORGOTTEN_FAVOURITES -> highlights?.forgotten.availability(
        "Shows up once you have stopped playing at least three songs you used to love.",
    )
    HomeSection.ALMOST_THERE -> highlights?.milestones.availability("Shows up when a song gets close to 25 plays or a bigger round number.")
    HomeSection.MATCH_MY_PACE -> highlights?.pace.availability(
        "Needs at least ten songs with a measured tempo. See Audio analysis in the Library settings.",
    )
    HomeSection.STILL_UNHEARD -> highlights?.unheard.availability("You have played every song in your library.")
    HomeSection.MADE_FOR_YOU -> HomeSectionAvailability(
        state.suggestions.isNotEmpty(),
        "Play a few songs and picks from what you love land here.",
    )
    HomeSection.SPEED_DIAL -> HomeSectionAvailability(
        state.speedDial.size >= MIN_SPEED_DIAL,
        "Fills up once you have played at least $MIN_SPEED_DIAL different songs.",
    )
    HomeSection.QUICK_PLAYLISTS -> HomeSectionAvailability(
        state.quickPlaylists.size >= MIN_QUICK_PLAYLISTS,
        "Create two or more playlists to pin them here.",
    )
    HomeSection.TOP_ARTISTS -> HomeSectionAvailability(
        state.topArtists.size >= MIN_TOP_ARTISTS,
        "Shows up once you have listened to at least $MIN_TOP_ARTISTS artists.",
    )
    HomeSection.YOUR_TASTE -> HomeSectionAvailability(
        state.genreTags.size >= MIN_TASTE_GENRES,
        "Shows up once you have listened to at least $MIN_TASTE_GENRES genres in the chosen time range.",
    )
    HomeSection.QUICK_PICKS -> HomeSectionAvailability(
        state.quickPicks.size >= MIN_QUICK_PICKS,
        "Songs you played recently show up here, ready to go again.",
    )
    HomeSection.RECENTLY_ADDED -> HomeSectionAvailability(
        state.recentSongs.isNotEmpty(),
        "Add music to your library to see the newest arrivals.",
    )
    HomeSection.LAST_FM -> when {
        lastFm == null || !lastFm.enabled -> HomeSectionAvailability(false, "Last.fm on Home is turned off in Last.fm settings.")
        !lastFm.connected -> HomeSectionAvailability(false, "Connect Last.fm and your charts show up here.")
        !lastFm.feed.hasSections && lastFm.needsPro ->
            HomeSectionAvailability(false, "Last.fm shares charts only with API keys that have Last.fm Pro.")
        !lastFm.feed.hasSections -> HomeSectionAvailability(false, "Fills up once Last.fm has a few of your plays.")
        else -> HomeSectionAvailability(true, "Your scrobbles, weekly charts and discoveries.")
    }
}

private val LastFmHomeFeed.hasSections: Boolean
    get() = weeklyTracks.isNotEmpty() || weeklyArtists.isNotEmpty() || discover.isNotEmpty() || lovedTracks.isNotEmpty()

internal val HomeSection.icon: ImageVector
    get() = when (this) {
        HomeSection.SHORTCUTS -> Icons.Rounded.TouchApp
        HomeSection.RELAXING_SOUNDS -> Icons.Rounded.Waves
        HomeSection.ON_THIS_DAY -> Icons.Rounded.Today
        HomeSection.SPEED_DIAL -> Icons.Rounded.Dashboard
        HomeSection.YOUR_WEEK -> Icons.Rounded.BarChart
        HomeSection.LINE_FOR_TODAY -> Icons.Rounded.FormatQuote
        HomeSection.FORGOTTEN_FAVOURITES -> Icons.Rounded.HeartBroken
        HomeSection.ALMOST_THERE -> Icons.Rounded.Flag
        HomeSection.MATCH_MY_PACE -> Icons.AutoMirrored.Rounded.DirectionsRun
        HomeSection.STILL_UNHEARD -> Icons.Rounded.HearingDisabled
        HomeSection.QUICK_PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
        HomeSection.MADE_FOR_YOU -> Icons.Rounded.AutoAwesome
        HomeSection.QUICK_PICKS -> Icons.Rounded.Bolt
        HomeSection.TOP_ARTISTS -> Icons.Rounded.Person
        HomeSection.YOUR_TASTE -> Icons.Rounded.Tag
        HomeSection.RECENTLY_ADDED -> Icons.Rounded.History
        HomeSection.LAST_FM -> Icons.Rounded.GraphicEq
        HomeSection.NEW_RELEASES -> Icons.Rounded.NewReleases
    }

/**
 * Speed dial: pages of nine shaped tiles, swiped sideways (ported from the YouTube Music preset). Each page uses
 * a different corner on its lead tile so the grid reads as one expressive surface rather than a spreadsheet.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun SpeedDialPager(
    songs: List<Song>,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    resolvingIds: Set<Long> = emptySet(),
) {
    val motion = InamiMotion.current
    val pages = remember(songs) { songs.chunked(SPEED_DIAL_PAGE) }
    val pagerState = rememberPagerState { pages.size }
    PagerSwipeHaptics(pagerState)
    val leadShapes = listOf(
        MaterialShapes.Cookie9Sided.toShape(),
        MaterialShapes.Clover4Leaf.toShape(),
        MaterialShapes.Sunny.toShape(),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A page fills a phone; wider windows show several capped pages side by side instead of giant tiles.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val pageWidth = (maxWidth - HomeEdgePadding * 2).coerceAtMost(SpeedDialMaxPageWidth)
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = HomeEdgePadding),
                pageSize = PageSize.Fixed(pageWidth),
                pageSpacing = 12.dp,
                modifier = Modifier.fillMaxWidth(),
            ) { pageIndex ->
                val page = pages[pageIndex]
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    page.chunked(3).forEachIndexed { rowIndex, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEachIndexed { columnIndex, song ->
                                val lead = rowIndex == 0 && columnIndex == 0
                                val shape = if (lead) {
                                    leadShapes[pageIndex % leadShapes.size]
                                } else {
                                    InamiArtworkShapes.tile
                                }
                                AnimatedContent(
                                    targetState = song,
                                    contentKey = Song::id,
                                    transitionSpec = { homeTileSwap(motion, rowIndex * 3 + columnIndex) },
                                    modifier = Modifier.weight(1f),
                                    label = "speedDialTile",
                                ) { shown ->
                                    SpeedDialTile(shown, shape, lead, onSongClick, Modifier, shown.id in resolvingIds)
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        if (pages.size > 1) PagerDots(count = pages.size, selected = pagerState.currentPage)
    }
}

private val SpeedDialMaxPageWidth = 420.dp

@Composable
private fun SpeedDialTile(song: Song, shape: Shape, lead: Boolean, onSongClick: (Long) -> Unit, modifier: Modifier, resolving: Boolean) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .pressScale(interaction)
            .clip(shape)
            .semantics(mergeDescendants = true) { contentDescription = "${song.title} by ${song.artist}" }
            .homeSongClickable(song, onClick = { onSongClick(song.id) }, interactionSource = interaction),
    ) {
        ArtworkImage(song.artworkUri, null, Modifier.fillMaxSize(), shape = androidx.compose.ui.graphics.RectangleShape)
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))),
        )
        Text(
            text = song.title,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // The lead shapes have no bottom corner to write in, so their name moves in from the edge.
            modifier = if (lead) {
                Modifier.align(Alignment.BottomCenter).padding(start = 26.dp, end = 26.dp, bottom = 18.dp)
            } else {
                Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp)
            },
        )
        OnlinePickOverlay(song = song, resolving = resolving)
    }
}

@Composable
internal fun BoxScope.OnlinePickOverlay(song: Song, resolving: Boolean) {
    if (song.source != SongSource.STREAM) return
    AnimatedVisibility(
        visible = resolving,
        enter = fadeIn(InamiMotion.current.effects()),
        exit = fadeOut(InamiMotion.current.effects()),
        modifier = Modifier.matchParentSize(),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            ContainedLoadingIndicator(modifier = Modifier.size(44.dp))
        }
    }
}

@Composable
internal fun PagerDots(count: Int, selected: Int) {
    val motion = InamiMotion.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        repeat(count) { index ->
            val active = index == selected
            val width by animateDpAsState(if (active) 22.dp else 8.dp, motion.spatial(), label = "speedDialDot")
            val color by animateColorAsState(
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                motion.effects(),
                label = "speedDialDotColor",
            )
            Box(Modifier.height(8.dp).width(width).background(color, CircleShape))
        }
    }
}

/** Quick picks: columns of four recently played songs, swiped sideways (ported from the YouTube Music preset). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QuickPicksRow(songs: List<Song>, onSongClick: (Long) -> Unit) {
    val columns = remember(songs) { songs.chunked(QUICK_PICK_COLUMN) }
    LazyRow(
        state = rememberHomeRowState(),
        contentPadding = PaddingValues(horizontal = HomeEdgePadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(columns, key = { column -> "quick-${column.first().id}" }) { column ->
            Surface(
                modifier = Modifier.width(300.dp),
                shape = cardShapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    column.forEach { song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .homeSongClickable(song, onClick = { onSongClick(song.id) })
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ArtworkImage(song.artworkUri, null, Modifier.size(48.dp), InamiArtworkShapes.thumbnail)
                            Column(Modifier.weight(1f)) {
                                Text(song.title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    song.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Quick playlists: a two-column grid of compact playlist tiles (ported from the Spotify preset). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QuickPlaylistGrid(playlists: List<Playlist>, onPlaylistClick: (Playlist) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    val containers = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface,
    )
    Column(modifier.padding(horizontal = HomeEdgePadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        playlists.chunked(2).forEachIndexed { rowIndex, row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { columnIndex, playlist ->
                    val (container, content) = containers[(rowIndex * 2 + columnIndex) % containers.size]
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 64.dp)
                            .pressScale(interaction, pressedScale = 0.96f)
                            .clip(cardShapes.largeIncreased)
                            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                                haptic.quickClick()
                                onPlaylistClick(playlist)
                            },
                        shape = cardShapes.largeIncreased,
                        color = container,
                        contentColor = content,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlaylistCover(playlist, Modifier.size(64.dp))
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlaylistCover(playlist: Playlist, modifier: Modifier) {
    val custom = playlist.customArtworkUri
    val artworks = playlist.artworkUris.filter(String::isNotBlank).take(4)
    when {
        custom != null -> ArtworkImage(custom, null, modifier, androidx.compose.ui.graphics.RectangleShape)
        artworks.size >= 4 -> Column(modifier) {
            artworks.chunked(2).forEach { pair ->
                Row(Modifier.weight(1f)) {
                    pair.forEach { uri ->
                        ArtworkImage(uri, null, Modifier.weight(1f).fillMaxSize(), androidx.compose.ui.graphics.RectangleShape)
                    }
                }
            }
        }
        artworks.isNotEmpty() -> ArtworkImage(artworks.first(), null, modifier, androidx.compose.ui.graphics.RectangleShape)
        else -> Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val SPEED_DIAL_PAGE = 9
private const val TILE_STAGGER_MS = 35
private const val TILE_STAGGER_CAP = 8

/**
 * A Home tile changing to a new song after a re-rank: the old artwork fades as the new one grows in, staggered by
 * [order] so a section fills in tile by tile rather than snapping all at once.
 */
internal fun AnimatedContentTransitionScope<Song>.homeTileSwap(motion: InamiMotion, order: Int): ContentTransform {
    if (!motion.enabled) return EnterTransition.None togetherWith ExitTransition.None
    val delay = order.coerceAtMost(TILE_STAGGER_CAP) * TILE_STAGGER_MS
    val enter = fadeIn(motion.effects<Float>().delayedBy(delay)) +
        scaleIn(motion.spatial<Float>().delayedBy(delay), initialScale = 0.9f)
    return enter togetherWith fadeOut(motion.fastEffects<Float>().delayedBy(delay)) using SizeTransform(clip = false)
}
private const val QUICK_PICK_COLUMN = 4
private const val MIN_SPEED_DIAL = 12
private const val MIN_QUICK_PLAYLISTS = 2
private const val MIN_TOP_ARTISTS = 3
private const val MIN_QUICK_PICKS = 3
