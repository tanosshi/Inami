package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.service
import com.tanos.inami.model.OnlineService
import androidx.compose.material.icons.rounded.Sync
import com.tanos.inami.designsystem.artwork.coverModel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.library.browse.CaptionedCoverTile
import com.tanos.inami.feature.library.browse.CardArtwork
import com.tanos.inami.feature.library.browse.CollectionCard
import com.tanos.inami.feature.library.browse.CollectionCardText
import com.tanos.inami.feature.library.browse.OverlayCoverTile
import com.tanos.inami.model.CollectionLayout
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.isLibrarySongs
import com.tanos.inami.model.songCountLabel

/** A local playlist in every layout but List, which keeps its classic row. */
@Composable
internal fun PlaylistCollectionTile(
    playlist: Playlist,
    auto: Boolean,
    syncedWith: OnlineService?,
    source: OnlineService?,
    pinned: Boolean,
    played: String?,
    layout: CollectionLayout,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val artwork = playlist.coverModel
    val fallback: @Composable () -> Unit = {
        CollectionFallback(
            icon = if (playlist.isSmart) Icons.Filled.AutoMode else Icons.AutoMirrored.Filled.PlaylistPlay,
            container = if (playlist.isSmart) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
            content = if (playlist.isSmart) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
    val badge = when {
        auto -> Icons.Rounded.AutoAwesome
        playlist.isSmart -> Icons.Filled.AutoMode
        syncedWith != null -> Icons.Rounded.Sync
        else -> null
    }
    val badgeDescription = when {
        auto -> "Auto playlist"
        playlist.isSmart -> "Smart playlist"
        syncedWith != null -> "Synced with ${syncedWith.label}"
        else -> null
    }
    CollectionTile(
        layout = layout,
        index = index,
        count = count,
        artwork = artwork,
        title = playlist.name,
        subtitle = listOfNotNull(played ?: source?.label, playlist.songCountLabel()).joinToString(" · "),
        pinned = pinned,
        badge = badge,
        badgeDescription = badgeDescription,
        fallback = fallback,
        onClick = onClick,
        onOptions = onOptions,
    )
}

@Composable
internal fun OnlinePlaylistCollectionTile(
    playlist: YouTubeMusicPlaylist,
    pinned: Boolean,
    played: String?,
    layout: CollectionLayout,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val fallback: @Composable () -> Unit = {
        CollectionFallback(
            icon = if (playlist.isLikedSongs) Icons.Filled.Favorite else if (playlist.isLibrarySongs) Icons.Filled.LibraryMusic else Icons.Filled.Cloud,
            container = if (playlist.isLikedSongs) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
            content = if (playlist.isLikedSongs) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    CollectionTile(
        layout = layout,
        index = index,
        count = count,
        artwork = playlist.thumbnailUrl,
        title = playlist.title,
        subtitle = (played ?: playlist.service.label) + playlist.trackCount?.let { if (it == 1) " · 1 song" else " · $it songs" }.orEmpty(),
        pinned = pinned,
        badge = Icons.Filled.Cloud,
        badgeDescription = "${playlist.service.label} playlist",
        fallback = fallback,
        onClick = onClick,
        onOptions = onOptions,
    )
}

@Composable
internal fun LikedSongsCollectionTile(
    item: LikedSongsItem,
    pinned: Boolean,
    played: String?,
    layout: CollectionLayout,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    CollectionTile(
        layout = layout,
        index = index,
        count = count,
        artwork = item.artwork,
        title = item.title,
        subtitle = played ?: item.serviceNames,
        pinned = pinned,
        badge = Icons.Filled.Cloud,
        badgeDescription = "Online playlists",
        fallback = {
            CollectionFallback(
                icon = Icons.Filled.Favorite,
                container = MaterialTheme.colorScheme.tertiaryContainer,
                content = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        },
        onClick = onClick,
        onOptions = onOptions,
    )
}

@Composable
private fun CollectionTile(
    layout: CollectionLayout,
    index: Int,
    count: Int,
    artwork: String?,
    title: String,
    subtitle: String,
    pinned: Boolean,
    badge: ImageVector?,
    badgeDescription: String?,
    fallback: @Composable () -> Unit,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    when (layout) {
        CollectionLayout.GRID, CollectionLayout.LIST -> PinnedCover(pinned) {
            OverlayCoverTile(
                artwork = artwork,
                title = title,
                subtitle = subtitle,
                onClick = onClick,
                onLongClick = onOptions,
                badge = badge,
                badgeDescription = badgeDescription,
                fallbackIcon = fallback,
            )
        }
        CollectionLayout.COMPACT_GRID -> PinnedCover(pinned) {
            CaptionedCoverTile(
                artwork = artwork,
                title = title,
                subtitle = subtitle,
                circle = false,
                compact = true,
                onClick = onClick,
                onLongClick = onOptions,
                fallbackIcon = fallback,
            )
        }
        CollectionLayout.CARDS -> CollectionCard(index = index, count = count, onClick = onClick, onLongClick = onOptions) {
            CardArtwork(artwork, circle = false, fallbackIcon = fallback)
            CollectionCardText(title, subtitle, Modifier.weight(1f))
            PinMark(pinned)
            if (badge != null) {
                Icon(badge, contentDescription = badgeDescription, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun CollectionFallback(icon: ImageVector, container: Color, content: Color) {
    Box(Modifier.fillMaxSize().background(container), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(32.dp))
    }
}
