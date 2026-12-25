package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.isInstrumentalPlaceholderLyrics
import com.tanos.inami.model.isRawLyricsPayload
import com.tanos.inami.model.WordTiming

object LrcParser {
    private val timestamp = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val wordStamp = Regex("<(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    private val creditPrefix = Regex(
        "^\\s*(作词|作詞|作曲|编曲|編曲|制作人|词|曲|작사|작곡|편곡|프로듀서|" +
            "lyric(s|ist)?|artist|(song)?writ(er|ers|ten(\\s+by)?)|words|music|composer|producer|arrang(er|ed)|title|album)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    private val creditLead = Regex(
        "^\\s*(produc(e|ed|er|ers|tion)|compos(e|ed|er|ers|ition)|lyric(s|ist|ists)?|(written|words|music)\\s+by)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val bracketed = Regex("[(\\[（【][^)\\]）】]*[)\\]）】]")
    private val headerSeparators = listOf(" - ", " – ", " — ", "|", "「", "『", "《", "\"", "“")
    private val sectionSkip = Regex("^\\s*\\[(intro|prologue)]\\s*$", RegexOption.IGNORE_CASE)
    private val instrumentalMark = Regex(
        "^\\s*(instrumental|\\[au:\\s*instrumental]|\\[instrumental\\s*[:=]\\s*true])\\s*$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Enhanced LRC (`[00:01.00]<00:01.00>word <00:01.40>word`) always loses its word stamps from the line text;
     * [wordTiming] decides whether they become [LyricLine.words]; [predictWords] estimates words for lines without them.
     */
    fun parse(
        raw: String?,
        process: Boolean = true,
        title: String? = null,
        artist: String? = null,
        wordTiming: Boolean = false,
        predictWords: Boolean = false,
    ): Lyrics {
        if (raw.isNullOrBlank() || raw.trim().equals("null", ignoreCase = true)) return Lyrics.None
        if (instrumentalMark.matches(raw.trim()) || isInstrumentalPlaceholderLyrics(raw)) return Lyrics.Instrumental
        if (isRawLyricsPayload(raw)) return Lyrics.None

        val header = if (process) TitleHeader.of(title, artist) else null
        var firstLyricSeen = false
        val lines = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val matches = timestamp.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val (text, words) = parseWords(rawLine.substring(matches.last().range.last + 1))
            if (process && text.shouldSkip()) continue
            if (text.isNotBlank() && !firstLyricSeen) {
                firstLyricSeen = true
                if (header?.matches(text) == true) continue
            }
            val firstStartMs = matches.first().toMillis()
            for (match in matches) {
                val startMs = match.toMillis()
                val shift = startMs - firstStartMs
                lines += LyricLine(
                    startMs = startMs,
                    text = text,
                    words = if (wordTiming) words.map { it.shifted(shift) } else emptyList(),
                )
            }
        }
        if (lines.isNotEmpty()) {
            val synced = lines.distinctBy(LyricLine::startMs).sortedBy(LyricLine::startMs).withWordEnds()
            return Lyrics.Synced(
                lines = if (wordTiming && predictWords) WordTimingEstimator.estimate(synced) else synced,
                attribution = LyricsAttribution.of(raw),
            )
        }

        val untagged = LyricsAttribution.strip(raw)
        val plain = if (process) {
            val kept = untagged.replace(wordStamp, "").lineSequence().filterNot { it.trim().shouldSkip() }.toMutableList()
            val firstLyric = kept.indexOfFirst(String::isNotBlank)
            if (firstLyric >= 0 && header?.matches(kept[firstLyric]) == true) kept.removeAt(firstLyric)
            kept.joinToString("\n").trim()
        } else {
            untagged.replace(wordStamp, "").trim()
        }
        return if (plain.isBlank()) Lyrics.None else Lyrics.Plain(plain, LyricsAttribution.of(raw))
    }

    /**
     * Splits a line body into clean text and its words. Whitespace-only segments fold into the previous word so
     * `words.joinToString("") { it.text } == text`; a trailing stamp with no text marks the last word's end.
     */
    private fun parseWords(body: String): Pair<String, List<WordTiming>> {
        val stamps = wordStamp.findAll(body).toList()
        if (stamps.isEmpty()) return body.trim() to emptyList()
        val words = mutableListOf<WordTiming>()
        var leading = body.substring(0, stamps.first().range.first)
        stamps.forEachIndexed { index, stamp ->
            val segment = body.substring(stamp.range.last + 1, stamps.getOrNull(index + 1)?.range?.first ?: body.length)
            val startMs = stamp.toMillis()
            val previous = words.lastOrNull()
            if (previous != null && previous.endMs == OPEN_END) {
                words[words.lastIndex] = previous.copy(endMs = startMs)
            }
            when {
                segment.isBlank() && words.isNotEmpty() -> words[words.lastIndex] = words.last().let { it.copy(text = it.text + segment) }
                segment.isBlank() -> Unit
                else -> {
                    words += WordTiming(startMs = startMs, endMs = OPEN_END, text = leading + segment)
                    leading = ""
                }
            }
        }
        if (words.isEmpty()) return body.replace(wordStamp, "").trim() to emptyList()
        words[0] = words[0].let { it.copy(text = it.text.trimStart()) }
        words[words.lastIndex] = words.last().let { it.copy(text = it.text.trimEnd()) }
        val ordered = words.zipWithNext().all { (a, b) -> a.startMs <= b.startMs }
        val text = words.joinToString("") { it.text }
        return text to if (ordered) words else emptyList()
    }

    /** Closes words left open by a missing end stamp at the next line, capped so a held note doesn't crawl. */
    private fun List<LyricLine>.withWordEnds(): List<LyricLine> = mapIndexed { index, line ->
        if (line.words.none { it.endMs == OPEN_END }) return@mapIndexed line
        val nextStart = getOrNull(index + 1)?.startMs
        line.copy(
            words = line.words.map { word ->
                if (word.endMs != OPEN_END) {
                    word
                } else {
                    val cap = word.startMs + MAX_OPEN_WORD_MS
                    word.copy(endMs = (nextStart?.coerceAtMost(cap) ?: cap).coerceAtLeast(word.startMs))
                }
            },
        )
    }

    /** Repeated lines (`[00:10.00][00:50.00]…`) reuse the words of the first stamp. */
    private fun WordTiming.shifted(shift: Long): WordTiming =
        if (shift == 0L) this else copy(startMs = startMs + shift, endMs = if (endMs == OPEN_END) OPEN_END else endMs + shift)

    private const val OPEN_END = Long.MIN_VALUE
    private const val MAX_OPEN_WORD_MS = 1_500L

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
