package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics

object LrcParser {
    private val timestamp = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val creditPrefix = Regex(
        "^\\s*(作词|作詞|作曲|编曲|編曲|制作人|词|曲|작사|작곡|편곡|프로듀서|" +
            "lyric(s|ist)?|artist|writer|composer|producer|arrang(er|ed)|title|album)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    private val creditLead = Regex(
        "^\\s*(produc(e|ed|er|ers|tion)|compos(e|ed|er|ers|ition)|lyric(s|ist|ists)?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val bracketed = Regex("[(\\[（【][^)\\]）】]*[)\\]）】]")
    private val headerSeparators = listOf(" - ", " – ", " — ", "|", "「", "『", "《", "\"", "“")
    private val sectionSkip = Regex("^\\s*\\[(intro|prologue)]\\s*$", RegexOption.IGNORE_CASE)
    private val instrumentalMark = Regex(
        "^\\s*(instrumental|\\[au:\\s*instrumental]|\\[instrumental\\s*[:=]\\s*true])\\s*$",
        RegexOption.IGNORE_CASE,
    )

    fun parse(raw: String?, process: Boolean = true, title: String? = null, artist: String? = null): Lyrics {
        if (raw.isNullOrBlank() || raw.trim().equals("null", ignoreCase = true)) return Lyrics.None
        if (instrumentalMark.matches(raw.trim())) return Lyrics.Instrumental

        val header = if (process) TitleHeader.of(title, artist) else null
        var firstLyricSeen = false
        val lines = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val matches = timestamp.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            if (process && text.shouldSkip()) continue
            if (text.isNotBlank() && !firstLyricSeen) {
                firstLyricSeen = true
                if (header?.matches(text) == true) continue
            }
            for (match in matches) lines += LyricLine(startMs = match.toMillis(), text = text)
        }
        if (lines.isNotEmpty()) return Lyrics.Synced(lines.distinctBy(LyricLine::startMs).sortedBy(LyricLine::startMs))

        val plain = if (process) {
            val kept = raw.lineSequence().filterNot { it.trim().shouldSkip() }.toMutableList()
            val firstLyric = kept.indexOfFirst(String::isNotBlank)
            if (firstLyric >= 0 && header?.matches(kept[firstLyric]) == true) kept.removeAt(firstLyric)
            kept.joinToString("\n").trim()
        } else {
            raw.trim()
        }
        return if (plain.isBlank()) Lyrics.None else Lyrics.Plain(plain)
    }

    private fun String.shouldSkip(): Boolean =
        isNotBlank() && (creditPrefix.containsMatchIn(this) || creditLead.containsMatchIn(this) || sectionSkip.matches(this))

    /** First-line "Artist - Title" style banners; a lyric that merely sings the title is kept. */
    private class TitleHeader(private val title: String, private val artist: String?) {
        fun matches(line: String): Boolean {
            val normalized = normalize(line)
            if (!" $normalized ".contains(" $title ")) return false
            if (normalize(line.replace(bracketed, " ")) == title) return true
            if (artist != null && " $normalized ".contains(" $artist ")) return true
            return headerSeparators.any { line.contains(it) }
        }

        companion object {
            fun of(title: String?, artist: String?): TitleHeader? {
                val core = title?.replace(bracketed, " ")?.let(::normalize)?.takeIf { it.length >= 2 } ?: return null
                return TitleHeader(core, artist?.let(::normalize)?.takeIf { it.length >= 2 })
            }

            private fun normalize(text: String): String = buildString(text.length) {
                var pendingSpace = false
                for (char in text) {
                    if (char.isLetterOrDigit()) {
                        if (pendingSpace && isNotEmpty()) append(' ')
                        append(char.lowercaseChar())
                        pendingSpace = false
                    } else {
                        pendingSpace = true
                    }
                }
            }
        }
    }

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
