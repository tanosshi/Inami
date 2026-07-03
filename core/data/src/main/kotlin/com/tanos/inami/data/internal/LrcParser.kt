package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics

internal object LrcParser {

    private val TIMESTAMP = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    // Credit / metadata lines that are never actual lyrics.
    private val CREDIT_PREFIX = Regex(
        "^\\s*(作词|作曲|编曲|編曲|制作人|词|曲|" +
            "lyric(s|ist)?|artist|writer|composer|producer|arrang(er|ed)|title|album)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    // Structural section markers to skip when processing.
    private val SECTION_SKIP = Regex("^\\s*\\[(intro|prologue)]\\s*$", RegexOption.IGNORE_CASE)
    private val INSTRUMENTAL_MARK = Regex(
        "^\\s*(instrumental|\\[au:\\s*instrumental]|\\[instrumental\\s*[:=]\\s*true])\\s*$",
        RegexOption.IGNORE_CASE,
    )

    fun parse(raw: String?, process: Boolean = true): Lyrics {
        if (raw.isNullOrBlank() || raw.trim().equals("null", ignoreCase = true)) return Lyrics.None
        if (INSTRUMENTAL_MARK.matches(raw.trim())) return Lyrics.Instrumental

        val lines = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val matches = TIMESTAMP.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            if (process && text.shouldSkip()) continue
            for (match in matches) {
                lines += LyricLine(startMs = match.toMillis(), text = text)
            }
        }
        if (lines.isNotEmpty()) {
            return Lyrics.Synced(lines.distinctBy { it.startMs }.sortedBy { it.startMs })
        }
        val plain = if (process) {
            raw.lineSequence().filterNot { it.trim().shouldSkip() }.joinToString("\n").trim()
        } else {
            raw.trim()
        }
        return if (plain.isBlank()) Lyrics.None else Lyrics.Plain(plain)
    }

    private fun String.shouldSkip(): Boolean =
        isBlank().not() && (CREDIT_PREFIX.containsMatchIn(this) || SECTION_SKIP.matches(this))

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
