package com.tanos.inami.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.tanos.inami.feature.player.ambience.AmbienceSheet
import com.tanos.inami.feature.player.ambience.AmbienceViewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalConfiguration
import com.tanos.inami.feature.lyrics.EmbeddedLyricsPanel
import com.tanos.inami.feature.lyrics.LoudLyrics
import com.tanos.inami.feature.player.expressive.LocalPlayerQueueActions
import com.tanos.inami.feature.player.expressive.PlayerQueueActions
import com.tanos.inami.feature.lyrics.LyricsViewModel
import com.tanos.inami.feature.lyrics.rememberLyricsAvailable
import com.tanos.inami.feature.lyrics.rememberCurrentLyricLine
import com.tanos.inami.playback.analysis.WaveformData
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayerStyle

@Composable
fun PlayerScreen(
    modifier: Modifier = Modifier,
    onNavigateUp: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onOpenLyrics: () -> Unit = {},
    onOpenSongOptions: () -> Unit = {},
    onOpenSpeed: () -> Unit = {},
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    defaultPlayerLayout: DefaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    fluidProgressEnabled: Boolean = true,
    commentButtonEnabled: Boolean = false,
    onOpenComments: () -> Unit = {},
    showBack: Boolean = true,
    showSongProperties: Boolean = true,
    showSleepTimer: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLike: Boolean = true,
    autoArtworkFallback: Boolean = true,
    topBarStyle: PlayerTopBarStyle = PlayerTopBarStyle.ACTIONS,
    likePosition: PlayerActionPosition = PlayerActionPosition.TRACK_INFO,
    sleepTimerPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    lyricsPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    queuePosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    shufflePosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_START,
    repeatPosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_END,
    commentsPosition: PlayerActionPosition = PlayerActionPosition.TRACK_INFO,
    artworkTapShowsLyrics: Boolean = false,
    playerSwipeMode: PlayerSwipeMode = PlayerSwipeMode.ARTWORK,
    alwaysShowLyrics: Boolean = false,
    centerTrackInfo: Boolean = false,
    playButtonCornerRadiusDp: Int = 36,
    playButtonWide: Boolean = false,
    playButtonAnimateRadius: Boolean = false,
    playButtonPlayingRadiusDp: Int = 12,
    showOneLineLyric: Boolean = true,
    lyricsLook: LyricsLook = LyricsLook.DEFAULT,
    lyricsFontScale: Float = 1f,
    oneLineLyricsFontScale: Float = 1f,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    showSectionSeparator: Boolean = false,
    actionOrder: List<PlayerCustomAction> = PlayerCustomAction.entries,
    playerStyle: PlayerStyle = PlayerStyle(),
    showAmbience: Boolean = false,
    ambiencePosition: PlayerActionPosition = PlayerActionPosition.HIDDEN,
    onOpenAmbienceSettings: (() -> Unit)? = null,
    viewModel: PlayerViewModel = hiltViewModel(),
    ambienceViewModel: AmbienceViewModel = hiltViewModel(),
    lyricsViewModel: LyricsViewModel = hiltViewModel(),
    appearanceViewModel: PlayerAppearanceViewModel = hiltViewModel(),
) {
    val playerState by viewModel.screenState.collectAsStateWithLifecycle()
    val ambience by ambienceViewModel.state.collectAsStateWithLifecycle()
    val queueSaveState by viewModel.queueSaveState.collectAsStateWithLifecycle()
    val uiState = remember(playerState, ambience.isOn) { playerState.copy(ambienceOn = ambience.isOn) }
    val position = viewModel.position.collectAsStateWithLifecycle()
    val shownSongId = playerState.playback.currentSong?.id
    val positionMs = remember(position, shownSongId) { derivedStateOf { position.value.positionIn(shownSongId) } }
    val palette by appearanceViewModel.palette.collectAsStateWithLifecycle()
    val audioQuality by appearanceViewModel.audioQuality.collectAsStateWithLifecycle()
    val outputRoute by appearanceViewModel.outputRoute.collectAsStateWithLifecycle()
    val waveform by viewModel.waveform.collectAsStateWithLifecycle()
    val skippedRanges by viewModel.skippedRanges.collectAsStateWithLifecycle()
    val lyricsSourceReport by lyricsViewModel.sourceReport.collectAsStateWithLifecycle()
    val sleepTimerHintMinutes by viewModel.sleepTimerHintMinutes.collectAsStateWithLifecycle()
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showAmbienceSheet by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticController.current

    val queueActions = remember(viewModel) {
        PlayerQueueActions(viewModel::playQueueIndex, viewModel::moveQueueItem, viewModel::removeQueueItem)
    }

    LaunchedEffect(Unit) {
        haptic.fadeIn()
    }
    LaunchedEffect(showSleepSheet) { if (showSleepSheet) haptic.elasticBounce() }
    LaunchedEffect(showQueueSheet) { if (showQueueSheet) haptic.screenTransition() }

    CompositionLocalProvider(
        LocalPlaybackPositionMs provides positionMs,
        LocalSkippedRanges provides skippedRanges,
        LocalPlaybackWaveform provides waveform,
        LocalPlayerQueueActions provides queueActions,
    ) {
        PlayerScreenContent(
            uiState = uiState,
            lyricsSourceReport = lyricsSourceReport,
            onLyricsSourcesOpened = lyricsViewModel::onSourcesOpened,
            showSleepSheet = showSleepSheet,
            onShowSleepSheetChange = {
                if (it) viewModel.onSleepTimerOpened()
                showSleepSheet = it
            },
            commentButtonEnabled = commentButtonEnabled,
            onOpenComments = onOpenComments,
            showBack = showBack,
            showSongProperties = showSongProperties,
            showSleepTimer = showSleepTimer,
            showLyrics = showLyrics,
            showQueue = showQueue,
            showShuffle = showShuffle,
            showRepeat = showRepeat,
            showLike = showLike,
            autoArtworkFallback = autoArtworkFallback,
            topBarStyle = topBarStyle,
            likePosition = likePosition,
            sleepTimerPosition = sleepTimerPosition,
            lyricsPosition = lyricsPosition,
            queuePosition = queuePosition,
            shufflePosition = shufflePosition,
            repeatPosition = repeatPosition,
            commentsPosition = commentsPosition,
            showAmbience = showAmbience,
            ambiencePosition = ambiencePosition,
            onOpenAmbience = { showAmbienceSheet = true },
            artworkTapShowsLyrics = artworkTapShowsLyrics,
            playerSwipeMode = playerSwipeMode,
            waveform = waveform,
            alwaysShowLyrics = alwaysShowLyrics,
            centerTrackInfo = centerTrackInfo,
            playButtonCornerRadiusDp = playButtonCornerRadiusDp,
            playButtonWide = playButtonWide,
            playButtonAnimateRadius = playButtonAnimateRadius,
            playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
            showOneLineLyric = showOneLineLyric,
            lyricsLook = lyricsLook,
            lyricsFontScale = lyricsFontScale,
            oneLineLyricsFontScale = oneLineLyricsFontScale,
            animationSpeed = animationSpeed,
            showSectionSeparator = showSectionSeparator,
            actionOrder = actionOrder,
            playerStyle = playerStyle,
            palette = palette,
            audioQuality = audioQuality,
            outputRoute = outputRoute,
            onPlayPause = { haptic.successPulse(); viewModel.playPause() },
            onSkipNext = viewModel::skipToNext,
            onSkipPrevious = viewModel::skipToPrevious,
            onSeekFraction = viewModel::seekToFraction,
            onToggleShuffle = { haptic.successPulse(); viewModel.toggleShuffle() },
            onHoldShuffle = viewModel::startOnlineRadioShuffle,
            onCycleRepeat = { haptic.successPulse(); viewModel.cycleRepeatMode() },
            onToggleLike = { haptic.successPulse(); viewModel.toggleLike() },
            sleepTimerHintMinutes = sleepTimerHintMinutes,
            onStartSleepTimer = viewModel::startSleepTimer,
            onStartEndOfTrack = viewModel::startSleepTimerEndOfTrack,
            onExtend = viewModel::extendSleepTimer,
            onCancelSleepTimer = viewModel::cancelSleepTimer,
            onPauseSleepTimer = viewModel::pauseSleepTimer,
            onResumeSleepTimer = viewModel::resumeSleepTimer,
            onNavigateUp = onNavigateUp,
            onOpenQueue = { showQueueSheet = true },
            onOpenLyrics = onOpenLyrics,
            onOpenSongOptions = onOpenSongOptions,
            onOpenSpeed = onOpenSpeed,
            progressBarStyle = progressBarStyle,
            progressBarStateStyles = progressBarStateStyles,
            defaultPlayerLayout = defaultPlayerLayout,
            fluidProgressEnabled = fluidProgressEnabled,
            modifier = modifier,
        )
    }

    if (showAmbienceSheet) {
        AmbienceSheet(
            onDismiss = { showAmbienceSheet = false },
            onOpenSettings = onOpenAmbienceSettings,
            viewModel = ambienceViewModel,
        )
    }

    if (showQueueSheet) {
        QueueSheet(
            state = uiState,
            onDismiss = { showQueueSheet = false },
            onPlayIndex = viewModel::playQueueIndex,
            onMove = viewModel::moveQueueItem,
            onRemove = viewModel::removeQueueItem,
            onRetry = viewModel::retryCurrent,
            onRetryRadio = viewModel::retrySongRadio,
            onKeepPlaying = viewModel::dismissSongRadio,
            onRemoveQueueEndSongs = viewModel::removeQueueEndSongs,
            onToggleShuffle = viewModel::toggleShuffle,
            onHoldShuffle = viewModel::startOnlineRadioShuffle,
            onCycleRepeat = viewModel::cycleRepeatMode,
            saveState = queueSaveState,
            onSaveQueue = viewModel::saveQueueAsPlaylist,
            onQueueSaveFailureSeen = viewModel::clearQueueSaveFailure,
        )
    }
}

@Composable
internal fun PlayerScreenContent(
    uiState: PlayerUiState,
    showSleepSheet: Boolean,
    onShowSleepSheetChange: (Boolean) -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onStartSleepTimer: (Long) -> Unit,
    sleepTimerHintMinutes: Int? = null,
    onHoldShuffle: () -> Unit = {},
    onStartEndOfTrack: () -> Unit,
    onExtend: (Long) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onPauseSleepTimer: () -> Unit,
    onResumeSleepTimer: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateUp: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onOpenLyrics: () -> Unit = {},
    onOpenSongOptions: () -> Unit = {},
    onOpenSpeed: () -> Unit = {},
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    defaultPlayerLayout: DefaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    fluidProgressEnabled: Boolean = true,
    commentButtonEnabled: Boolean = false,
    onOpenComments: () -> Unit = {},
    showBack: Boolean = true,
    showSongProperties: Boolean = true,
    showSleepTimer: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLike: Boolean = true,
    autoArtworkFallback: Boolean = true,
    topBarStyle: PlayerTopBarStyle = PlayerTopBarStyle.ACTIONS,
    likePosition: PlayerActionPosition = PlayerActionPosition.TRACK_INFO,
    sleepTimerPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    lyricsPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    queuePosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    shufflePosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_START,
    repeatPosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_END,
    commentsPosition: PlayerActionPosition = PlayerActionPosition.TRACK_INFO,
    showAmbience: Boolean = false,
    ambiencePosition: PlayerActionPosition = PlayerActionPosition.HIDDEN,
    onOpenAmbience: () -> Unit = {},
    artworkTapShowsLyrics: Boolean = false,
    playerSwipeMode: PlayerSwipeMode = PlayerSwipeMode.ARTWORK,
    waveform: WaveformData? = null,
    alwaysShowLyrics: Boolean = false,
    centerTrackInfo: Boolean = false,
    playButtonCornerRadiusDp: Int = 36,
    playButtonWide: Boolean = false,
    playButtonAnimateRadius: Boolean = false,
    playButtonPlayingRadiusDp: Int = 12,
    showOneLineLyric: Boolean = true,
    lyricsLook: LyricsLook = LyricsLook.DEFAULT,
    lyricsFontScale: Float = 1f,
    oneLineLyricsFontScale: Float = 1f,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    showSectionSeparator: Boolean = false,
    actionOrder: List<PlayerCustomAction> = PlayerCustomAction.entries,
    lyricsAvailable: Boolean = rememberLyricsAvailable(expectedSongId = uiState.currentSong?.id),
    currentLyricLine: com.tanos.inami.model.LyricLine? = rememberCurrentLyricLine(),
    lyricsSourceReport: com.tanos.inami.model.LyricsSourceReport? = null,
    onLyricsSourcesOpened: () -> Unit = {},
    playerStyle: PlayerStyle = PlayerStyle(),
    palette: ArtworkPalette? = null,
    audioQuality: AudioQuality? = null,
    outputRoute: AndroidOutputRoute? = null,
) {
    val configuration = LocalConfiguration.current
    androidx.compose.runtime.CompositionLocalProvider(
        com.tanos.inami.feature.player.style.LocalOutputDeviceOnlyWithDevices provides playerStyle.outputDeviceOnlyWithDevices,
    ) {
        NowPlayingScreen(
            state = uiState,
            onNavigateUp = onNavigateUp,
            onOpenQueue = onOpenQueue,
            onOpenLyrics = onOpenLyrics,
            onOpenSongOptions = onOpenSongOptions,
            onOpenSpeed = onOpenSpeed,
            progressBarStyle = progressBarStyle,
            progressBarStateStyles = progressBarStateStyles,
            defaultPlayerLayout = defaultPlayerLayout,
            fluidProgressEnabled = fluidProgressEnabled,
            onPlayPause = onPlayPause,
            onSkipNext = onSkipNext,
            onSkipPrevious = onSkipPrevious,
            onSeekFraction = onSeekFraction,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onToggleLike = onToggleLike,
            onHoldShuffle = onHoldShuffle,
            onOpenSleepTimer = { onShowSleepSheetChange(true) },
            commentButtonEnabled = commentButtonEnabled,
            onOpenComments = onOpenComments,
            showBack = showBack,
            showSongProperties = showSongProperties,
            showSleepTimer = showSleepTimer,
            showLyricsAction = showLyrics,
            showQueue = showQueue,
            showShuffle = showShuffle,
            showRepeat = showRepeat,
            showLike = showLike,
            autoArtworkFallback = autoArtworkFallback,
            topBarStyle = topBarStyle,
            likePosition = likePosition,
            sleepTimerPosition = sleepTimerPosition,
            lyricsPosition = lyricsPosition,
            queuePosition = queuePosition,
            shufflePosition = shufflePosition,
            repeatPosition = repeatPosition,
            commentsPosition = commentsPosition,
            showAmbience = showAmbience,
            ambiencePosition = ambiencePosition,
            onOpenAmbience = onOpenAmbience,
            artworkTapShowsLyrics = artworkTapShowsLyrics,
            playerSwipeMode = playerSwipeMode,
            waveform = waveform,
            alwaysShowLyrics = alwaysShowLyrics,
            centerTrackInfo = centerTrackInfo,
            playButtonCornerRadiusDp = playButtonCornerRadiusDp,
            playButtonWide = playButtonWide,
            playButtonAnimateRadius = playButtonAnimateRadius,
            playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
            showOneLineLyric = showOneLineLyric,
            lyricsLook = lyricsLook,
            lyricsFontScale = lyricsFontScale,
            oneLineLyricsFontScale = oneLineLyricsFontScale,
            animationSpeed = animationSpeed,
            showSectionSeparator = showSectionSeparator,
            actionOrder = actionOrder,
            lyricsAvailable = lyricsAvailable,
            currentLyricLine = currentLyricLine,
            lyricsSourceReport = lyricsSourceReport,
            onLyricsSourcesOpened = onLyricsSourcesOpened,
            lyricsPanel = { panelModifier, containerColor, look, fontScale ->
                EmbeddedLyricsPanel(
                    modifier = panelModifier,
                    containerColor = containerColor,
                    look = look,
                    fontScale = fontScale,
                )
            },
            loudLyrics = { slotModifier, ink, accent, scale, fallback ->
                LoudLyrics(ink = ink, accent = accent, scale = scale, modifier = slotModifier, fallback = fallback)
            },
            platformBackHandler = { enabled, onBack -> BackHandler(enabled = enabled, onBack = onBack) },
            landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            availableHeightDp = configuration.screenHeightDp.toFloat(),
            style = playerStyle,
            palette = palette,
            audioQuality = audioQuality,
            outputRoute = outputRoute,
            modifier = modifier,
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            state = uiState.sleepTimer,
            suggestedMinutes = sleepTimerHintMinutes,
            onStartDuration = { onStartSleepTimer(it); onShowSleepSheetChange(false) },
            onStartEndOfTrack = { onStartEndOfTrack(); onShowSleepSheetChange(false) },
            onExtend = onExtend,
            onCancel = { onCancelSleepTimer(); onShowSleepSheetChange(false) },
            onPause = onPauseSleepTimer,
            onResume = onResumeSleepTimer,
            onDismiss = { onShowSleepSheetChange(false) },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlayerScreenPreview() {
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
        PlayerScreenContent(
            uiState = sampleState,
            showSleepSheet = false,
            onShowSleepSheetChange = {},
            onPlayPause = {},
            onSkipNext = {},
            onSkipPrevious = {},
            onSeekFraction = {},
            onToggleShuffle = {},
            onCycleRepeat = {},
            onToggleLike = {},
            onStartSleepTimer = {},
            onStartEndOfTrack = {},
            onExtend = {},
            onCancelSleepTimer = {},
            onPauseSleepTimer = {},
            onResumeSleepTimer = {},
            onNavigateUp = {},
            onOpenQueue = {},
            onOpenLyrics = {},
            progressBarStyle = ProgressBarStyle.CAPSULE,
            fluidProgressEnabled = true,
            lyricsAvailable = true,
            currentLyricLine = com.tanos.inami.model.LyricLine(0L, "Sample lyric line")
        )
    }
}
