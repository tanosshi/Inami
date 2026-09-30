package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics

object LrcParser {
    private val timestamp = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val creditPrefix = Regex(
        "^\\s*(作词|作曲|编曲|編曲|制作人|词|曲|" +
            "lyric(s|ist)?|artist|writer|composer|producer|arrang(er|ed)|title|album)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    private val sectionSkip = Regex("^\\s*\\[(intro|prologue)]\\s*$", RegexOption.IGNORE_CASE)
    private val instrumentalMark = Regex(
        "^\\s*(instrumental|\\[au:\\s*instrumental]|\\[instrumental\\s*[:=]\\s*true])\\s*$",
        RegexOption.IGNORE_CASE,
    )

    fun parse(raw: String?, process: Boolean = true): Lyrics {
        if (raw.isNullOrBlank() || raw.trim().equals("null", ignoreCase = true)) return Lyrics.None
        if (instrumentalMark.matches(raw.trim())) return Lyrics.Instrumental

        val lines = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val matches = timestamp.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            if (process && text.shouldSkip()) continue
            for (match in matches) lines += LyricLine(startMs = match.toMillis(), text = text)
        }
        if (lines.isNotEmpty()) return Lyrics.Synced(lines.distinctBy(LyricLine::startMs).sortedBy(LyricLine::startMs))

        val plain = if (process) {
            raw.lineSequence().filterNot { it.trim().shouldSkip() }.joinToString("\n").trim()
        } else {
            raw.trim()
        }
        return if (plain.isBlank()) Lyrics.None else Lyrics.Plain(plain)
    }

    private fun String.shouldSkip(): Boolean =
        isNotBlank() && (creditPrefix.containsMatchIn(this) || sectionSkip.matches(this))

    private fun MatchResult.toMillis(): Long {
        val fraction = groupValues.getOrNull(3).orEmpty()
        val fractionMs = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            else -> fraction.take(3).toLong()
        }
        return (groupValues[1].toLong() * 60 + groupValues[2].toLong()) * 1_000 + fractionMs
    }
}
