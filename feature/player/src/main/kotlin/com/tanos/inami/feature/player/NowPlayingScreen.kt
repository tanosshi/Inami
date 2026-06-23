package com.tanos.inami.feature.player

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.MorphingPlayPauseIcon
import com.tanos.inami.feature.lyrics.EmbeddedLyricsPanel
import com.tanos.inami.feature.lyrics.rememberCurrentLyricLine
import com.tanos.inami.feature.lyrics.rememberLyricsAvailable
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.Song

@Composable
fun NowPlayingRoute(
    onNavigateUp: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenLyrics: () -> Unit = {},
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    defaultPlayerLayout: DefaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    fluidProgressEnabled: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val findingDownloadSources by viewModel.findingDownloadSources.collectAsStateWithLifecycle()
    var showSleepSheet by remember { mutableStateOf(false) }

    NowPlayingScreen(
        state = uiState,
        findingDownloadSources = findingDownloadSources,
        onNavigateUp = onNavigateUp,
        onOpenQueue = onOpenQueue,
        onOpenLyrics = onOpenLyrics,
        progressBarStyle = progressBarStyle,
        defaultPlayerLayout = defaultPlayerLayout,
        fluidProgressEnabled = fluidProgressEnabled,
        onPlayPause = viewModel::playPause,
        onSkipNext = viewModel::skipToNext,
        onSkipPrevious = viewModel::skipToPrevious,
        onSeekFraction = viewModel::seekToFraction,
        onToggleShuffle = viewModel::toggleShuffle,
        onCycleRepeat = viewModel::cycleRepeatMode,
        onToggleLike = viewModel::toggleLike,
        onOpenSleepTimer = { showSleepSheet = true },
        modifier = modifier,
    )

    if (showSleepSheet) {
        SleepTimerSheet(
            state = uiState.sleepTimer,
            onStartDuration = { viewModel.startSleepTimer(it); showSleepSheet = false },
            onStartEndOfTrack = { viewModel.startSleepTimerEndOfTrack(); showSleepSheet = false },
            onExtend = viewModel::extendSleepTimer,
            onCancel = { viewModel.cancelSleepTimer(); showSleepSheet = false },
            onDismiss = { showSleepSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    onNavigateUp: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    findingDownloadSources: Boolean = false,
    modifier: Modifier = Modifier,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    defaultPlayerLayout: DefaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    fluidProgressEnabled: Boolean = true,
    lyricsAvailable: Boolean = rememberLyricsAvailable(expectedSongId = state.currentSong?.id),
    currentLyric: String? = rememberCurrentLyricLine(),
    commentButtonEnabled: Boolean = false,
    onOpenComments: () -> Unit = {},
    showBack: Boolean = true,
    showSleepTimer: Boolean = true,
    showLyricsAction: Boolean = true,
    showQueue: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLike: Boolean = true,
    autoArtworkFallback: Boolean = true,
    landscape: Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
) {
    val bottomPrefLayout = defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF
    val currentSongId = state.currentSong?.id
    var showLyrics by rememberSaveable(
        defaultPlayerLayout,
        currentSongId,
        lyricsAvailable,
        autoArtworkFallback,
    ) {
        mutableStateOf(
            if (bottomPrefLayout) {
                if (autoArtworkFallback) {
                    lyricsAvailable
                } else {
                    true
                }
            } else {
                false
            }
        )
    }
    BackHandler(enabled = showLyrics && !bottomPrefLayout) { showLyrics = false }
    val context = LocalContext.current
    LaunchedEffect(findingDownloadSources) {
        if (findingDownloadSources) {
            Toast.makeText(context, "Finding download sources", Toast.LENGTH_SHORT).show()
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            InamiTopBar(
                title = "",
                modifier = Modifier.padding(top = 8.dp),
                onNavigateUp = when {
                    showLyrics && !bottomPrefLayout -> ({ showLyrics = false })
                    showBack -> onNavigateUp
                    else -> null
                },
                actions = {
                    val sleepLabel = state.sleepTimer.remainingLabel()
                    if (showSleepTimer && !bottomPrefLayout) {
                        IconButton(onClick = onOpenSleepTimer) {
                            Icon(
                                imageVector = Icons.Filled.Bedtime,
                                contentDescription = "Sleep timer",
                                tint = if (state.sleepTimerActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    if (showLyricsAction && !bottomPrefLayout) {
                        IconButton(
                            onClick = { showLyrics = !showLyrics },
                            enabled = lyricsAvailable || showLyrics,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lyrics,
                                contentDescription = if (showLyrics) "Hide lyrics" else "Show lyrics",
                                tint = if (showLyrics) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    if (showQueue && !bottomPrefLayout) {
                        IconButton(onClick = onOpenQueue) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Open queue",
                            )
                        }
                    }
                    if (sleepLabel != null && state.sleepTimer is com.tanos.inami.playback.SleepTimerState.Running) {
                        Text(
                            text = sleepLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        val song = state.currentSong
        if (song == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Nothing is playing",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        if (landscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    targetState = showLyrics,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "landscapeArt",
                ) { lyricsVisible ->
                    if (lyricsVisible) {
                        EmbeddedLyricsPanel(
                            modifier = Modifier.fillMaxSize().padding(vertical = 12.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f),
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            ArtworkImage(
                                model = song.artworkUri,
                                contentDescription = "Album art for ${song.title}",
                                modifier = Modifier.fillMaxHeight().aspectRatio(1f),
                                shape = RoundedCornerShape(24.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(24.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (showLike) {
                            IconButton(onClick = onToggleLike, enabled = !findingDownloadSources) {
                                if (findingDownloadSources) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    MorphingLikeIcon(isLiked = state.isLiked, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    SeekBar(
                        progressFraction = state.progressFraction,
                        positionMs = state.positionMs,
                        durationMs = state.durationMs,
                        onSeekFraction = onSeekFraction,
                        style = progressBarStyle,
                        fluid = fluidProgressEnabled,
                    )
                    Spacer(Modifier.height(8.dp))
                    TransportControls(
                        isPlaying = state.isPlaying,
                        isBuffering = state.isStreamingBuffering,
                        hasNext = state.hasNext,
                        hasPrevious = state.hasPrevious,
                        repeatMode = state.repeatMode,
                        shuffleEnabled = state.shuffleEnabled,
                        onPlayPause = onPlayPause,
                        onSkipNext = onSkipNext,
                        onSkipPrevious = onSkipPrevious,
                        onCycleRepeat = onCycleRepeat,
                        onToggleShuffle = onToggleShuffle,
                        showShuffle = showShuffle,
                        showRepeat = showRepeat,
                        showLike = showLike,
                        isLiked = state.isLiked,
                        onToggleLike = onToggleLike,
                        isBottomPref = false,
                    )
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = showLyrics,
                modifier = Modifier.fillMaxWidth().weight(1f),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "bottomPrefLyrics",
            ) { lyricsVisible ->
                if (lyricsVisible) {
                    EmbeddedLyricsPanel(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = if (bottomPrefLayout) 0.dp else 12.dp, bottom = 16.dp),
                        containerColor = if (bottomPrefLayout) {
                            androidx.compose.ui.graphics.Color.Transparent
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f)
                        },
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(top = 16.dp, bottom = 16.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        ArtworkImage(
                            model = song.artworkUri,
                            contentDescription = "Album art for ${song.title}",
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f),
                            shape = RoundedCornerShape(24.dp),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !showLyrics && lyricsAvailable && currentLyric != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    AnimatedContent(
                        targetState = currentLyric.orEmpty(),
                        transitionSpec = {
                            (slideInVertically { height -> height } + fadeIn()) togetherWith
                                (slideOutVertically { height -> -height } + fadeOut())
                        },
                        label = "bottomPrefLyric",
                    ) { lyric ->
                        Text(
                            text = lyric,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(if (bottomPrefLayout) 4.dp else 10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = if (bottomPrefLayout) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        textAlign = if (bottomPrefLayout) TextAlign.Center else TextAlign.Start,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        textAlign = if (bottomPrefLayout) TextAlign.Center else TextAlign.Start,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (commentButtonEnabled && !bottomPrefLayout) {
                    IconButton(onClick = onOpenComments) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Comment,
                            contentDescription = "Comments",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showLike && !bottomPrefLayout) {
                    IconButton(onClick = onToggleLike, enabled = !findingDownloadSources) {
                        if (findingDownloadSources) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            MorphingLikeIcon(
                                isLiked = state.isLiked,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.size(if (bottomPrefLayout) 8.dp else 16.dp))

            SeekBar(
                progressFraction = state.progressFraction,
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                onSeekFraction = onSeekFraction,
                style = progressBarStyle,
                fluid = fluidProgressEnabled,
            )

            Spacer(Modifier.size(8.dp))

            TransportControls(
                isPlaying = state.isPlaying,
                isBuffering = state.isStreamingBuffering,
                hasNext = state.hasNext,
                hasPrevious = state.hasPrevious,
                repeatMode = state.repeatMode,
                shuffleEnabled = state.shuffleEnabled,
                onPlayPause = onPlayPause,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                onCycleRepeat = onCycleRepeat,
                onToggleShuffle = onToggleShuffle,
                showShuffle = showShuffle,
                showRepeat = showRepeat,
                showLike = showLike,
                isLiked = state.isLiked,
                onToggleLike = onToggleLike,
                isBottomPref = bottomPrefLayout,
            )

            if (bottomPrefLayout) {
                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showShuffle) IconButton(onClick = onToggleShuffle) {
                        Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle")
                    }
                    if (showLyricsAction) IconButton(
                        onClick = { if (lyricsAvailable) showLyrics = true },
                        enabled = lyricsAvailable,
                    ) {
                        Icon(Icons.Filled.Lyrics, contentDescription = "Lyrics")
                    }
                    if (showSleepTimer) IconButton(onClick = onOpenSleepTimer) {
                        Icon(Icons.Filled.Bedtime, contentDescription = "Sleep timer")
                    }
                    if (showQueue) IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Queue")
                    }
                    if (commentButtonEnabled) IconButton(onClick = onOpenComments) {
                        Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = "Comments")
                    }
                    IconButton(onClick = {}) {
                        Icon(Icons.Filled.MoreHoriz, contentDescription = "More")
                    }
                }
                Spacer(Modifier.height(24.dp))
            } else {
                Spacer(Modifier.height(88.dp))
            }
        }
    }
}

@Composable
private fun SeekBar(
    progressFraction: Float,
    positionMs: Long,
    durationMs: Long,
    onSeekFraction: (Float) -> Unit,
    style: ProgressBarStyle,
    fluid: Boolean,
    modifier: Modifier = Modifier,
) {
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val sliderValue = scrubFraction ?: progressFraction
    val shownPositionMs = if (scrubFraction != null && durationMs > 0L) {
        (durationMs * sliderValue).toLong()
    } else {
        positionMs
    }

    Column(modifier = modifier.fillMaxWidth()) {
        PlaybackProgressBar(
            progress = sliderValue,
            onProgressChange = { scrubFraction = it },
            onProgressChangeFinished = {
                onSeekFraction(it)
                scrubFraction = null
            },
            style = style,
            fluid = fluid,
            isScrubbing = scrubFraction != null,
            activeColor = MaterialTheme.colorScheme.primary,
            inactiveColor = MaterialTheme.colorScheme.surfaceVariant,
            canvasHeight = if (style == ProgressBarStyle.SPLIT_MARKER) 44.dp else 36.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTime(shownPositionMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun TransportControls(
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
    isBottomPref: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isBottomPref && showLike) {
            IconButton(onClick = onToggleLike) {
                MorphingLikeIcon(isLiked = isLiked, modifier = Modifier.size(24.dp))
            }
        } else if (showShuffle) {
            ToggleIcon(
                icon = Icons.Filled.Shuffle,
                contentDescription = "Shuffle",
                active = shuffleEnabled,
                onClick = onToggleShuffle,
            )
        } else {
            Spacer(Modifier.size(48.dp))
        }

        IconButton(onClick = onSkipPrevious, enabled = hasPrevious) {
            Icon(
                imageVector = Icons.Filled.SkipPrevious,
                contentDescription = "Previous",
                modifier = Modifier.size(36.dp),
            )
        }

        FilledIconButton(
            onClick = onPlayPause,
            modifier = Modifier.size(if (isBottomPref) 66.dp else 72.dp),
            shape = if (isBottomPref) RoundedCornerShape(20.dp) else androidx.compose.foundation.shape.CircleShape,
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
                MorphingPlayPauseIcon(
                    isPlaying = isPlaying,
                    modifier = Modifier.size(40.dp),
                )
            }
        }

        IconButton(onClick = onSkipNext, enabled = hasNext) {
            Icon(
                imageVector = Icons.Filled.SkipNext,
                contentDescription = "Next",
                modifier = Modifier.size(36.dp),
            )
        }

        if (showRepeat) {
            val (repeatIcon, repeatActive) = when (repeatMode) {
                RepeatMode.OFF -> Icons.Filled.Repeat to false
                RepeatMode.ALL -> Icons.Filled.Repeat to true
                RepeatMode.ONE -> Icons.Filled.RepeatOne to true
            }
            ToggleIcon(
                icon = repeatIcon,
                contentDescription = "Repeat mode: ${repeatMode.name.lowercase()}",
                active = repeatActive,
                onClick = onCycleRepeat,
            )
        } else {
            Spacer(Modifier.size(48.dp))
        }
    }
}

@Composable
private fun MorphingLikeIcon(
    isLiked: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = isLiked,
        modifier = modifier.semantics {
            contentDescription = if (isLiked) "Unlike" else "Like"
        },
        transitionSpec = {
            (fadeIn(tween(45)) + scaleIn(
                initialScale = 0.6f,
                animationSpec = tween(120, easing = FastOutSlowInEasing),
            )) togetherWith (fadeOut(tween(45)) + scaleOut(
                targetScale = 0.85f,
                animationSpec = tween(70),
            ))
        },
        label = "likePop",
    ) { liked ->
        Icon(
            imageVector = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = null,
            tint = if (liked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun ToggleIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NowPlayingScreenPreview() {
    val sampleSong = Song(
        id = 1L,
        title = "Sample Song",
        artist = "Sample Artist",
        album = "Sample Album",
        durationMs = 210_000L,
        sourceUri = ""
    )
    val sampleState = PlayerUiState(
        playback = PlaybackState(
            currentSong = sampleSong,
            isPlaying = true,
            positionMs = 45_000L,
            durationMs = 210_000L,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = false
        ),
        isLiked = true
    )

    InamiTheme {
        NowPlayingScreen(
            state = sampleState,
            onNavigateUp = {},
            onOpenQueue = {},
            onOpenLyrics = {},
            onPlayPause = {},
            onSkipNext = {},
            onSkipPrevious = {},
            onSeekFraction = {},
            onToggleShuffle = {},
            onCycleRepeat = {},
            onToggleLike = {},
            onOpenSleepTimer = {},
            lyricsAvailable = true,
            currentLyric = "This is a sample lyric line",
        )
    }
}
