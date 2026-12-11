package com.tanos.inami.common

import java.util.Locale

object EnhancedLrc {

    data class Word(val startMs: Long, val endMs: Long?, val text: String)

    private const val WORD_GAP_MS = 80L

    fun line(
        lineStartMs: Long,
        words: List<Word>,
        lineEndMs: Long? = null,
        background: List<Word> = emptyList(),
    ): String? {
        val lead = words.filter { it.text.isNotBlank() }.sortedBy(Word::startMs)
        val backing = background.filter { it.text.isNotBlank() }.sortedBy(Word::startMs)
        val timed = if (backing.isNotEmpty() && (lead.isEmpty() || backing.first().startMs >= lead.last().startMs)) {
            val joined = lead.lastOrNull()?.let { last ->
                lead.dropLast(1) + if (last.text.endsWith(' ')) last else last.copy(text = last.text + " ")
            }.orEmpty()
            joined + backing
        } else {
            lead
        }
        if (timed.isEmpty()) return null
        return buildString {
            append(lineStamp(minOf(lineStartMs, timed.first().startMs)))
            timed.forEachIndexed { index, word ->
                val last = index == timed.lastIndex
                val body = word.text.trimEnd()
                val separator = if (last) "" else word.text.substring(body.length)
                append(stamp(word.startMs, '<', '>'))
                append(if (index == 0) body.trimStart() else body)
                val nextStart = timed.getOrNull(index + 1)?.startMs
                val end = word.endMs
                if (!last && end != null && nextStart != null && nextStart - end >= WORD_GAP_MS) {
                    append(stamp(end, '<', '>'))
                }
                append(separator)
            }
            val end = timed.last().endMs ?: lineEndMs
            if (end != null) append(stamp(maxOf(end, timed.last().startMs), '<', '>'))
        }
    }

    fun lineStamp(ms: Long): String = stamp(ms, '[', ']')

    fun stamp(ms: Long, open: Char, close: Char): String {
        val safe = ms.coerceAtLeast(0L)
        return String.format(
            Locale.ROOT,
            "%c%02d:%02d.%02d%c",
            open,
            safe / 60_000L,
            (safe % 60_000L) / 1_000L,
            (safe % 1_000L) / 10L,
            close,
        )
    }
}
