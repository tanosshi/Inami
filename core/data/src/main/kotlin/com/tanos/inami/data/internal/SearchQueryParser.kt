package com.tanos.inami.data.internal

/** Field filters usable in search as `field:value` (e.g. `artist:yoasobi year:2020`). */
enum class SearchField(vararg val aliases: String) {
    ARTIST("artist"),
    ALBUM("album"),
    TITLE("title"),
    GENRE("genre", "tag", "tags"),
    YEAR("year"),
    LANGUAGE("language", "lang", "lyricslang"),
    ;

    companion object {
        fun fromAlias(raw: String): SearchField? {
            val needle = raw.trim().lowercase()
            return entries.firstOrNull { field -> field.aliases.any { it == needle } }
        }
    }
}

data class ParsedSearchQuery(
    /** Residual free text with all filters stripped. */
    val text: String,
    val filters: Map<SearchField, String>,
) {
    val hasFilters: Boolean get() = filters.isNotEmpty()

    /** ISO 639-1 lyric language from `language:`, if present. */
    val language: String? get() = filters[SearchField.LANGUAGE]
}

/**
 * Splits `artist:hi lights` / `artist: hi` style queries into field filters + free text.
 * A filter's value runs until the next recognized `field:` token; quoted values
 * (`artist:"the who"`) may contain anything. Unknown prefixes (`foo:bar`) stay plain text.
 *
 * `language:` is special: only the first value token is the language (normalized to ISO 639-1);
 * remaining words become free text (`language:Russian rock` → language=ru, text=rock).
 */
fun parseSearchQuery(raw: String): ParsedSearchQuery {
    val filters = linkedMapOf<SearchField, String>()
    val text = StringBuilder()
    var activeField: SearchField? = null
    val activeValue = StringBuilder()

    fun flushActive() {
        val field = activeField ?: return
        val value = activeValue.toString().trim()
        if (value.isNotEmpty()) {
            if (field == SearchField.LANGUAGE) {
                LyricLanguageNames.normalize(value)?.let { filters[field] = it }
            } else {
                filters[field] = value
            }
        }
        activeField = null
        activeValue.clear()
    }

    val tokens = tokenize(raw)
    for (token in tokens) {
        val colon = token.indexOf(':')
        val field = if (colon > 0) SearchField.fromAlias(token.substring(0, colon)) else null
        if (field != null) {
            flushActive()
            activeField = field
            val inline = token.substring(colon + 1)
            if (inline.isNotBlank()) {
                activeValue.append(unquote(inline))
                if (field == SearchField.LANGUAGE) flushActive()
            }
        } else if (activeField != null) {
            if (activeField == SearchField.LANGUAGE) {
                activeValue.append(unquote(token))
                flushActive()
            } else {
                if (activeValue.isNotEmpty()) activeValue.append(' ')
                activeValue.append(unquote(token))
            }
        } else {
            if (text.isNotEmpty()) text.append(' ')
            text.append(token)
        }
    }
    flushActive()
    return ParsedSearchQuery(text = text.toString().trim(), filters = filters)
}

/** Whitespace tokenizer that keeps `"quoted strings"` (and `field:"quoted"`) as one token. */
private fun tokenize(raw: String): List<String> {
    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    for (ch in raw) {
        when {
            ch == '"' -> inQuotes = !inQuotes
            ch.isWhitespace() && !inQuotes -> {
                if (current.isNotEmpty()) {
                    tokens += current.toString()
                    current.clear()
                }
            }
            else -> current.append(ch)
        }
    }
    if (current.isNotEmpty()) tokens += current.toString()
    return tokens
}

private fun unquote(value: String): String = value.trim().removeSurrounding("\"")

/** Whether [value] satisfies the [field] filter against the given song fields. */
fun matchesSearchField(
    field: SearchField,
    value: String,
    title: String,
    artist: String,
    album: String,
    year: Int?,
    genres: List<String>,
): Boolean {
    val needle = value.lowercase()
    return when (field) {
        SearchField.ARTIST -> artist.lowercase().contains(needle)
        SearchField.ALBUM -> album.lowercase().contains(needle)
        SearchField.TITLE -> title.lowercase().contains(needle)
        SearchField.GENRE -> genres.any { it.lowercase().contains(needle) }
        SearchField.YEAR -> year != null && year.toString().startsWith(needle.trim())
        // Language is applied via lyrics_index_state, not song metadata fields.
        SearchField.LANGUAGE -> true
    }
}
