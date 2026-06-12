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
import com.tanos.inami.feature.streaming.download.DownloadsScreen
import com.tanos.inami.feature.streaming.search.SearchScreen

@Composable
fun StreamingScreen(
    modifier: Modifier = Modifier,
    showBackendBadge: Boolean = false,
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
                    onOpenDownloads = { screen = StreamingTab.DOWNLOADS },
                    showBackendBadge = showBackendBadge,
                )

            StreamingTab.DOWNLOADS ->
                DownloadsScreen(onNavigateUp = { screen = StreamingTab.SEARCH })
        }
    }
}

private enum class StreamingTab { SEARCH, DOWNLOADS }
