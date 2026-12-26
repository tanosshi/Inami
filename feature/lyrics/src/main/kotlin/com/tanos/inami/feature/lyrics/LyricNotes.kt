package com.tanos.inami.feature.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.Lyrics

/** Small texts above the lyric lines, by line index: a translation, for example. */
@Immutable
internal data class LyricNotes(private val byLine: List<List<String>>) {
    operator fun get(index: Int): List<String> = byLine.getOrElse(index) { emptyList() }

    fun pick(indices: List<Int>): LyricNotes = LyricNotes(indices.map(::get))
}

/**
 * [other] line by line next to [original], or null when the two don't belong together. Synced lines are matched by
 * their start, since either side can have dropped a line; plain text has nothing but its line count.
 */
internal fun alignedLines(original: Lyrics, other: Lyrics): List<String?>? = when {
    original is Lyrics.Synced && other is Lyrics.Synced -> {
        val byStart = other.lines.groupByTo(HashMap()) { it.startMs }.mapValues { ArrayDeque(it.value) }
        original.lines.map { byStart[it.startMs]?.removeFirstOrNull()?.text }.takeIf { lines -> lines.any { !it.isNullOrBlank() } }
    }
    original is Lyrics.Plain && other is Lyrics.Plain ->
        other.text.split('\n').takeIf { it.size == original.text.split('\n').size }
    else -> null
}

/** [layers] from top to bottom. A note that only repeats its line, like an English hook in a Korean song, is left out. */
internal fun lyricNotes(original: Lyrics, layers: List<List<String?>>): LyricNotes? {
    val lines = when (original) {
        is Lyrics.Synced -> original.lines.map { it.text }
        is Lyrics.Plain -> original.text.split('\n')
        else -> return null
    }
    val notes = lines.mapIndexed { index, line ->
        val seen = hashSetOf(line.letters())
        layers.mapNotNull { layer ->
            layer.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() && line.isNotBlank() && seen.add(it.letters()) }
        }
    }
    return LyricNotes(notes).takeIf { notes.any(List<String>::isNotEmpty) }
}

private fun String.letters(): String = lowercase().filter(Char::isLetterOrDigit)

/** Lyrics without timing, each line under its notes. */
internal fun Lyrics.Plain.withNotes(notes: LyricNotes?, style: TextStyle, color: Color): AnnotatedString {
    if (notes == null) return AnnotatedString(text)
    val small = style.toSpanStyle().copy(color = color)
    return buildAnnotatedString {
        text.split('\n').forEachIndexed { index, line ->
            if (index > 0) append('\n')
            notes[index].forEach { note -> withStyle(small) { append(note) }; append('\n') }
            append(line)
        }
    }
}

/** Opacity of the notes, which fade in once for the whole panel instead of again for each line scrolled into view. */
@Composable
internal fun rememberNotesAlpha(notes: LyricNotes?): () -> Float {
    val motion = InamiMotion.current
    val alpha = remember { Animatable(if (notes == null) 0f else 1f) }
    LaunchedEffect(notes != null) {
        if (notes == null) alpha.snapTo(0f) else alpha.animateTo(1f, motion.effects())
    }
    return remember(alpha) { { alpha.value } }
}

@Composable
internal fun LyricNotesText(notes: List<String>, style: TextStyle, color: Color, alpha: () -> Float) {
    notes.forEachIndexed { index, note ->
        Text(
            text = note,
            style = style,
            color = color,
            modifier = Modifier
                .fillMaxWidth()
                // Letters that hop as they are sung need this much room below the last note.
                .padding(bottom = if (index == notes.lastIndex) 4.dp else 0.dp)
                .graphicsLayer { this.alpha = alpha() },
        )
    }
}
