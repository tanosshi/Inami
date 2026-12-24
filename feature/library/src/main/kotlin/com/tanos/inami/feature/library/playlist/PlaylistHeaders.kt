package com.tanos.inami.feature.library.playlist

import com.tanos.inami.designsystem.artwork.PlaylistCollage

import kotlin.math.roundToInt
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.min
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import androidx.compose.foundation.lazy.LazyListState
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistScreenStyle

internal val LocalPlaylistScreenStyle = staticCompositionLocalOf { PlaylistScreenStyle.CLASSIC }

/** Poster draws under the transparent top bar, which fills in as the header scrolls away. */
internal val PlaylistScreenStyle.immersive: Boolean get() = this != PlaylistScreenStyle.CLASSIC

internal val PlaylistTopBarHeight = 56.dp

/** 0 while the header's top half is on screen, 1 once it has mostly scrolled under the top bar. */
internal fun headerCollapseFraction(listState: LazyListState): Float {
    if (listState.firstVisibleItemIndex > 0) return 1f
    val header = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.takeIf { it > 0 } ?: return 0f
    return ((listState.firstVisibleItemScrollOffset - header * 0.5f) / (header * 0.25f)).coerceIn(0f, 1f)
}

/** Built from the rows on screen, so the grid follows edits and online rows the library summary leaves out. */
internal fun playlistCoverModel(playlist: Playlist, rows: List<PlaylistDisplayRow>): String? =
    PlaylistCollage.model(
        customArtwork = playlist.customArtworkUri,
        songArtwork = rows.coverArtwork().ifEmpty { playlist.artworkUris },
    )

@Immutable
internal data class PlaylistHeaderUi(
    val title: String,
    val artwork: String?,
    val trackCount: Int,
    val durationMs: Long,
    val liked: Boolean,
    val enabled: Boolean,
    val fastScrollDragging: Boolean,
    val onlineInLibrary: Boolean?,
    val onlineLibraryUpdating: Boolean,
    val owner: String? = null,
    val sourceName: String? = null,
    val sourceSongCount: Int? = null,
    val sourceProgress: Float? = null,
) {
    val playable: Boolean get() = enabled && trackCount > 0

    /** "8 of 11 songs" when the source playlist holds songs that could not be found here. */
    val countLabel: String
        get() {
            val total = sourceSongCount?.takeIf { it > trackCount }
                ?: return "$trackCount ${if (trackCount == 1) "song" else "songs"}"
            return "$trackCount of $total songs"
        }

    val sourceLabel: String? get() = sourceName?.let { name -> owner?.let { "$name · $it" } ?: name }

    val durationLabel: String?
        get() {
            val minutes = durationMs / 60_000L
            if (minutes <= 0L) return null
            val hours = minutes / 60L
            return if (hours > 0L) "$hours hr ${minutes % 60L} min" else "$minutes min"
        }
}

@Stable
internal class PlaylistHeaderActions(
    val onPlay: () -> Unit,
    val onShuffle: () -> Unit,
    val onToggleLike: () -> Unit,
    val onAddMusic: () -> Unit,
    val onMore: () -> Unit,
    val onToggleOnlineLibrary: () -> Unit,
)

@Composable
internal fun StyledPlaylistHeader(ui: PlaylistHeaderUi, actions: PlaylistHeaderActions) {
    when (LocalPlaylistScreenStyle.current) {
        PlaylistScreenStyle.CLASSIC -> ClassicPlaylistHeader(ui, actions)
        PlaylistScreenStyle.POSTER -> PosterPlaylistHeader(ui, actions)
    }
}

@Composable
private fun ClassicPlaylistHeader(ui: PlaylistHeaderUi, actions: PlaylistHeaderActions) {
    val motion = InamiMotion.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ArtworkImage(
                model = ui.artwork,
                contentDescription = "${ui.title} artwork",
                modifier = Modifier.size(160.dp),
                shape = InamiArtworkShapes.tile,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = ui.title,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                ui.sourceLabel?.let { source ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = source,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        SourceProgressIndicator(ui.sourceProgress)
                    }
                }
                Text(
                    text = ui.countLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.offset(x = (-12).dp)) {
                    LikeButton(ui, actions)
                    AddMusicButton(ui, actions)
                    MoreButton(ui, actions)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = actions.onPlay,
                enabled = ui.playable,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.largeIncreased,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Play", style = MaterialTheme.typography.titleMedium)
            }
            if (ui.onlineInLibrary != null) {
                val haptic = LocalHapticController.current
                OutlinedButton(
                    onClick = {
                        haptic.successPulse()
                        actions.onToggleOnlineLibrary()
                    },
                    enabled = !ui.onlineLibraryUpdating && ui.enabled,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.largeIncreased,
                    colors = ButtonDefaults.outlinedButtonColors(),
                ) {
                    AnimatedContent(
                        targetState = ui.onlineInLibrary,
                        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                        label = "online playlist library state",
                    ) { isInLibrary ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isInLibrary) Icons.Filled.Check else Icons.Filled.LibraryAdd,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isInLibrary) "In Library" else "Add", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            } else {
                AnimatedVisibility(
                    visible = !ui.fastScrollDragging,
                    enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.92f),
                    exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.92f),
                    modifier = Modifier.weight(1f),
                ) {
                    OutlinedButton(
                        onClick = actions.onShuffle,
                        enabled = ui.playable,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.largeIncreased,
                        colors = ButtonDefaults.outlinedButtonColors(),
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Shuffle", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PosterPlaylistHeader(ui: PlaylistHeaderUi, actions: PlaylistHeaderActions) {
    PosterCollectionHeader(
        title = ui.title,
        artwork = ui.artwork,
        caption = listOfNotNull(ui.countLabel, ui.durationLabel).joinToString(" · "),
        artist = ui.sourceLabel,
        artistProgress = ui.sourceProgress,
        playEnabled = ui.playable,
        onPlay = actions.onPlay,
        onShuffle = actions.onShuffle,
        actionsHidden = ui.fastScrollDragging,
    ) {
        if (ui.onlineInLibrary != null) OnlineLibraryButton(ui, actions) else LikeButton(ui, actions)
        AddMusicButton(ui, actions)
        MoreButton(ui, actions)
    }
}

/** Full-bleed cover that fades into the page, with the title set large over its lower edge. Albums share it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PosterCollectionHeader(
    title: String,
    artwork: String?,
    caption: String,
    playEnabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    actionsHidden: Boolean = false,
    artist: String? = null,
    onOpenArtist: (() -> Unit)? = null,
    artistProgress: Float? = null,
    leadingActions: @Composable RowScope.() -> Unit,
) {
    val page = MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val artworkPx = constraints.maxWidth
            Box(Modifier.fillMaxWidth().height(min(maxWidth, PosterMaxHeight))) {
                ArtworkImage(
                    model = artwork,
                    contentDescription = "$title artwork",
                    modifier = Modifier.fillMaxSize(),
                    shape = RectangleShape,
                    requestSizePx = artworkPx,
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .drawWithCache {
                            val top = Brush.verticalGradient(0f to page.copy(alpha = 0.6f), 0.24f to Color.Transparent)
                            val bottom = Brush.verticalGradient(0.42f to Color.Transparent, 0.82f to page.copy(alpha = 0.86f), 1f to page)
                            onDrawBehind {
                                drawRect(top)
                                drawRect(bottom)
                            }
                        },
                )
                Column(
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displaySmallEmphasized,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!artist.isNullOrBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CollectionArtistLink(artist, onOpenArtist, Modifier.weight(1f, fill = false))
                            SourceProgressIndicator(artistProgress)
                        }
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        CollectionActionRow(
            enabled = playEnabled,
            onPlay = onPlay,
            onShuffle = onShuffle,
            modifier = Modifier
                .fadeWhileFastScrolling(actionsHidden)
                .padding(start = 8.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
            leadingActions = leadingActions,
        )
    }
}

/** Share of a playlist's songs already searched at its source; matching a long playlist outlasts a loading indicator. */
@Composable
private fun SourceProgressIndicator(progress: Float?) {
    val motion = InamiMotion.current
    var shown by remember { mutableFloatStateOf(0f) }
    if (progress != null) shown = progress
    val animated by animateFloatAsState(shown, motion.effects(), label = "sourceProgress")
    AnimatedVisibility(
        visible = progress != null,
        enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f),
        exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f),
    ) {
        CircularWavyProgressIndicator(
            progress = { animated },
            modifier = Modifier
                .padding(start = 8.dp)
                .size(24.dp)
                .semantics { contentDescription = "Finding songs, ${(animated * 100).roundToInt()}%" },
        )
    }
}

/** Artist credit under a collection title; opens the artist page when [onClick] is set. */
@Composable
internal fun CollectionArtistLink(name: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    Text(
        text = name,
        style = MaterialTheme.typography.titleMediumEmphasized,
        color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = "Open artist") {
                        haptic.quickClick()
                        onClick()
                    }
                } else {
                    Modifier
                },
            )
            .padding(vertical = 2.dp),
    )
}

/** Back button over a Poster header; the bar and its title fill in as [collapse] goes from 0 to 1. */
@Composable
internal fun PosterTopBar(
    title: String,
    collapse: () -> Float,
    onNavigateUp: () -> Unit,
    topInset: Dp,
    modifier: Modifier = Modifier,
) {
    val barFill = MaterialTheme.colorScheme.surfaceContainer
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { drawRect(barFill, alpha = collapse()) }
            .padding(top = topInset)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InamiTooltip("Back") {
            IconButton(
                onClick = onNavigateUp,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                ),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp, end = 16.dp)
                .graphicsLayer { alpha = collapse() },
        )
    }
}

@Composable
internal fun Modifier.fadeWhileFastScrolling(dragging: Boolean): Modifier {
    val alpha by animateFloatAsState(if (dragging) 0f else 1f, InamiMotion.current.fastEffects(), label = "headerActionsFade")
    return graphicsLayer { this.alpha = alpha }
}

/** Icons at the start, then shuffle as an icon and play at the end. Playlists, albums and artists share it. */
@Composable
fun CollectionActionRow(
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    playBusy: Boolean = false,
    shuffleBusy: Boolean = false,
    leadingActions: @Composable RowScope.() -> Unit,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        leadingActions()
        Spacer(Modifier.weight(1f))
        ShuffleCircle(enabled, shuffleBusy, onShuffle)
        Spacer(Modifier.width(12.dp))
        PlayPill(enabled, playBusy, onPlay)
    }
}

@Composable
private fun PlayPill(enabled: Boolean, busy: Boolean, onPlay: () -> Unit) {
    val haptic = LocalHapticController.current
    Button(
        onClick = {
            haptic.quickClick()
            onPlay()
        },
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.height(HeaderActionSize).widthIn(min = 120.dp),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        if (busy) ActionBusy() else Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Text("Play", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ShuffleCircle(enabled: Boolean, busy: Boolean, onShuffle: () -> Unit) {
    val haptic = LocalHapticController.current
    InamiTooltip("Shuffle") {
        FilledTonalIconButton(
            onClick = {
                haptic.quickClick()
                onShuffle()
            },
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(HeaderActionSize).semantics { contentDescription = "Shuffle" },
        ) {
            if (busy) ActionBusy() else Icon(Icons.Filled.Shuffle, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActionBusy() {
    androidx.compose.material3.LoadingIndicator(
        color = androidx.compose.material3.LocalContentColor.current,
        modifier = Modifier.size(24.dp).semantics { stateDescription = "Loading songs" },
    )
}

@Composable
private fun LikeButton(ui: PlaylistHeaderUi, actions: PlaylistHeaderActions) {
    CollectionLikeButton(ui.liked, ui.enabled, "playlist", actions.onToggleLike)
}

@Composable
fun CollectionLikeButton(liked: Boolean, enabled: Boolean, subject: String, onToggle: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    InamiTooltip(if (liked) "Unlike $subject" else "Like $subject") {
        IconButton(
            onClick = {
                haptic.toggleSwitch()
                onToggle()
            },
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
        ) {
            AnimatedContent(
                targetState = liked,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f)) togetherWith fadeOut(motion.fastEffects())
                },
                label = "playlistLike",
            ) { liked ->
                Icon(
                    imageVector = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (liked) "Unlike $subject" else "Like $subject",
                    tint = if (liked) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
                )
            }
        }
    }
}

@Composable
private fun OnlineLibraryButton(ui: PlaylistHeaderUi, actions: PlaylistHeaderActions) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val inLibrary = ui.onlineInLibrary == true
    InamiTooltip(if (inLibrary) "Remove from library" else "Add to library") {
        IconButton(
            onClick = {
                haptic.successPulse()
                actions.onToggleOnlineLibrary()
            },
            enabled = ui.enabled && !ui.onlineLibraryUpdating,
            shapes = IconButtonDefaults.shapes(),
        ) {
            AnimatedContent(
                targetState = inLibrary,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "onlinePlaylistLibraryIcon",
            ) { saved ->
                Icon(
                    imageVector = if (saved) Icons.Filled.Check else Icons.Filled.LibraryAdd,
                    contentDescription = if (saved) "Remove from library" else "Add to library",
                    tint = if (saved) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
                )
            }
        }
    }
}

@Composable
private fun AddMusicButton(ui: PlaylistHeaderUi, actions: PlaylistHeaderActions) {
    InamiTooltip("Add music") {
        IconButton(onClick = actions.onAddMusic, enabled = ui.enabled, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.Add, contentDescription = "Add music")
        }
    }
}

@Composable
private fun MoreButton(ui: PlaylistHeaderUi, actions: PlaylistHeaderActions) {
    InamiTooltip("Playlist options") {
        IconButton(onClick = actions.onMore, enabled = ui.enabled, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Playlist options")
        }
    }
}

/**
 * Leading slot shared by every playlist row: Classic shows the number or, with covers on, the cover; Poster shows
 * both.
 */
@Composable
internal fun PlaylistRowLeading(
    index: Int,
    artwork: Any?,
    showCover: Boolean,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
) {
    when (LocalPlaylistScreenStyle.current) {
        PlaylistScreenStyle.CLASSIC -> Box(modifier.width(if (showCover) 62.dp else 44.dp), contentAlignment = Alignment.CenterStart) {
            if (showCover) RowCover(artwork, 50.dp) else RowNumber(index, isCurrent, Modifier.width(44.dp))
        }
        PlaylistScreenStyle.POSTER -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            RowNumber(index, isCurrent, Modifier.width(34.dp))
            RowCover(artwork, 48.dp)
            Spacer(Modifier.width(12.dp))
        }
    }
}

@Composable
private fun RowCover(artwork: Any?, size: Dp) {
    ArtworkImage(
        model = artwork,
        contentDescription = null,
        modifier = Modifier.size(size),
        shape = InamiArtworkShapes.thumbnail,
    )
}

@Composable
private fun RowNumber(index: Int, isCurrent: Boolean, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (isCurrent) {
            Icon(Icons.Filled.PlayArrow, contentDescription = "Currently playing", tint = MaterialTheme.colorScheme.primary)
        } else {
            Text(
                text = (index + 1).toString(),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val PosterMaxHeight = 480.dp
private val HeaderActionSize = 56.dp
