package com.tanos.inami.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun QueueRoute(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    QueueScreen(
        state = uiState,
        onNavigateUp = onNavigateUp,
        onPlayIndex = viewModel::playQueueIndex,
        onRetryRadio = viewModel::retrySongRadio,
        onKeepPlaying = viewModel::dismissSongRadio,
        modifier = modifier,
    )
}
