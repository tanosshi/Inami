package com.tanos.inami.feature.profile.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.profile.component.RecFeed
import com.tanos.inami.feature.profile.viewmodel.GenreRecsViewModel
import com.tanos.inami.model.BoredSignal

@Composable
fun GenreRecsScreen(
    modifier: Modifier = Modifier,
    viewModel: GenreRecsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val nowPlayingTrackId by viewModel.nowPlayingTrackId.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize()) {
        if (uiState.isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else {
            RecFeed(
                candidates = uiState.candidates,
                nowPlayingTrackId = nowPlayingTrackId,
                onPlay = viewModel::play,
                onTogglePlayPause = viewModel::togglePlayPause,
                modifier = Modifier.fillMaxSize(),
            )
        }

        AnimatedVisibility(
            visible = uiState.boredSignal != BoredSignal.NONE,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            BoredBanner(
                signal = uiState.boredSignal,
                onDismiss = viewModel::dismissBored,
            )
        }
    }
}

@Composable
private fun BoredBanner(
    signal: BoredSignal,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Mood, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(
                text = boredMessage(signal),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss")
            }
        }
    }
}

private fun boredMessage(signal: BoredSignal): String = when (signal) {
    BoredSignal.CONSECUTIVE_SKIPS -> "Skipping a lot? Try these picks from your top genres."
    BoredSignal.LONG_IDLE -> "Quiet for a while — here's something from your favorites."
    BoredSignal.REPEAT_LOOP -> "On repeat? Break the loop with these genre picks."
    BoredSignal.LONG_PAUSE -> "Paused for a bit? Pick the vibe back up."
    BoredSignal.NONE -> ""
}
