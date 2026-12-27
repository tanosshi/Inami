package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.model.SpotifyCollection

@Composable
fun SpotifyPlaylistOpenScreen(
    playlistId: String,
    title: String,
    onNavigateUp: () -> Unit,
    onOpened: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.spotifyOpen.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val kind = remember(playlistId) { SpotifyCollection.ofKey(playlistId)?.kind ?: "playlist" }

    LaunchedEffect(playlistId) {
        viewModel.openSpotifyPlaylist(playlistId)
    }
    LaunchedEffect(state.localPlaylistId) {
        state.localPlaylistId?.let(onOpened)
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
            InamiTopBar(title = title, onNavigateUp = onNavigateUp)
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val error = state.error
                if (error != null) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "This $kind did not open",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = {
                                haptic.quickClick()
                                viewModel.retryOpenSpotifyPlaylist(playlistId)
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Try again")
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(48.dp))
                        Text(
                            text = "Reading the $kind from Spotify…",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (kind == "album") {
                                "The album becomes a playlist here. Its songs appear as they are found on YouTube Music."
                            } else {
                                "Songs appear in the playlist as they are found on YouTube Music."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
