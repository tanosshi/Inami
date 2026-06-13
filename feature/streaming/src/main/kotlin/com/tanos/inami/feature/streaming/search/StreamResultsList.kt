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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource

@Composable
fun StreamResultsList(
    phase: SearchPhase,
    localResults: List<Song>,
    resolvingIds: Set<String>,
    onPlay: (RemoteTrack) -> Unit,
    onPlayLocal: (Song) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack, DownloadFormat) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    showBackendBadge: Boolean = false,
) {
    when (phase) {
        SearchPhase.Idle ->
            if (localResults.isEmpty()) {
                EmptyState(
                    modifier = modifier,
                    icon = Icons.Filled.Stream,
                    title = "Search to stream",
                    body = "Find music that isn't on this device and stream it through the same player.",
                )
            } else {
                LazyColumn(
                    modifier = modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                ) {
                    item { SectionLabel("From your library") }
                    items(items = localResults, key = { "idle:${it.id}" }) { song ->
                        LocalSongRow(song = song, onPlay = { onPlayLocal(song) })
                    }
                }
            }

        else ->
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                item { SectionLabel("On this device") }
                if (localResults.isEmpty()) {
                    item { InlineMessage("No matching local files") }
                } else {
                    items(items = localResults, key = { "local:${it.id}" }) { song ->
                        LocalSongRow(song = song, onPlay = { onPlayLocal(song) })
                    }
                }

                item { OnlineSectionDivider() }

                when (phase) {
                    SearchPhase.Loading -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    SearchPhase.Empty -> item { InlineMessage("No online results") }
                    is SearchPhase.Error -> item { InlineMessage("Online search failed: ${phase.reason}") }
                    is SearchPhase.Results ->
                        items(items = phase.results, key = { it.backend.name + ":" + it.sourceId }) { track ->
                            RemoteTrackRow(
                                track = track,
                                isResolving = track.sourceId in resolvingIds,
                                onPlay = { onPlay(track) },
                                onEnqueue = { onEnqueue(track) },
                                onDownload = { format -> onDownload(track, format) },
                                showBackendBadge = showBackendBadge,
                            )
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
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun OnlineSectionDivider() {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 5.dp))
        SectionLabel("Online results")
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
private fun LocalSongRow(song: Song, onPlay: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 8.dp),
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
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            phase = SearchPhase.Results(remoteTracks),
            localResults = localSongs,
            resolvingIds = emptySet(),
            onPlay = {},
            onPlayLocal = {},
            onEnqueue = {},
            onDownload = { _, _ -> }
        )
    }
}
