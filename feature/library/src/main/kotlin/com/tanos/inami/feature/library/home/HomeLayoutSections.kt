package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.LoadingIndicator
import com.tanos.inami.model.SongSource
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Replay
import com.tanos.inami.feature.library.model.UiState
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
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song

/** Whether a Home section has something to show with the data collected so far. */
@Immutable
data class HomeSectionAvailability(val ready: Boolean, val hint: String)

fun homeSectionAvailability(
    section: HomeSection,
    state: HomeUiState,
    lastFm: LastFmHomeUiState?,
    memories: HomeMemoriesState? = null,
): HomeSectionAvailability = when (section) {
    HomeSection.SHORTCUTS -> HomeSectionAvailability(true, "Always available")
    HomeSection.NEW_RELEASES -> HomeSectionAvailability(
        state.newReleases.releases.isNotEmpty(),
        newReleaseHint(state.newReleases, state.newReleases.windowDays),
    )
    HomeSection.ON_THIS_DAY -> HomeSectionAvailability(
        memories?.onThisDay is UiState.Content,
        "What you play today comes back here on the same date next year.",
    )
    HomeSection.REDISCOVER -> HomeSectionAvailability(
        (memories?.rediscoverItems()?.size ?: 0) >= MIN_REDISCOVER,
        "Songs you loved but haven't played for three months come back here.",
    )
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
        state.genreTags.size > MIN_TASTE_GENRES,
        "Needs more than $MIN_TASTE_GENRES genres from your library or Last.fm.",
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
        !lastFm.connected -> HomeSectionAvailability(true, "Shows a card to connect your Last.fm account.")
        else -> HomeSectionAvailability(true, "Your scrobbles, weekly charts and discoveries.")
    }
}

internal val HomeSection.icon: ImageVector
    get() = when (this) {
        HomeSection.SHORTCUTS -> Icons.Rounded.TouchApp
        HomeSection.ON_THIS_DAY -> Icons.Rounded.Today
        HomeSection.REDISCOVER -> Icons.Rounded.Replay
        HomeSection.SPEED_DIAL -> Icons.Rounded.Dashboard
        HomeSection.QUICK_PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
        HomeSection.MADE_FOR_YOU -> Icons.Rounded.AutoAwesome
        HomeSection.QUICK_PICKS -> Icons.Rounded.Bolt
        HomeSection.TOP_ARTISTS -> Icons.Rounded.Person
        HomeSection.YOUR_TASTE -> Icons.Rounded.Tag
        HomeSection.RECENTLY_ADDED -> Icons.Rounded.History
        HomeSection.LAST_FM -> Icons.Rounded.GraphicEq
        HomeSection.NEW_RELEASES -> Icons.Rounded.NewReleases
    }

/** Shown in place of an empty section so the layout stays recognisable and says what will appear. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeSectionPlaceholder(section: HomeSection, hint: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(horizontal = HomeEdgePadding),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(section.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(section.label, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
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
    val leadShapes = listOf(
        MaterialShapes.Cookie9Sided.toShape(),
        MaterialShapes.Clover4Leaf.toShape(),
        MaterialShapes.Sunny.toShape(),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = HomeEdgePadding),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { pageIndex ->
            val page = pages[pageIndex]
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                page.chunked(3).forEachIndexed { rowIndex, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEachIndexed { columnIndex, song ->
                            val shape = if (rowIndex == 0 && columnIndex == 0) {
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
                                SpeedDialTile(shown, shape, onSongClick, Modifier, shown.id in resolvingIds)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (pages.size > 1) PagerDots(count = pages.size, selected = pagerState.currentPage)
    }
}

@Composable
private fun SpeedDialTile(song: Song, shape: Shape, onSongClick: (Long) -> Unit, modifier: Modifier, resolving: Boolean) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .pressScale(interaction)
            .clip(shape)
            .semantics(mergeDescendants = true) { contentDescription = "${song.title} by ${song.artist}" }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                haptic.quickClick()
                onSongClick(song.id)
            },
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
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp),
        )
        OnlinePickOverlay(song = song, resolving = resolving, showBadge = false)
    }
}

@Composable
internal fun BoxScope.OnlinePickOverlay(
    song: Song,
    resolving: Boolean,
    badgeModifier: Modifier = Modifier,
    showBadge: Boolean = true,
) {
    if (song.source != SongSource.STREAM) return
    if (showBadge) {
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.45f),
            contentColor = Color.White,
            modifier = badgeModifier.align(Alignment.TopStart).padding(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Cloud,
                contentDescription = "Streams online",
                modifier = Modifier.padding(5.dp).size(14.dp),
            )
        }
    }
    AnimatedVisibility(
        visible = resolving,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.matchParentSize(),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)),
            contentAlignment = Alignment.Center,
        ) {
            LoadingIndicator(color = Color.White, modifier = Modifier.size(36.dp))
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
    val haptic = LocalHapticController.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = HomeEdgePadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(columns, key = { column -> "quick-${column.first().id}" }) { column ->
            Surface(
                modifier = Modifier.width(300.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    column.forEach { song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    haptic.quickClick()
                                    onSongClick(song.id)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ArtworkImage(song.artworkUri, null, Modifier.size(48.dp), RoundedCornerShape(12.dp))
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
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                                haptic.quickClick()
                                onPlaylistClick(playlist)
                            },
                        shape = RoundedCornerShape(20.dp),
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
private const val TILE_SWAP_MS = 320
private const val TILE_EXIT_MS = 160
private const val TILE_STAGGER_MS = 35
private const val TILE_STAGGER_CAP = 8

/**
 * A Home tile changing to a new song after a re-rank: the old artwork fades as the new one grows in, staggered by
 * [order] so a section fills in tile by tile rather than snapping all at once.
 */
internal fun AnimatedContentTransitionScope<Song>.homeTileSwap(motion: InamiMotion, order: Int): ContentTransform {
    if (!motion.enabled) return EnterTransition.None togetherWith ExitTransition.None
    val delay = order.coerceAtMost(TILE_STAGGER_CAP) * TILE_STAGGER_MS
    val enter = fadeIn(tween(TILE_SWAP_MS, delay, FastOutSlowInEasing)) +
        scaleIn(tween(TILE_SWAP_MS, delay, FastOutSlowInEasing), initialScale = 0.9f)
    return enter togetherWith fadeOut(tween(TILE_EXIT_MS, delay)) using SizeTransform(clip = false)
}
private const val QUICK_PICK_COLUMN = 4
private const val MIN_SPEED_DIAL = 12
private const val MIN_QUICK_PLAYLISTS = 2
private const val MIN_TOP_ARTISTS = 3
private const val MIN_TASTE_GENRES = 6
private const val MIN_QUICK_PICKS = 3
private const val MIN_REDISCOVER = 3
