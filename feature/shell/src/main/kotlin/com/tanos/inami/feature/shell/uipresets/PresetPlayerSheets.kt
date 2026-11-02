package com.tanos.inami.feature.shell.uipresets

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import coil3.compose.AsyncImagePainter
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HERO_ARTWORK_REQUEST_PX
import com.tanos.inami.designsystem.component.SongSwipeContainer
import com.tanos.inami.designsystem.component.SwipeSkipDirection
import com.tanos.inami.feature.shell.RichCommentText
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.lyrics.EmbeddedLyricsPanel
import com.tanos.inami.feature.lyrics.LyricsUiState
import com.tanos.inami.feature.lyrics.LyricsViewModel
import com.tanos.inami.feature.lyrics.YoutubeLyricsHeader
import com.tanos.inami.feature.lyrics.YoutubeLyricsPanel
import com.tanos.inami.feature.lyrics.rememberCurrentLyricLine
import com.tanos.inami.feature.lyrics.rememberLyricsAvailable
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.ambience.AmbienceSheet
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.feature.player.QueueSheet
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ThemePresetId
import java.util.Locale
import com.tanos.inami.designsystem.LocalHapticController



@Composable
fun ImmersingPlayerSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    showLike: Boolean = true,
    showShuffle: Boolean = true,
    showSleepTimer: Boolean = true,
    showShare: Boolean = true,
    showLyrics: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val findingDownloadSources by viewModel.findingDownloadSources.collectAsStateWithLifecycle()

    val currentLine = rememberCurrentLyricLine()
    val isLyricsAvailable = rememberLyricsAvailable()

    ImmersingPlayerSheetContent(
        state = state,
        findingDownloadSources = findingDownloadSources,
        lyricsLine = currentLine,
        isLyricsAvailable = isLyricsAvailable && showLyrics,
        onClose = onClose,
        onToggleLike = viewModel::toggleLike,
        onSeekFraction = viewModel::seekToFraction,
        onToggleShuffle = viewModel::toggleShuffle,
        onSkipToPrevious = viewModel::skipToPrevious,
        onPlayPause = viewModel::playPause,
        onSkipToNext = viewModel::skipToNext,
        onCancelSleepTimer = viewModel::cancelSleepTimer,
        onStartSleepTimerEndOfTrack = viewModel::startSleepTimerEndOfTrack,
        modifier = modifier,
        animationSpeed = animationSpeed,
        progressBarStyle = progressBarStyle,
        progressBarStateStyles = progressBarStateStyles,
        fluidProgressEnabled = fluidProgressEnabled,
        showLike = showLike,
        showShuffle = showShuffle,
        showSleepTimer = showSleepTimer,
        showShare = showShare,
        showLyrics = showLyrics,
    )
}

@Composable
fun ImmersingPlayerSheetContent(
    state: PlayerUiState,
    findingDownloadSources: Boolean = false,
    lyricsLine: com.tanos.inami.model.LyricLine?,
    isLyricsAvailable: Boolean,
    onClose: () -> Unit,
    onToggleLike: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onStartSleepTimerEndOfTrack: () -> Unit,
    modifier: Modifier = Modifier,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    showLike: Boolean = true,
    showShuffle: Boolean = true,
    showSleepTimer: Boolean = true,
    showShare: Boolean = true,
    showLyrics: Boolean = true,
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong
    val context = LocalContext.current
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        ImmersingArtworkBackdrop(song)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.30f),
                            Color.Black.copy(alpha = 0.55f),
                            Color.Black.copy(alpha = 0.92f),
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.60f), Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp)
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.55f)),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .padding(bottom = 15.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { haptic.sectionClose(); onClose() }) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close", tint = Color.White)
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "PLAYING FROM YOUR LIBRARY",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 1,
                    )
                    Text(
                        text = song?.album?.takeIf { it.isNotBlank() } ?: "All tracks",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                var menuOpen by remember { mutableStateOf(false) }
                var songOptionsOpen by remember { mutableStateOf(false) }
                var ambienceOpen by remember { mutableStateOf(false) }
                if (ambienceOpen) AmbienceSheet(onDismiss = { ambienceOpen = false })
                Box {
                    IconButton(onClick = { haptic.quickClick(); menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Song options") },
                            onClick = { haptic.quickClick(); menuOpen = false; songOptionsOpen = true },
                        )
                        if (showLyrics) {
                            DropdownMenuItem(
                                text = { Text(if (lyricsExpanded) "Hide lyrics" else "Show lyrics") },
                                onClick = { haptic.quickClick(); menuOpen = false; lyricsExpanded = !lyricsExpanded },
                            )
                        }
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
                    state.currentSong?.let { song ->
                        if (songOptionsOpen) {
                            SongActionsSheet(
                                song = song,
                                onDismiss = { songOptionsOpen = false },
                                onOpenArtist = {},
                                onOpenAlbum = {},
                                onOpenProperties = {},
                            )
                        }
                    }
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                Crossfade(
                    targetState = lyricsExpanded,
                    animationSpec = animationSpeed.crossfadeSpec(),
                    label = "immersingLyrics",
                ) { expanded ->
                    if (expanded) {
                        EmbeddedLyricsPanel(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 8.dp),
                            textColor = Color.White,
                            accentColor = MaterialTheme.colorScheme.primary,
                            containerColor = Color.Black.copy(alpha = 0.35f),
                        )
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            var visibleLyric by remember { mutableStateOf<String?>(null) }
                            LaunchedEffect(lyricsLine) {
                                if (lyricsLine != null) {
                                    visibleLyric = null
                                    kotlinx.coroutines.delay(50)
                                    visibleLyric = lyricsLine.text.takeIf { it.isNotBlank() }
                                } else {
                                    visibleLyric = null
                                }
                            }
                            AnimatedContent(
                                targetState = visibleLyric,
                                transitionSpec = {
                                    (slideInVertically { it } + fadeIn()) togetherWith
                                        (slideOutVertically { -it } + fadeOut())
                                },
                                label = "immersingLiveLyric",
                                modifier = Modifier.align(Alignment.BottomStart),
                            ) { line ->
                                if (line != null) {
                                    Surface(
                                        onClick = { haptic.quickClick(); lyricsExpanded = true },
                                        color = Color.Transparent,
                                    ) {
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 12.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SongSwipeContainer(
                    nextSong = state.playback.visualNextSong(),
                    previousSong = state.playback.visualPreviousSong(),
                    currentSong = song,
                    onCommit = { direction ->
                        if (direction == SwipeSkipDirection.NEXT) onSkipToNext() else onSkipToPrevious()
                    },
                    modifier = Modifier.weight(1f),
                    previewContent = { preview -> ImmersingSongRow(preview) },
                ) { song -> ImmersingSongRow(song) }
                if (showLike) {
                    IconButton(onClick = { haptic.raindropSplashClean(); onToggleLike() }, enabled = !findingDownloadSources) {
                        if (findingDownloadSources) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.symbol_favorite),
                                contentDescription = if (state.isLiked) "In your library" else "Add to library",
                                tint = if (state.isLiked) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            PresetSeekBar(
                state = state,
                onSeekFraction = onSeekFraction,
                activeColor = Color.White,
                inactiveColor = Color.White.copy(alpha = 0.3f),
                labelColor = Color.White.copy(alpha = 0.7f),
                style = progressBarStyle,
                stateStyles = progressBarStateStyles,
                fluid = fluidProgressEnabled,
                canvasHeight = 28.dp,
                roundedTrackWidth = 4.dp,
                roundedThumbRadius = 4.dp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showShuffle) {
                    ImmersingToggleIcon(
                        iconRes = R.drawable.symbol_shuffle,
                        contentDescription = "Shuffle",
                        active = state.shuffleEnabled,
                        activeTint = MaterialTheme.colorScheme.primary,
                        inactiveTint = Color.White.copy(alpha = 0.8f),
                        onClick = { haptic.raindropSplashClean(); onToggleShuffle() },
                    )
                } else {
                    Spacer(Modifier.size(48.dp))
                }
                IconButton(onClick = { haptic.raindropSplashClean(); onSkipToPrevious() }, enabled = state.hasPrevious) {
                    Icon(
                        painter = painterResource(R.drawable.symbol_skip_previous_fill),
                        contentDescription = "Previous",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                FilledIconButton(
                    onClick = { haptic.raindropSplashClean(); onPlayPause() },
                    modifier = Modifier.size(64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                ) {
                    PresetPlayIcon(state = state, size = 36.dp, tint = Color.Black)
                }
                IconButton(onClick = { haptic.raindropSplashClean(); onSkipToNext() }, enabled = state.hasNext) {
                    Icon(
                        painter = painterResource(R.drawable.symbol_skip_next_fill),
                        contentDescription = "Next",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                if (showSleepTimer) {
                    ImmersingToggleIcon(
                        iconRes = R.drawable.symbol_bedtime,
                        contentDescription = "Sleep timer",
                        active = state.sleepTimerActive,
                        activeTint = MaterialTheme.colorScheme.primary,
                        inactiveTint = Color.White.copy(alpha = 0.8f),
                        onClick = {
                            haptic.quickClick()
                            if (state.sleepTimerActive) {
                                onCancelSleepTimer()
                            } else {
                                onStartSleepTimerEndOfTrack()
                            }
                        },
                    )
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.symbol_devices),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 14.dp).size(14.dp),
                )
                Spacer(Modifier.weight(1f))
                if (showShare) {
                    IconButton(onClick = { haptic.quickClick(); context.shareSong(song) }) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_share),
                            contentDescription = "Share",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                if (showLyrics) {
                    ImmersingToggleIcon(
                        iconRes = R.drawable.symbol_lyrics,
                        contentDescription = "Lyrics",
                        active = isLyricsAvailable,
                        activeTint = MaterialTheme.colorScheme.primary,
                        inactiveTint = Color.White.copy(alpha = 0.8f),
                        onClick = { haptic.quickClick(); lyricsExpanded = !lyricsExpanded },
                    )
                }
            }
        }
    }
}

@Composable
private fun ImmersingSongRow(song: Song?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ArtworkImage(
            model = song?.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(4.dp),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                text = song?.title ?: "Nothing is playing",
                style = MaterialTheme.typography.titleLarge,
                fontSize = 20.sp,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song?.artist.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ImmersingArtworkBackdrop(song: Song?) {
    var artworkUnusable by remember(song?.artworkUri) { mutableStateOf(false) }
    val showFallback = song?.artworkUri == null || artworkUnusable
    if (!showFallback) {
        AsyncImage(
            model = song?.artworkUri,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onState = { imageState ->
                when (imageState) {
                    is AsyncImagePainter.State.Success -> {
                        val size = imageState.painter.intrinsicSize
                        if (size.width < 256f || size.height < 256f) artworkUnusable = true
                    }
                    is AsyncImagePainter.State.Error -> artworkUnusable = true
                    else -> Unit
                }
            },
        )
    }
    if (showFallback) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                            Color.Black,
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.18f),
                modifier = Modifier.fillMaxSize(0.4f),
            )
        }
    }
}


@Composable
fun ClassicPlayerSheet(
    onClose: () -> Unit,
    avatarUrl: String? = null,
    profileLetter: String = "I",
    modifier: Modifier = Modifier,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    showLike: Boolean = true,
    showComments: Boolean = true,
    autoLoadComments: Boolean = true,
    allowManualCommentFetch: Boolean = true,
    showCommentProfilePictures: Boolean = true,
    showShare: Boolean = true,
    showDownload: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
    commentsViewModel: YtmCommentsViewModel = hiltViewModel(),
    lyricsViewModel: LyricsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    val findingDownloadSources by viewModel.findingDownloadSources.collectAsStateWithLifecycle()
    val commentsState by commentsViewModel.state.collectAsStateWithLifecycle()
    val lyricsState by lyricsViewModel.uiState.collectAsStateWithLifecycle()
    val lyricsPositionMs = lyricsViewModel.positionMs.collectAsStateWithLifecycle()
    val lyricsClock = com.tanos.inami.feature.lyrics.rememberLyricsPlaybackClock(lyricsViewModel)

    val isLyricsAvailable = rememberLyricsAvailable(lyricsViewModel)

    val tint = rememberArtworkTint(state.currentSong?.artworkUri, MaterialTheme.colorScheme.surface)

    ClassicPlayerSheetContent(
        state = state,
        findingDownloadSources = findingDownloadSources,
        commentsState = commentsState,
        lyricsUiState = lyricsState,
        lyricsPositionMs = lyricsPositionMs,
        lyricsClock = lyricsClock,
        isLyricsAvailable = isLyricsAvailable && showLyrics,
        tintColor = tint,
        onClose = onClose,
        avatarUrl = avatarUrl,
        profileLetter = profileLetter,
        onToggleLike = viewModel::toggleLike,
        onSeekFraction = viewModel::seekToFraction,
        onSeekTo = viewModel::seekTo,
        onToggleShuffle = viewModel::toggleShuffle,
        onSkipToPrevious = viewModel::skipToPrevious,
        onPlayPause = viewModel::playPause,
        onSkipToNext = viewModel::skipToNext,
        onCycleRepeatMode = viewModel::cycleRepeatMode,
        onDownload = viewModel::downloadCurrentSong,
        onLoadComments = { songId, artist, title, sourceUrl ->
            commentsViewModel.load(songId, artist, title, sourceUrl)
        },
        onLyricsTogglePlayPause = lyricsViewModel::onTogglePlayPause,
        onLyricsSeek = lyricsViewModel::onSeek,
        onLyricsLoad = lyricsViewModel::onLoad,
        modifier = modifier,
        progressBarStyle = progressBarStyle,
        progressBarStateStyles = progressBarStateStyles,
        fluidProgressEnabled = fluidProgressEnabled,
        showLike = showLike,
        showComments = showComments,
        autoLoadComments = autoLoadComments,
        allowManualCommentFetch = allowManualCommentFetch,
        showCommentProfilePictures = showCommentProfilePictures,
        showShare = showShare,
        showDownload = showDownload,
        showShuffle = showShuffle,
        showRepeat = showRepeat,
        showLyrics = showLyrics,
        showQueue = showQueue,
        onOpenQueue = { showQueueSheet = true },
    )
    if (showQueueSheet) PresetQueueSheet(state, viewModel) { showQueueSheet = false }
}

@Composable
private fun PresetQueueSheet(state: PlayerUiState, viewModel: PlayerViewModel, onDismiss: () -> Unit) {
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
fun ClassicPlayerSheetContent(
    state: PlayerUiState,
    findingDownloadSources: Boolean = false,
    commentsState: YtmCommentsUi,
    lyricsUiState: LyricsUiState,
    lyricsPositionMs: State<Long>,
    lyricsClock: com.tanos.inami.feature.lyrics.LyricsPlaybackClock? = null,
    isLyricsAvailable: Boolean,
    tintColor: Color,
    onClose: () -> Unit,
    avatarUrl: String? = null,
    profileLetter: String = "I",
    onToggleLike: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onLoadComments: (Long?, String?, String?, String?) -> Unit,
    onLyricsTogglePlayPause: () -> Unit,
    onLyricsSeek: (Long) -> Unit,
    onLyricsLoad: () -> Unit,
    onDownload: () -> Unit = {},
    modifier: Modifier = Modifier,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    commentsInitiallyExpanded: Boolean = false,
    showLike: Boolean = true,
    showComments: Boolean = true,
    autoLoadComments: Boolean = true,
    allowManualCommentFetch: Boolean = true,
    showCommentProfilePictures: Boolean = true,
    showShare: Boolean = true,
    showDownload: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    onOpenQueue: () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong
    val context = LocalContext.current
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }
    var commentsExpanded by rememberSaveable { mutableStateOf(commentsInitiallyExpanded) }
    var lyricsDragDistance by remember { mutableStateOf(0f) }

    BackHandler(enabled = commentsExpanded) { commentsExpanded = false }
    BackHandler(enabled = lyricsExpanded && !commentsExpanded) { lyricsExpanded = false }

    LaunchedEffect(song?.id, autoLoadComments) {
        if (autoLoadComments) {
            onLoadComments(song?.id, song?.artist, song?.title, song?.streamSourceUrl)
        }
    }

    val commentCount = when {
        commentsState.loading -> "..."
        else -> commentsState.comments.size.toString()
    }

    val gradientTop = lerp(tintColor, Color.Black, 0.45f)
    val gradientBottom = lerp(tintColor, Color.Black, 0.82f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    if (lyricsExpanded) {
                        listOf(Color(0xFF171717), Color(0xFF171717))
                    } else {
                        listOf(gradientTop, gradientBottom)
                    },
                ),
            )
            .statusBarsPadding()
            .then(if (lyricsExpanded) Modifier else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(
            visible = !lyricsExpanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { haptic.sectionClose(); onClose() }) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close")
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.background(
                        Color.Black.copy(alpha = 0.28f),
                        RoundedCornerShape(22.dp),
                    ),
                ) {
                    Text(
                        text = "Song",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.30f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    Text(
                        text = "Video",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                var menuOpen by remember { mutableStateOf(false) }
                var ambienceOpen by remember { mutableStateOf(false) }
                if (ambienceOpen) AmbienceSheet(onDismiss = { ambienceOpen = false })
                Box {
                    IconButton(onClick = { haptic.quickClick(); menuOpen = true }) {
                        if (!avatarUrl.isNullOrBlank()) {
                            ArtworkImage(
                                model = avatarUrl,
                                contentDescription = "Profile and more",
                                modifier = Modifier.size(32.dp),
                                shape = CircleShape,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(Color.White, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = profileLetter,
                                    color = Color.Black,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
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
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !lyricsExpanded,
            modifier = Modifier.fillMaxWidth().weight(1f),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(32.dp))
                SongSwipeContainer(
                    nextSong = state.playback.visualNextSong(),
                    previousSong = state.playback.visualPreviousSong(),
                    currentSong = song,
                    onCommit = { direction ->
                        if (direction == SwipeSkipDirection.NEXT) onSkipToNext() else onSkipToPrevious()
                    },
                    modifier = Modifier.size(320.dp),
                    previewContent = { preview -> PresetCoverSwipePreview(preview, RoundedCornerShape(12.dp)) },
                ) { song ->
                    ArtworkImage(
                        model = song?.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(320.dp),
                        shape = RoundedCornerShape(12.dp),
                        requestSizePx = HERO_ARTWORK_REQUEST_PX,
                    )
                }

                Spacer(Modifier.height(34.dp))
                Text(
                    text = song?.title ?: "Nothing is playing",
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = song?.artist.orEmpty(),
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(23.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showLike) {
                        ClassicPill(
                            icon = if (state.isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            label = formatYtmCount(
                                ((song?.id ?: 0L) * 37L).mod(98_000L) + if (state.isLiked) 1L else 0L,
                            ),
                            emphasized = state.isLiked,
                            loading = findingDownloadSources,
                            onClick = { haptic.raindropSplashClean(); onToggleLike() },
                        )
                    }
                    if (showComments) {
                        ClassicPill(
                            icon = Icons.Filled.ChatBubbleOutline,
                            label = commentCount,
                            emphasized = false,
                            onClick = { haptic.quickClick(); commentsExpanded = true },
                        )
                    }
                    if (showShare) {
                        ClassicPill(
                            icon = Icons.AutoMirrored.Outlined.Reply,
                            label = formatYtmCount((song?.id ?: 0L).mod(9_000L) + 500L),
                            emphasized = false,
                            iconModifier = Modifier.graphicsLayer { scaleX = -1f },
                            onClick = { haptic.quickClick(); context.shareSong(song) },
                        )
                    }
                    if (showDownload && song?.source == SongSource.STREAM) {
                        ClassicPill(
                            icon = Icons.Filled.Download,
                            label = if (findingDownloadSources) "Finding…" else "Download",
                            emphasized = false,
                            onClick = { haptic.quickClick(); onDownload() },
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                PresetSeekBar(
                    state = state,
                    onSeekFraction = onSeekFraction,
                    activeColor = MaterialTheme.colorScheme.onSurface,
                    inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = progressBarStyle,
                    stateStyles = progressBarStateStyles,
                    fluid = fluidProgressEnabled,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = (-3).dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showShuffle) {
                        PresetToggleIcon(
                            icon = Icons.Filled.Shuffle,
                            contentDescription = "Shuffle",
                            active = state.shuffleEnabled,
                            activeTint = MaterialTheme.colorScheme.onSurface,
                            inactiveTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = { haptic.raindropSplashClean(); onToggleShuffle() },
                        )
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                    IconButton(onClick = { haptic.raindropSplashClean(); onSkipToPrevious() }, enabled = state.hasPrevious) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Previous",
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    FilledIconButton(
                        onClick = { haptic.raindropSplashClean(); onPlayPause() },
                        modifier = Modifier.size(72.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                        ),
                    ) {
                        PresetPlayIcon(state = state, size = 40.dp, tint = Color.Black)
                    }
                    IconButton(onClick = { haptic.raindropSplashClean(); onSkipToNext() }, enabled = state.hasNext) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Next",
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    if (showRepeat) {
                        val (repeatIcon, repeatActive) = when (state.repeatMode) {
                            RepeatMode.OFF -> Icons.Filled.Repeat to false
                            RepeatMode.ALL -> Icons.Filled.Repeat to true
                            RepeatMode.ONE -> Icons.Filled.RepeatOne to true
                        }
                        PresetToggleIcon(
                            icon = repeatIcon,
                            contentDescription = "Repeat",
                            active = repeatActive,
                            activeTint = MaterialTheme.colorScheme.onSurface,
                            inactiveTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = { haptic.raindropSplashClean(); onCycleRepeatMode() },
                        )
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                }

                Spacer(Modifier.weight(1f))
            }
        }

        AnimatedVisibility(
            visible = lyricsExpanded,
            modifier = Modifier.fillMaxWidth().weight(1f),
            enter = slideInVertically(
                animationSpec = InamiMotion.current.spatial(),
                initialOffsetY = { it },
            ) + fadeIn(animationSpec = InamiMotion.current.effects()),
            exit = slideOutVertically(
                animationSpec = InamiMotion.current.fastSpatial(),
                targetOffsetY = { it },
            ) + fadeOut(animationSpec = InamiMotion.current.fastEffects()),
        ) {
            ClassicExpandedLyrics(
                state = lyricsUiState,
                positionMs = lyricsPositionMs,
                clock = lyricsClock,
                onTogglePlayPause = onLyricsTogglePlayPause,
                onNavigateUp = { lyricsExpanded = false },
                onSeek = onLyricsSeek,
                onLoad = onLyricsLoad,
            )
        }

        AnimatedVisibility(
            visible = !lyricsExpanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { lyricsDragDistance = 0f },
                            onDragCancel = { lyricsDragDistance = 0f },
                            onDragEnd = {
                                if (lyricsDragDistance < -72.dp.toPx()) lyricsExpanded = true
                                lyricsDragDistance = 0f
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                lyricsDragDistance += dragAmount
                            },
                        )
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showQueue) {
                    TextButton(onClick = { haptic.sectionOpen(); onOpenQueue() }) {
                        Text(
                            "UP NEXT",
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (showLyrics && isLyricsAvailable) {
                    TextButton(onClick = { haptic.quickClick(); lyricsExpanded = true }) {
                        Text(
                            text = "LYRICS",
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (commentsExpanded) {
        ModalBottomSheet(
            onDismissRequest = { commentsExpanded = false },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Comments",
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { haptic.quickClick(); commentsExpanded = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Close comments")
                    }
                }

                when {
                    commentsState.loading -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            LoadingIndicator(modifier = Modifier.size(28.dp))
                        }
                    }

                    commentsState.error != null -> {
                        Text(
                            text = "Couldn't load comments.",
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(20.dp),
                        )
                    }

                    commentsState.comments.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        ) {
                            Text(
                                text = when {
                                    autoLoadComments -> "No comments yet."
                                    allowManualCommentFetch -> "Automatic comment fetching is off."
                                    else -> "Offline mode is active."
                                },
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!autoLoadComments && allowManualCommentFetch && song != null) {
                                OutlinedButton(
                                    onClick = {
                                        haptic.quickClick()
                                        onLoadComments(song.id, song.artist, song.title, song.streamSourceUrl)
                                    },
                                ) {
                                    Text("Load comments")
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 16.dp,
                                vertical = 12.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(commentsState.comments) { comment ->
                                YtmCommentRow(
                                    comment = comment,
                                    showProfilePicture = showCommentProfilePictures,
                                    onTimestampClick = onSeekTo,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicExpandedLyrics(
    state: LyricsUiState,
    positionMs: State<Long>,
    clock: com.tanos.inami.feature.lyrics.LyricsPlaybackClock?,
    onTogglePlayPause: () -> Unit,
    onNavigateUp: () -> Unit,
    onSeek: (Long) -> Unit,
    onLoad: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        YoutubeLyricsHeader(
            state = state,
            onTogglePlayPause = onTogglePlayPause,
            onNavigateUp = onNavigateUp,
        )
        YoutubeLyricsPanel(
            state = state,
            positionMs = positionMs.value,
            onSeek = onSeek,
            onLoad = onLoad,
            clock = clock,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun YtmCommentRow(
    comment: EnrichedComment,
    showProfilePicture: Boolean,
    onTimestampClick: (Long) -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showProfilePicture && comment.profile.isNotBlank()) {
            ArtworkImage(
                model = comment.profile,
                contentDescription = null,
                modifier = Modifier.size(32.dp).clip(CircleShape),
                shape = CircleShape,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = comment.user.take(1).uppercase(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = buildString {
                        if (comment.provider.isNotBlank()) append("${comment.provider} · ")
                        append(comment.user)
                        if (comment.date.isNotBlank()) append(" · ${com.tanos.inami.common.CommentDates.display(comment.date)}")
                    },
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More comment options",
                    tint = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.size(18.dp),
                )
            }

            var expanded by remember(comment.text) { mutableStateOf(false) }
            val lineCount = remember(comment.text) { comment.text.count { it == '\n' } + 1 }
            val isLong = lineCount > 5 || comment.text.length > 300

            RichCommentText(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                ),
                color = Color.White,
                onTimestampClick = onTimestampClick,
                modifier = Modifier.padding(top = 2.dp),
                maxLines = if (isLong && !expanded) 5 else Int.MAX_VALUE
            )

            if (isLong) {
                Text(
                    text = if (expanded) "collapse" else "show more",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable { haptic.quickClick(); expanded = !expanded }
                )
            }
        }
    }
}

@Composable
private fun ClassicPill(
    icon: ImageVector,
    label: String,
    emphasized: Boolean,
    iconModifier: Modifier = Modifier,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
        },
        enabled = !loading,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = iconModifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(imageVector = icon, contentDescription = null, modifier = iconModifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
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
private fun PresetCoverSwipePreview(song: Song, shape: RoundedCornerShape) {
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


private fun android.content.Context.shareSong(song: Song?) {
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

@Composable
private fun PresetToggleIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    activeTint: Color,
    inactiveTint: Color,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) activeTint else inactiveTint,
        )
    }
}

@Composable
private fun ImmersingToggleIcon(
    iconRes: Int,
    contentDescription: String,
    active: Boolean,
    activeTint: Color,
    inactiveTint: Color,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = if (active) activeTint else inactiveTint,
            modifier = Modifier.size(16.dp),
        )
    }
}

private fun formatMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

@Preview
@Composable
private fun ClassicPlayerSheetPreview() {
    val sampleSong = Song(
        id = 1L,
        title = "Moonlight Sunrise",
        artist = "TWICE",
        album = "READY TO BE",
        durationMs = 180_000L,
        sourceUri = "content://media/1",
        artworkUri = "https://example.com/artwork.jpg"
    )
    val sampleState = PlayerUiState(
        playback = PlaybackState(
            currentSong = sampleSong,
            isPlaying = true,
            positionMs = 45_000L,
            durationMs = 180_000L,
            repeatMode = RepeatMode.ALL,
            shuffleEnabled = false
        ),
        isLiked = true
    )
    val sampleComments = YtmCommentsUi(
        comments = listOf(
            EnrichedComment("YouTube", "User A", "This song is amazing!", "", "2023-01-20"),
            EnrichedComment("YouTube", "User B", "I love the vibes.", "", "2023-01-21")
        )
    )

    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.CLASSIC), darkTheme = true) {
        ClassicPlayerSheetContent(
            state = sampleState,
            commentsState = sampleComments,
            lyricsUiState = LyricsUiState(),
            lyricsPositionMs = remember { mutableLongStateOf(0L) },
            isLyricsAvailable = true,
            tintColor = Color(0xFFF44336), // Ultra Vibrant Red
            onClose = {},
            onToggleLike = {},
            onSeekFraction = {},
            onSeekTo = {},
            onToggleShuffle = {},
            onSkipToPrevious = {},
            onPlayPause = {},
            onSkipToNext = {},
            onCycleRepeatMode = {},
            onLoadComments = { _, _, _, _ -> },
            onLyricsTogglePlayPause = {},
            onLyricsSeek = {},
            onLyricsLoad = {}
        )
    }
}

@Composable
private fun PresetPlayIcon(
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
            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (state.isPlaying) "Pause" else "Play",
            tint = tint,
            modifier = Modifier.size(size),
        )
    }
}


@Preview(widthDp = 393, heightDp = 852)
@Composable
private fun YtmCommentsSheetPreview() {
    val sampleSong = Song(
        id = 4L,
        title = "Weekend Friend",
        artist = "Goth Babe",
        album = "Weekend Friend",
        durationMs = 210_000L,
        sourceUri = "content://media/4",
        artworkUri = "",
    )
    val sampleState = PlayerUiState(
        playback = PlaybackState(
            currentSong = sampleSong,
            isPlaying = false,
            positionMs = 64_000L,
            durationMs = 210_000L,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = false,
        ),
    )
    val sampleComments = YtmCommentsUi(
        comments = listOf(
            EnrichedComment(
                "YouTube",
                "Noe-wq4bu",
                "This song deserves more recognition. I love playing this in a warm summer driving on the highway with no cars, windows down and nothing but trees around me.",
                "",
                "6 months ago",
            ),
            EnrichedComment(
                "YouTube",
                "lillymarie8713",
                "Please don't stop making music, this is amazing.",
                "",
                "5 years ago",
            ),
            EnrichedComment(
                "YouTube",
                "pascal-janssen",
                "I love how every song he makes sounds like a sunny spring morning.",
                "",
                "4 months ago",
            ),
            EnrichedComment(
                "YouTube",
                "tristanbarrett53",
                "How is this not a song with like 120 million views, this is incredible!!!!!",
                "",
                "4 years ago",
            ),
        ),
    )

    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.CLASSIC), darkTheme = true) {
        ClassicPlayerSheetContent(
            state = sampleState,
            commentsState = sampleComments,
            lyricsUiState = LyricsUiState(),
            lyricsPositionMs = remember { mutableLongStateOf(0L) },
            isLyricsAvailable = true,
            tintColor = Color(0xFF212121),
            onClose = {},
            onToggleLike = {},
            onSeekFraction = {},
            onSeekTo = {},
            onToggleShuffle = {},
            onSkipToPrevious = {},
            onPlayPause = {},
            onSkipToNext = {},
            onCycleRepeatMode = {},
            onLoadComments = { _, _, _, _ -> },
            onLyricsTogglePlayPause = {},
            onLyricsSeek = {},
            onLyricsLoad = {},
            commentsInitiallyExpanded = true,
        )
    }
}

@Preview
@Composable
private fun ImmersingPlayerSheetPreview() {
    val sampleSong = Song(
        id = 2L,
        title = "Hype Boy",
        artist = "NewJeans",
        album = "New Jeans",
        durationMs = 178_000L,
        sourceUri = "content://media/2",
        artworkUri = "https://example.com/artwork2.jpg"
    )
    val sampleState = PlayerUiState(
        playback = PlaybackState(
            currentSong = sampleSong,
            isPlaying = true,
            positionMs = 30_000L,
            durationMs = 178_000L,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = true
        ),
        isLiked = false
    )

    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.IMMERSING), darkTheme = true) {
        ImmersingPlayerSheetContent(
            state = sampleState,
            lyricsLine = com.tanos.inami.model.LyricLine(0L, "I'm feeling like my heart is hollow"),
            isLyricsAvailable = true,
            onClose = {},
            onToggleLike = {},
            onSeekFraction = {},
            onToggleShuffle = {},
            onSkipToPrevious = {},
            onPlayPause = {},
            onSkipToNext = {},
            onCancelSleepTimer = {},
            onStartSleepTimerEndOfTrack = {}
        )
    }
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

private fun formatYtmCount(count: Long): String = when {
    count >= 10_000L -> "${count / 1_000L}K"
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000f)
    else -> count.toString()
}
