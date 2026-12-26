package com.tanos.inami.feature.player

import com.tanos.inami.designsystem.component.ReportScrub
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.playback.analysis.WaveformData

/** The singing line, rolling up as each line starts; long lines shrink a little before they wrap. */
@Composable
internal fun OneLineLyricText(
    line: com.tanos.inami.model.LyricLine?,
    fontSizeSp: Float,
    lineHeightSp: Float,
    maxLines: Int,
    ellipsize: Boolean,
    motion: InamiMotion,
    scaleSpec: FiniteAnimationSpec<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = line,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        transitionSpec = {
            (slideInVertically(motion.spatial()) { height -> height } + fadeIn(motion.effects())) togetherWith
                (slideOutVertically(motion.spatial()) { height -> -height } + fadeOut(motion.fastEffects()))
        },
        contentKey = { it?.startMs },
        label = "oneLineLyric",
    ) { shown ->
        val lyric = shown?.text.orEmpty()
        val lyricScale by animateFloatAsState(
            targetValue = if (lyric.length > 40) (1f - (lyric.length - 40) * 0.006f).coerceIn(0.82f, 1f) else 1f,
            animationSpec = scaleSpec,
            label = "oneLineLyricScale",
        )
        val renderedFontSizeSp = maxOf(14f, fontSizeSp * lyricScale)
        Text(
            text = lyric,
            style = MaterialTheme.typography.titleMedium,
            fontSize = renderedFontSizeSp.sp,
            lineHeight = maxOf(renderedFontSizeSp + 2f, lineHeightSp).sp,
            color = MaterialTheme.colorScheme.primary,
            maxLines = maxLines,
            overflow = if (ellipsize) TextOverflow.Ellipsis else TextOverflow.Clip,
        )
    }
}

@Composable
internal fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekFraction: (Float) -> Unit,
    style: ProgressBarStyle,
    stateStyles: ProgressBarStateStyles,
    isPlaying: Boolean,
    fluid: Boolean,
    modifier: Modifier = Modifier,
    waveform: WaveformData? = null,
    remainingTime: Boolean = false,
    microTransitions: Boolean = false,
    centerContent: @Composable () -> Unit = {},
) {
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    ReportScrub(scrubFraction)
    val livePositionMs = livePlaybackPositionMs(positionMs)
    val sliderValue = scrubFraction ?: playbackFraction(livePositionMs, durationMs)
    val shownPositionMs = if (scrubFraction != null && durationMs > 0L) {
        (durationMs * sliderValue).toLong()
    } else {
        livePositionMs
    }

    Column(modifier = modifier.fillMaxWidth().blocksPlayerDrag()) {
        PlaybackProgressBar(
            progress = sliderValue,
            waveform = waveform,
            onProgressChange = { scrubFraction = it },
            onProgressChangeFinished = {
                onSeekFraction(it)
                scrubFraction = null
            },
            style = style,
            stateStyles = stateStyles,
            isPlaying = isPlaying,
            fluid = fluid,
            isScrubbing = scrubFraction != null,
            microTransitions = microTransitions,
            activeColor = MaterialTheme.colorScheme.primary,
            inactiveColor = MaterialTheme.colorScheme.surfaceVariant,
            canvasHeight = if (
                style == ProgressBarStyle.SPLIT_MARKER ||
                (stateStyles.draggingEnabled && stateStyles.draggingStyle == ProgressBarStyle.SPLIT_MARKER) ||
                (stateStyles.pausedEnabled && stateStyles.pausedStyle == ProgressBarStyle.SPLIT_MARKER)
            ) 44.dp else 36.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val timeStyle = MaterialTheme.typography.labelMedium.tabularFigures()
            val scrubbing = scrubFraction != null
            ProgressTimeText(
                text = formatTime(shownPositionMs),
                style = if (scrubbing) {
                    MaterialTheme.typography.labelMediumEmphasized.tabularFigures()
                } else {
                    timeStyle
                },
                color = if (scrubbing) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animate = microTransitions,
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { centerContent() }
            ProgressTimeText(
                text = if (remainingTime) "\u2212" + formatTime((durationMs - shownPositionMs).coerceAtLeast(0L)) else formatTime(durationMs),
                style = timeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                animate = microTransitions,
            )
        }
    }
}

internal fun PlayerCustomAction.displayLabel(state: PlayerUiState, lyricsShown: Boolean): String = when (this) {
    PlayerCustomAction.LIKE -> state.suggestionAdd?.let { add ->
        if (add.added) "In ${add.playlistName}" else "Add to ${add.playlistName}"
    } ?: if (state.isLiked) "Unlike" else "Like"
    PlayerCustomAction.SLEEP_TIMER -> "Sleep timer"
    PlayerCustomAction.LYRICS -> if (lyricsShown) "Hide lyrics" else "Show lyrics"
    PlayerCustomAction.QUEUE -> "Queue"
    PlayerCustomAction.SHUFFLE -> when {
        state.onlineRadioShuffle -> "Online radio shuffle on"
        state.smartShuffleEnabled && state.shuffleEnabled -> "Smart shuffle on"
        state.smartShuffleEnabled -> "Smart shuffle off"
        state.shuffleEnabled -> "Shuffle on"
        else -> "Shuffle off"
    }
    PlayerCustomAction.REPEAT -> when (state.repeatMode) {
        RepeatMode.OFF -> "Repeat off"
        RepeatMode.ALL -> "Repeat all"
        RepeatMode.ONE -> "Repeat one"
    }
    PlayerCustomAction.COMMENTS -> "Comments"
    PlayerCustomAction.AMBIENCE -> if (state.ambienceOn) "Ambience on" else "Ambience"
}

@Composable
internal fun LyricsSourcesDialog(
    report: com.tanos.inami.model.LyricsSourceReport?,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = { Text("Lyric sources") },
        text = {
            if (report == null || report.attempts.isEmpty()) {
                Text("No lyric sources have been checked for this song yet.")
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    report.chosen?.let {
                        Text("Using $it", style = MaterialTheme.typography.labelLarge)
                    }
                    report.attempts.forEach { attempt ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (attempt.matched) "✓ ${attempt.source}" else attempt.source,
                                color = if (attempt.matched) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text("${attempt.accuracyPercent}%")
                        }
                    }
                }
            }
        },
    )
}
