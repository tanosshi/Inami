package com.tanos.inami.feature.streaming.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.delay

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
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    showBackendBadge: Boolean = false,
    filter: SearchFilter = SearchFilter.All,
    lyricsQuery: String? = null,
    matchedLyrics: Map<Long, List<String>> = emptyMap(),
) {
    val normalizedDownloadedTitles = remember(downloadedTitles) {
        downloadedTitles.mapTo(mutableSetOf(), String::normalizedTrackText)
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
                    itemsIndexed(items = localResults, key = { _, song -> "idle:${song.id}" }) { index, song ->
                        AnimatedResultItem(index = index) {
                            LocalSongRow(
                                song = song,
                                isLiked = song.id in favoriteSongIds,
                                isDownloaded = song.title.normalizedTrackText() in normalizedDownloadedTitles,
                                onPlay = { onPlayLocal(song) },
                                lyricsQuery = lyricsQuery,
                                matchedLyrics = matchedLyrics[song.id].orEmpty(),
                            )
                        }
                    }
                }
            }

        else ->
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                if (phase !is SearchPhase.Results && localResults.isNotEmpty() && filter != SearchFilter.Artists) {
                    item { SectionLabel("On this device") }
                    itemsIndexed(items = localResults, key = { _, song -> "local:${song.id}" }) { index, song ->
                        AnimatedResultItem(index = index) {
                            LocalSongRow(
                                song = song,
                                isLiked = song.id in favoriteSongIds,
                                isDownloaded = song.title.normalizedTrackText() in normalizedDownloadedTitles,
                                onPlay = { onPlayLocal(song) },
                                lyricsQuery = lyricsQuery,
                                matchedLyrics = matchedLyrics[song.id].orEmpty(),
                            )
                        }
                    }
                }

                when (phase) {
                    SearchPhase.Loading -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    SearchPhase.Empty -> item {
                        InlineMessage(if (localResults.isEmpty()) "No results found" else "No online results")
                    }
                    is SearchPhase.Error -> item { InlineMessage("Online search failed: ${phase.reason}") }
                    is SearchPhase.Results -> {
                        val showArtists = filter == SearchFilter.All || filter == SearchFilter.Artists
                        val showRemoteTracks = filter == SearchFilter.All || filter == SearchFilter.Songs
                        val showLocalTracks = filter == SearchFilter.All || filter == SearchFilter.Songs || filter == SearchFilter.Library
                        val dedupedTracks = dedupeRemoteTracks(phase.tracks, localResults)

                        if (showArtists && phase.artists.isNotEmpty()) {
                            item { SectionLabel(if (filter == SearchFilter.All) "Top result" else "Artists") }
                            if (filter == SearchFilter.All) {
                                item(key = "top:${phase.artists.first().sourceId}") {
                                    AnimatedResultItem(index = 0) {
                                        RemoteArtistRow(phase.artists.first(), onOpenArtist)
                                    }
                                }
                            } else {
                                itemsIndexed(items = phase.artists, key = { _, artist -> artist.sourceId }) { index, artist ->
                                    AnimatedResultItem(index = index) {
                                        RemoteArtistRow(artist, onOpenArtist)
                                    }
                                }
                            }
                        }
                        if (showLocalTracks && localResults.isNotEmpty()) {
                            item { SectionLabel(if (filter == SearchFilter.Library) "From your library" else "On this device") }
                            itemsIndexed(items = localResults, key = { _, song -> "local:${song.id}" }) { index, song ->
                                AnimatedResultItem(index = index) {
                                    LocalSongRow(
                                        song = song,
                                        isLiked = song.id in favoriteSongIds,
                                        isDownloaded = song.title.normalizedTrackText() in normalizedDownloadedTitles,
                                        onPlay = { onPlayLocal(song) },
                                        lyricsQuery = lyricsQuery,
                                        matchedLyrics = matchedLyrics[song.id].orEmpty(),
                                    )
                                }
                            }
                        }
                        if (showRemoteTracks && dedupedTracks.isNotEmpty()) {
                            item { SectionLabel("Songs") }
                            itemsIndexed(
                                items = dedupedTracks,
                                key = { _, track -> track.backend.name + ":" + track.sourceId },
                            ) { index, track ->
                                val matchingSong = localResults.firstOrNull { song -> track.matches(song) }
                                AnimatedResultItem(index = index) {
                                    RemoteTrackRow(
                                        track = track,
                                        isResolving = track.sourceId in resolvingIds,
                                        isLiked = matchingSong?.id?.let { it in favoriteSongIds } == true,
                                        isDownloaded = track.title.normalizedTrackText() in normalizedDownloadedTitles,
                                        onPlay = { onPlay(track) },
                                        onEnqueue = { onEnqueue(track) },
                                        onDownload = { format -> onDownload(track, format) },
                                        showBackendBadge = showBackendBadge,
                                    )
                                }
                            }
                        }
                        if (
                            (filter == SearchFilter.Artists && phase.artists.isEmpty()) ||
                            (filter == SearchFilter.Library && localResults.isEmpty()) ||
                            (filter == SearchFilter.Songs && dedupedTracks.isEmpty() && localResults.isEmpty())
                        ) {
                            item { InlineMessage("No ${filter.label.lowercase()} found") }
                        }
                    }
                    SearchPhase.Idle -> Unit
                }
            }
    }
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

@Composable
private fun AnimatedResultItem(
    index: Int,
    content: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(5) * 22L))
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) +
            slideInVertically(tween(210, easing = FastOutSlowInEasing)) { it / 5 },
    ) {
        content()
    }
}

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
private fun RemoteArtistRow(artist: RemoteArtist, onClick: (RemoteArtist) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick(artist) }.padding(horizontal = 16.dp, vertical = 7.dp),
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
                text = artist.name,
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
    lyricsQuery: String? = null,
    matchedLyrics: List<String> = emptyList(),
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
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
                Text(
                    song.title,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TrackStatusIcons(isLiked = isLiked, isDownloaded = isDownloaded)
                    Text(
                        text = listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · "),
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
                val highlightedText = if (lyricsQuery.isNotBlank()) {
                    highlightMatch(line, lyricsQuery)
                } else {
                    AnnotatedString(line)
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

private fun highlightMatch(text: String, query: String): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    
    val normalizedText = text.lowercase()
    val normalizedQuery = query.trim().lowercase()
    
    return buildAnnotatedString {
        var currentIndex = 0
        var matchIndex = normalizedText.indexOf(normalizedQuery, currentIndex)
        
        while (matchIndex != -1) {
            append(text.substring(currentIndex, matchIndex))
            
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(text.substring(matchIndex, matchIndex + normalizedQuery.length))
            }
            
            currentIndex = matchIndex + normalizedQuery.length
            matchIndex = normalizedText.indexOf(normalizedQuery, currentIndex)
        }
        
        if (currentIndex < text.length) {
            append(text.substring(currentIndex))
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
