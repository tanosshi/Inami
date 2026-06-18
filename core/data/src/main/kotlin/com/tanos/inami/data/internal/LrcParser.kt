package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics

internal object LrcParser {

    private val TIMESTAMP = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    fun parse(raw: String?): Lyrics {
        if (raw.isNullOrBlank()) return Lyrics.None
        if (raw.trim().equals("instrumental", ignoreCase = true)) return Lyrics.Instrumental

        val lines = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val matches = TIMESTAMP.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            for (match in matches) {
                lines += LyricLine(startMs = match.toMillis(), text = text)
            }
        }
        return if (lines.isNotEmpty()) {
            Lyrics.Synced(lines.distinctBy { it.startMs }.sortedBy { it.startMs })
        } else {
            Lyrics.Plain(raw.trim())
        }
    }

    private fun MatchResult.toMillis(): Long {
        val minutes = groupValues[1].toLong()
        val seconds = groupValues[2].toLong()
        val fractionRaw = groupValues.getOrNull(3).orEmpty()
        val fractionMs = when (fractionRaw.length) {
            0 -> 0L
            1 -> fractionRaw.toLong() * 100
            2 -> fractionRaw.toLong() * 10
            else -> fractionRaw.take(3).toLong()
        }
        return (minutes * 60 + seconds) * 1000 + fractionMs
    }
}
