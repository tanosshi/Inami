package com.tanos.inami.feature.streaming

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.streaming.download.DownloadsScreen
import com.tanos.inami.feature.streaming.search.SearchScreen
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.YouTubeMusicPlaylist

@Composable
fun StreamingScreen(
    modifier: Modifier = Modifier,
    showBackendBadge: Boolean = false,
    onOpenArtist: (RemoteArtist) -> Unit = {},
    onOpenPlaylist: (YouTubeMusicPlaylist) -> Unit = {},
    onOpenDownloads: (() -> Unit)? = null,
) {
    var screen by rememberSaveable { mutableStateOf(StreamingTab.SEARCH) }

    AnimatedContent(
        targetState = screen,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "streamingTab",
        modifier = modifier,
    ) { target ->
        when (target) {
            StreamingTab.SEARCH ->
                SearchScreen(
                    onOpenDownloads = onOpenDownloads ?: { screen = StreamingTab.DOWNLOADS },
                    showBackendBadge = showBackendBadge,
                    onOpenArtist = onOpenArtist,
                    onOpenPlaylist = onOpenPlaylist,
                )

            StreamingTab.DOWNLOADS ->
                DownloadsScreen(onNavigateUp = { screen = StreamingTab.SEARCH })
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun StreamingScreenPreview() {
    InamiTheme {
        StreamingScreen()
    }
}

private enum class StreamingTab { SEARCH, DOWNLOADS }
