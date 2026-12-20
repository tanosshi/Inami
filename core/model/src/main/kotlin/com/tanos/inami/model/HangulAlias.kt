package com.tanos.inami.model

/**
 * K-pop uploads write one name in two scripts: "YENA (최예나)", "Red Velvet 레드벨벳", "이달의 소녀 (LOONA)",
 * "러시안 룰렛 Russian Roulette". [latinName] is the Latin half when the text is exactly one Latin run beside
 * Hangul-only words, else null; mixed words or several Latin runs mean the text is something else.
 */
object HangulAlias {
    fun latinName(text: String): String? {
        if (text.none(::isHangul) || text.none(::isLatinLetter)) return null
        val tokens = BRACKETS.replace(text, " ").split(WHITESPACE).filter(String::isNotEmpty)
        val runs = ArrayList<Pair<Kind, MutableList<String>>>()
        tokens.forEach { token ->
            val kind = when {
                token.any(::isHangul) && token.any(::isLatinLetter) -> return null
                token.any(::isHangul) -> Kind.HANGUL
                token.any(::isLatinLetter) -> Kind.LATIN
                else -> Kind.NEUTRAL
            }
            val last = runs.lastOrNull()
            when {
                kind == Kind.NEUTRAL && last?.first == Kind.LATIN -> last.second += token
                kind == Kind.NEUTRAL && last?.first == Kind.HANGUL -> Unit
                kind == Kind.NEUTRAL -> return null
                last?.first == kind -> last.second += token
                else -> runs += kind to mutableListOf(token)
            }
        }
        val latin = runs.filter { it.first == Kind.LATIN }
        if (latin.size != 1 || runs.size > 2) return null
        return latin.single().second.dropLastWhile { word -> word.none(::isLatinLetter) && word.none(Char::isDigit) }
            .joinToString(" ").ifEmpty { null }
    }

    private enum class Kind { LATIN, HANGUL, NEUTRAL }

    private fun isHangul(char: Char): Boolean =
        char in '\uAC00'..'\uD7AF' || char in '\u1100'..'\u11FF' || char in '\u3130'..'\u318F'

    private fun isLatinLetter(char: Char): Boolean = char.isLetter() && char.code <= LATIN_LIMIT

    private val BRACKETS = Regex("[()（）\\[\\]]")
    private val WHITESPACE = Regex("\\s+")
    private const val LATIN_LIMIT = 0x024F
}
