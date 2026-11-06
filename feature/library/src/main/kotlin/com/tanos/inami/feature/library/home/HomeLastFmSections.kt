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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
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

class LastFmHomeActions(
    val onPlay: (title: String, artist: String, durationMs: Long) -> Unit,
    val onOpenArtist: (name: String) -> Unit,
    val onRefresh: () -> Unit,
)

@Composable
private fun EqualiserBars(color: Color, modifier: Modifier = Modifier) {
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
    Row(modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        phases.forEach { phase ->
            Box(
                Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .graphicsLayer {
                        scaleY = phase.value
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .background(color, MaterialTheme.shapes.extraSmall),
            )
        }
    }
}

private val CalmEqualiserLevels = listOf(0.55f, 0.9f, 0.7f)
@Composable
internal fun LastFmTopTracksRow(
    tracks: List<LastFmTrackPlayCount>,
    actions: LastFmHomeActions,
    resolving: Set<String>,
    ranked: Boolean,
    covers: Map<String, String> = emptyMap(),
) {
    LazyRow(state = rememberHomeRowState(), contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
    LazyRow(state = rememberHomeRowState(), contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
    LazyRow(state = rememberHomeRowState(), contentPadding = PaddingValues(horizontal = HomeEdgePadding), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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
    scrobbling: Boolean = false,
) {
    val openMenu = LocalHomeSongMenu.current
    MediaTile(
        width = 140.dp,
        description = if (scrobbling) "Scrobbling now: $title by $artist" else "$title by $artist",
        onClick = onClick,
        onLongClick = openMenu?.let { open -> { open(HomeSongMenu(lastFmSong(title, artist, artwork ?: fallback), onClick)) } },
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
                if (scrobbling) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        EqualiserBars(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                        )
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
