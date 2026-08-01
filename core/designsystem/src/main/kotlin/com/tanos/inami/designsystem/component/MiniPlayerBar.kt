package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong

import com.tanos.inami.designsystem.LocalHapticController

private val MiniPlayerContentHeight = 83.dp

internal fun miniPlayerTopCornerRadius(selectionActive: Boolean) =
    if (selectionActive) 0.dp else 16.dp

@Composable
fun MiniPlayerBar(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipPrevious: () -> Unit = {},
    selectionActive: Boolean = false,
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong ?: return
    val navigationBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topCornerRadius = animateDpAsState(
        targetValue = miniPlayerTopCornerRadius(selectionActive),
        animationSpec = tween(durationMillis = 180),
        label = "mini-player-corner-radius",
    ).value
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(MiniPlayerContentHeight + navigationBarHeight),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SongSwipeContainer(
                    nextSong = state.visualNextSong(),
                    previousSong = state.visualPreviousSong(),
                    currentSong = song,
                    onCommit = { direction ->
                        if (direction == SwipeSkipDirection.NEXT) onSkipNext() else onSkipPrevious()
                    },
                    modifier = Modifier.weight(1f),
                    previewContent = { preview -> MiniSongSwipePreview(preview) },
                ) { displayedSong ->
                    val visibleSong = displayedSong ?: song
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ArtworkImage(
                            model = visibleSong.artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            shape = RoundedCornerShape(5.dp),
                            crossfade = false,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = visibleSong.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.miniPlayerSubtitle(visibleSong.artist),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { 
                        haptic.raindropSplashClean()
                        onPlayPause() 
                    }, 
                    modifier = Modifier.size(48.dp)
                ) {
                    if (state.isBufferingIndicatorVisible && song.source == SongSource.STREAM) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        MorphingPlayPauseIcon(
                            isPlaying = state.isPlaying,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "Skip to next",
                        modifier = Modifier.size(27.dp),
                    )
                }
            }
            val progress = if (state.durationMs > 0L) {
                (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val progressColor = MaterialTheme.colorScheme.primary
            val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(3.dp),
            ) {
                val playhead = size.width * progress
                val halfGap = if (state.durationMs > 0L) 3.dp.toPx() else 0f
                val playedEnd = (playhead - halfGap).coerceAtLeast(0f)
                val remainingStart = (playhead + halfGap).coerceAtMost(size.width)

                if (playedEnd > 0f) {
                    drawLine(
                        color = progressColor,
                        start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f),
                        end = androidx.compose.ui.geometry.Offset(playedEnd, size.height / 2f),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round,
                    )
                }
                if (remainingStart < size.width) {
                    drawLine(
                        color = trackColor,
                        start = androidx.compose.ui.geometry.Offset(remainingStart, size.height / 2f),
                        end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2f),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round,
                    )
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
            androidx.compose.foundation.layout.Spacer(
                Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars),
            )
        }
    }
}

private fun PlaybackState.miniPlayerSubtitle(artist: String): String = when {
    playbackNotice != null -> playbackNotice.orEmpty()
    playbackError != null -> "Playback failed: $playbackError"
    isBufferingIndicatorVisible && currentSong?.source == SongSource.STREAM -> "Buffering stream..."
    else -> artist
}

@Preview
@Composable
private fun MiniPlayerBarPreview() {
    InamiTheme(preset = ThemePresets.default, darkTheme = true) {
        MiniPlayerBar(
            state = PlaybackState(
                currentSong = Song(
                    id = 1L,
                    title = "Sample Track",
                    artist = "Sample Artist",
                    album = "Sample Album",
                    durationMs = 200_000L,
                    sourceUri = "content://sample",
                ),
                isPlaying = true,
                positionMs = 60_000L,
                durationMs = 200_000L,
            ),
            onPlayPause = {},
            onSkipNext = {},
            onClick = {},
        )
    }
}
