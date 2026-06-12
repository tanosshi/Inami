package com.tanos.inami.feature.lyrics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.model.Lyrics

@Composable
fun EmbeddedLyricsPanel(
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
    viewModel: LyricsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
    ) {
        when (val lyrics = state.lyrics) {
            is Lyrics.Synced -> SyncedPanel(
                lines = lyrics.lines.map { it.startMs to it.text },
                positionMs = positionMs,
                textColor = textColor,
                accentColor = accentColor,
                onSeek = viewModel::onSeek,
            )

            is Lyrics.Plain -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Text(
                    text = lyrics.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor,
                )
            }

            Lyrics.Instrumental -> CenteredHint("Instrumental ♪", textColor)

            Lyrics.None -> Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = state.errorMessage ?: "No lyrics yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = viewModel::onLoad, enabled = state.canLoad) {
                    Text(if (state.isLoading) "Loading…" else "Load lyrics", color = accentColor)
                }
            }
        }
    }
}

@Composable
fun rememberCurrentLyricLine(viewModel: LyricsViewModel = hiltViewModel()): String? {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val lines = (state.lyrics as? Lyrics.Synced)?.lines ?: return null
    if (lines.isEmpty()) return null
    return remember(lines, positionMs) {
        lines.getOrNull(activeLineIndex(lines, positionMs))?.text?.takeIf { it.isNotBlank() }
    }
}

@Composable
fun rememberLyricsAvailable(viewModel: LyricsViewModel = hiltViewModel()): Boolean {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    return state.lyrics !is Lyrics.None
}

@Composable
private fun SyncedPanel(
    lines: List<Pair<Long, String>>,
    positionMs: Long,
    textColor: Color,
    accentColor: Color,
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val activeIndex = remember(lines, positionMs) {
        lines.indexOfLast { (startMs, _) -> startMs <= positionMs }.coerceAtLeast(0)
    }
    LaunchedEffect(activeIndex) {
        listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        itemsIndexed(lines) { index, (startMs, text) ->
            val isActive = index == activeIndex
            Text(
                text = text.ifBlank { "♪" },
                style = if (isActive) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    isActive -> accentColor
                    index == activeIndex - 1 || index == lines.lastIndex -> textColor.copy(alpha = 0.32f)
                    else -> textColor.copy(alpha = 0.55f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSeek(startMs) }
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun CenteredHint(text: String, textColor: Color) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor.copy(alpha = 0.7f),
        )
    }
}
