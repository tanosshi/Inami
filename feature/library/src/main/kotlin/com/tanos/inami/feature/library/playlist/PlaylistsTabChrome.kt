package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.feature.library.browse.isGrid
import com.tanos.inami.model.CollectionLayout
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.artistSummary
import com.tanos.inami.model.songCountLabel

private val RowArtworkSize = 60.dp
private val RowArtworkShape = RoundedCornerShape(10.dp)

/** Quick filter chips above the playlists tab; each item belongs to exactly one kind. */
internal enum class PlaylistKind(val label: String) {
    YOURS("Yours"),
    SMART("Smart"),
    AUTO("Auto"),
    ONLINE("YouTube Music"),
}

internal fun PlaylistListItem.kind(autoPlaylistIds: Set<Long>): PlaylistKind = when (this) {
    is PlaylistListItem.Online -> PlaylistKind.ONLINE
    is PlaylistListItem.Local -> when {
        playlist.id in autoPlaylistIds -> PlaylistKind.AUTO
        playlist.isSmart -> PlaylistKind.SMART
        else -> PlaylistKind.YOURS
    }
}

/**
 * Kind chips that scroll sideways plus a list/grid switch. Chips only appear for kinds that are
 * present, and the whole chip row hides when there is only one kind to pick from.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistsTabHeader(
    kinds: List<PlaylistKind>,
    selectedKind: PlaylistKind?,
    onKindChange: (PlaylistKind?) -> Unit,
    layout: CollectionLayout,
    onLayoutChange: (CollectionLayout) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (kinds.size > 1) {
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
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            LayoutToggle(
                icon = Icons.Rounded.ViewAgenda,
                description = "List",
                checked = !layout.isGrid,
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                onClick = { onLayoutChange(CollectionLayout.LIST) },
            )
            LayoutToggle(
                icon = Icons.Rounded.GridView,
                description = "Grid",
                checked = layout.isGrid,
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                onClick = { onLayoutChange(CollectionLayout.GRID) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LayoutToggle(
    icon: ImageVector,
    description: String,
    checked: Boolean,
    shapes: ToggleButtonShapes,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    ToggleButton(
        checked = checked,
        onCheckedChange = {
            if (!checked) {
                haptic.quickClick()
                onClick()
            }
        },
        shapes = shapes,
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .semantics { contentDescription = "$description layout" },
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun LocalPlaylistListRow(
    playlist: Playlist,
    auto: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val artwork = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull()
    val count = playlist.songCountLabel()
    PlaylistListRow(
        title = playlist.name,
        subtitle = playlist.artistSummary()?.let { "$count · $it" } ?: count,
        badge = when {
            auto -> Icons.Rounded.AutoAwesome
            playlist.isSmart -> Icons.Rounded.AutoMode
            else -> null
        },
        badgeDescription = when {
            auto -> "Auto playlist"
            playlist.isSmart -> "Smart playlist"
            else -> null
        },
        artwork = artwork,
        fallbackIcon = if (playlist.isSmart) Icons.Rounded.AutoMode else Icons.AutoMirrored.Rounded.PlaylistPlay,
        smartFallback = playlist.isSmart,
        onClick = onClick,
        onOptions = onOptions,
    )
}

@Composable
internal fun OnlinePlaylistListRow(
    playlist: YouTubeMusicPlaylist,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    PlaylistListRow(
        title = playlist.title,
        subtitle = playlist.trackCount?.let { if (it == 1) "YouTube Music · 1 song" else "YouTube Music · $it songs" }
            ?: "YouTube Music",
        badge = null,
        badgeDescription = null,
        artwork = playlist.thumbnailUrl,
        fallbackIcon = if (playlist.isLikedSongs) Icons.Rounded.Favorite else Icons.Rounded.Cloud,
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
                )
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
