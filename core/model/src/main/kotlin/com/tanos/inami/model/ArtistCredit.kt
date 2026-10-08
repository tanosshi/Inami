package com.tanos.inami.model

/**
 * Splits multi-artist credits ("A, B", "A & B", "A; B", "A feat. B", "A x B"). Lists show only the lead artist;
 * stored and downloaded tracks keep the full credit.
 */
object ArtistCredit {
    private val SEPARATOR = Regex(
        """\s*;\s*|\s*,\s*|\s+&\s+|\s+(?:feat\.?|ft\.?|featuring|x|as)\s+""",
        RegexOption.IGNORE_CASE,
    )

    // "Tyler, The Creator" is one artist; a comma followed by "The" never starts a new credit.
    private val COMMA_ARTICLE = Regex("""^\s*,\s*the\s""", RegexOption.IGNORE_CASE)

    fun split(credit: String): List<String> {
        val trimmed = credit.trim()
        if (trimmed.isEmpty()) return emptyList()
        val names = ArrayList<String>(2)
        var start = 0
        SEPARATOR.findAll(trimmed).forEach { match ->
            if (
                match.range.first == 0 ||
                COMMA_ARTICLE.containsMatchIn(trimmed.substring(match.range.first)) ||
                (match.value.trim() == "," && continuesOneName(trimmed.substring(match.range.last + 1)))
            ) {
                return@forEach
            }
            trimmed.substring(start, match.range.first).trim().takeIf(String::isNotEmpty)?.let(names::add)
            start = match.range.last + 1
        }
        trimmed.substring(start).trim().takeIf(String::isNotEmpty)?.let(names::add)
        return names.ifEmpty { listOf(trimmed) }
    }

    /**
     * "Tyler, the Creator": a comma followed by a lowercase word and then a capitalized word reads as one
     * stylised name, not a list of artists.
     */
    private fun continuesOneName(afterComma: String): Boolean {
        val nextCredit = afterComma.split(SEPARATOR, limit = 2).first()
        val words = nextCredit.trim().split(WHITESPACE).filter(String::isNotEmpty)
        val firstLetter = words.firstOrNull()?.firstOrNull { it.isLetter() } ?: return false
        return firstLetter.isLowerCase() &&
            words.drop(1).any { word -> word.firstOrNull { it.isLetter() }?.isUpperCase() == true }
    }

    private val WHITESPACE = Regex("""\s+""")

    fun primary(credit: String): String = split(credit).firstOrNull() ?: credit.trim()
}
