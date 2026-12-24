package com.tanos.inami.feature.lyrics.overlay

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.LyricsSample

private val Passage = listOf(
    "Lorem ipsum dolor sit amet" to "Pain itself, for its own sake",
    "consectetur adipiscing elit" to "is loved and sought by no one",
    "sed do eiusmod tempor incididunt" to "yet there are times when it happens",
    "ut labore et dolore magna aliqua" to "that toil and pain bring great joy",
    "Ut enim ad minim veniam" to "To take a small example",
    "quis nostrud exercitation" to "who of us would ever train",
    "ullamco laboris nisi" to "through hard and tiring work",
    "ut aliquip ex ea commodo consequat" to "except to gain something from it?",
)

/** Stands in while the library has no song with enough synced lyrics. */
val LoremLyrics = LyricsSample(
    songId = 0L,
    title = "Sample text",
    artist = "",
    album = "",
    lines = Passage.mapIndexed { index, (text, _) -> LyricLine(index.toLong(), text) },
)

internal val LoremTranslation: Map<Long, String> =
    Passage.withIndex().associate { (index, line) -> index.toLong() to line.second }
