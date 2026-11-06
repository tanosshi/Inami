package com.tanos.inami.feature.shell.uipresets

import android.content.Intent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HERO_ARTWORK_REQUEST_PX
import com.tanos.inami.designsystem.component.SongSwipeContainer
import com.tanos.inami.designsystem.component.SwipeSkipDirection
import com.tanos.inami.feature.lyrics.EmbeddedLyricsPanel
import com.tanos.inami.feature.lyrics.rememberLyricsAvailable
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.ambience.AmbienceSheet
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.feature.player.QueueSheet
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.Song
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.designsystem.LocalHapticController




@Composable
internal fun PresetQueueSheet(state: PlayerUiState, viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    QueueSheet(
        state = state,
        onDismiss = onDismiss,
        onPlayIndex = viewModel::playQueueIndex,
        onMove = viewModel::moveQueueItem,
        onRemove = viewModel::removeQueueItem,
        onRetryRadio = viewModel::retrySongRadio,
        onKeepPlaying = viewModel::dismissSongRadio,
        onToggleShuffle = viewModel::toggleShuffle,
        onCycleRepeat = viewModel::cycleRepeatMode,
    )
}

@Composable
fun DiscodPlayerSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    showLike: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    showSleepTimer: Boolean = true,
    shrinkCoverOnPause: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    val findingDownloadSources by viewModel.findingDownloadSources.collectAsStateWithLifecycle()
    val song = state.currentSong
    val tint = rememberArtworkTint(song?.artworkUri, MaterialTheme.colorScheme.surface)
    val isLyricsAvailable = rememberLyricsAvailable()

    DiscodPlayerSheetContent(
        state = state,
        findingDownloadSources = findingDownloadSources,
        tintColor = tint,
        isLyricsAvailable = isLyricsAvailable && showLyrics,
        onClose = onClose,
        onToggleLike = viewModel::toggleLike,
        onSeekFraction = viewModel::seekToFraction,
        onToggleShuffle = viewModel::toggleShuffle,
        onSkipToPrevious = viewModel::skipToPrevious,
        onPlayPause = viewModel::playPause,
        onSkipToNext = viewModel::skipToNext,
        onCycleRepeatMode = viewModel::cycleRepeatMode,
        onCancelSleepTimer = viewModel::cancelSleepTimer,
        onStartSleepTimerEndOfTrack = viewModel::startSleepTimerEndOfTrack,
        modifier = modifier,
        progressBarStyle = progressBarStyle,
        progressBarStateStyles = progressBarStateStyles,
        fluidProgressEnabled = fluidProgressEnabled,
        showLike = showLike,
        showShuffle = showShuffle,
        showRepeat = showRepeat,
        showLyrics = showLyrics,
        showQueue = showQueue,
        showSleepTimer = showSleepTimer,
        shrinkCoverOnPause = shrinkCoverOnPause,
        onOpenQueue = { showQueueSheet = true },
    )
    if (showQueueSheet) PresetQueueSheet(state, viewModel) { showQueueSheet = false }
}

@Composable
fun DiscodPlayerSheetContent(
    state: PlayerUiState,
    findingDownloadSources: Boolean = false,
    tintColor: Color,
    isLyricsAvailable: Boolean,
    onClose: () -> Unit,
    onToggleLike: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onStartSleepTimerEndOfTrack: () -> Unit,
    modifier: Modifier = Modifier,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    showLike: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    showSleepTimer: Boolean = true,
    shrinkCoverOnPause: Boolean = true,
    onOpenQueue: () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }
    val coverIsShrunk = shrinkCoverOnPause && !state.isPlaying
    val motion = InamiMotion.current
    val coverFraction by animateFloatAsState(
        targetValue = if (coverIsShrunk) 0.47f else 0.80f,
        animationSpec = motion.spatial(),
        label = "discodCoverFraction",
    )
    val coverTopOffset by animateDpAsState(
        targetValue = if (coverIsShrunk) 29.dp else 0.dp,
        animationSpec = motion.spatial(),
        label = "discodCoverTopOffset",
    )
    val titleTopPadding by animateDpAsState(
        targetValue = if (coverIsShrunk) 30.dp else 20.dp,
        animationSpec = motion.spatial(),
        label = "discodTitleTopPadding",
    )

    val gradientBottom = lerp(tintColor, Color.Black, 0.58f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Black,
                    0.48f to Color.Black,
                    1.0f to gradientBottom,
                ),
            )
    ) {
        AsyncImage(
            model = song?.artworkUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.22f
                    scaleY = 1.22f
                }
                .blur(92.dp)
                .alpha(0.36f),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black,
                        0.48f to Color.Black,
                        0.64f to Color.Black.copy(alpha = 0.72f),
                        1.0f to Color.Black.copy(alpha = 0.38f),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 49.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { haptic.sectionClose(); onClose() },
                modifier = Modifier.padding(start = 10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.symbol_keyboard_arrow_down),
                    contentDescription = "Close",
                    tint = Color.White
                )
            }
            if (lyricsExpanded) {
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = song?.title ?: "Nothing is playing",
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { haptic.quickClick(); lyricsExpanded = false }) {
                    Icon(
                        painter = painterResource(R.drawable.symbol_lyrics),
                        contentDescription = "Hide lyrics",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
                Icon(
                    painter = painterResource(R.drawable.symbol_picture_in_picture_alt),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Icon(
                    painter = painterResource(R.drawable.symbol_volume_up),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Icon(
                    painter = painterResource(R.drawable.symbol_equalizer),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(6.dp))
                var menuOpen by remember { mutableStateOf(false) }
                var ambienceOpen by remember { mutableStateOf(false) }
                if (ambienceOpen) AmbienceSheet(onDismiss = { ambienceOpen = false })
                Box {
                    IconButton(
                        onClick = { haptic.quickClick(); menuOpen = true },
                        modifier = Modifier.padding(end = 10.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_more_vert),
                            contentDescription = "More",
                            tint = Color.White
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (lyricsExpanded) "Hide lyrics" else "Show lyrics") },
                            onClick = { haptic.quickClick(); menuOpen = false; lyricsExpanded = !lyricsExpanded },
                        )
                        DropdownMenuItem(
                            text = { Text("Ambience") },
                            onClick = { haptic.quickClick(); menuOpen = false; ambienceOpen = true },
                        )
                        if (showSleepTimer) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (state.sleepTimerActive) "Cancel sleep timer" else "Sleep at end of track",
                                    )
                                },
                                onClick = {
                                    haptic.quickClick()
                                    menuOpen = false
                                    if (state.sleepTimerActive) {
                                        onCancelSleepTimer()
                                    } else {
                                        onStartSleepTimerEndOfTrack()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (!lyricsExpanded) {
            Spacer(Modifier.height(coverTopOffset))
            SongSwipeContainer(
                nextSong = state.playback.visualNextSong(),
                previousSong = state.playback.visualPreviousSong(),
                currentSong = song,
                onCommit = { direction ->
                    if (direction == SwipeSkipDirection.NEXT) onSkipToNext() else onSkipToPrevious()
                },
                modifier = Modifier
                    .fillMaxWidth(coverFraction)
                    .widthIn(max = 380.dp)
                    .aspectRatio(1f),
                previewContent = { preview -> PresetCoverSwipePreview(preview, RoundedCornerShape(26.dp)) },
            ) { song ->
                ArtworkImage(
                    model = song?.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(26.dp),
                    requestSizePx = HERO_ARTWORK_REQUEST_PX,
                )
            }

            Text(
                text = song?.title ?: "Nothing is playing",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                fontWeight = FontWeight.Normal,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = titleTopPadding),
            )
            Text(
                text = song?.artist.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            Crossfade(
                targetState = lyricsExpanded,
                animationSpec = motion.fastEffects(),
                label = "discodLyrics",
            ) { expanded ->
                if (expanded) {
                    EmbeddedLyricsPanel(
                        modifier = Modifier.fillMaxSize(),
                        textColor = Color.White,
                        accentColor = MaterialTheme.colorScheme.primary,
                        containerColor = Color.Transparent,
                    )
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }

        if (!lyricsExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showQueue) {
                    IconButton(onClick = { haptic.sectionOpen(); onOpenQueue() }) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_queue_music),
                            contentDescription = "Queue",
                            tint = Color.White
                        )
                    }
                } else if (showLyrics && isLyricsAvailable) {
                    IconButton(onClick = { haptic.quickClick(); lyricsExpanded = !lyricsExpanded }) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_lyrics),
                            contentDescription = "Lyrics",
                            tint = Color.White
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }

                if (showLike) {
                    IconButton(onClick = { haptic.raindropSplashClean(); onToggleLike() }, enabled = !findingDownloadSources) {
                        if (findingDownloadSources) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(
                                painter = painterResource(
                                    if (state.isLiked) R.drawable.symbol_favorite_fill
                                    else R.drawable.symbol_favorite
                                ),
                                contentDescription = "Favourite",
                                tint = Color.White,
                            )
                        }
                    }
                    IconButton(onClick = { haptic.raindropSplashClean(); onToggleLike() }, enabled = !state.isLiked && !findingDownloadSources) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_add),
                            contentDescription = "Add to favourites",
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        PresetSeekBar(
            state = state,
            onSeekFraction = onSeekFraction,
            activeColor = Color.White,
            inactiveColor = Color.White.copy(alpha = 0.35f),
            labelColor = Color.White,
            style = progressBarStyle,
            stateStyles = progressBarStateStyles,
            fluid = fluidProgressEnabled,
            canvasHeight = 30.dp,
            roundedTrackWidth = 2.5.dp,
            roundedThumbRadius = 7.dp,
            progressOffsetY = 6.dp,
            modifier = Modifier.padding(horizontal = 27.dp),
        )

        Spacer(Modifier.height(17.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showShuffle) {
                IconButton(onClick = { haptic.raindropSplashClean(); onToggleShuffle() }) {
                    Icon(
                        painter = painterResource(
                            if (state.shuffleEnabled) R.drawable.symbol_shuffle_on
                            else R.drawable.symbol_shuffle
                        ),
                        contentDescription = "Shuffle",
                        tint = Color.White
                    )
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
            IconButton(onClick = { haptic.raindropSplashClean(); onSkipToPrevious() }, enabled = state.hasPrevious) {
                Icon(
                    painter = painterResource(R.drawable.symbol_skip_previous_fill),
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            IconButton(onClick = { haptic.raindropSplashClean(); onPlayPause() }, modifier = Modifier.size(48.dp)) {
                DiscodPlayIcon(state = state, size = 34.dp, tint = Color.White)
            }
            IconButton(onClick = { haptic.raindropSplashClean(); onSkipToNext() }, enabled = state.hasNext) {
                Icon(
                    painter = painterResource(R.drawable.symbol_skip_next_fill),
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            if (showRepeat) {
                val repeatIcon = when (state.repeatMode) {
                    RepeatMode.OFF -> R.drawable.symbol_repeat
                    RepeatMode.ALL -> R.drawable.symbol_repeat_on
                    RepeatMode.ONE -> R.drawable.symbol_repeat_one_on
                }
                IconButton(onClick = { haptic.raindropSplashClean(); onCycleRepeatMode() }) {
                    Icon(
                        painter = painterResource(repeatIcon),
                        contentDescription = "Repeat",
                        tint = Color.White
                    )
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
        }
    }
}
}

/** Incoming cover shown while swiping a preset player's artwork. */
@Composable
internal fun PresetCoverSwipePreview(song: Song, shape: RoundedCornerShape) {
    ArtworkImage(
        model = song.artworkUri,
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        shape = shape,
        crossfade = false,
        requestSizePx = HERO_ARTWORK_REQUEST_PX,
    )
}

@Composable
private fun DiscodPlayIcon(
    state: PlayerUiState,
    size: Dp,
    tint: Color,
) {
    if (state.isStreamingBuffering) {
        CircularProgressIndicator(
            modifier = Modifier.size(size * 0.82f),
            color = tint,
            strokeWidth = 3.dp,
        )
    } else {
        Icon(
            painter = painterResource(
                if (state.isPlaying) R.drawable.symbol_pause_fill
                else R.drawable.symbol_play_arrow_fill
            ),
            contentDescription = if (state.isPlaying) "Pause" else "Play",
            tint = tint,
            modifier = Modifier.size(size),
        )
    }
}


internal fun android.content.Context.shareSong(song: Song?) {
    val current = song ?: return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "${current.title} — ${current.artist}")
    }
    startActivity(Intent.createChooser(send, "Share song"))
}


@Composable
private fun PresetSeekBar(
    state: PlayerUiState,
    onSeekFraction: (Float) -> Unit,
    activeColor: Color,
    inactiveColor: Color,
    labelColor: Color,
    style: ProgressBarStyle,
    stateStyles: ProgressBarStateStyles,
    fluid: Boolean,
    canvasHeight: Dp = 36.dp,
    roundedTrackWidth: Dp = 7.dp,
    roundedThumbRadius: Dp = 7.dp,
    progressOffsetY: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val sliderValue = scrubFraction ?: state.progressFraction
    Column(modifier = modifier.fillMaxWidth()) {
        PlaybackProgressBar(
            progress = sliderValue,
            onProgressChange = { scrubFraction = it },
            onProgressChangeFinished = {
                onSeekFraction(it)
                scrubFraction = null
            },
            style = style,
            stateStyles = stateStyles,
            isPlaying = state.isPlaying,
            fluid = fluid,
            isScrubbing = scrubFraction != null,
            activeColor = activeColor,
            inactiveColor = inactiveColor,
            canvasHeight = if (
                style == ProgressBarStyle.SPLIT_MARKER ||
                (stateStyles.draggingEnabled && stateStyles.draggingStyle == ProgressBarStyle.SPLIT_MARKER) ||
                (stateStyles.pausedEnabled && stateStyles.pausedStyle == ProgressBarStyle.SPLIT_MARKER)
            ) 44.dp else canvasHeight,
            roundedTrackWidth = roundedTrackWidth,
            roundedThumbRadius = roundedThumbRadius,
            modifier = Modifier.offset(y = progressOffsetY),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatMs(
                    if (scrubFraction != null && state.durationMs > 0L) {
                        (state.durationMs * sliderValue).toLong()
                    } else {
                        state.positionMs
                    },
                ),
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
            )
            Text(
                text = formatMs(state.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
            )
        }
    }
}

internal fun formatMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}


@Preview
@Composable
private fun DiscodPlayerSheetPreview() {
    val sampleSong = Song(
        id = 3L,
        title = "Ditto",
        artist = "NewJeans",
        album = "New Jeans 'OMG'",
        durationMs = 186_000L,
        sourceUri = "content://media/3",
        artworkUri = "https://example.com/artwork3.jpg"
    )
    val sampleState = PlayerUiState(
        playback = PlaybackState(
            currentSong = sampleSong,
            isPlaying = false,
            positionMs = 120_000L,
            durationMs = 186_000L,
            repeatMode = RepeatMode.ONE,
            shuffleEnabled = false
        ),
        isLiked = true
    )

    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.DISCOD), darkTheme = true) {
        DiscodPlayerSheetContent(
            state = sampleState,
            tintColor = Color(0xFF2196F3), // Ultra Vibrant Blue
            isLyricsAvailable = true,
            onClose = {},
            onToggleLike = {},
            onSeekFraction = {},
            onToggleShuffle = {},
            onSkipToPrevious = {},
            onPlayPause = {},
            onSkipToNext = {},
            onCycleRepeatMode = {},
            onCancelSleepTimer = {},
            onStartSleepTimerEndOfTrack = {}
        )
    }
}
