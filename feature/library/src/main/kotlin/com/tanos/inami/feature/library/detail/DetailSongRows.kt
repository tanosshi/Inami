@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.tanos.inami.feature.library.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.NowPlayingArtworkOverlay
import com.tanos.inami.designsystem.component.NowPlayingBars
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.ReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

@Composable
internal fun SongDetailList(
    kind: CollectionDetailKind,
    showSongCovers: Boolean,
    songs: List<Song>,
    selectedSongIds: Set<Long>,
    currentSongId: Long?,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    missingSongs: List<CatalogTrack>,
    missingSongsLoading: Boolean,
    missingSongsError: String?,
    missingSongLoadingKeys: Set<String>,
    onMissingSongClick: (CatalogTrack) -> Unit,
    onMissingSongOptions: (CatalogTrack) -> Unit,
    modifier: Modifier,
    reorder: ReorderState,
    rowHeightPx: Float,
    onMoveSong: ((from: Int, to: Int) -> Unit)?,
    footer: (@Composable () -> Unit)? = null,
) {
    LazyColumn(modifier) {
        if (songs.isEmpty() && missingSongs.isEmpty() && !missingSongsLoading) item { EmptyCollection(kind) }
        itemsIndexed(songs, key = { index, song -> "${song.id}:$index" }) { index, song ->
            CollectionSongRow(
                index = index,
                song = song,
                showCover = kind == CollectionDetailKind.Playlist && showSongCovers,
                selected = song.id in selectedSongIds,
                current = song.id == currentSongId,
                onClick = { onSongClick(song) },
                onLongClick = { onSongSelect(song) },
                onOptions = { onSongOptions(song) },
                modifier = Modifier.reorderableRow(reorder, index),
                handle = onMoveSong?.let { move -> { ReorderHandle(reorder, index, songs.size, rowHeightPx, move) } },
            )
        }
        missingSongItems(
            missingSongs,
            missingSongsLoading,
            missingSongsError,
            missingSongLoadingKeys,
            onMissingSongClick,
            onMissingSongOptions,
        )
        footer?.let { content -> item(key = "collection-footer") { content() } }
    }
}

internal fun LazyListScope.missingSongItems(
    missingSongs: List<CatalogTrack>,
    loading: Boolean,
    error: String?,
    loadingKeys: Set<String>,
    onClick: (CatalogTrack) -> Unit,
    onOptions: (CatalogTrack) -> Unit,
) {
    if (error != null) item(key = "missing-error") {
        Text(
            error,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (loading) item(key = "missing-loading") {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadingIndicator(Modifier.size(20.dp))
            Text("Checking for missing tracks…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (missingSongs.isNotEmpty()) {
        item(key = "missing-header") {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Text(
                    "Missing",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                )
            }
        }
        items(missingSongs.size, key = { "missing:${missingSongs[it].trackNumber}:${missingSongs[it].title}" }) { index ->
            val track = missingSongs[index]
            val resolving = track.title in loadingKeys
            ListItem(
                modifier = Modifier.combinedClickable(onClick = { onClick(track) }, onLongClick = { onOptions(track) }),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = {
                    Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                        Text(track.trackNumber.takeIf { it > 0 }?.toString() ?: "–", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                trailingContent = {
                    if (resolving) LoadingIndicator(Modifier.size(22.dp))
                    else IconButton(onClick = { onOptions(track) }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${track.title}")
                    }
                },
            )
        }
    }
}

@Composable
internal fun CollectionSongRow(
    index: Int,
    song: Song,
    showCover: Boolean,
    selected: Boolean,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    val color by animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            else -> Color.Transparent
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "detail-song-color",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(cardShapes.large)
            .background(color)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCover) {
            val artworkShape = InamiArtworkShapes.thumbnail
            Box(Modifier.size(50.dp)) {
                ArtworkImage(song.artworkUri, null, Modifier.fillMaxSize(), artworkShape)
                if (current) {
                    NowPlayingArtworkOverlay(playing = false, shape = artworkShape, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(12.dp))
        } else {
            Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
                if (current) {
                    NowPlayingBars(
                        playing = false,
                        modifier = Modifier.size(20.dp).semantics { contentDescription = "Currently playing" },
                    )
                } else {
                    Text(
                        (index + 1).toString(),
                        style = MaterialTheme.typography.labelLarge.tabularFigures(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = if (current) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(song.artist)
                    if (song.durationMs > 0) append(" · ${formatDuration(song.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("Track options") {
            IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.MoreVert, contentDescription = "Track options") }
        }
        handle?.invoke()
    }
}

@Composable
internal fun ArtistOnlineSongRow(
    track: RemoteTrack,
    resolving: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(cardShapes.large)
            .combinedClickable(
                enabled = !resolving,
                onClick = onClick,
                onLongClick = {
                    haptic.accordionUnfold()
                    onOptions()
                },
            )
            .padding(start = 8.dp, end = 0.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArtworkImage(track.thumbnailUrl, null, Modifier.size(50.dp), InamiArtworkShapes.thumbnail)
            if (resolving) LoadingIndicator(Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(track.artist.orEmpty())
                    if (track.durationMs > 0) append(" · ${formatDuration(track.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("More actions for ${track.title}") {
            IconButton(
                onClick = {
                    haptic.accordionUnfold()
                    onOptions()
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More actions for ${track.title}")
            }
        }
    }
}

internal const val ARTIST_ONLINE_PREVIEW = 8

/** A song row: 50dp artwork plus padding. Drag distance is converted to positions with it. */
internal val DETAIL_ROW_HEIGHT = 68.dp

@Composable
internal fun EmptyCollection(kind: CollectionDetailKind) {
    InamiEmptyState(
        message = "This ${kind.name.lowercase()} is empty",
        hint = "No indexed tracks found.",
        compact = true,
        modifier = Modifier.padding(vertical = 16.dp),
    )
}

private fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / 1_000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
