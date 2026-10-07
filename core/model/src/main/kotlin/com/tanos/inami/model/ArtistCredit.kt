package com.tanos.inami.model

/**
 * Splits multi-artist credits ("A, B", "A & B", "A; B", "A feat. B", "A x B"). Lists show only the lead artist;
 * stored and downloaded tracks keep the full credit.
 */
object ArtistCredit {
    private val SEPARATOR = Regex(
        """\s*;\s*|\s*,\s*|\s+&\s+|\s+(?:feat\.?|ft\.?|featuring|x)\s+""",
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
            if (match.range.first == 0 || COMMA_ARTICLE.containsMatchIn(trimmed.substring(match.range.first))) {
                return@forEach
            }
            trimmed.substring(start, match.range.first).trim().takeIf(String::isNotEmpty)?.let(names::add)
            start = match.range.last + 1
        }
        trimmed.substring(start).trim().takeIf(String::isNotEmpty)?.let(names::add)
        return names.ifEmpty { listOf(trimmed) }
    }

    fun primary(credit: String): String = split(credit).firstOrNull() ?: credit.trim()
}
