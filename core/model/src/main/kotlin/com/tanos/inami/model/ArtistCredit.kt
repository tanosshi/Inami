package com.tanos.inami.model

/**
 * Splits multi-artist credits ("A, B", "A & B", "A; B", "A feat. B", "A x B"). Lists show only the lead artist;
 * stored and downloaded tracks keep the full credit.
 *
 * "&" or "/" between two parts written fully in the same case ("COOL & CREATE", "COOL&CREATE", "AC/DC",
 * "test / name") joins one name and never splits, whichever separator pattern a caller uses.
 */
object ArtistCredit {
    private val SEPARATOR = Regex(
        """\s*;\s*|\s*,\s*|\s+&\s+|\s+(?:feat\.?|ft\.?|featuring|x|as)\s+""",
        RegexOption.IGNORE_CASE,
    )

    private val LIST_SEPARATOR = Regex("""\s*;\s*|\s*,\s*""")

    // Lists end in "& last"; an "&" with a comma still after it is inside one name ("CA7RIEL & Paco Amoroso, PinkPantheress").
    // "Tyler, The Creator" is one artist; a comma followed by "The" never starts a new credit.
    private val COMMA_ARTICLE = Regex("""^\s*,\s*the\s""", RegexOption.IGNORE_CASE)

    fun split(credit: String): List<String> {
        val trimmed = credit.trim()
        if (trimmed.isEmpty()) return emptyList()
        return splitWhere(trimmed, SEPARATOR) { match ->
            match.range.first == 0 ||
                COMMA_ARTICLE.containsMatchIn(trimmed.substring(match.range.first)) ||
                (match.value.trim() == "," && continuesOneName(trimmed.substring(match.range.last + 1))) ||
                (match.value.trim() == "&" && trimmed.indexOf(',', match.range.last + 1) >= 0)
        }.ifEmpty { listOf(trimmed) }
    }

    fun primary(credit: String): String = split(credit).firstOrNull() ?: credit.trim()

    /**
     * The credit up to its first list comma or semicolon: "VALORANT, Grabbitz, Oli Sykes" shows "VALORANT", while one
     * billed act ("ROUND TABLE featuring Nino", "MYTH & ROID", "Tyler, The Creator") stays whole, as catalogs credit it.
     */
    fun billedAct(credit: String): String {
        val trimmed = credit.trim()
        return splitWhere(trimmed, LIST_SEPARATOR) { match ->
            match.range.first == 0 ||
                COMMA_ARTICLE.containsMatchIn(trimmed.substring(match.range.first)) ||
                (match.value.trim() == "," && continuesOneName(trimmed.substring(match.range.last + 1)))
        }.firstOrNull() ?: trimmed
    }

    /** [String.split] on [separator] that keeps same-case "&" and "/" names whole and drops blank parts. */
    fun splitOn(credit: String, separator: Regex): List<String> = splitWhere(credit.trim(), separator) { false }

    /** First name of [credit] split on [separator], or the whole trimmed credit when nothing splits. */
    fun leadOn(credit: String, separator: Regex): String = splitOn(credit, separator).firstOrNull() ?: credit.trim()

    private inline fun splitWhere(text: String, separator: Regex, keepsName: (MatchResult) -> Boolean): List<String> {
        val matches = separator.findAll(text).filter { it.value.isNotEmpty() }.toList()
        val names = ArrayList<String>(matches.size + 1)
        var start = 0
        matches.forEachIndexed { index, match ->
            if (keepsName(match) || joinsOneName(text, matches, index)) return@forEachIndexed
            text.substring(start, match.range.first).trim().takeIf(String::isNotEmpty)?.let(names::add)
            start = match.range.last + 1
        }
        text.substring(start).trim().takeIf(String::isNotEmpty)?.let(names::add)
        return names
    }

    private fun joinsOneName(text: String, matches: List<MatchResult>, index: Int): Boolean {
        val match = matches[index]
        val joiner = match.value.trim()
        if (joiner != "&" && joiner != "/") return false
        val leftStart = matches.getOrNull(index - 1)?.let { it.range.last + 1 } ?: 0
        val rightEnd = matches.getOrNull(index + 1)?.range?.first ?: text.length
        val leftUpper = allUppercase(text, leftStart, match.range.first) ?: return false
        return leftUpper == allUppercase(text, match.range.last + 1, rightEnd)
    }

    /** True when every cased letter in the range is uppercase, false when all are lowercase, null when mixed or none. */
    private fun allUppercase(text: String, from: Int, until: Int): Boolean? {
        var upper = false
        var lower = false
        for (i in from until until) {
            val c = text[i]
            if (c.isUpperCase()) upper = true else if (c.isLowerCase()) lower = true
        }
        return if (upper == lower) null else upper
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
}
