package com.tanos.inami.data.metadata

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics

object LrcParser {
    private val TIMESTAMP = Regex("""\[(\d{1,2}):(\d{2})[.:](\d{2,3})]""")

    fun parse(raw: String?): Lyrics {
        if (raw.isNullOrBlank()) return Lyrics.None
        if (raw.trim().equals("instrumental", ignoreCase = true)) return Lyrics.Instrumental

        val lines = raw.lineSequence()
            .mapNotNull { line -> parseLine(line) }
            .filter { it.text.isNotBlank() }
            .distinctBy { it.startMs }
            .sortedBy { it.startMs }
            .toList()

        return if (lines.isNotEmpty()) Lyrics.Synced(lines) else Lyrics.Plain(raw.trim())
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
