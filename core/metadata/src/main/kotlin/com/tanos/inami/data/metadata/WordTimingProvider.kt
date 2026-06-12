package com.tanos.inami.data.metadata

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.WordTiming

interface WordTimingProvider {
    val isAvailable: Boolean

    suspend fun wordsFor(line: LyricLine, nextLineStartMs: Long, audioUri: String): List<WordTiming>
}

class NoOpWordTimingProvider : WordTimingProvider {
    override val isAvailable: Boolean = false

    override suspend fun wordsFor(
        line: LyricLine,
        nextLineStartMs: Long,
        audioUri: String,
    ): List<WordTiming> {
        // TODO: integrate forced alignment over decoded PCM (e.g. a CTC/Viterbi aligner)
        return emptyList()
    }
}
