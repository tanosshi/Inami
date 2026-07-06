package com.tanos.inami.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.MiniPlayerBar
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song

@Composable
fun MiniPlayer(
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    MiniPlayerContent(
        state = uiState.playback,
        onPlayPause = viewModel::playPause,
        onSkipNext = viewModel::skipToNext,
        onSkipPrevious = viewModel::skipToPrevious,
        onExpand = onExpand,
        modifier = modifier
    )
}

@Composable
fun MiniPlayerContent(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipPrevious: () -> Unit = {},
) {
    MiniPlayerBar(
        state = state,
        onPlayPause = onPlayPause,
        onSkipNext = onSkipNext,
        onSkipPrevious = onSkipPrevious,
        onClick = onExpand,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun MiniPlayerPreview() {
    val sampleSong = Song(
        id = 1L,
        title = "Moonlight Sunrise",
        artist = "TWICE",
        album = "READY TO BE",
        durationMs = 180_000L,
        sourceUri = ""
    )
    val state = PlaybackState(
        currentSong = sampleSong,
        isPlaying = true,
        positionMs = 45_000L,
        durationMs = 180_000L
    )
    InamiTheme {
        MiniPlayerContent(
            state = state,
            onPlayPause = {},
            onSkipNext = {},
            onExpand = {}
        )
    }
}
