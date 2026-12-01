package com.tanos.inami.provider.scrapers.fetchers

internal data class ConvertedLyrics(val lyrics: String, val durationMs: Long?)

/**
 * Apple-style TTML (Apple Music, BetterLyrics, lrc.red) into enhanced LRC. Word-timed `<span>`s become word stamps,
 * line-timed `<p>`s plain LRC lines, untimed documents plain text. Background vocals (`ttm:role="x-bg"`) stay in
 * their line when they keep the word order; translations and transliterations are dropped.
 */
internal object TtmlLyrics {

    private val TAG = Regex("""<(/?)([A-Za-z][\w:.-]*)((?:\s+[^>]*?)?)\s*(/?)>""")
    private val ATTRIBUTE = Regex("""([\w:.-]+)\s*=\s*"([^"]*)"""")
    private val SKIPPED_ROLES = listOf("x-translation", "x-roman", "x-transliteration")
    private val NUMERIC_ENTITY = Regex("""&#(x?)([0-9A-Fa-f]+);""")

    fun toEnhancedLrc(ttml: String): ConvertedLyrics? {
        if (!ttml.contains("<p", ignoreCase = true)) return null
        val lines = mutableListOf<String>()
        var durationMs: Long? = null
        var paragraph: Paragraph? = null
        val spans = ArrayDeque<Span>()
        var cursor = 0

        fun appendText(raw: String) {
            val current = paragraph ?: return
            if (raw.isEmpty() || spans.any { it.skipped }) return
            val text = decodeEntities(raw)
            val word = spans.lastOrNull { it.word != null }?.word
            // Whitespace between spans separates the word spoken last, even across a wrapping x-bg span.
            when {
                text.isBlank() -> current.lastWord()?.text?.append(' ') ?: current.untimed.append(' ')
                word != null -> word.text.append(text)
                else -> current.untimed.append(text)
            }
        }

        for (match in TAG.findAll(ttml)) {
            appendText(ttml.substring(cursor, match.range.first))
            cursor = match.range.last + 1
            val closing = match.groupValues[1] == "/"
            val name = match.groupValues[2].substringAfter(':').lowercase()
            val selfClosing = match.groupValues[4] == "/"
            val attributes = if (closing) emptyMap() else attributesOf(match.groupValues[3])
            when (name) {
                "body" -> if (!closing) durationMs = attributes["dur"]?.let(::parseTimeMs)
                "p" -> if (closing) {
                    paragraph?.render()?.let(lines::add)
                    paragraph = null
                    spans.clear()
                } else if (!selfClosing) {
                    paragraph = Paragraph(attributes["begin"]?.let(::parseTimeMs), attributes["end"]?.let(::parseTimeMs))
                }
                "span" -> if (closing) {
                    spans.removeLastOrNull()
                } else if (!selfClosing && paragraph != null) {
                    val role = attributes["role"].orEmpty()
                    val skipped = SKIPPED_ROLES.any(role::contains)
                    val background = role.contains("x-bg") || spans.any { it.background }
                    val begin = attributes["begin"]?.let(::parseTimeMs)
                    val word = if (begin != null && !skipped && spans.none { it.skipped }) {
                        Word(begin, attributes["end"]?.let(::parseTimeMs), background).also { paragraph?.words?.add(it) }
                    } else {
                        null
                    }
                    spans.addLast(Span(word, skipped, background))
                }
                "br" -> appendText(" ")
            }
        }
        if (lines.isEmpty()) return null
        val timed = lines.any { it.startsWith('[') }
        val text = if (timed) lines.filter { it.startsWith('[') } else lines
        return ConvertedLyrics(text.joinToString("\n"), durationMs?.takeIf { it > 0L })
    }

    private class Span(val word: Word?, val skipped: Boolean, val background: Boolean)

    private class Word(val startMs: Long, val endMs: Long?, val background: Boolean) {
        val text = StringBuilder()
    }

    private class Paragraph(val beginMs: Long?, val endMs: Long?) {
        val words = mutableListOf<Word>()
        val untimed = StringBuilder()

        fun lastWord(): Word? = words.lastOrNull()

        fun render(): String? {
            val (backing, lead) = words.map { it to EnhancedLrc.Word(it.startMs, it.endMs, it.text.toString()) }
                .partition { (word, _) -> word.background }
            val timedStart = beginMs ?: words.firstOrNull()?.startMs
            if (timedStart != null) {
                EnhancedLrc.line(timedStart, lead.map { it.second }, endMs, backing.map { it.second })?.let { return it }
            }
            val text = untimed.toString().replace(WHITESPACE, " ").trim()
            if (text.isEmpty()) return null
            return beginMs?.let { EnhancedLrc.lineStamp(it) + text } ?: text
        }
    }

    private fun attributesOf(raw: String): Map<String, String> =
        ATTRIBUTE.findAll(raw).associate { it.groupValues[1].substringAfter(':') to decodeEntities(it.groupValues[2]) }

    /** `12.5`, `12.5s`, `1:02.345`, `01:02:03.456`. */
    internal fun parseTimeMs(value: String): Long? {
        val trimmed = value.trim().removeSuffix("s")
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(':')
        if (parts.size > 3) return null
        var seconds = 0.0
        for (part in parts) {
            val number = part.toDoubleOrNull() ?: return null
            seconds = seconds * 60.0 + number
        }
        return (seconds * 1_000.0 + 0.5).toLong().takeIf { it >= 0L }
    }

    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        return text.replace(NUMERIC_ENTITY) { match ->
            val code = match.groupValues[2].toIntOrNull(if (match.groupValues[1].isEmpty()) 10 else 16)
            code?.let { String(Character.toChars(it)) } ?: match.value
        }
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
    }

    private val WHITESPACE = Regex("\\s+")
}
