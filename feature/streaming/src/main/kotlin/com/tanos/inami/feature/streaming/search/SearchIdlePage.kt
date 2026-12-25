package com.tanos.inami.feature.streaming.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.Song

private const val RECENT_SEARCHES_SHOWN = 20
private const val TOP_ARTISTS_SHOWN = 12

@Composable
internal fun SearchIdlePage(
    filter: SearchFilter,
    idle: SearchIdleContent,
    recentlyAdded: List<Song>,
    favoriteSongIds: Set<Long>,
    normalizedDownloadedTitles: Set<String>,
    onPlayLocal: (Song) -> Unit,
    onOpenArtist: (RemoteArtist) -> Unit,
    onApplyQuery: (String) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val isOnlineFilter = filter == SearchFilter.YouTubeMusic ||
        filter == SearchFilter.SoundCloud ||
        filter == SearchFilter.Soulseek ||
        filter == SearchFilter.Playlists
    val showRecents = filter != SearchFilter.Artists && idle.recentSearches.isNotEmpty()
    val showSongs = (filter == SearchFilter.All || filter == SearchFilter.Library) && recentlyAdded.isNotEmpty()
    val showArtistRow = filter == SearchFilter.All && idle.artists.isNotEmpty()
    val showArtistList = filter == SearchFilter.Artists && idle.artists.isNotEmpty()

    if (!showRecents && !showSongs && !showArtistRow && !showArtistList) {
        when {
            filter == SearchFilter.Artists -> EmptyState(
                modifier = modifier,
                icon = Icons.Filled.Person,
                title = "No artists yet",
                body = "Artists from your library show up here, most played first.",
            )
            filter == SearchFilter.Playlists -> EmptyState(
                modifier = modifier,
                icon = Icons.Filled.PlaylistPlay,
                title = "Search playlists",
                body = "Playlists from YouTube Music appear here as you type.",
            )
            isOnlineFilter -> EmptyState(
                modifier = modifier,
                icon = Icons.Filled.Stream,
                title = "Search ${filter.label}",
                body = "Results from ${filter.label} appear here as you type.",
            )
            else -> EmptyState(
                modifier = modifier,
                icon = Icons.Filled.Search,
                title = "Search",
                body = "Find artists or music that isn't on this device.",
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        if (showRecents) {
            recentSearchesSection(
                recentSearches = idle.recentSearches,
                onApplyQuery = onApplyQuery,
                onRemove = onRemoveRecentSearch,
                onClear = onClearRecentSearches,
            )
        }
        if (showArtistRow) {
            item(key = "idle-artists-label", contentType = "label") {
                SectionLabel(if (idle.artistsFromHistory) "Your most played" else "From your artists")
            }
            item(key = "idle-artists-row", contentType = "artist-row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(
                        items = idle.artists.take(TOP_ARTISTS_SHOWN),
                        key = IdleArtist::id,
                        contentType = { "idle-artist" },
                    ) { artist ->
                        IdleArtistBubble(artist = artist, onClick = { onOpenArtist(artist.toRemoteArtist()) })
                    }
                }
            }
        }
        if (showArtistList) {
            item(key = "idle-artist-list-label", contentType = "label") {
                SectionLabel(if (idle.artistsFromHistory) "Your most played artists" else "Artists in your library")
            }
            items(
                items = idle.artists,
                key = { artist -> "idle-artist:${artist.id}" },
                contentType = { "idle-artist-row" },
            ) { artist ->
                IdleArtistRow(
                    artist = artist,
                    onClick = { onOpenArtist(artist.toRemoteArtist()) },
                    modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                )
            }
        }
        if (showSongs) {
            item(key = "idle-songs-label", contentType = "label") { SectionLabel("Recently added") }
            items(
                items = recentlyAdded,
                key = { song -> "idle:${song.id}" },
                contentType = { "local-track" },
            ) { song ->
                LocalSongRow(
                    song = song,
                    isLiked = song.id in favoriteSongIds,
                    isDownloaded = remember(song.title, normalizedDownloadedTitles) {
                        song.title.normalizedTrackText() in normalizedDownloadedTitles
                    },
                    onPlay = { onPlayLocal(song) },
                )
            }
        }
        if (isOnlineFilter) {
            item(key = "idle-online-hint", contentType = "hint") {
                Text(
                    text = "Type to search ${if (filter == SearchFilter.Playlists) "playlists" else filter.label}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
    }
}

private fun LazyListScope.recentSearchesSection(
    recentSearches: List<String>,
    onApplyQuery: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    item(key = "idle-recents-label", contentType = "label") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) { SectionLabel("Recent searches") }
            TextButton(
                onClick = onClear,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.padding(end = 8.dp, top = 12.dp),
            ) {
                Text("Clear")
            }
        }
    }
    item(key = "idle-recents", contentType = "recents") {
        val haptic = LocalHapticController.current
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(recentSearches.distinct().take(RECENT_SEARCHES_SHOWN), key = { it }) { recent ->
                InputChip(
                    modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    selected = false,
                    onClick = {
                        haptic.quickClick()
                        onApplyQuery(recent)
                    },
                    label = {
                        Text(
                            text = recent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(InputChipDefaults.IconSize),
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Remove $recent from recent searches",
                            modifier = Modifier
                                .size(InputChipDefaults.IconSize)
                                .clickable {
                                    haptic.quickClick()
                                    onRemove(recent)
                                },
                        )
                    },
                    shape = partShape(CornerPart.BUTTON),
                )
            }
        }
    }
}

@Composable
private fun IdleArtistBubble(
    artist: IdleArtist,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = InamiMotion.current.spatial(),
        label = "artist bubble scale",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(84.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interactionSource, indication = null) {
                haptic.quickClick()
                onClick()
            },
    ) {
        ArtworkImage(
            model = artist.imageUri,
            contentDescription = artist.name,
            modifier = Modifier.size(80.dp),
            shape = CircleShape,
            fallbackIcon = { ArtistFallbackIcon() },
        )
        Text(
            text = artist.name,
            style = MaterialTheme.typography.labelLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun IdleArtistRow(
    artist: IdleArtist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable {
                haptic.quickClick()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtworkImage(
            model = artist.imageUri,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            shape = CircleShape,
            fallbackIcon = { ArtistFallbackIcon() },
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artistSupportingText(artist),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

internal fun artistSupportingText(artist: IdleArtist): String = buildList {
    if (artist.playCount > 0) add(if (artist.playCount == 1) "1 play" else "${artist.playCount} plays")
    if (artist.trackCount > 0) add(if (artist.trackCount == 1) "1 song" else "${artist.trackCount} songs")
}.ifEmpty { listOf("Artist") }.joinToString(" · ")

@Composable
private fun ArtistFallbackIcon() {
    Icon(
        imageVector = Icons.Filled.Person,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(32.dp),
    )
}

@Composable
private fun SearchIdlePagePreview() {
    InamiTheme {
        SearchIdlePage(
            filter = SearchFilter.All,
            idle = SearchIdleContent(
                recentSearches = listOf("yoasobi", "year:2024 rock", "kenshi yonezu"),
                artists = listOf(
                    IdleArtist(1, "YOASOBI", null, playCount = 120, trackCount = 24),
                    IdleArtist(2, "Aimer", null, playCount = 80, trackCount = 31),
                ),
                artistsFromHistory = true,
            ),
            recentlyAdded = emptyList(),
            favoriteSongIds = emptySet(),
            normalizedDownloadedTitles = emptySet(),
            onPlayLocal = {},
            onOpenArtist = {},
            onApplyQuery = {},
            onRemoveRecentSearch = {},
            onClearRecentSearches = {},
        )
    }
}
