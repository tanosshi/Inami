package com.tanos.inami.feature.player

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.lyrics.EmbeddedLyricsPanel
import com.tanos.inami.feature.lyrics.LyricsViewModel
import com.tanos.inami.feature.lyrics.rememberCurrentLyricLine
import com.tanos.inami.feature.lyrics.rememberLyricsAvailable
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle

@Composable
fun NowPlayingRoute(
    onNavigateUp: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenLyrics: () -> Unit = {},
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    defaultPlayerLayout: DefaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    fluidProgressEnabled: Boolean = true,
    playerSwipeMode: PlayerSwipeMode = PlayerSwipeMode.ARTWORK,
    viewModel: PlayerViewModel = hiltViewModel(),
    lyricsViewModel: LyricsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.screenState.collectAsStateWithLifecycle()
    val positionMs = viewModel.positionMs.collectAsStateWithLifecycle()
    val findingDownloadSources by viewModel.findingDownloadSources.collectAsStateWithLifecycle()
    val waveform by viewModel.waveform.collectAsStateWithLifecycle()
    val skippedRanges by viewModel.skippedRanges.collectAsStateWithLifecycle()
    val lyricsSourceReport by lyricsViewModel.sourceReport.collectAsStateWithLifecycle()
    val lyricsAvailable = rememberLyricsAvailable(expectedSongId = uiState.currentSong?.id)
    val currentLyricLine = rememberCurrentLyricLine()
    var showSleepSheet by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val configuration = LocalConfiguration.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.downloadMessages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(findingDownloadSources) {
        if (findingDownloadSources) {
            snackbarHostState.showSnackbar("Finding download sources…", duration = SnackbarDuration.Indefinite)
        }
    }

    CompositionLocalProvider(LocalPlaybackPositionMs provides positionMs, LocalSkippedRanges provides skippedRanges) {
        Box(modifier) {
            NowPlayingScreen(
                state = uiState,
                onNavigateUp = onNavigateUp,
                onOpenQueue = onOpenQueue,
                onOpenLyrics = onOpenLyrics,
                progressBarStyle = progressBarStyle,
                progressBarStateStyles = progressBarStateStyles,
                defaultPlayerLayout = defaultPlayerLayout,
                fluidProgressEnabled = fluidProgressEnabled,
                playerSwipeMode = playerSwipeMode,
                waveform = waveform,
                lyricsAvailable = lyricsAvailable,
                currentLyricLine = currentLyricLine,
                lyricsSourceReport = lyricsSourceReport,
                lyricsPanel = { panelModifier, containerColor, look, fontScale ->
                    EmbeddedLyricsPanel(
                        modifier = panelModifier,
                        containerColor = containerColor,
                        look = look,
                        fontScale = fontScale,
                    )
                },
                platformBackHandler = { enabled, onBack -> BackHandler(enabled = enabled, onBack = onBack) },
                landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
                availableHeightDp = configuration.screenHeightDp.toFloat(),
                onPlayPause = { haptic.raindropSplashClean(); viewModel.playPause() },
                onSkipNext = viewModel::skipToNext,
                onSkipPrevious = viewModel::skipToPrevious,
                onSeekFraction = viewModel::seekToFraction,
                onToggleShuffle = { haptic.raindropSplashClean(); viewModel.toggleShuffle() },
                onHoldShuffle = viewModel::startOnlineRadioShuffle,
                onCycleRepeat = { haptic.raindropSplashClean(); viewModel.cycleRepeatMode() },
                onToggleLike = { haptic.raindropSplashClean(); viewModel.toggleLike() },
                onOpenSleepTimer = {
                    haptic.raindropSplashClean()
                    viewModel.onSleepTimerOpened()
                    showSleepSheet = true
                },
                modifier = Modifier.fillMaxSize(),
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            )
        }
    }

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
