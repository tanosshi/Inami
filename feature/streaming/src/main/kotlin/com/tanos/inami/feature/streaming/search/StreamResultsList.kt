package com.tanos.inami.feature.streaming.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource

private const val MIXED_TRACK_LIMIT = 24

@Composable
fun StreamResultsList(
    phase: SearchPhase,
    localResults: List<Song>,
    favoriteSongIds: Set<Long> = emptySet(),
    downloadedTitles: Set<String> = emptySet(),
    resolvingIds: Set<String>,
    onPlay: (RemoteTrack) -> Unit,
    onPlayLocal: (Song) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack, DownloadFormat) -> Unit,
    onOpenArtist: (RemoteArtist) -> Unit = {},
    onOpenPlaylist: (YouTubeMusicPlaylist) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    filter: SearchFilter = SearchFilter.All,
    searchQuery: String = "",
    lyricsQuery: String? = null,
    matchedLyrics: Map<Long, List<String>> = emptyMap(),
) {
    val normalizedDownloadedTitles = remember(downloadedTitles) {
        downloadedTitles.mapTo(mutableSetOf(), String::normalizedTrackText)
    }
    val remoteTracks = (phase as? SearchPhase.Results)?.tracks.orEmpty()
    val localTrackIndex = remember(localResults) { LocalTrackIndex.from(localResults) }
    val dedupedTracks = remember(remoteTracks, localTrackIndex) {
        dedupeRemoteTracks(remoteTracks, localTrackIndex).distinctBy { it.backend to it.sourceUrl }
    }
    val sourceFilteredTracks = remember(dedupedTracks, filter) {
        when (filter) {
            SearchFilter.Soulseek -> dedupedTracks.filter { it.backend == StreamSource.SOULSEEK }
            SearchFilter.SoundCloud -> dedupedTracks.filter { it.backend == StreamSource.SOUNDCLOUD }
            SearchFilter.YouTubeMusic -> dedupedTracks.filter {
                it.backend != StreamSource.SOULSEEK && it.backend != StreamSource.SOUNDCLOUD
            }
            else -> dedupedTracks.take(MIXED_TRACK_LIMIT)
        }
    }

    when (phase) {
        SearchPhase.Idle ->
            if (localResults.isEmpty()) {
                EmptyState(
                    modifier = modifier,
                    icon = Icons.Filled.Stream,
                    title = "Search",
                    body = "Find artists or music that isn't on this device.",
                )
            } else {
                LazyColumn(
                    modifier = modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                ) {
                    item { SectionLabel("From your library") }
                    items(
                        items = localResults,
                        key = { song -> "idle:${song.id}" },
                        contentType = { "local-track" },
                    ) { song ->
                        LocalSongRow(
                            song = song,
                            isLiked = song.id in favoriteSongIds,
                            isDownloaded = remember(song.title, normalizedDownloadedTitles) { song.title.normalizedTrackText() in normalizedDownloadedTitles },
                            onPlay = { onPlayLocal(song) },
                            searchQuery = searchQuery,
                            lyricsQuery = lyricsQuery,
                            matchedLyrics = matchedLyrics[song.id].orEmpty(),
                        )
                    }
                }
            }

        else ->
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                val libraryOnly = filter == SearchFilter.Library
                if (phase !is SearchPhase.Results && localResults.isNotEmpty() && filter != SearchFilter.Artists) {
                    item { SectionLabel(if (libraryOnly) "From your library" else "On this device") }
                    items(
                        items = localResults,
                        key = { song -> "local:${song.id}" },
                        contentType = { "local-track" },
                    ) { song ->
                        LocalSongRow(
                            song = song,
                            isLiked = song.id in favoriteSongIds,
                            isDownloaded = remember(song.title, normalizedDownloadedTitles) { song.title.normalizedTrackText() in normalizedDownloadedTitles },
                            onPlay = { onPlayLocal(song) },
                            searchQuery = searchQuery,
                            lyricsQuery = lyricsQuery,
                            matchedLyrics = matchedLyrics[song.id].orEmpty(),
                        )
                    }
                }

                if (libraryOnly && phase !is SearchPhase.Results) {
                    if (localResults.isEmpty()) item { InlineMessage("No library found") }
                } else when (phase) {
                    SearchPhase.Loading -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator()
                        }
                    }
                    SearchPhase.Empty -> item {
                        InlineMessage(if (localResults.isEmpty()) "No results found" else "No online results")
                    }
                    is SearchPhase.Error -> {
                        if (shouldShowOnlineSearchError(phase.reason)) {
                            item { InlineMessage("Online search failed: ${phase.reason}") }
                        }
                    }
                    is SearchPhase.Results -> {
                        val showArtists = filter == SearchFilter.All || filter == SearchFilter.Artists
                        val showRemoteTracks = filter == SearchFilter.All ||
                            filter == SearchFilter.Soulseek ||
                            filter == SearchFilter.SoundCloud ||
                            filter == SearchFilter.YouTubeMusic
                        val showPlaylists = filter == SearchFilter.All || filter == SearchFilter.YouTubeMusic
                        val showLocalTracks = filter == SearchFilter.All || filter == SearchFilter.Library
                        if (showArtists && phase.artists.isNotEmpty()) {
                            item { SectionLabel(if (filter == SearchFilter.All) "Top result" else "Artists") }
                            if (filter == SearchFilter.All) {
                                item(
                                    key = "top:${phase.artists.first().sourceId}",
                                    contentType = "artist",
                                ) {
                                    RemoteArtistRow(phase.artists.first(), onOpenArtist, searchQuery)
                                }
                            } else {
                                items(
                                    items = phase.artists,
                                    key = RemoteArtist::sourceId,
                                    contentType = { "artist" },
                                ) { artist ->
                                    RemoteArtistRow(artist, onOpenArtist, searchQuery)
                                }
                            }
                        }
                        if (showLocalTracks && localResults.isNotEmpty()) {
                            item { SectionLabel(if (filter == SearchFilter.Library) "From your library" else "On this device") }
                            items(
                                items = localResults,
                                key = { song -> "local:${song.id}" },
                                contentType = { "local-track" },
                            ) { song ->
                                LocalSongRow(
                                    song = song,
                                    isLiked = song.id in favoriteSongIds,
                                    isDownloaded = remember(song.title, normalizedDownloadedTitles) { song.title.normalizedTrackText() in normalizedDownloadedTitles },
                                    onPlay = { onPlayLocal(song) },
                                    searchQuery = searchQuery,
                                    lyricsQuery = lyricsQuery,
                                    matchedLyrics = matchedLyrics[song.id].orEmpty(),
                                )
                            }
                        }
                        if (showRemoteTracks && sourceFilteredTracks.isNotEmpty()) {
                            item {
                                SectionLabel(
                                    when (filter) {
                                        SearchFilter.Soulseek -> "Soulseek"
                                        SearchFilter.SoundCloud -> "SoundCloud"
                                        SearchFilter.YouTubeMusic -> "YouTube Music"
                                        else -> "Songs"
                                    },
                                )
                            }
                            items(
                                items = sourceFilteredTracks,
                                key = { track -> track.backend.name + ":" + track.sourceUrl },
                                contentType = { "remote-track" },
                            ) { track ->
                                RemoteTrackRow(
                                    track = track,
                                    isResolving = track.sourceId in resolvingIds,
                                    isLiked = false,
                                    isDownloaded = remember(track.title, normalizedDownloadedTitles) { track.title.normalizedTrackText() in normalizedDownloadedTitles },
                                    onPlay = { onPlay(track) },
                                    onEnqueue = { onEnqueue(track) },
                                    onDownload = { format -> onDownload(track, format) },
                                    modifier = Modifier.animateItem(),
                                    searchQuery = searchQuery,
                                )
                            }
                        }
                        if (showPlaylists && phase.playlists.isNotEmpty()) {
                            item {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                SectionLabel("Playlists")
                            }
                            items(
                                items = phase.playlists,
                                key = { playlist -> "playlist:${playlist.id}" },
                                contentType = { "playlist" },
                            ) { playlist ->
                                OnlinePlaylistSearchRow(
                                    playlist = playlist,
                                    onClick = { onOpenPlaylist(playlist) },
                                )
                            }
                        }

                        val filterStillSearching = phase.isIncremental && (
                            (filter == SearchFilter.Artists && phase.artists.isEmpty()) ||
                                (filter == SearchFilter.Soulseek && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.SoundCloud && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.YouTubeMusic && sourceFilteredTracks.isEmpty() && phase.playlists.isEmpty())
                            )
                        if (filterStillSearching) {
                            item(key = "filter-searching") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    LoadingIndicator()
                                    Text(
                                        text = "Searching ${filter.label}…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else if (phase.isIncremental && !libraryOnly) {
                            item(key = "incremental-loading") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LoadingIndicator(modifier = Modifier.size(24.dp))
                                }
                            }
                        }

                        val libraryEmpty = libraryOnly && localResults.isEmpty()
                        val onlineEmpty = !phase.isIncremental && (
                            (filter == SearchFilter.Artists && phase.artists.isEmpty()) ||
                                (filter == SearchFilter.Soulseek && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.SoundCloud && sourceFilteredTracks.isEmpty()) ||
                                (filter == SearchFilter.YouTubeMusic && sourceFilteredTracks.isEmpty() && phase.playlists.isEmpty())
                            )
                        if (libraryEmpty || onlineEmpty) {
                            item { InlineMessage("No ${filter.label.lowercase()} found") }
                        }
                    }
                    SearchPhase.Idle -> Unit
                }
            }
    }
}

@Composable
private fun OnlinePlaylistSearchRow(
    playlist: YouTubeMusicPlaylist,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable {
            haptic.quickClick()
            onClick()
        },
        headlineContent = { Text(playlist.title, maxLines = 1) },
        supportingContent = {
            Text(playlist.trackCount?.let { "$it songs" } ?: "YouTube Music playlist")
        },
        leadingContent = {
            if (playlist.thumbnailUrl != null) {
                ArtworkImage(
                    model = playlist.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(8.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PlaylistPlay,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
    )
}

internal fun shouldShowOnlineSearchError(reason: String): Boolean =
    !reason.contains("offline mode", ignoreCase = true)

@Composable
private fun InlineMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun RemoteArtistRow(
    artist: RemoteArtist,
    onClick: (RemoteArtist) -> Unit,
    searchQuery: String,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable {
            haptic.quickClick()
            onClick(artist)
        }.padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtworkImage(
            model = artist.imageUrl,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            shape = CircleShape,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = remember(artist.name, searchQuery) { highlightSearchMatch(artist.name, searchQuery) },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Artist",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LocalSongRow(
    song: Song,
    isLiked: Boolean,
    isDownloaded: Boolean,
    onPlay: () -> Unit,
    searchQuery: String = "",
    lyricsQuery: String? = null,
    matchedLyrics: List<String> = emptyList(),
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.quickClick()
                onPlay()
            }
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(8.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary)
                Text(
                    text = remember(song.title, searchQuery, highlight) { highlightSearchMatch(song.title, searchQuery, highlight) },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TrackStatusIcons(isLiked = isLiked, isDownloaded = isDownloaded)
                    Text(
                        text = remember(song.artist, song.album, searchQuery, highlight) {
                            highlightSearchMatch(
                                listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · "),
                                searchQuery,
                                highlight,
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        
        // Display matched lyrics below the song card
        if (lyricsQuery != null && matchedLyrics.isNotEmpty()) {
            matchedLyrics.forEach { line ->
                val highlightedText = remember(line, lyricsQuery) {
                    if (lyricsQuery.isNotBlank()) highlightSearchMatch(line, lyricsQuery) else AnnotatedString(line)
                }
                Text(
                    text = highlightedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 60.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.padding(bottom = 4.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun StreamResultsListPreview() {
    val localSongs = listOf(
        Song(1, "Resonance", "Home", "Odyssey", 212_000, sourceUri = "content://1", source = SongSource.LOCAL)
    )
    val remoteTracks = listOf(
        RemoteTrack(
            sourceId = "abc",
            sourceUrl = "https://youtube.com/abc",
            title = "Moonlight Sunrise",
            artist = "TWICE",
            durationMs = 180_000,
            backend = StreamSource.YT_DLP
        )
    )
    InamiTheme {
        StreamResultsList(
            phase = SearchPhase.Results(
                tracks = remoteTracks,
                artists = listOf(
                    RemoteArtist(
                        sourceId = "deezer:161553",
                        name = "TWICE",
                        imageUrl = "https://cdn-images.dzcdn.net/images/artist/example/250x250.jpg",
                    )
                ),
            ),
            localResults = localSongs,
            resolvingIds = emptySet(),
            onPlay = {},
            onPlayLocal = {},
            onEnqueue = {},
            onDownload = { _, _ -> }
        )
    }
}
