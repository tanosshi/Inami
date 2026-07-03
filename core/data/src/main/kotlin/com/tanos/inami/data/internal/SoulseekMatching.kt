package com.tanos.inami.data.internal

import com.tanos.inami.model.SoulseekSearchItem

internal object SoulseekMatching {
    const val SEARCH_LIMIT = 30
    const val CONFIDENT_RATIO = 0.8

    private val KEEP = setOf("instrumental", "acoustic")
    private val LOSSLESS_EXTENSIONS = setOf("flac", "wav")
    private val AUDIO_EXTENSIONS = setOf("flac", "wav", "mp3", "m4a", "ogg", "opus", "aac", "wma")

    private val BRACKET_GROUP = Regex("[\\(\\[\\{][^)\\]\\}]*[\\)\\]\\}]")
    private val NOISE_PHRASE = Regex(
        "\\b(" +
            "official\\s+(music\\s+)?video|official\\s+audio|official\\s+lyric[s]?\\s*video|" +
            "lyric[s]?\\s*video|lyric[s]?|visuali[sz]er|remaster(ed)?|explicit|clean|" +
            "official|music\\s+video|m/?v|hd|hq|4k|live|audio|video|color\\s*coded|colour\\s*coded" +
            ")\\b",
        RegexOption.IGNORE_CASE,
    )
    private val SEPARATORS = Regex("[\\-–—|:/]")
    private val NON_ALNUM = Regex("[^a-z0-9 ]+")
    private val MULTISPACE = Regex("\\s+")
    private val TITLE_SPLIT = Regex("\\s+[|\\-–—]\\s+")
    private val TRAILING_MUSIC = Regex("\\s+music$", RegexOption.IGNORE_CASE)
    private val ARTIST_CHANNEL_NOISE = Regex(
        "(\\s*-\\s*Topic|\\s+VEVO|\\s+Official(\\s+Channel)?)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val TITLE_NOISE_BRACKET = Regex(
        "[\\(\\[\\{][^)\\]\\}]*(official|video|audio|lyric|lyrics|m/?v|visualizer|color\\s*coded|hd|4k)" +
            "[^)\\]\\}]*[\\)\\]\\}]",
        RegexOption.IGNORE_CASE,
    )
    private val TITLE_NOISE_BARE = Regex(
        "\\s+(M/V|MV|Official\\s+(Music\\s+)?Video|Official\\s+Audio)\\s*$",
        RegexOption.IGNORE_CASE,
    )

    fun cleanForMatch(text: String): String {
        if (text.isBlank()) return ""
        var s = text.lowercase()
        s = BRACKET_GROUP.replace(s) { match ->
            val keep = KEEP.firstOrNull { match.value.contains(it) }
            if (keep != null) " $keep " else " "
        }
        s = NOISE_PHRASE.replace(s, " ")
        s = SEPARATORS.replace(s, " ")
        s = NON_ALNUM.replace(s, " ")
        return MULTISPACE.replace(s, " ").trim()
    }

    fun normalizeArtistTitle(artist: String, title: String): Pair<String, String> {
        var resolvedArtist = ARTIST_CHANNEL_NOISE.replace(artist.trim(), "").trim()
        var resolvedTitle = title.trim()
            .let { TITLE_NOISE_BRACKET.replace(it, " ") }
            .let { TITLE_NOISE_BARE.replace(it, " ") }
            .let { MULTISPACE.replace(it, " ") }
            .trim()
        val firstSeparator = TITLE_SPLIT.find(resolvedTitle)
        if (firstSeparator != null && firstSeparator.range.first > 0) {
            val before = resolvedTitle.substring(0, firstSeparator.range.first).trim()
            val after = resolvedTitle.substring(firstSeparator.range.last + 1).trim()
            if (before.isNotBlank() && after.isNotBlank()) {
                if (before.isMostlyNonLatin() && after.hasLatinLetters()) {
                    // "すずめ - Suzume (feat. Toaka)": the prefix is a translation of the
                    // Latin title, not the artist — drop it and keep the English name.
                    resolvedTitle = after
                } else {
                    resolvedArtist = before
                    resolvedTitle = after
                }
            }
        }
        if (resolvedArtist.isNotBlank()) {
            val escaped = Regex.escape(resolvedArtist)
            val withoutArtistPrefix = resolvedTitle
                .replace(Regex("^\\s*$escaped\\s*[\\-–—|:]\\s*", RegexOption.IGNORE_CASE), "")
                .trim()
            if (withoutArtistPrefix.isNotBlank()) resolvedTitle = withoutArtistPrefix
            if (
                resolvedTitle.length > resolvedArtist.length &&
                resolvedTitle.startsWith("$resolvedArtist ", ignoreCase = true)
            ) {
                val remainder = resolvedTitle.substring(resolvedArtist.length).trim()
                if (remainder.length >= 3) resolvedTitle = remainder
            }
        }
        if (TRAILING_MUSIC.containsMatchIn(resolvedArtist)) {
            val stripped = TRAILING_MUSIC.replace(resolvedArtist, "").trim()
            val base = stripped.lowercase()
            val haystack = "${resolvedArtist.lowercase()} ${resolvedTitle.lowercase()}"
            if (base.isNotBlank() && haystack.contains(base)) {
                resolvedArtist = stripped
            }
        }
        return resolvedArtist to resolvedTitle
    }

    private fun String.isMostlyNonLatin(): Boolean {
        val letters = filter { it.isLetter() }
        if (letters.isEmpty()) return false
        return letters.count { it.code > 0x02FF }.toDouble() / letters.length > 0.5
    }

    private fun String.hasLatinLetters(): Boolean = any { it.isLetter() && it.code <= 0x02FF }

    /** First artist of a multi-artist credit ("A & B", "A, B", "A feat. B"), or null when already single. */
    fun primaryArtist(artist: String): String? {
        val primary = artist
            .split('&', ',', ';', '+')
            .first()
            .split(Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s+", RegexOption.IGNORE_CASE))
            .first()
            .trim()
        return primary.takeIf { it.isNotBlank() && !it.equals(artist.trim(), ignoreCase = true) }
    }

    fun buildQuery(artist: String, title: String): String {
        val (normalizedArtist, normalizedTitle) = normalizeArtistTitle(artist, title)
        var trimmedTitle = normalizedTitle
        val trimmedArtist = normalizedArtist
        if (trimmedArtist.isNotBlank()) {
            val escaped = Regex.escape(trimmedArtist)
            trimmedTitle = trimmedTitle
                .replace(Regex("^\\s*$escaped\\s*[\\-–—|:]\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*[\\-–—|:]\\s*$escaped\\s*$", RegexOption.IGNORE_CASE), "")
        }
        return listOf(cleanForMatch(trimmedArtist), cleanForMatch(trimmedTitle))
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
    }

    fun tokenize(text: String): List<String> =
        cleanForMatch(text).split(" ").filter { it.length >= 2 }.distinct()

    fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('\\').substringAfterLast('/').substringAfterLast('.', "").lowercase()

    fun matchRatio(item: SoulseekSearchItem, tokens: List<String>): Double {
        if (tokens.isEmpty()) return 0.0
        val base = cleanForMatch(item.fileName.substringAfterLast('\\').substringAfterLast('/'))
        val matched = tokens.count { base.contains(it) }
        return matched.toDouble() / tokens.size
    }

    fun isAcceptableFormat(item: SoulseekSearchItem, preferLossless: Boolean): Boolean {
        val ext = extensionOf(item.fileName)
        if (ext !in AUDIO_EXTENSIONS) return false
        if (preferLossless && ext !in LOSSLESS_EXTENSIONS) return false
        return true
    }

    fun score(item: SoulseekSearchItem, tokens: List<String>, preferLossless: Boolean): Int {
        var value = (matchRatio(item, tokens) * 1000).toInt()
        if (item.freeUploadSlot) value += 80
        value += (item.bitrateKbps ?: 0) / 8
        val ext = extensionOf(item.fileName)
        if (ext == "flac") value += 60
        if (preferLossless && ext in LOSSLESS_EXTENSIONS) value += 40
        if (item.sizeBytes <= 0L) value -= 2000
        return value
    }
}
