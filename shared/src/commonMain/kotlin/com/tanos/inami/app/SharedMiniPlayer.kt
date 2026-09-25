package com.tanos.inami.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerCommentsRepository
import com.tanos.inami.data.SongComments
import com.tanos.inami.data.cleanForDisplay
import com.tanos.inami.data.TranslationBatchService
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRuntime
import com.tanos.inami.feature.lyrics.SharedLyricsPanel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.MiniPlayerBar
import com.tanos.inami.feature.player.NowPlayingScreen
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.QueueScreen
import com.tanos.inami.feature.player.SleepTimerSheet
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.playback.SleepTimerState
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun SharedMiniPlayer(
    controller: PlayerController,
    onOpenPlayer: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val position by controller.positionState.collectAsState()
    val song = state.currentSong
    if (song == null && state.playbackError == null) return

    Column(modifier) {
    // Compact layouts already show the chip in the top row; a second one would cost another row.
    if (!compact) DeviceTargetChip(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
    MiniPlayerBar(
        playbackEnabled = LocalBackendUiPolicy.current.playback,
        state = state.copy(positionMs = position.positionMs),
        onPlayPause = { if (state.isPlaying) controller.pause() else controller.play() },
        onSkipNext = controller::skipToNext,
        onSkipPrevious = controller::skipToPrevious,
        onClick = onOpenPlayer,
        modifier = Modifier,
    )
    }
}

@Composable
fun SharedFullPlayer(
    controller: PlayerController,
    lyricsRepository: LyricsRepository?,
    commentsRepository: PlayerCommentsRepository? = null,
    translationBatchService: TranslationBatchService? = null,
    settings: AppSettings,
    settingsRuntime: SettingsRuntime? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val position by controller.positionState.collectAsState()
    val song = state.currentSong
    val lyricsFlow = remember(song?.id, lyricsRepository) {
        song?.let { lyricsRepository?.observeLyrics(it.id) } ?: flowOf(Lyrics.None)
    }
    val lyrics by lyricsFlow.collectAsState(initial = Lyrics.None)
    val translationFlow = remember(song?.id, lyricsRepository) {
        song?.let { lyricsRepository?.observeTranslation(it.id) } ?: flowOf(null)
    }
    val translation by translationFlow.collectAsState(initial = null)
    var showTranslation by remember(song?.id) { mutableStateOf(false) }
    var translating by remember(song?.id) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    fun requestTranslation() {
        if (translating || lyricsRepository == null) return
        val selected = song ?: return
        if (translation != null) {
            showTranslation = !showTranslation
            return
        }
        translating = true
        coroutineScope.launch {
            lyricsRepository.translate(selected.id, selected.title, selected.artist)
            translating = false
            showTranslation = true
        }
    }
    LaunchedEffect(song?.id, lyrics, settings.autoTranslateLyrics) {
        if (song != null && lyrics !is Lyrics.None && settings.autoTranslateLyrics && translation == null) {
            requestTranslation()
        }
    }
    var page by remember(song?.id) { mutableStateOf(FullPlayerPage.PLAYER) }
    var sleepTimerVisible by remember { mutableStateOf(false) }
    var commentsVisible by remember { mutableStateOf(false) }
    val commentsFlow = remember(song?.id, commentsRepository) {
        song?.let { commentsRepository?.observe(it.id) } ?: flowOf(SongComments())
    }
    val comments by commentsFlow.collectAsState(initial = SongComments())
    val sleepTimerState by settingsRuntime?.sleepTimerState?.collectAsState()
        ?: remember { mutableStateOf<SleepTimerState>(SleepTimerState.Inactive) }
    LaunchedEffect(song?.id, settings.networking.automaticCommentFetchEnabled, settings.metadataEnricherOptions) {
        if (song != null && settings.networking.automaticCommentFetchEnabled) {
            commentsRepository?.refresh(song, settings)
        }
    }
    LaunchedEffect(song?.id, comments.comments.size, comments.translatedComments.size, settings.autoTranslateComments) {
        if (comments.comments.isNotEmpty() && comments.translatedComments.isEmpty() && settings.autoTranslateComments) {
            translationBatchService?.start()
        }
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        if (song == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(state.playbackError ?: "Nothing is playing", style = MaterialTheme.typography.titleMedium)
            }
            return@Surface
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight
            val boxMaxWidth = maxWidth
            val boxMaxHeight = maxHeight

            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    if (targetState == FullPlayerPage.QUEUE) {
                        (slideInHorizontally { it / 5 } + fadeIn()) togetherWith
                            (slideOutHorizontally { -it / 8 } + fadeOut())
                    } else {
                        (slideInHorizontally { -it / 5 } + fadeIn()) togetherWith
                            (slideOutHorizontally { it / 8 } + fadeOut())
                    }
                },
                label = "desktopPlayerPage",
                modifier = Modifier.fillMaxSize()
            ) { targetPage ->
                if (targetPage == FullPlayerPage.QUEUE) {
                    QueueScreen(
                        state = PlayerUiState(
                            playback = state.copy(positionMs = position.positionMs),
                            isLiked = song.id in state.favoriteSongIds,
                        ),
                        onNavigateUp = { page = FullPlayerPage.PLAYER },
                        onPlayIndex = controller::seekToIndex,
                        onRetryRadio = controller::retrySongRadio,
                        onKeepPlaying = controller::dismissSongRadio,
                        onMove = if (LocalBackendUiPolicy.current.queueEditing) controller::moveQueueItem else null,
                    )
                } else {
                    Box(Modifier.fillMaxSize()) {
                        val currentLine = (lyrics as? Lyrics.Synced)?.lines?.lastOrNull { it.startMs <= position.positionMs }
                        NowPlayingScreen(
                            state = PlayerUiState(
                                playback = state.copy(positionMs = position.positionMs),
                                isLiked = song.id in state.favoriteSongIds,
                            ),
                            onNavigateUp = onDismiss,
                            onOpenQueue = { page = FullPlayerPage.QUEUE },
                            onOpenLyrics = {},
                            commentButtonEnabled = settings.playerCommentButtonEnabled,
                            commentsPosition = settings.playerCommentsPosition,
                            onOpenComments = {
                                commentsVisible = true
                                commentsRepository?.refresh(song, settings, force = comments.comments.isEmpty())
                            },
                            onPlayPause = { if (state.isPlaying) controller.pause() else controller.play() },
                            onSkipNext = controller::skipToNext,
                            onSkipPrevious = controller::skipToPrevious,
                            onSeekFraction = { fraction -> controller.seekTo((state.durationMs * fraction).toLong()) },
                            onToggleShuffle = { controller.setShuffleEnabled(!state.shuffleEnabled) },
                            onCycleRepeat = { controller.setRepeatMode(state.repeatMode.next()) },
                            onToggleLike = { controller.setFavorite(song.id, song.id !in state.favoriteSongIds) },
                            onOpenSleepTimer = { if (settingsRuntime != null) sleepTimerVisible = true },
                            progressBarStyle = settings.progressBarStyle,
                            progressBarStateStyles = settings.progressBarStateStyles,
                            defaultPlayerLayout = settings.defaultPlayerLayout,
                            fluidProgressEnabled = settings.fluidProgressEnabled,
                            lyricsAvailable = lyrics !is Lyrics.None,
                            currentLyricLine = currentLine,
                            showBack = true,
                            showSongProperties = false,
                            showSleepTimer = settingsRuntime != null && settings.playerTopShowSleepTimer,
                            showLyricsAction = settings.playerTopShowLyrics,
                            showQueue = settings.playerTopShowQueue,
                            showShuffle = settings.playerShowShuffle,
                            showRepeat = settings.playerShowRepeat,
                            showLike = settings.playerShowLike,
                            autoArtworkFallback = settings.playerBottomPrefAutoArtworkFallback,
                            topBarStyle = settings.playerTopBarStyle,
                            likePosition = settings.playerLikePosition,
                            lyricsPosition = settings.playerLyricsPosition,
                            queuePosition = settings.playerQueuePosition,
                            shufflePosition = settings.playerShufflePosition,
                            repeatPosition = settings.playerRepeatPosition,
                            artworkTapShowsLyrics = settings.playerArtworkTapShowsLyrics,
                            playerSwipeMode = settings.playerSwipeMode,
                            alwaysShowLyrics = settings.playerAlwaysShowLyrics,
                            centerTrackInfo = settings.playerCenterTrackInfo,
                            playButtonCornerRadiusDp = settings.playerPlayButtonCornerRadiusDp,
                            playButtonWide = settings.playerPlayButtonWide,
                            playButtonAnimateRadius = settings.playerPlayButtonAnimateRadius,
                            playButtonPlayingRadiusDp = settings.playerPlayButtonPlayingRadiusDp,
                            showOneLineLyric = settings.playerShowOneLineLyric,
                            lyricsLook = settings.lyricsLook,
                            lyricsFontScale = settings.playerLyricsFontScalePercent / 100f,
                            animationSpeed = settings.animationSpeed,
                            showSectionSeparator = settings.playerShowSectionSeparator,
                            actionOrder = settings.playerActionOrder,
                            landscape = isLandscape,
                            availableHeightDp = boxMaxHeight.value,
                            lyricsPanel = { panelModifier, containerColor, look, fontScale ->
                                SharedLyricsPanel(
                                    lyrics = if (showTranslation) translation?.lyrics ?: lyrics else lyrics,
                                    positionMs = position.positionMs,
                                    onSeek = controller::seekTo,
                                    modifier = panelModifier,
                                    containerColor = containerColor,
                                    look = look,
                                    fontScale = fontScale,
                                    showTranslate = settings.showTranslateIconOnLyrics,
                                    translating = translating,
                                    translated = showTranslation,
                                    onTranslate = ::requestTranslation,
                                )
                            },
                        )

                        AnimatedVisibility(
                            visible = commentsVisible,
                            enter = if (isLandscape) slideInHorizontally { -it } + fadeIn()
                                    else slideInVertically { it } + fadeIn(),
                            exit = if (isLandscape) slideOutHorizontally { -it } + fadeOut()
                                   else slideOutVertically { it } + fadeOut(),
                            modifier = if (isLandscape) Modifier.align(Alignment.CenterStart)
                                       else Modifier.align(Alignment.BottomCenter)
                        ) {
                            CommentsLayout(
                                comments = comments,
                                showProfiles = settings.networking.commentProfilePicturesEnabled,
                                isSidecard = isLandscape,
                                onRetry = { commentsRepository?.refresh(song, settings, force = true) },
                                onDismiss = { commentsVisible = false },
                                modifier = if (isLandscape) Modifier.fillMaxHeight().width(boxMaxWidth / 2)
                                           else Modifier.fillMaxWidth().height(boxMaxHeight * 0.8f)
                            )
                        }
                    }
                }
            }

            if (sleepTimerVisible && settingsRuntime != null) {
                SleepTimerSheet(
                    state = sleepTimerState,
                    onStartDuration = settingsRuntime::startSleepTimer,
                    onStartEndOfTrack = settingsRuntime::startSleepTimerAtEndOfTrack,
                    onExtend = settingsRuntime::extendSleepTimer,
                    onCancel = settingsRuntime::cancelSleepTimer,
                    onDismiss = { sleepTimerVisible = false },
                    onPause = settingsRuntime::pauseSleepTimer,
                    onResume = settingsRuntime::resumeSleepTimer,
                )
            }
        }
    }
}

@Composable
private fun CommentsLayout(
    comments: SongComments,
    showProfiles: Boolean,
    isSidecard: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = (comments.translatedComments.takeIf { it.isNotEmpty() } ?: comments.comments)
        .map { it.cleanForDisplay() }
    
    Box(modifier) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            shape = if (isSidecard) RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp)
                    else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            tonalElevation = 0.dp,
            shadowElevation = 8.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 20.dp, end = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Comments",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onRetry, enabled = !comments.loading) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
                
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Box(Modifier.weight(1f)) {
                    when {
                        comments.loading && visible.isEmpty() -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                        comments.error != null && visible.isEmpty() -> Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(comments.error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                            Button(onClick = onRetry) { Text("Retry") }
                        }
                        visible.isEmpty() -> Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("No comments found from the selected providers.", textAlign = TextAlign.Center)
                            Button(onClick = onRetry) { Text("Refresh comments") }
                        }
                        else -> LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(24.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            itemsIndexed(visible, key = { index, item -> "${item.provider}-${item.user}-$index" }) { _, item ->
                                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                                    if (showProfiles && item.profile.isNotBlank()) {
                                        ArtworkImage(item.profile, item.user, Modifier.size(44.dp), CircleShape)
                                    } else {
                                        Surface(Modifier.size(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(item.user.take(1).uppercase(), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                            }
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(item.user, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                                        Text(item.text, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            listOf(item.provider, item.date).filter(String::isNotBlank).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pill separator at center right
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp)
                .size(width = 4.dp, height = 44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
        )
    }
}

@Composable
private fun CommentsDialog(
    comments: SongComments,
    showProfiles: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val visible = (comments.translatedComments.takeIf { it.isNotEmpty() } ?: comments.comments)
        .map { it.cleanForDisplay() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Comments") },
        text = {
            when {
                comments.loading && visible.isEmpty() -> Box(
                    Modifier.fillMaxWidth().heightIn(min = 180.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                comments.error != null && visible.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(comments.error, color = MaterialTheme.colorScheme.error)
                    Button(onClick = onRetry) { Text("Retry") }
                }
                visible.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("No comments found from the selected providers.")
                    Button(onClick = onRetry) { Text("Refresh comments") }
                }
                else -> LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(visible, key = { index, item -> "${item.provider}-${item.user}-$index" }) { _, item ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                            if (showProfiles && item.profile.isNotBlank()) {
                                ArtworkImage(item.profile, item.user, Modifier.size(40.dp), CircleShape)
                            } else {
                                Surface(Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(item.user.take(1).uppercase(), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.user, fontWeight = FontWeight.SemiBold)
                                Text(item.text, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    listOf(item.provider, item.date).filter(String::isNotBlank).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = if (visible.isNotEmpty()) {
            { TextButton(onClick = onRetry, enabled = !comments.loading) { Text(if (comments.loading) "Loading…" else "Refresh") } }
        } else null,
    )
}

private enum class FullPlayerPage { PLAYER, QUEUE }

@Composable
private fun SelectedIconButton(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(onClick = onClick) {
        Surface(
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
            contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            shape = CircleShape,
        ) {
            Box(Modifier.padding(8.dp)) {
                content()
            }
        }
    }
}

private fun RepeatMode.next(): RepeatMode = when (this) {
    RepeatMode.OFF -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}
