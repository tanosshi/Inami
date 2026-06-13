package com.tanos.inami.feature.shell.uipresets

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.tanos.inami.data.metadata.SongComment
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.lyrics.EmbeddedLyricsPanel
import com.tanos.inami.feature.lyrics.LyricsUiState
import com.tanos.inami.feature.lyrics.LyricsViewModel
import com.tanos.inami.feature.lyrics.YoutubeLyricsHeader
import com.tanos.inami.feature.lyrics.YoutubeLyricsPanel
import com.tanos.inami.feature.lyrics.rememberCurrentLyricLine
import com.tanos.inami.feature.lyrics.rememberLyricsAvailable
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.Song



@Composable
fun SpotifyPlayerSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    fluidProgressEnabled: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val song = state.currentSong
    val context = LocalContext.current
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }
    rememberLyricsAvailable()
    val currentLine = rememberCurrentLyricLine()

    Box(modifier = modifier.fillMaxSize()) {
        SpotifyArtworkBackdrop(song)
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
                IconButton(onClick = onClose) {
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
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (lyricsExpanded) "Hide lyrics" else "Show lyrics") },
                            onClick = { menuOpen = false; lyricsExpanded = !lyricsExpanded },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.sleepTimerActive) "Cancel sleep timer" else "Sleep at end of track",
                                )
                            },
                            onClick = {
                                menuOpen = false
                                if (state.sleepTimerActive) {
                                    viewModel.cancelSleepTimer()
                                } else {
                                    viewModel.startSleepTimerEndOfTrack()
                                }
                            },
                        )
                    }
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                Crossfade(
                    targetState = lyricsExpanded,
                    animationSpec = animationSpeed.crossfadeSpec(),
                    label = "spotifyLyrics",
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
                            AnimatedContent(
                                targetState = currentLine,
                                transitionSpec = {
                                    (slideInVertically { it } + fadeIn()) togetherWith
                                        (slideOutVertically { -it } + fadeOut())
                                },
                                label = "spotifyLiveLyric",
                                modifier = Modifier.align(Alignment.BottomStart),
                            ) { line ->
                                if (line != null) {
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { lyricsExpanded = true }
                                            .padding(bottom = 16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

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
                IconButton(onClick = viewModel::toggleLike) {
                    Icon(
                        imageVector = if (state.isLiked) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                        contentDescription = if (state.isLiked) "In your library" else "Add to library",
                        tint = if (state.isLiked) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f),
                    )
                }
            }

            PresetSeekBar(
                state = state,
                onSeekFraction = viewModel::seekToFraction,
                activeColor = Color.White,
                inactiveColor = Color.White.copy(alpha = 0.3f),
                labelColor = Color.White.copy(alpha = 0.7f),
                style = progressBarStyle,
                fluid = fluidProgressEnabled,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PresetToggleIcon(
                    icon = Icons.Filled.Shuffle,
                    contentDescription = "Shuffle",
                    active = state.shuffleEnabled,
                    activeTint = MaterialTheme.colorScheme.primary,
                    inactiveTint = Color.White.copy(alpha = 0.8f),
                    onClick = viewModel::toggleShuffle,
                )
                IconButton(onClick = viewModel::skipToPrevious, enabled = state.hasPrevious) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Previous",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
                FilledIconButton(
                    onClick = viewModel::playPause,
                    modifier = Modifier.size(64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = viewModel::skipToNext, enabled = state.hasNext) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Next",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
                PresetToggleIcon(
                    icon = Icons.Filled.Bedtime,
                    contentDescription = "Sleep timer",
                    active = state.sleepTimerActive,
                    activeTint = MaterialTheme.colorScheme.primary,
                    inactiveTint = Color.White.copy(alpha = 0.8f),
                    onClick = {
                        if (state.sleepTimerActive) {
                            viewModel.cancelSleepTimer()
                        } else {
                            viewModel.startSleepTimerEndOfTrack()
                        }
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Devices,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 14.dp).size(20.dp),
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { context.shareSong(song) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White.copy(alpha = 0.8f))
                }
                PresetToggleIcon(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = "Lyrics",
                    active = lyricsExpanded,
                    activeTint = MaterialTheme.colorScheme.primary,
                    inactiveTint = Color.White.copy(alpha = 0.8f),
                    onClick = { lyricsExpanded = !lyricsExpanded },
                )
            }
        }
    }
}

@Composable
private fun SpotifyArtworkBackdrop(song: Song?) {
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
        Image(
            painter = painterResource(R.drawable.fallback_player),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}


@Composable
fun YtmPlayerSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    fluidProgressEnabled: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
    commentsViewModel: YtmCommentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val song = state.currentSong
    val context = LocalContext.current
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }
    var commentsExpanded by rememberSaveable { mutableStateOf(false) }
    rememberLyricsAvailable()

    val commentsState by commentsViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(commentsExpanded, song?.id) {
        if (commentsExpanded) commentsViewModel.load(song?.artist, song?.title)
    }

    val likeCount = remember(song?.id) { ((song?.id ?: 0L).mod(48_000L) + 17L).toString() }
    val commentCount = when {
        commentsState.loading -> "..."
        else -> commentsState.comments.size.toString()
    }

    val tint = rememberArtworkTint(song?.artworkUri, MaterialTheme.colorScheme.surface)
    val gradientTop = lerp(tint, Color.Black, 0.45f)
    val gradientBottom = lerp(tint, Color.Black, 0.82f)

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
            .then(
                if (lyricsExpanded) {
                    Modifier
                } else {
                    Modifier.padding(horizontal = 28.dp)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(
            visible = !lyricsExpanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .padding(top = 18.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close")
                    }
                    Spacer(Modifier.weight(1f))
                    Row(
                        modifier = Modifier.background(
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            RoundedCornerShape(18.dp),
                        ),
                    ) {
                        Text(
                            text = "Song",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHighest,
                                    RoundedCornerShape(18.dp),
                                )
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        Text(
                            text = "Video",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .background(
                                    Color.Transparent,
                                    RoundedCornerShape(18.dp),
                                )
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (lyricsExpanded) "Hide lyrics" else "Show lyrics") },
                                onClick = { menuOpen = false; lyricsExpanded = !lyricsExpanded },
                            )
                        }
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
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ArtworkImage(
                        model = song?.artworkUri,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 380.dp)
                            .aspectRatio(1f)
                            .padding(top = 24.dp, bottom = 12.dp),
                        shape = RoundedCornerShape(12.dp),
                    )

                    Text(
                        text = song?.title ?: "Nothing is playing",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = song?.artist.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.weight(0.6f))

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        YtmPill(
                            icon = Icons.Filled.ThumbUp,
                            label = likeCount,
                            emphasized = state.isLiked,
                            onClick = viewModel::toggleLike,
                        )
                        YtmPill(
                            icon = Icons.Filled.ChatBubbleOutline,
                            label = commentCount,
                            emphasized = false,
                            onClick = { commentsExpanded = true },
                        )
                        YtmPill(
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            label = "Save",
                            emphasized = false,
                            onClick = viewModel::toggleLike,
                        )
                        YtmPill(
                            icon = Icons.Filled.Share,
                            label = "Share",
                            emphasized = false,
                            onClick = { context.shareSong(song) },
                        )
                    }

                    PresetSeekBar(
                        state = state,
                        onSeekFraction = viewModel::seekToFraction,
                        activeColor = MaterialTheme.colorScheme.onSurface,
                        inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = progressBarStyle,
                        fluid = fluidProgressEnabled,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PresetToggleIcon(
                            icon = Icons.Filled.Shuffle,
                            contentDescription = "Shuffle",
                            active = state.shuffleEnabled,
                            activeTint = MaterialTheme.colorScheme.onSurface,
                            inactiveTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = viewModel::toggleShuffle,
                        )
                        IconButton(onClick = viewModel::skipToPrevious, enabled = state.hasPrevious) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = "Previous",
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        FilledIconButton(
                            onClick = viewModel::playPause,
                            modifier = Modifier.size(72.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black,
                            ),
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(40.dp),
                            )
                        }
                        IconButton(onClick = viewModel::skipToNext, enabled = state.hasNext) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = "Next",
                                modifier = Modifier.size(36.dp),
                            )
                        }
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
                            onClick = viewModel::cycleRepeatMode,
                        )
                    }

                    Spacer(Modifier.weight(0.25f))
                }
            }

        AnimatedVisibility(
            visible = lyricsExpanded,
            modifier = Modifier.fillMaxWidth().weight(1f),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            val lyricsViewModel: LyricsViewModel = hiltViewModel()
            val lyricsState by lyricsViewModel.uiState.collectAsStateWithLifecycle()
            val positionMs by lyricsViewModel.positionMs.collectAsStateWithLifecycle()
            val progressiveGlow by lyricsViewModel.progressiveLyricGlowEnabled.collectAsStateWithLifecycle()

            Column(modifier = Modifier.fillMaxSize()) {
                YoutubeLyricsHeader(
                    state = lyricsState,
                    onTogglePlayPause = lyricsViewModel::onTogglePlayPause,
                    onNavigateUp = { lyricsExpanded = false },
                )
                YoutubeLyricsPanel(
                    state = lyricsState,
                    positionMs = positionMs,
                    onSeek = lyricsViewModel::onSeek,
                    onLoad = lyricsViewModel::onLoad,
                    progressiveGlow = progressiveGlow,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        AnimatedVisibility(
            visible = !lyricsExpanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount < -6f) lyricsExpanded = true
                            else if (dragAmount > 6f) lyricsExpanded = false
                        }
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                TextButton(onClick = {}) { Text("UP NEXT") }
                TextButton(onClick = { lyricsExpanded = true }) {
                    Text(
                        text = "LYRICS",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {}) { Text("RELATED") }
            }
        }
    }

    if (commentsExpanded) {
        ModalBottomSheet(onDismissRequest = { commentsExpanded = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Comments",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = commentCount,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    commentsState.loading -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }

                    commentsState.error != null -> {
                        Text(
                            text = "Couldn't load comments.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }

                    commentsState.comments.isEmpty() -> {
                        Text(
                            text = "No comments yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }

                    else -> {
                        commentsState.comments.forEach { comment ->
                            YtmCommentRow(comment)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YtmCommentRow(comment: SongComment) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (comment.profile.isNotBlank()) {
            ArtworkImage(
                model = comment.profile,
                contentDescription = null,
                modifier = Modifier.size(36.dp).clip(CircleShape),
                shape = CircleShape,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = comment.user.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.user,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (comment.date.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = comment.date.take(10),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun YtmPill(
    icon: ImageVector,
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
        },
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}


@Composable
fun SamsungPlayerSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    fluidProgressEnabled: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val song = state.currentSong
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }

    val tint = rememberArtworkTint(song?.artworkUri, MaterialTheme.colorScheme.surface)
    val gradientBottom = lerp(tint, Color.Black, 0.58f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Black,
                    0.48f to Color.Black,
                    1.0f to gradientBottom,
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close")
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
                IconButton(onClick = { lyricsExpanded = false }) {
                    Icon(
                        imageVector = Icons.Filled.Sync,
                        contentDescription = "Hide lyrics",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Filled.Sync,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp).size(22.dp),
                )
                Icon(
                    imageVector = Icons.Filled.VolumeUp,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp).size(22.dp),
                )
                Icon(
                    imageVector = Icons.Filled.Equalizer,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp).size(22.dp),
                )
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (lyricsExpanded) "Hide lyrics" else "Show lyrics") },
                            onClick = { menuOpen = false; lyricsExpanded = !lyricsExpanded },
                        )
                    }
                }
            }
        }

        if (!lyricsExpanded) {
            ArtworkImage(
                model = song?.artworkUri,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .widthIn(max = 360.dp)
                    .aspectRatio(1f),
                shape = RoundedCornerShape(24.dp),
            )

            Text(
                text = song?.title ?: "Nothing is playing",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 20.dp),
            )
            Text(
                text = song?.artist.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            Crossfade(
                targetState = lyricsExpanded,
                animationSpec = tween(140),
                label = "samsungLyrics",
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PresetToggleIcon(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = "Lyrics",
                    active = lyricsExpanded,
                    activeTint = MaterialTheme.colorScheme.primary,
                    inactiveTint = Color.White,
                    onClick = { lyricsExpanded = !lyricsExpanded },
                )
                IconButton(onClick = viewModel::toggleLike) {
                    Icon(
                        imageVector = if (state.isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favourite",
                        tint = if (state.isLiked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                IconButton(onClick = viewModel::toggleLike, enabled = !state.isLiked) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Add to favourites",
                        tint = Color.White,
                    )
                }
            }
        }

        PresetSeekBar(
            state = state,
            onSeekFraction = viewModel::seekToFraction,
            activeColor = MaterialTheme.colorScheme.onSurface,
            inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            style = progressBarStyle,
            fluid = fluidProgressEnabled,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PresetToggleIcon(
                icon = Icons.Filled.Shuffle,
                contentDescription = "Shuffle",
                active = state.shuffleEnabled,
                activeTint = MaterialTheme.colorScheme.onSurface,
                inactiveTint = Color.White,
                onClick = viewModel::toggleShuffle,
            )
            IconButton(onClick = viewModel::skipToPrevious, enabled = state.hasPrevious) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
            IconButton(onClick = viewModel::playPause, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp),
                )
            }
            IconButton(onClick = viewModel::skipToNext, enabled = state.hasNext) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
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
                inactiveTint = Color.White,
                onClick = viewModel::cycleRepeatMode,
            )
        }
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
    fluid: Boolean,
) {
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val sliderValue = scrubFraction ?: state.progressFraction
    Column(modifier = Modifier.fillMaxWidth()) {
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
            activeColor = activeColor,
            inactiveColor = inactiveColor,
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

private fun formatMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
