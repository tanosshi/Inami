package com.tanos.inami.feature.shell.uipresets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.RowScope
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.MiniSongSwipePreview
import com.tanos.inami.designsystem.component.SongSwipeContainer
import com.tanos.inami.designsystem.component.SwipeSkipDirection
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong
import com.tanos.inami.feature.shell.R
import androidx.compose.runtime.State
import com.tanos.inami.designsystem.component.rememberLivePlaybackFraction
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.ThemePresetId


import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.util.fontScaledHeight

private val SpotifyMiniPlayerHeight = 58.dp
private val YtmMiniPlayerHeight = 60.dp
private val SamsungMiniPlayerHeight = 68.dp

/** Title plus subtitle, the text every preset mini player stacks. */
private val TwoLineText = 36.sp

@Composable
fun SpotifyMiniPlayer(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipNext: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
    livePosition: State<PlaybackPositionState>? = null,
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong ?: return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(SpotifyMiniPlayerHeight, TwoLineText))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniSwipeRegion(
                    state = state,
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    previewColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) { song ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArtworkImage(
                            model = song.artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(4.dp),
                            crossfade = false,
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.miniPlayerSubtitle(song.artist),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Icon(
                    painter = painterResource(R.drawable.spotify_connect_to_a_device),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Icon(
                    painter = painterResource(R.drawable.spotify_like),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp).size(14.dp),
                )
                IconButton(onClick = { 
                    haptic.raindropSplashClean()
                    onPlayPause() 
                }) {
                    MiniPlayerPlayIcon(state)
                }
            }
            val fraction = rememberLivePlaybackFraction(state, livePosition)
            LinearProgressIndicator(
                progress = { fraction.floatValue },
                modifier = Modifier.fillMaxWidth().height(2.dp).padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
fun YtmMiniPlayer(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipNext: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong ?: return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(YtmMiniPlayerHeight, TwoLineText))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(0.dp),
        color = MaterialTheme.colorScheme.background,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniSwipeRegion(
                state = state,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                previewColor = MaterialTheme.colorScheme.background,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(
                        model = song.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(2.dp),
                        crossfade = false,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = state.miniPlayerSubtitle(song.artist),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            IconButton(onClick = { 
                haptic.raindropSplashClean()
                onPlayPause() 
            }) {
                MiniPlayerPlayIcon(state)
            }
        }
    }
}

@Composable
fun SamsungMiniPlayer(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong ?: return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(SamsungMiniPlayerHeight, TwoLineText))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(34.dp),
        color = Color(0xFF1A3341),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniSwipeRegion(
                state = state,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                previewColor = Color(0xFF1A3341),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(
                        model = song.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(38.dp),
                        shape = CircleShape,
                        crossfade = false,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFAFAFF),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = state.miniPlayerSubtitle(song.artist),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = Color(0xFFFAFAFF),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            IconButton(onClick = { 
                haptic.raindropSplashClean()
                onSkipPrevious() 
            }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(26.dp))
            }
            IconButton(onClick = { 
                haptic.raindropSplashClean()
                onPlayPause() 
            }, modifier = Modifier.size(44.dp)) {
                MiniPlayerPlayIcon(state, modifier = Modifier.size(26.dp))
            }
            IconButton(onClick = { 
                haptic.raindropSplashClean()
                onSkipNext() 
            }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(26.dp))
            }
            IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Queue", modifier = Modifier.size(26.dp))
            }
        }
    }
}

/** Shared swipe wrapper for the artwork+text region of every preset miniplayer. */
@Composable
private fun RowScope.MiniSwipeRegion(
    state: PlaybackState,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    previewColor: Color,
    content: @Composable (Song) -> Unit,
) {
    SongSwipeContainer(
        nextSong = state.visualNextSong(),
        previousSong = state.visualPreviousSong(),
        currentSong = state.currentSong,
        onCommit = { direction ->
            if (direction == SwipeSkipDirection.NEXT) onSkipNext() else onSkipPrevious()
        },
        modifier = Modifier.weight(1f),
        previewContent = { preview -> MiniSongSwipePreview(preview, color = previewColor) },
    ) { displayedSong ->
        if (displayedSong != null) content(displayedSong)
    }
}

private fun PlaybackState.miniPlayerSubtitle(artist: String): String = when {
    playbackNotice != null -> playbackNotice.orEmpty()
    playbackError != null -> com.tanos.inami.model.PlaybackErrorSummary.from(playbackError.orEmpty()).title
    isBufferingIndicatorVisible && currentSong?.source == SongSource.STREAM -> "Buffering stream..."
    else -> artist
}

@Composable
private fun MiniPlayerPlayIcon(
    state: PlaybackState,
    modifier: Modifier = Modifier,
) {
    if (state.isBufferingIndicatorVisible && state.currentSong?.source == SongSource.STREAM) {
        CircularProgressIndicator(modifier = modifier.size(22.dp), strokeWidth = 2.5.dp)
    } else {
        Icon(
            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (state.isPlaying) "Pause" else "Play",
            modifier = modifier,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SpotifyMiniPlayerPreview() {
    val sampleSong = Song(
        id = 1L,
        title = "Moonlight",
        artist = "Kali Uchis",
        album = "Red Moon in Venus",
        durationMs = 180_000L,
        sourceUri = "content://media/1",
        artworkUri = null,
    )
    val sampleState = PlaybackState(
        currentSong = sampleSong,
        isPlaying = true,
        positionMs = 45_000L,
        durationMs = 180_000L
    )
    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.SPOTIFY_REPLICA), darkTheme = true) {
        SpotifyMiniPlayer(
            state = sampleState,
            onPlayPause = {},
            onClick = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun YtmMiniPlayerPreview() {
    val sampleSong = Song(
        id = 1L,
        title = "Moonlight",
        artist = "Kali Uchis",
        album = "Red Moon in Venus",
        durationMs = 180_000L,
        sourceUri = "content://media/1",
        artworkUri = null,
    )
    val sampleState = PlaybackState(
        currentSong = sampleSong,
        isPlaying = true,
        positionMs = 45_000L,
        durationMs = 180_000L
    )
    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.YOUTUBE_MUSIC), darkTheme = true) {
        YtmMiniPlayer(
            state = sampleState,
            onPlayPause = {},
            onClick = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SamsungMiniPlayerPreview() {
    val sampleSong = Song(
        id = 1L,
        title = "Moonlight",
        artist = "Kali Uchis",
        album = "Red Moon in Venus",
        durationMs = 180_000L,
        sourceUri = "content://media/1",
        artworkUri = null,
    )
    val sampleState = PlaybackState(
        currentSong = sampleSong,
        isPlaying = true,
        positionMs = 45_000L,
        durationMs = 180_000L
    )
    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.SAMSUNG_MUSIC), darkTheme = true) {
        SamsungMiniPlayer(
            state = sampleState,
            onPlayPause = {},
            onSkipNext = {},
            onSkipPrevious = {},
            onClick = {}
        )
    }
}
