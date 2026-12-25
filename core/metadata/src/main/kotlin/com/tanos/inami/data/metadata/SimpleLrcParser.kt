package com.tanos.inami.data.metadata

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.isInstrumentalPlaceholderLyrics
import com.tanos.inami.model.isRawLyricsPayload

object SimpleLrcParser {
    private val TIMESTAMP = Regex("""\[(\d{1,2}):(\d{2})[.:](\d{2,3})]""")

    fun parse(raw: String?): Lyrics {
        if (raw.isNullOrBlank()) return Lyrics.None
        if (raw.trim().equals("instrumental", ignoreCase = true) || isInstrumentalPlaceholderLyrics(raw)) return Lyrics.Instrumental
        if (isRawLyricsPayload(raw)) return Lyrics.None

        val lines = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val parsed = parseLine(line)
            if (parsed != null) {
                lines.add(parsed)
            } else if (lines.isNotEmpty() && line.isNotBlank()) {
                val last = lines.removeAt(lines.size - 1)
                lines.add(last.copy(text = (last.text + "\n" + line.trim()).trim()))
            }
        }

        val processedLines = lines
            .filter { it.text.isNotBlank() }
            .distinctBy { it.startMs }
            .sortedBy { it.startMs }

        return if (processedLines.isNotEmpty()) Lyrics.Synced(processedLines) else Lyrics.Plain(LyricsAttribution.strip(raw).trim())
    }

    private fun parseLine(line: String): LyricLine? {
        val matches = TIMESTAMP.findAll(line).toList()
        if (matches.isEmpty()) return null
        val last = matches.last()
        val (mm, ss, frac) = last.destructured
        val millis = mm.toLong() * 60_000L +
            ss.toLong() * 1_000L +
            frac.padEnd(3, '0').take(3).toLong()
        val text = line.substring(last.range.last + 1).trim()
        return LyricLine(startMs = millis, text = text)
    }
}
