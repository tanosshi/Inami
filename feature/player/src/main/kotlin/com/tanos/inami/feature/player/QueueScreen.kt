package com.tanos.inami.feature.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    state: PlayerUiState,
    onNavigateUp: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onRetryRadio: () -> Unit = {},
    onKeepPlaying: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            InamiTopBar(
                title = state.radioTitle ?: "Playing queue",
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        val queue = state.queue
        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "The queue is empty",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        val listState = rememberLazyListState()
        LaunchedEffect(state.currentIndex) {
            if (state.currentIndex >= 0) {
                listState.animateScrollToItem(state.currentIndex.coerceAtMost(queue.lastIndex))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            state.radioSubtitle?.let { subtitle ->
                item(key = "song-radio-status") {
                    Text(
                        text = subtitle,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.canRetryRadio) {
                item(key = "song-radio-actions") {
                    Row(Modifier.padding(horizontal = 8.dp)) {
                        TextButton(onClick = onRetryRadio) { Text("Retry") }
                        TextButton(onClick = onKeepPlaying) { Text("Keep playing") }
                    }
                }
            }
            itemsIndexed(
                items = queue,
                key = { _, song -> song.id },
            ) { index, song ->
                QueueRow(
                    song = song,
                    isCurrent = index == state.currentIndex,
                    isPlaying = state.isPlaying,
                    onClick = { onPlayIndex(index) },
                )
            }
        }
    }
}

@Composable
internal fun QueueRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isCurrent) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    Surface(
        color = containerColor,
        contentColor = if (isCurrent) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                selected = isCurrent
                if (isCurrent) stateDescription = "Currently playing"
            }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(8.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isCurrent && isPlaying) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = "Now playing",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = formatTime(song.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun QueueScreenPreview() {
    val songs = listOf(
        Song(1L, "Moonlight Sunrise", "TWICE", "Ready to Be", 180_000L, sourceUri = ""),
        Song(2L, "Ditto", "NewJeans", "OMG", 186_000L, sourceUri = ""),
        Song(3L, "OMG", "NewJeans", "OMG", 213_000L, sourceUri = "")
    )
    val state = PlayerUiState(
        playback = PlaybackState(
            queue = songs,
            currentIndex = 1,
            isPlaying = true
        )
    )
    InamiTheme {
        QueueScreen(
            state = state,
            onNavigateUp = {},
            onPlayIndex = {}
        )
    }
}
