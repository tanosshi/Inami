package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.isGrid
import com.tanos.inami.model.CollectionLayout
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.isLibrarySongs
import com.tanos.inami.model.artistSummary
import com.tanos.inami.model.service
import com.tanos.inami.model.songCountLabel

private val RowArtworkSize = 60.dp
private val RowArtworkShape
    @Composable @ReadOnlyComposable get() = partShape(CornerPart.LIST_COVER, 10.dp)

/** Quick filter chips above the playlists tab; each item belongs to exactly one kind. */
internal enum class PlaylistKind(val label: String) {
    YOURS("Yours"),
    SMART("Smart"),
    AUTO("Auto"),
    YOUTUBE_MUSIC(OnlineService.YOUTUBE_MUSIC.label),
    SPOTIFY(OnlineService.SPOTIFY.label),
}

private val OnlineService.kind: PlaylistKind
    get() = when (this) {
        OnlineService.YOUTUBE_MUSIC -> PlaylistKind.YOUTUBE_MUSIC
        OnlineService.SPOTIFY -> PlaylistKind.SPOTIFY
    }

internal fun PlaylistListItem.kind(autoPlaylistIds: Set<Long>, onlineSources: Map<Long, OnlineService>): PlaylistKind = when (this) {
    is PlaylistListItem.Online -> playlist.service.kind
    is PlaylistListItem.Local -> when {
        playlist.id in autoPlaylistIds -> PlaylistKind.AUTO
        playlist.isSmart -> PlaylistKind.SMART
        else -> onlineSources[playlist.id]?.kind ?: PlaylistKind.YOURS
    }
}

/** Kind chips that scroll sideways; only kinds that are present appear. */
@Composable
internal fun PlaylistsTabHeader(
    kinds: List<PlaylistKind>,
    selectedKind: PlaylistKind?,
    onKindChange: (PlaylistKind?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        kinds.forEach { kind ->
            val selected = kind == selectedKind
            FilterChip(
                selected = selected,
                onClick = {
                    haptic.quickClick()
                    onKindChange(if (selected) null else kind)
                },
                label = { Text(kind.label, style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
}

/**
 * Top bar action for the playlists tab: shows the layout it switches to, and morphs between the
 * list and grid icons when tapped. Writes the same setting the tab reads.
 */
@Composable
fun PlaylistsLayoutAction(visible: Boolean, viewModel: LibraryViewModel = hiltViewModel()) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fastEffects()) + expandHorizontally(motion.fastSpatial(), expandFrom = Alignment.End),
        exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.fastSpatial(), shrinkTowards = Alignment.End),
    ) {
        val display by viewModel.libraryDisplay.collectAsStateWithLifecycle()
        val grid = (display?.playlistsLayout ?: CollectionLayout.LIST).isGrid
        val haptic = LocalHapticController.current
        val label = if (grid) "Show as list" else "Show as grid"
        InamiTooltip(label) {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    viewModel.setPlaylistsLayout(if (grid) CollectionLayout.LIST else CollectionLayout.GRID)
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                AnimatedContent(
                    targetState = grid,
                    transitionSpec = {
                        (fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f)) togetherWith
                            (fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f))
                    },
                    label = "playlistsLayoutIcon",
                ) { showingGrid ->
                    Icon(
                        imageVector = if (showingGrid) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                        contentDescription = label,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LocalPlaylistListRow(
    playlist: Playlist,
    auto: Boolean,
    syncedWith: OnlineService?,
    source: OnlineService?,
    pinned: Boolean,
    played: String?,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val artwork = playlist.coverModel
    val count = playlist.songCountLabel()
    PlaylistListRow(
        title = playlist.name,
        subtitle = when {
            played != null -> "$played · $count"
            source != null -> "${source.label} · $count"
            else -> playlist.artistSummary()?.let { "$count · $it" } ?: count
        },
        pinned = pinned,
        badge = when {
            auto -> Icons.Rounded.AutoAwesome
            playlist.isSmart -> Icons.Rounded.AutoMode
            syncedWith != null -> Icons.Rounded.Sync
            else -> null
        },
        badgeDescription = when {
            auto -> "Auto playlist"
            playlist.isSmart -> "Smart playlist"
            syncedWith != null -> "Synced with ${syncedWith.label}"
            else -> null
        },
        artwork = artwork,
        fallbackIcon = if (playlist.isSmart) Icons.Rounded.AutoMode else Icons.AutoMirrored.Rounded.PlaylistPlay,
        smartFallback = playlist.isSmart,
        onClick = onClick,
        onOptions = onOptions,
    )
}

internal val LikedSongsItem.serviceNames: String get() = sides.joinToString(" · ") { it.service.label }

@Composable
internal fun LikedSongsListRow(
    item: LikedSongsItem,
    pinned: Boolean,
    played: String?,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    PlaylistListRow(
        title = item.title,
        subtitle = listOfNotNull(played, item.serviceNames).joinToString(" · "),
        pinned = pinned,
        badge = null,
        badgeDescription = null,
        artwork = item.artwork,
        fallbackIcon = Icons.Rounded.Favorite,
        smartFallback = true,
        onClick = onClick,
        onOptions = onOptions,
    )
}

@Composable
internal fun OnlinePlaylistListRow(
    playlist: YouTubeMusicPlaylist,
    pinned: Boolean,
    played: String?,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    PlaylistListRow(
        title = playlist.title,
        subtitle = (played ?: playlist.service.label) + playlist.trackCount?.let { if (it == 1) " · 1 song" else " · $it songs" }.orEmpty(),
        pinned = pinned,
        badge = null,
        badgeDescription = null,
        artwork = playlist.thumbnailUrl,
        fallbackIcon = if (playlist.isLikedSongs) Icons.Rounded.Favorite else if (playlist.isLibrarySongs) Icons.Rounded.LibraryMusic else Icons.Rounded.Cloud,
        smartFallback = playlist.isLikedSongs,
        onClick = onClick,
        onOptions = onOptions,
    )
}

/**
 * One playlist as a tall row: 60 dp cover, emphasised title with an optional kind badge, a muted
 * summary line and an overflow button. Long press opens the same options as the overflow.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistListRow(
    title: String,
    subtitle: String,
    pinned: Boolean,
    badge: ImageVector?,
    badgeDescription: String?,
    artwork: String?,
    fallbackIcon: ImageVector,
    smartFallback: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onOptions,
            )
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(RowArtworkSize).pressScale(interaction, pressedScale = 0.92f)) {
            ArtworkImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                shape = RowArtworkShape,
                crossfade = false,
                requestSizePx = 192,
                fallbackIcon = { GradientFallback(fallbackIcon, smartFallback) },
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp, end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (badge != null) {
                    Icon(badge, contentDescription = badgeDescription, tint = colors.primary, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                PinMark(pinned)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "More options for $title")
        }
    }
}

@Composable
private fun GradientFallback(icon: ImageVector, alternate: Boolean) {
    val colors = MaterialTheme.colorScheme
    val (start, end, tint) = if (alternate) {
        Triple(colors.tertiaryContainer, colors.secondaryContainer, colors.onTertiaryContainer)
    } else {
        Triple(colors.primaryContainer, colors.tertiaryContainer, colors.onPrimaryContainer)
    }
    val brush = remember(start, end) { Brush.linearGradient(listOf(start, end)) }
    Box(Modifier.fillMaxSize().background(brush), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
    }
}
