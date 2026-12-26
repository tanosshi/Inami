package com.tanos.inami.feature.shell.uipresets

import com.tanos.inami.designsystem.component.ReportScrub
import com.tanos.inami.feature.player.style.playerArtistLink
import android.content.Intent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.activity.compose.BackHandler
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
import com.tanos.inami.designsystem.artworkBlur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOn
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ShuffleOn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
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
import com.tanos.inami.feature.player.SpeedPitchSheet
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.feature.player.ProvidePlayerSeekData
import com.tanos.inami.feature.player.QueueSheet
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.player.blocksPlayerDrag
import com.tanos.inami.feature.player.style.PlayerVolumeBar
import com.tanos.inami.app.LocalBackendUiPolicy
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
import com.tanos.inami.designsystem.component.holdAction
import com.tanos.inami.feature.player.HOLD_SHUFFLE_LABEL




@Composable
internal fun PresetQueueSheet(state: PlayerUiState, viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val queueSaveState by viewModel.queueSaveState.collectAsStateWithLifecycle()
    QueueSheet(
        state = state,
        onDismiss = onDismiss,
        onPlayIndex = viewModel::playQueueIndex,
        onMove = viewModel::moveQueueItem,
        onRemove = viewModel::removeQueueItem,
        onRetry = viewModel::retryCurrent,
        onRetryRadio = viewModel::retrySongRadio,
        onKeepPlaying = viewModel::dismissSongRadio,
        onToggleShuffle = viewModel::toggleShuffle,
        onHoldShuffle = viewModel::startOnlineRadioShuffle,
        onCycleRepeat = viewModel::cycleRepeatMode,
        saveState = queueSaveState,
        onSaveQueue = viewModel::saveQueueAsPlaylist,
        onQueueSaveFailureSeen = viewModel::clearQueueSaveFailure,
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
    onOpenEqualizer: () -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    val findingDownloadSources by viewModel.findingDownloadSources.collectAsStateWithLifecycle()
    val song = state.currentSong
    val tint = rememberArtworkTint(song?.artworkUri, MaterialTheme.colorScheme.surface)
    val isLyricsAvailable = rememberLyricsAvailable()

    ProvidePlayerSeekData(viewModel) {
        DiscodPlayerSheetContent(
            state = state,
            findingDownloadSources = findingDownloadSources,
            tintColor = tint,
            isLyricsAvailable = isLyricsAvailable && showLyrics,
            onClose = onClose,
            onToggleLike = viewModel::toggleLike,
            onSeekFraction = viewModel::seekToFraction,
            onToggleShuffle = viewModel::toggleShuffle,
            onHoldShuffle = viewModel::startOnlineRadioShuffle,
            onSkipToPrevious = viewModel::skipToPrevious,
            onPlayPause = viewModel::playPause,
            onSkipToNext = viewModel::skipToNext,
            onCycleRepeatMode = viewModel::cycleRepeatMode,
            onCancelSleepTimer = viewModel::cancelSleepTimer,
            onStartSleepTimerEndOfTrack = viewModel::startSleepTimerEndOfTrack,
            onOpenEqualizer = onOpenEqualizer,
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
            queuePanel = { panelModifier -> DiscodQueuePanel(state, viewModel, panelModifier) },
        )
    }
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
    onHoldShuffle: () -> Unit = {},
    onSkipToPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onStartSleepTimerEndOfTrack: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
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
    queuePanel: (@Composable (Modifier) -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val song = state.currentSong
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }
    var queueExpanded by rememberSaveable { mutableStateOf(false) }
    var playlistOpen by rememberSaveable { mutableStateOf(false) }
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

    BoxWithConstraints(modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val openQueue: () -> Unit = {
            if (landscape && queuePanel != null) {
                queueExpanded = !queueExpanded
                lyricsExpanded = false
            } else {
                onOpenQueue()
            }
        }
        val toggleLyrics: () -> Unit = {
            lyricsExpanded = !lyricsExpanded
            queueExpanded = false
        }
        BackHandler(enabled = lyricsExpanded || (landscape && queueExpanded)) {
            lyricsExpanded = false
            queueExpanded = false
        }
        Box(
            Modifier.fillMaxSize().background(
                discodGradient(landscape, 0.0f to Color.Black, 0.48f to Color.Black, 1.0f to gradientBottom),
            ),
        )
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
                .artworkBlur(92.dp)
                .alpha(0.36f),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    discodGradient(
                        landscape,
                        0.0f to Color.Black,
                        (if (landscape) 0.2f else 0.48f) to Color.Black,
                        0.64f to Color.Black.copy(alpha = 0.72f),
                        1.0f to Color.Black.copy(alpha = 0.38f),
                    ),
                ),
        )
        val closeButton: @Composable () -> Unit = {
            IconButton(
                onClick = { haptic.sectionClose(); onClose() },
                modifier = Modifier.padding(start = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Close",
                    tint = Color.White
                )
            }
        }
        val tools: @Composable RowScope.() -> Unit = {
            if (landscape && showQueue && isLyricsAvailable) {
                IconButton(
                    onClick = { haptic.quickClick(); toggleLyrics() },
                    modifier = Modifier.semantics { selected = lyricsExpanded },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = "Lyrics",
                        tint = if (lyricsExpanded) MaterialTheme.colorScheme.primary else Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            var volumeOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { haptic.quickClick(); volumeOpen = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Volume",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                if (volumeOpen) {
                    DiscodVolumePopup(onDismiss = { volumeOpen = false })
                }
            }
            Spacer(Modifier.width(12.dp))
            IconButton(onClick = { haptic.sectionOpen(); onOpenEqualizer() }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Equalizer,
                    contentDescription = "Equalizer",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            var menuOpen by remember { mutableStateOf(false) }
            var ambienceOpen by remember { mutableStateOf(false) }
            var speedOpen by remember { mutableStateOf(false) }
            if (speedOpen) SpeedPitchSheet(onDismiss = { speedOpen = false })
            if (ambienceOpen) AmbienceSheet(onDismiss = { ambienceOpen = false })
            Box {
                IconButton(
                    onClick = { haptic.quickClick(); menuOpen = true },
                    modifier = Modifier.padding(end = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More",
                        tint = Color.White
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (isLyricsAvailable) {
                        DropdownMenuItem(
                            text = { Text(if (lyricsExpanded) "Hide lyrics" else "Show lyrics") },
                            onClick = { haptic.quickClick(); menuOpen = false; toggleLyrics() },
                        )
                    }
                    if (showQueue) {
                        DropdownMenuItem(
                            text = { Text("Up next") },
                            onClick = { haptic.quickClick(); menuOpen = false; openQueue() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Speed and pitch") },
                        onClick = { haptic.quickClick(); menuOpen = false; speedOpen = true },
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
        val cover: @Composable (Modifier) -> Unit = { coverModifier ->
            SongSwipeContainer(
                nextSong = state.playback.visualNextSong(),
                previousSong = state.playback.visualPreviousSong(),
                currentSong = song,
                onCommit = { direction ->
                    if (direction == SwipeSkipDirection.NEXT) onSkipToNext() else onSkipToPrevious()
                },
                modifier = coverModifier,
                previewContent = { preview -> PresetCoverSwipePreview(preview, RoundedCornerShape(26.dp)) },
            ) { song ->
                ArtworkImage(
                    model = song?.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(26.dp),
                    retainPreviousCover = true,
                    requestSizePx = HERO_ARTWORK_REQUEST_PX,
                )
            }
        }
        val trackInfo: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = song?.title ?: "Nothing is playing",
                    style = if (landscape) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp)
                    },
                    fontWeight = FontWeight.Normal,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Text(
                    text = song?.artist.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = Color.White.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp).playerArtistLink(song?.artist.orEmpty()),
                )
            }
        }
        val actions: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showQueue) {
                    IconButton(
                        onClick = { haptic.sectionOpen(); openQueue() },
                        modifier = Modifier.semantics { if (landscape) selected = queueExpanded },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Queue",
                            tint = if (landscape && queueExpanded) MaterialTheme.colorScheme.primary else Color.White,
                        )
                    }
                } else if (showLyrics && isLyricsAvailable) {
                    IconButton(onClick = { haptic.quickClick(); toggleLyrics() }) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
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
                                imageVector = if (state.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favourite",
                                tint = Color.White,
                            )
                        }
                    }
                }
                val policy = LocalBackendUiPolicy.current
                IconButton(
                    onClick = { haptic.quickClick(); playlistOpen = true },
                    enabled = song != null && policy.playlistEditing,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = "Add to playlist",
                        tint = Color.White,
                    )
                }
            }
        }
        val seekBar: @Composable () -> Unit = {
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
        }
        val transport: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showShuffle) {
                    IconButton(
                        onClick = { haptic.raindropSplashClean(); onToggleShuffle() },
                        modifier = Modifier.holdAction(
                            HOLD_SHUFFLE_LABEL,
                            state.holdForRadio {
                                haptic.successPulse()
                                onHoldShuffle()
                            },
                        ),
                    ) {
                        Icon(
                            imageVector = if (state.shuffleEnabled) Icons.Rounded.ShuffleOn else Icons.Rounded.Shuffle,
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
                        RepeatMode.OFF -> Icons.Rounded.Repeat
                        RepeatMode.ALL -> Icons.Rounded.RepeatOn
                        RepeatMode.ONE -> Icons.Rounded.RepeatOne
                    }
                    IconButton(onClick = { haptic.raindropSplashClean(); onCycleRepeatMode() }) {
                        Icon(
                            imageVector = repeatIcon,
                            contentDescription = "Repeat",
                            tint = Color.White
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }
        }

        if (landscape) {
            DiscodLandscapeLayout(
                pane = when {
                    queueExpanded && showQueue && queuePanel != null -> DiscodPane.QUEUE
                    lyricsExpanded && isLyricsAvailable -> DiscodPane.LYRICS
                    else -> DiscodPane.COVER
                },
                coverShrunk = coverIsShrunk,
                closeButton = closeButton,
                tools = tools,
                cover = cover,
                queue = { panelModifier -> queuePanel?.invoke(panelModifier) },
                trackInfo = trackInfo,
                actions = actions,
                seekBar = seekBar,
                transport = transport,
            )
        } else {
            val statusBar = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = maxOf(49.dp, statusBar + 8.dp), bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    closeButton()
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
                                modifier = Modifier.playerArtistLink(song?.artist.orEmpty()),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.7f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { haptic.quickClick(); lyricsExpanded = false }) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = "Hide lyrics",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                        tools()
                    }
                }
                if (!lyricsExpanded) {
                    Spacer(Modifier.height(coverTopOffset))
                    cover(Modifier.fillMaxWidth(coverFraction).widthIn(max = 380.dp).aspectRatio(1f))
                    Spacer(Modifier.height(titleTopPadding))
                    trackInfo()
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
                if (!lyricsExpanded) actions()
                seekBar()
                Spacer(Modifier.height(17.dp))
                transport()
                Spacer(Modifier.navigationBarsPadding().height(56.dp))
            }
        }
    }

    if (playlistOpen && song != null) {
        PresetPlaylistPicker(song = song, onDismiss = { playlistOpen = false })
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


/** Media-volume slider in a small popup anchored under the top bar. */
@Composable
private fun DiscodVolumePopup(onDismiss: () -> Unit) {
    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(0, 68),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
        ) {
            PlayerVolumeBar(
                modifier = Modifier
                    .width(248.dp)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            )
        }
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
    ReportScrub(scrubFraction)
    val sliderValue = scrubFraction ?: state.progressFraction
    Column(modifier = modifier.fillMaxWidth().blocksPlayerDrag()) {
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


@Preview(name = "Portrait", widthDp = 412, heightDp = 915)
@Preview(name = "Landscape", widthDp = 859, heightDp = 396)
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
