package com.tanos.inami.model

sealed interface Lyrics {
    data class Synced(val lines: List<LyricLine>) : Lyrics

    data class Plain(val text: String) : Lyrics

    data object Instrumental : Lyrics

    data object None : Lyrics
}

data class LyricLine(
    val startMs: Long,
    val text: String,
    val words: List<WordTiming> = emptyList(),
    /** True when [words] were predicted from line timing rather than provided by the lyrics. */
    val wordsEstimated: Boolean = false,
)

data class WordTiming(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)
