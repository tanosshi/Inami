package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.Song
import com.tanos.inami.model.RepeatMode

@Composable
fun InamiTrackInfo(
    song: Song,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    textAlign: TextAlign = TextAlign.Start,
    onTitleLineCountChanged: (Int) -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = horizontalAlignment,
    ) {
        TaggedTitle(
            title = song.title,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 2,
            onTextLayout = { onTitleLineCountChanged(it.lineCount) },
        )
        Text(
            text = song.artist,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = textAlign,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun InamiTransportControls(
    isPlaying: Boolean,
    isBuffering: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLike: Boolean = true,
    isLiked: Boolean = false,
    onToggleLike: () -> Unit = {},
    playButtonCornerRadiusDp: Int = 36,
    playButtonWide: Boolean = false,
    playButtonAnimateRadius: Boolean = false,
    playButtonPlayingRadiusDp: Int = 12,
    isBottomPref: Boolean = false,
    startActionContent: (@Composable () -> Unit)? = null,
    endActionContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val playbackEnabled = com.tanos.inami.app.LocalBackendUiPolicy.current.playback
    val playButtonSize = if (isBottomPref) 66.dp else 72.dp
    val effectiveRadiusDp = if (playButtonAnimateRadius && isPlaying) {
        playButtonPlayingRadiusDp
    } else {
        playButtonCornerRadiusDp
    }
    val animatedRadiusDp by animateFloatAsState(
        targetValue = (effectiveRadiusDp.coerceIn(0, 36) / 36f) * (playButtonSize.value / 2f),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "playButtonRadius",
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (startActionContent != null) startActionContent() else Spacer(Modifier.size(48.dp))
        IconButton(onClick = onSkipPrevious, enabled = playbackEnabled && hasPrevious) {
            Icon(
                imageVector = Icons.Filled.SkipPrevious,
                contentDescription = "Previous",
                modifier = Modifier.size(36.dp),
            )
        }
        FilledIconButton(
            onClick = onPlayPause,
            enabled = playbackEnabled,
            modifier = if (playButtonWide) {
                Modifier.height(playButtonSize).width(playButtonSize * 1.7f)
            } else {
                Modifier.size(playButtonSize)
            },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(animatedRadiusDp.dp),
            colors = if (isBottomPref) {
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            } else {
                IconButtonDefaults.filledIconButtonColors()
            },
        ) {
            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                MorphingPlayPauseIcon(isPlaying = isPlaying, modifier = Modifier.size(40.dp))
            }
        }
        IconButton(onClick = onSkipNext, enabled = playbackEnabled && hasNext) {
            Icon(
                imageVector = Icons.Filled.SkipNext,
                contentDescription = "Next",
                modifier = Modifier.size(36.dp),
            )
        }
        if (endActionContent != null) endActionContent() else Spacer(Modifier.size(48.dp))
    }
}
