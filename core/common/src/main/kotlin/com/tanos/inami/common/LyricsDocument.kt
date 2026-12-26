package com.tanos.inami.common

/** One line of lyrics being edited. [words] is the line with its word stamps, while it still has them. */
data class LyricsDocumentLine(
    val id: Long,
    val text: String,
    val timeMs: Long? = null,
    val words: String? = null,
)

/**
 * Lyrics as someone edits them: every line keeps its own time, so text can change without losing the timing around it.
 * Each change returns a new document, which makes undo a list of earlier ones.
 */
data class LyricsDocument(
    val lines: List<LyricsDocumentLine> = emptyList(),
    /** LRC tags such as the credit of a source, written back unchanged. */
    val header: List<String> = emptyList(),
    private val nextId: Long = 0L,
) {
    val text: String by lazy(LazyThreadSafetyMode.PUBLICATION) { lines.joinToString("\n") { it.text } }
    val isBlank: Boolean get() = lines.all { it.text.isBlank() }
    val isTimed: Boolean get() = lines.any { it.timeMs != null }
    val hasWordTiming: Boolean get() = lines.any { it.words != null }
    val sungLines: Int get() = lines.count { it.text.isNotBlank() }
    val untimedLines: Int get() = lines.count { it.text.isNotBlank() && it.timeMs == null }

    /**
     * Takes over what a text field holds now. Lines above and below the change stay as they are; a changed line keeps
     * its time and loses its word stamps. Pasted LRC lines bring their own times.
     */
    fun withText(value: String): LyricsDocument {
        if (value == text) return this
        if (value.isEmpty()) return copy(lines = emptyList())
        val written = value.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var top = 0
        while (top < written.size && top < lines.size && written[top] == lines[top].text) top++
        var bottom = 0
        while (bottom < written.size - top && bottom < lines.size - top &&
            written[written.lastIndex - bottom] == lines[lines.lastIndex - bottom].text
        ) {
            bottom++
        }
        val replaced = lines.subList(top, lines.size - bottom)
        var id = nextId
        val tags = mutableListOf<String>()
        val changed = mutableListOf<LyricsDocumentLine>()
        written.subList(top, written.size - bottom).forEachIndexed { index, line ->
            if (HEADER_TAG.matches(line)) {
                tags += line.trim()
                return@forEachIndexed
            }
            val before = replaced.getOrNull(index)
            val pasted = timedLines(line) { id++ }
            changed += pasted ?: listOf(
                if (before != null) before.copy(text = line, words = null) else LyricsDocumentLine(id++, line),
            )
        }
        val merged = lines.subList(0, top) + changed + lines.subList(lines.size - bottom, lines.size)
        val rising = merged.mapNotNull { it.timeMs }.zipWithNext().all { (a, b) -> a < b }
        return copy(lines = if (rising) merged else merged.inOrder(), header = (header + tags).distinct(), nextId = id)
    }

    /**
     * Gives line [index] the time [ms]. Times always rise from line to line, so it stays after the line above, and
     * lines below that were earlier lose theirs.
     */
    fun timed(index: Int, ms: Long): LyricsDocument {
        val line = lines.getOrNull(index) ?: return this
        val floor = lines.subList(0, index).lastOrNull { it.timeMs != null }?.timeMs?.plus(STEP_MS) ?: 0L
        val time = maxOf(rounded(ms), floor)
        return copy(
            lines = lines.mapIndexed { at, other ->
                when {
                    at == index -> line.movedTo(time)
                    at > index && other.timeMs != null && other.timeMs <= time -> other.copy(timeMs = null, words = null)
                    else -> other
                }
            },
        )
    }

    /** Moves one line by [deltaMs], never past its neighbours. */
    fun nudged(id: Long, deltaMs: Long): LyricsDocument {
        val time = lines.firstOrNull { it.id == id }?.timeMs ?: return this
        return placed(id, time + deltaMs)
    }

    /** Puts one line at [ms], or as close to it as its neighbours allow. */
    fun placed(id: Long, ms: Long): LyricsDocument {
        val index = lines.indexOfFirst { it.id == id }
        if (index < 0) return this
        val floor = lines.subList(0, index).lastOrNull { it.timeMs != null }?.timeMs?.plus(STEP_MS) ?: 0L
        val ceiling = lines.subList(index + 1, lines.size).firstOrNull { it.timeMs != null }?.timeMs?.minus(STEP_MS) ?: Long.MAX_VALUE
        if (ceiling < floor) return this
        val moved = lines[index].movedTo(rounded(ms).coerceIn(floor, ceiling))
        return if (moved == lines[index]) this else copy(lines = lines.toMutableList().also { it[index] = moved })
    }

    /** Moves every line by [deltaMs]; the first one stops at the start of the song. */
    fun shifted(deltaMs: Long): LyricsDocument {
        val first = lines.firstNotNullOfOrNull { it.timeMs } ?: return this
        val delta = maxOf(rounded(deltaMs), -first)
        if (delta == 0L) return this
        return copy(lines = lines.map { line -> line.timeMs?.let { line.movedTo(it + delta) } ?: line })
    }

    fun withoutTimes(): LyricsDocument = copy(lines = lines.map { it.copy(timeMs = null, words = null) })

    /** The lyrics as LRC, or as plain text while no line has a time. Reading it again gives the same lines. */
    fun toLrc(): String = (header + lines.map { it.toLrc() }).joinToString("\n")

    /** Whether both hold the same lyrics, however they were reached. */
    fun matches(other: LyricsDocument): Boolean = lines.size == other.lines.size && header == other.header &&
        lines.indices.all { at ->
            val a = lines[at]
            val b = other.lines[at]
            a.text == b.text && a.timeMs == b.timeMs && a.words == b.words
        }

    /**
     * What gets stored. Players drop lines without a time as soon as another line has one, so those are spread evenly
     * between the timed lines around them.
     */
    fun forSaving(): String = (if (isTimed) copy(lines = lines.filter { it.timeMs != null || it.text.isNotBlank() }.spread()) else this).toLrc().trim()

    private fun List<LyricsDocumentLine>.spread(): List<LyricsDocumentLine> {
        val result = toMutableList()
        var at = 0
        while (at < size) {
            if (this[at].timeMs != null) {
                at++
                continue
            }
            val from = at
            while (at < size && this[at].timeMs == null) at++
            val count = at - from
            val before = if (from == 0) 0L else this[from - 1].timeMs ?: 0L
            val after = getOrNull(at)?.timeMs ?: (before + TAIL_LINE_MS * (count + 1))
            val step = (after - before) / if (from == 0) count else count + 1
            repeat(count) { index ->
                result[from + index] = this[from + index].copy(timeMs = before + step * if (from == 0) index else index + 1)
            }
        }
        return result.inOrder()
    }

    companion object {
        const val STEP_MS = 10L
        private val LINE_STAMP = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
        private val LEADING_STAMPS = Regex("""^\s*(?:\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]\s*)+""")
        private val WORD_STAMP = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>""")
        private val HEADER_TAG = Regex(
            """^\s*\[(?!au:\s*instrumental)(?:ar|al|ti|au|by|re|ve|lr|la|lang|id|tool|length|offset|#):[^]]*]\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private const val TAIL_LINE_MS = 3_000L

        fun parse(raw: String?): LyricsDocument {
            if (raw.isNullOrBlank()) return LyricsDocument()
            var id = 0L
            val header = mutableListOf<String>()
            val lines = mutableListOf<LyricsDocumentLine>()
            raw.trimStart('\uFEFF').lineSequence().forEach { line ->
                if (HEADER_TAG.matches(line)) {
                    header += line.trim()
                } else {
                    lines += timedLines(line) { id++ } ?: listOf(LyricsDocumentLine(id++, line.replace(WORD_STAMP, "").trimEnd()))
                }
            }
            while (lines.firstOrNull().isEmptyRow()) lines.removeAt(0)
            while (lines.lastOrNull().isEmptyRow()) lines.removeAt(lines.lastIndex)
            return LyricsDocument(lines.inOrder(), header, id)
        }

        private fun LyricsDocumentLine?.isEmptyRow() = this != null && timeMs == null && text.isBlank()

        /** Files may list a repeated line once with all its times, or out of order; rows without a time stay below their neighbour. */
        private fun List<LyricsDocumentLine>.inOrder(): List<LyricsDocumentLine> {
            var last = 0L
            val keyed = map { line -> (line.timeMs ?: last).also { last = it } to line }
            val sorted = keyed.sortedBy { it.first }.map { it.second }
            var previous = -STEP_MS
            // Two lines at the very same time would be shown as one.
            return sorted.map { line ->
                val time = line.timeMs ?: return@map line
                val free = maxOf(time, previous + STEP_MS)
                previous = free
                if (free == time) line else line.movedTo(free)
            }
        }

        private inline fun timedLines(line: String, newId: () -> Long): List<LyricsDocumentLine>? {
            val stamps = LEADING_STAMPS.find(line) ?: return null
            val body = line.substring(stamps.range.last + 1).trim()
            val text = body.replace(WORD_STAMP, "").trim()
            val words = body.takeIf { WORD_STAMP.containsMatchIn(it) && text.isNotEmpty() }
            val times = LINE_STAMP.findAll(stamps.value).map { it.toMillis() }.toList()
            val first = LyricsDocumentLine(newId(), text, times.first(), words)
            return listOf(first) + times.drop(1).map { first.copy(id = newId()).movedTo(it) }
        }

        private fun LyricsDocumentLine.movedTo(ms: Long): LyricsDocumentLine {
            val delta = ms - (timeMs ?: return copy(timeMs = ms, words = null))
            if (delta == 0L) return this
            return copy(
                timeMs = ms,
                words = words?.replace(WORD_STAMP) { EnhancedLrc.stamp(it.toMillis() + delta, '<', '>') },
            )
        }

        private fun LyricsDocumentLine.toLrc(): String =
            if (timeMs == null) text else EnhancedLrc.lineStamp(timeMs) + (words ?: text)

        private fun rounded(ms: Long): Long = Math.floorDiv(ms + STEP_MS / 2, STEP_MS) * STEP_MS

        private fun MatchResult.toMillis(): Long {
            val fraction = groupValues[3].padEnd(3, '0').take(3).toLong()
            return (groupValues[1].toLong() * 60 + groupValues[2].toLong()) * 1_000 + fraction
        }
    }
}
