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
    private val TITLE_SPLIT = Regex("\\s*[|\\-–—]\\s*")
    private val TRAILING_MUSIC = Regex("\\s+music$", RegexOption.IGNORE_CASE)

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
        var resolvedArtist = artist.trim()
        var resolvedTitle = title.trim()
        val firstSeparator = TITLE_SPLIT.find(resolvedTitle)
        if (firstSeparator != null && firstSeparator.range.first > 0) {
            val before = resolvedTitle.substring(0, firstSeparator.range.first).trim()
            val after = resolvedTitle.substring(firstSeparator.range.last + 1).trim()
            if (before.isNotBlank() && after.isNotBlank()) {
                resolvedArtist = before
                resolvedTitle = after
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
