package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.WordTiming

/**
 * Predicts word timing for lines that are only synced per line. Each line's time until the next line is split
 * across its words by estimated syllables, and the sweep is capped at a slow singing pace so a line followed by
 * an instrumental gap doesn't crawl through the silence. Space-less scripts (Chinese, Japanese) split per character.
 */
internal object WordTimingEstimator {

    private val TOKEN = Regex("""\S+\s*""")
    private val LATIN_VOWELS = Regex("""[aeiouyàáâãäåæèéêëìíîïòóôõöøùúûüýÿœаеёиоуыэюяіїєαεηιουω]+""", RegexOption.IGNORE_CASE)

    fun estimate(lines: List<LyricLine>): List<LyricLine> = lines.mapIndexed { index, line ->
        if (line.words.isNotEmpty() || line.text.isBlank()) return@mapIndexed line
        val tokens = tokenize(line.text)
        val weights = tokens.map(::syllables)
        val totalWeight = weights.sum()
        if (tokens.isEmpty() || totalWeight <= 0) return@mapIndexed line
        val nextStart = lines.getOrNull(index + 1)?.startMs
        val available = (nextStart ?: (line.startMs + totalWeight * LAST_LINE_MS_PER_SYLLABLE)) - line.startMs
        val span = minOf((available * FILL_RATIO).toLong(), totalWeight * MAX_MS_PER_SYLLABLE)
        if (span < tokens.size * MIN_WORD_MS) return@mapIndexed line
        var elapsedWeight = 0
        val words = tokens.mapIndexed { tokenIndex, token ->
            val start = line.startMs + span * elapsedWeight / totalWeight
            elapsedWeight += weights[tokenIndex]
            WordTiming(startMs = start, endMs = line.startMs + span * elapsedWeight / totalWeight, text = token)
        }
        line.copy(words = words, wordsEstimated = true)
    }

    /** Tokens whose concatenation is exactly [text]; trailing spaces stay on the word they follow. */
    internal fun tokenize(text: String): List<String> = TOKEN.findAll(text).flatMap { match ->
        val token = match.value
        if (token.none(::isSpacelessScript)) {
            sequenceOf(token)
        } else {
            splitSpaceless(token).asSequence()
        }
    }.toList().let { tokens ->
        val leading = text.length - text.trimStart().length
        if (leading > 0 && tokens.isNotEmpty()) listOf(text.take(leading) + tokens.first()) + tokens.drop(1) else tokens
    }

    internal fun syllables(token: String): Int {
        val word = token.trim()
        if (word.isEmpty()) return 0
        if (word.any(::isSpacelessScript) || word.any(::isHangul)) return word.count { it.isLetterOrDigit() }.coerceAtLeast(1)
        val letters = word.filter(Char::isLetter)
        if (letters.isEmpty()) return 1
        var groups = LATIN_VOWELS.findAll(letters).count()
        if (groups > 1 && letters.endsWith("e", ignoreCase = true) && !letters.endsWith("le", ignoreCase = true)) groups--
        return if (groups > 0) groups else (letters.length / 3).coerceAtLeast(1)
    }

    /** One token per ideograph or kana, with punctuation and spaces kept on the character before them. */
    private fun splitSpaceless(token: String): List<String> {
        val parts = mutableListOf<StringBuilder>()
        var previousWasSpaceless = false
        token.forEach { char ->
            val spaceless = isSpacelessScript(char)
            if (parts.isEmpty() || spaceless || (char.isLetterOrDigit() && previousWasSpaceless)) parts += StringBuilder()
            parts.last().append(char)
            if (spaceless || char.isLetterOrDigit()) previousWasSpaceless = spaceless
        }
        return parts.map(StringBuilder::toString)
    }

    private fun isSpacelessScript(char: Char): Boolean {
        val block = Character.UnicodeBlock.of(char)
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            block == Character.UnicodeBlock.HIRAGANA ||
            block == Character.UnicodeBlock.KATAKANA ||
            block == Character.UnicodeBlock.THAI
    }

    private fun isHangul(char: Char): Boolean = Character.UnicodeBlock.of(char) == Character.UnicodeBlock.HANGUL_SYLLABLES

    private const val FILL_RATIO = 0.92
    private const val MAX_MS_PER_SYLLABLE = 450L
    private const val LAST_LINE_MS_PER_SYLLABLE = 350L
    private const val MIN_WORD_MS = 60L
}
