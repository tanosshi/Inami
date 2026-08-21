package com.tanos.inami.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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

    if (compact && song != null) {
        MiniPlayerBar(
            state = state.copy(positionMs = position.positionMs),
            onPlayPause = { if (state.isPlaying) controller.pause() else controller.play() },
            onSkipNext = controller::skipToNext,
            onSkipPrevious = controller::skipToPrevious,
            onClick = onOpenPlayer,
            modifier = modifier,
        )
        return
    }

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 780.dp).fillMaxWidth().padding(horizontal = 12.dp)) {
            val controls = miniPlayerControlVisibility(maxWidth.value)
            Surface(
                onClick = onOpenPlayer,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
            ) {
                if (song == null) {
                    Text(
                        state.playbackError.orEmpty(),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                } else Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                ArtworkImage(song.artworkUri, null, Modifier.size(48.dp), MaterialTheme.shapes.medium)
                Column(Modifier.widthIn(min = 148.dp, max = 220.dp).weight(0.28f)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(formatTime(position.positionMs), style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = position.positionMs.coerceIn(0L, state.durationMs.coerceAtLeast(1L)).toFloat(),
                    onValueChange = { controller.seekTo(it.toLong()) },
                    valueRange = 0f..state.durationMs.coerceAtLeast(1L).toFloat(),
                    modifier = Modifier.weight(0.42f),
                )
                Text(formatTime(state.durationMs), style = MaterialTheme.typography.labelSmall)
                SelectedIconButton(state.shuffleEnabled, { controller.setShuffleEnabled(!state.shuffleEnabled) }) {
                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle")
                }
                if (controls.showPrevious) {
                    IconButton(onClick = controller::skipToPrevious) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous")
                    }
                }
                IconButton(onClick = { if (state.isPlaying) controller.pause() else controller.play() }) {
                    Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                    )
                }
                IconButton(onClick = controller::skipToNext) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next")
                }
                if (controls.showRepeat) {
                    SelectedIconButton(state.repeatMode != RepeatMode.OFF, { controller.setRepeatMode(state.repeatMode.next()) }) {
                        Icon(Icons.Filled.Repeat, contentDescription = "Repeat")
                    }
                }
            }
        }
    }
    }
}

internal data class MiniPlayerControlVisibility(
    val showPrevious: Boolean,
    val showRepeat: Boolean,
)

internal fun miniPlayerControlVisibility(widthDp: Float): MiniPlayerControlVisibility =
    MiniPlayerControlVisibility(
        showPrevious = widthDp >= 620f,
        showRepeat = widthDp >= 700f,
    )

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
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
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
                        landscape = maxWidth > maxHeight,
                        availableHeightDp = maxHeight.value,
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
        if (commentsVisible) {
            CommentsDialog(
                comments = comments,
                showProfiles = settings.networking.commentProfilePicturesEnabled,
                onRetry = { commentsRepository?.refresh(song, settings, force = true) },
                onDismiss = { commentsVisible = false },
            )
        }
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
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { content() }
        }
    }
}

private fun RepeatMode.next(): RepeatMode = when (this) {
    RepeatMode.OFF -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
