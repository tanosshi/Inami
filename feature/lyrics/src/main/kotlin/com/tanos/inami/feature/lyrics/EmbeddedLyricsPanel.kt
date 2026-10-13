package com.tanos.inami.feature.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun EmbeddedLyricsPanel(
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
    look: com.tanos.inami.model.LyricsLook = com.tanos.inami.model.LyricsLook.DEFAULT,
    fontScale: Float = 1f,
    viewModel: LyricsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val style by viewModel.lyricsStyle.collectAsStateWithLifecycle()
    val clock = rememberLyricsPlaybackClock(viewModel)

    EmbeddedLyricsContent(
        state = state,
        positionMs = positionMs,
        onSeek = viewModel::onSeek,
        onLoad = viewModel::onLoad,
        onToggleTranslate = viewModel::onToggleTranslate,
        textColor = textColor,
        accentColor = accentColor,
        containerColor = containerColor,
        look = look,
        style = style,
        fontScale = fontScale,
        clock = clock,
        modifier = modifier
    )
}
