package com.tanos.inami.feature.library.insight

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiMorphShape
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.library.home.segmentShape
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.InsightArtist
import com.tanos.inami.model.InsightSong
import com.tanos.inami.model.ListeningInsight

internal enum class InsightCategory(val label: String) { SONGS("Songs"), ARTISTS("Artists"), ALBUMS("Albums"), GENRES("Genres") }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightRankings(
    insight: ListeningInsight,
    savingPlaylist: Boolean,
    onPlay: (InsightSong) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onSaveTopSongs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var category by rememberSaveable { mutableStateOf(InsightCategory.SONGS) }
    Column(modifier) {
        SecondaryTabRow(selectedTabIndex = category.ordinal, containerColor = Color.Transparent) {
            InsightCategory.entries.forEach { entry ->
                Tab(
                    selected = entry == category,
                    onClick = {
                        if (entry != category) {
                            haptic.pillTabSwitch()
                            category = entry
                        }
                    },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = { Text(entry.label, maxLines = 1) },
                )
            }
        }
        Spacer(Modifier.height(SectionGap))
        AnimatedContent(
            targetState = category,
            transitionSpec = {
                (fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()))
                    .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
            },
            label = "insightCategory",
        ) { shown ->
            when (shown) {
                InsightCategory.SONGS -> SongRanking(insight, savingPlaylist, onPlay, onSaveTopSongs)
                InsightCategory.ARTISTS -> ArtistRanking(insight, onOpenArtist)
                InsightCategory.ALBUMS -> AlbumRanking(insight, onOpenAlbum)
                InsightCategory.GENRES -> GenreRanking(insight)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SongRanking(
    insight: ListeningInsight,
    saving: Boolean,
    onPlay: (InsightSong) -> Unit,
    onSave: () -> Unit,
) {
    val songs = insight.songs
    if (songs.isEmpty()) {
        RankingEmpty("No finished songs ${insight.range.current.lowercase()} yet")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
        songs.forEachIndexed { index, song ->
            val leader = index == 0
            RankRow(
                rank = index + 1,
                shape = segmentShape(index == 0, index == songs.lastIndex),
                leader = leader,
                onClick = song.libraryId?.let { { onPlay(song) } },
                artwork = {
                    ArtworkImage(
                        model = song.artworkUri,
                        contentDescription = null,
                        shape = partShape(CornerPart.LIST_COVER, if (leader) 16.dp else 12.dp),
                        modifier = Modifier.size(if (leader) 72.dp else 48.dp),
                    )
                },
                title = song.title,
                subtitle = if (song.libraryId == null) "${song.artist} · not in library" else song.artist,
                trailing = plays(song.plays),
                support = InsightFormat.duration(song.listenedMs),
            )
        }
        Spacer(Modifier.height(SectionGap - SegmentGap))
        FilledTonalButton(
            onClick = onSave,
            enabled = !saving && songs.any { it.libraryId != null },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .heightIn(min = 48.dp)
                .semantics { if (saving) stateDescription = "Saving playlist" },
        ) {
            if (saving) {
                LoadingIndicator(modifier = Modifier.size(ButtonDefaults.IconSize + 4.dp))
            } else {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            }
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Save top songs as playlist")
        }
    }
}

/** Rhythm's artist carousel, with each photo in a Material shape that morphs on press; the leader starts as a cookie. */
@Composable
private fun ArtistRanking(insight: ListeningInsight, onOpenArtist: (Long) -> Unit) {
    val artists = insight.artists
    if (artists.isEmpty()) {
        RankingEmpty("No artists ${insight.range.current.lowercase()} yet")
        return
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        itemsIndexed(artists, key = { _, artist -> artist.name }) { index, artist ->
            ArtistCard(
                rank = index + 1,
                artist = artist,
                onClick = artist.artistId?.let { id -> { onOpenArtist(id) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArtistCard(rank: Int, artist: InsightArtist, onClick: (() -> Unit)?) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val leader = rank == 1
    val size = if (leader) 128.dp else 104.dp
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress = remember { Animatable(if (leader) 1f else 0f) }
    LaunchedEffect(pressed) { progress.animateTo(if (leader != pressed) 1f else 0f, motion.fastSpatial()) }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button) { haptic.quickClick(); onClick() }
    } else {
        Modifier
    }
    Column(
        modifier = Modifier
            .width(size)
            .then(clickModifier)
            .semantics(mergeDescendants = true) { contentDescription = "Number $rank, ${artist.name}, ${plays(artist.plays)}" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(size)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        shape = InamiMorphShape(morph, progress.value.coerceIn(0f, 1f))
                        clip = true
                    }
                    .background(colors.surfaceContainerHigh),
            ) {
                ArtworkImage(
                    model = artist.imageUri,
                    contentDescription = null,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxSize(),
                    fallbackIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(40.dp)) },
                )
            }
            Surface(
                color = if (leader) colors.primary else colors.secondaryContainer,
                contentColor = if (leader) colors.onPrimary else colors.onSecondaryContainer,
                shape = badgeShape,
                modifier = Modifier.align(Alignment.TopStart).size(if (leader) 36.dp else 28.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        rank.toString(),
                        style = (if (leader) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.labelLargeEmphasized).tabularFigures(),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            artist.name,
            style = if (leader) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${plays(artist.plays)} · ${InsightFormat.duration(artist.listenedMs)}",
            style = MaterialTheme.typography.labelSmall.tabularFigures(),
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AlbumRanking(insight: ListeningInsight, onOpenAlbum: (Long) -> Unit) {
    val albums = insight.albums
    if (albums.isEmpty()) {
        RankingEmpty("No albums from your library ${insight.range.current.lowercase()} yet")
        return
    }
    val top = albums.first().plays.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
        albums.forEachIndexed { index, album ->
            RankRow(
                rank = index + 1,
                shape = segmentShape(index == 0, index == albums.lastIndex),
                leader = index == 0,
                onClick = { onOpenAlbum(album.albumId) },
                artwork = {
                    ArtworkImage(
                        model = album.artworkUri,
                        contentDescription = null,
                        shape = InamiArtworkShapes.thumbnail,
                        modifier = Modifier.size(if (index == 0) 64.dp else 48.dp),
                    )
                },
                title = album.title,
                subtitle = album.artist,
                share = album.plays.toFloat() / top,
                trailing = plays(album.plays),
                support = InsightFormat.duration(album.listenedMs),
            )
        }
    }
}

@Composable
private fun GenreRanking(insight: ListeningInsight) {
    val genres = insight.genres
    if (genres.isEmpty()) {
        RankingEmpty("Genres show up once your songs have genre tags")
        return
    }
    val total = insight.totals.listenedMs.coerceAtLeast(1L).toFloat()
    val top = genres.first().listenedMs.coerceAtLeast(1L).toFloat()
    Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
        genres.forEachIndexed { index, genre ->
            RankRow(
                rank = index + 1,
                shape = segmentShape(index == 0, index == genres.lastIndex),
                leader = false,
                onClick = null,
                artwork = null,
                title = genre.name,
                share = genre.listenedMs / top,
                shareColor = MaterialTheme.colorScheme.tertiary,
                trailing = InsightFormat.percent((genre.listenedMs / total).coerceIn(0f, 1f)),
                support = InsightFormat.duration(genre.listenedMs),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RankRow(
    rank: Int,
    shape: Shape,
    leader: Boolean,
    onClick: (() -> Unit)?,
    artwork: (@Composable () -> Unit)?,
    title: String,
    trailing: String,
    support: String,
    subtitle: String? = null,
    share: Float? = null,
    shareColor: Color = MaterialTheme.colorScheme.primary,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val container = if (leader) colors.primaryContainer else colors.surfaceContainer
    val onContainer = if (leader) colors.onPrimaryContainer else colors.onSurface
    val muted = if (leader) colors.onPrimaryContainer else colors.onSurfaceVariant
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .heightIn(min = if (leader) 88.dp else 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = rank.toString(),
                style = (if (leader) MaterialTheme.typography.titleLargeEmphasized else MaterialTheme.typography.titleMediumEmphasized).tabularFigures(),
                color = if (leader) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 28.dp),
            )
            Spacer(Modifier.width(8.dp))
            if (artwork != null) {
                artwork()
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = if (leader) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (share != null) {
                    Spacer(Modifier.height(4.dp))
                    ShareBar(share, shareColor)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(trailing, style = MaterialTheme.typography.labelLargeEmphasized.tabularFigures(), color = onContainer)
                Text(support, style = MaterialTheme.typography.labelSmall.tabularFigures(), color = muted)
            }
        }
    }
    if (onClick != null) {
        Surface(
            onClick = { haptic.quickClick(); onClick() },
            color = container,
            contentColor = onContainer,
            shape = shape,
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    } else {
        Surface(color = container, contentColor = onContainer, shape = shape, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, content = content)
    }
}

/** Width springs in the draw phase only, so a growing bar never relayouts its row. */
@Composable
private fun ShareBar(fraction: Float, color: Color, height: Dp = 6.dp) {
    val motion = InamiMotion.current
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), motion.spatial(), label = "shareBar")
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(track, cornerRadius = radius)
        val width = (size.width * shown).coerceIn(size.height, size.width)
        drawRoundRect(color, size = Size(width, size.height), cornerRadius = radius)
    }
}

@Composable
private fun RankingEmpty(message: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = cardShapes.large, modifier = Modifier.fillMaxWidth()) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
        )
    }
}

private fun plays(count: Int): String = if (count == 1) "1 play" else "${InsightFormat.count(count)} plays"
