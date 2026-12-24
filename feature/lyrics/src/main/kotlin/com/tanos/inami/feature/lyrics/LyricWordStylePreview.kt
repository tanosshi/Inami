package com.tanos.inami.feature.lyrics

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.LyricsWordStyle
import com.tanos.inami.model.WordTiming

/** A few looping words drawn by the real lyrics renderer, so a style looks in settings the way it does in a song. */
@Composable
fun LyricWordStylePreview(style: LyricsWordStyle, modifier: Modifier = Modifier) {
    val position = remember { mutableLongStateOf(PreviewLoopMs) }
    val moves = InamiMotion.current.decorative
    LaunchedEffect(moves) {
        if (!moves) {
            position.longValue = PreviewLoopMs
            return@LaunchedEffect
        }
        val start = withFrameMillis { it }
        while (true) withFrameMillis { position.longValue = (it - start) % PreviewLoopMs }
    }
    Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
        WordSyncedLyricLine(
            line = PreviewLine,
            positionMs = { position.longValue },
            style = MaterialTheme.typography.titleMediumEmphasized,
            sungColor = MaterialTheme.colorScheme.primary,
            unsungColor = MaterialTheme.colorScheme.outline,
            wordStyle = style,
        )
    }
}

private val PreviewLine = LyricLine(
    startMs = 0L,
    text = "Sing it slowly",
    words = listOf(
        WordTiming(300L, 700L, "Sing "),
        WordTiming(700L, 950L, "it "),
        WordTiming(950L, 2_100L, "slowly"),
    ),
)
private const val PreviewLoopMs = 3_300L
