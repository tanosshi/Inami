package com.tanos.inami.feature.library.home

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmHomeFeed
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmSimilarTrack
import com.tanos.inami.model.LastFmTrackPlayCount
import java.text.NumberFormat

class LastFmHomeActions(
    val onPlay: (title: String, artist: String, durationMs: Long) -> Unit,
    val onOpenArtist: (name: String) -> Unit,
    val onRefresh: () -> Unit,
    val onRetrySending: () -> Unit,
    val onConnect: () -> Unit,
)

@Composable
internal fun LastFmSummaryCard(state: LastFmHomeUiState, actions: LastFmHomeActions, modifier: Modifier = Modifier) {
    val feed = state.feed
    val numbers = remember { NumberFormat.getIntegerInstance() }
    Surface(
        modifier = modifier.padding(horizontal = HomeEdgePadding),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LastFmMark()
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Your Last.fm", style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        buildString {
                            append(feed.username.ifBlank { "Connected" })
                            if (feed.totalScrobbles > 0) append(" · ${numbers.format(feed.totalScrobbles)} scrobbles")
                            if (feed.scrobblesToday > 0) append(" · ${feed.scrobblesToday} today")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (feed.isLoading) {
                    LoadingIndicator(Modifier.size(32.dp))
                } else {
                    androidx.compose.material3.IconButton(onClick = actions.onRefresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh Last.fm")
                    }
                }
            }
            if (!state.scrobbling || feed.pendingScrobbles > 0 || feed.error != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!state.scrobbling) {
                        AssistChip(
                            onClick = actions.onConnect,
                            label = { Text("Scrobbling is off") },
                            leadingIcon = { Icon(Icons.Filled.GraphicEq, null, Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                    if (feed.pendingScrobbles > 0) {
                        AssistChip(
                            onClick = actions.onRetrySending,
                            label = { Text("${feed.pendingScrobbles} waiting to send") },
                            leadingIcon = { Icon(Icons.Filled.CloudUpload, null, Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                    feed.error?.let { error ->
                        AssistChip(onClick = actions.onRefresh, label = { Text("$error · Retry") })
                    }
                }
            }
        }
    }
}

@Composable
internal fun LastFmConnectCard(onConnect: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(horizontal = HomeEdgePadding),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            LastFmMark()
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Bring your Last.fm here", style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    "Scrobble what you play and see your history, top charts and discoveries on Home.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onConnect, shapes = ButtonDefaults.shapes()) { Text("Connect") }
        }
    }
}

@Composable
private fun LastFmMark() {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text("as", style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
internal fun LastFmNowScrobbling(
    track: LastFmRecentTrack,
    actions: LastFmHomeActions,
    modifier: Modifier = Modifier,
    covers: Map<String, String> = emptyMap(),
) {
    val haptic = LocalHapticController.current
    Surface(
        modifier = modifier
            .padding(horizontal = HomeEdgePadding)
            .clip(RoundedCornerShape(24.dp))
            .clickable {
                haptic.quickClick()
                actions.onPlay(track.name, track.artist, 0L)
            },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                model = track.artworkUrl,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(14.dp),
                fallbackModel = covers[LastFmLibraryBridge.coverKey(track.artist, track.name)],
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Scrobbling now", style = MaterialTheme.typography.labelLarge)
                Text(track.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            EqualiserBars()
        }
    }
}

@Composable
private fun EqualiserBars() {
    val phases: List<State<Float>> = if (InamiMotion.current.decorative) {
        val transition = rememberInfiniteTransition(label = "lastFmEq")
        (0 until 3).map { index ->
            transition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(420 + index * 130, easing = LinearEasing), RepeatMode.Reverse),
                label = "eq$index",
            )
        }
    } else {
        remember { CalmEqualiserLevels.map(::mutableFloatStateOf) }
    }
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Row(Modifier.height(22.dp).padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        phases.forEach { phase ->
            val value by phase
            Box(Modifier.width(4.dp).height(22.dp).graphicsLayer { scaleY = value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }.background(color, RoundedCornerShape(2.dp)))
        }
    }
}

private val CalmEqualiserLevels = listOf(0.55f, 0.9f, 0.7f)

@Composable
internal fun LastFmRecentRow(
    tracks: List<LastFmRecentTrack>,
    actions: LastFmHomeActions,
    resolving: Set<String>,
    covers: Map<String, String> = emptyMap(),
) {
    LazyRow(contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(tracks, key = { index, track -> "recent-$index-${track.artist}-${track.name}" }) { _, track ->
            TrackTile(
                title = track.name,
                artist = track.artist,
                artwork = track.artworkUrl,
                fallback = covers[LastFmLibraryBridge.coverKey(track.artist, track.name)],
                caption = track.playedAtEpochSec?.let { DateUtils.getRelativeTimeSpanString(it * 1000L, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() },
                loading = "${track.artist}|${track.name}" in resolving,
                onClick = { actions.onPlay(track.name, track.artist, 0L) },
            )
        }
    }
}

@Composable
internal fun LastFmTopTracksRow(
    tracks: List<LastFmTrackPlayCount>,
    actions: LastFmHomeActions,
    resolving: Set<String>,
    ranked: Boolean,
    covers: Map<String, String> = emptyMap(),
) {
    LazyRow(contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(tracks, key = { index, track -> "top-$index-${track.artist}-${track.name}" }) { index, track ->
            TrackTile(
                title = track.name,
                artist = track.artist,
                artwork = track.artworkUrl,
                fallback = covers[LastFmLibraryBridge.coverKey(track.artist, track.name)],
                caption = if (track.playCount > 0) "${track.playCount} plays" else null,
                rank = if (ranked) index + 1 else null,
                loading = "${track.artist}|${track.name}" in resolving,
                onClick = { actions.onPlay(track.name, track.artist, 0L) },
            )
        }
    }
}

@Composable
internal fun LastFmDiscoverRow(
    tracks: List<LastFmSimilarTrack>,
    actions: LastFmHomeActions,
    resolving: Set<String>,
    covers: Map<String, String> = emptyMap(),
) {
    LazyRow(contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(tracks, key = { index, track -> "discover-$index-${track.artist}-${track.title}" }) { _, track ->
            TrackTile(
                title = track.title,
                artist = track.artist,
                artwork = track.artworkUrl,
                fallback = covers[LastFmLibraryBridge.coverKey(track.artist, track.title)],
                caption = null,
                loading = "${track.artist}|${track.title}" in resolving,
                onClick = { actions.onPlay(track.title, track.artist, track.durationMs) },
            )
        }
    }
}

@Composable
internal fun LastFmArtistsRow(artists: List<LastFmArtistPlayCount>, actions: LastFmHomeActions) {
    LazyRow(contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        itemsIndexed(artists, key = { index, artist -> "artist-$index-${artist.name}" }) { _, artist ->
            MediaTile(
                width = 104.dp,
                description = "${artist.name}, ${artist.playCount} plays",
                onClick = { actions.onOpenArtist(artist.name) },
                artwork = { press -> ArtworkImage(artist.artworkUrl, null, press.size(104.dp), CircleShape) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(artist.name, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${artist.playCount} plays", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TrackTile(
    title: String,
    artist: String,
    artwork: String?,
    caption: String?,
    loading: Boolean,
    onClick: () -> Unit,
    rank: Int? = null,
    fallback: String? = null,
) {
    MediaTile(
        width = 140.dp,
        description = "$title by $artist",
        onClick = onClick,
        artwork = { press ->
            Box(press.fillMaxWidth().aspectRatio(1f)) {
                ArtworkImage(
                    model = artwork,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    shape = InamiArtworkShapes.tile,
                    fallbackModel = fallback,
                )
                if (rank != null) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Text("$rank", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                    }
                }
                AnimatedVisibility(visible = loading, modifier = Modifier.align(Alignment.Center)) {
                    LoadingIndicator(Modifier.size(48.dp))
                }
            }
        },
    ) {
        Text(title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (caption != null) {
            Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        }
    }
}

@Composable
internal fun LastFmLoadingRow() {
    LazyRow(contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = false) {
        items(4) {
            Column(Modifier.width(140.dp).semantics { contentDescription = "Loading" }) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(InamiArtworkShapes.tile).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(100.dp).height(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.width(70.dp).height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
            }
        }
    }
}

internal fun LastFmHomeFeed.hasContent(): Boolean = !isEmpty || nowPlaying != null
