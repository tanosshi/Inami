package com.tanos.inami.data.internal

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.withSpeedTagsFrom
import com.tanos.inami.model.withoutSpeedTags

object SoulseekMatching {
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
    private val CREDIT_SEGMENT = Regex(
        "^[(\\[]?\\s*(feat\\.?|ft\\.?|featuring|prod\\.?|produced\\s+by)\\s+(.+?)\\s*[)\\]]?$",
        RegexOption.IGNORE_CASE,
    )
    private val ARTIST_CHANNEL_NOISE = Regex(
        "(\\s*-\\s*Topic|\\s+VEVO|\\s+Official(\\s+(YouTube|YT|Artist))?(\\s+Channel)?|\\s+YouTube(\\s+Channel)?|" +
            "\\s*公式(チャンネル)?|\\s*オフィシャル(チャンネル)?|\\s*Official\\s*$)\\s*$",
        RegexOption.IGNORE_CASE,
    )

    private val JP_NOISE_BRACKET = Regex(
        "[【〔][^】〕]*(mv|pv|m/v|official|公式|music\\s*video|ミュージック|ビデオ|歌ってみた|lyric|audio|video|full)[^】〕]*[】〕]",
        RegexOption.IGNORE_CASE,
    )
    private val JP_NOISE_BARE = Regex(
        "(?<!\\p{IsLatin})\\s*(ミュージック・?ビデオ|ミュージックビデオ|music\\s*video|official\\s*video|mv|pv|full\\s*ver\\.?|フルver\\.?|" +
            "フルバージョン|short\\s*ver\\.?)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val CORNER_QUOTE = Regex("「([^」]+)」")
    private val WHITE_CORNER_QUOTE = Regex("『([^』]+)』")
    private val SLASH_CREDIT = Regex("\\s+[/／]\\s+")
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

    /**
     * Japanese uploads wrap the song in 「」 ("YURiKA「Shiny Ray」ミュージックビデオ"), tag it 【MV】, and credit singers after
     * a slash ("actor / ふるーり"). The quoted song, or the part before the slash, is the title.
     */
    private fun cleanJapaneseUpload(title: String, artist: String): String {
        var value = JP_NOISE_BRACKET.replace(title, " ").trim()
        CORNER_QUOTE.findAll(value).lastOrNull()?.groupValues?.get(1)?.trim()?.takeIf(String::isNotBlank)?.let { return it }
        value = JP_NOISE_BARE.replace(value, "").trim()
        SLASH_CREDIT.find(value)?.let { slash ->
            value.substring(0, slash.range.first).trim().takeIf(String::isNotBlank)?.let { value = it }
        }
        WHITE_CORNER_QUOTE.find(value)?.let { quote ->
            val outside = value.removeRange(quote.range).replace(artist, "", ignoreCase = true).trim()
            if (outside.isBlank()) return quote.groupValues[1].trim()
        }
        return value
    }

    fun normalizeArtistTitle(artist: String, title: String): Pair<String, String> {
        val (resolvedArtist, resolvedTitle) = normalizeWithoutSpeedTags(artist, title.withoutSpeedTags())
        return resolvedArtist to resolvedTitle.withSpeedTagsFrom(title)
    }

    private fun normalizeWithoutSpeedTags(artist: String, title: String): Pair<String, String> {
        var resolvedArtist = ARTIST_CHANNEL_NOISE.replace(artist.trim(), "").trim()
        var resolvedTitle = cleanJapaneseUpload(title.trim(), resolvedArtist)
            .let { TITLE_NOISE_BRACKET.replace(it, " ") }
            .let { TITLE_NOISE_BARE.replace(it, " ") }
            .let { MULTISPACE.replace(it, " ") }
            .trim()
        val segments = resolvedTitle.split(TITLE_SPLIT).map(String::trim)
        val credits = segments.drop(1).map { CREDIT_SEGMENT.matchEntire(it) }
        val firstSeparator = TITLE_SPLIT.find(resolvedTitle)
        if (segments.size > 1 && segments.first().isNotBlank() && credits.all { it != null }) {
            resolvedTitle = segments.first()
            val guests = credits.filterNotNull()
                .filter { !it.groupValues[1].startsWith("prod", ignoreCase = true) }
                .map { it.groupValues[2].trim() }
                .filter { guest -> guest.isNotBlank() && !resolvedArtist.contains(guest, ignoreCase = true) }
            if (guests.isNotEmpty()) {
                val guestCredit = guests.joinToString(", ")
                if (resolvedArtist.isBlank()) {
                    resolvedTitle = "$resolvedTitle (feat. $guestCredit)"
                } else {
                    resolvedArtist = "$resolvedArtist feat. $guestCredit"
                }
            }
        } else if (firstSeparator != null && firstSeparator.range.first > 0) {
            val before = resolvedTitle.substring(0, firstSeparator.range.first).trim()
            val after = resolvedTitle.substring(firstSeparator.range.last + 1).trim()
            // "My Destiny - 2026 Edit", "ステップ！ - GAME VERSION": the dash opens a version, not a title.
            if (before.isNotBlank() && after.isNotBlank() && !TrackMatching.isVersionSuffix(after)) {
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
        val primary = ArtistCredit.leadOn(artist, PRIMARY_ARTIST_SEPARATOR)
        return primary.takeIf { it.isNotBlank() && !it.equals(artist.trim(), ignoreCase = true) }
    }

    private val PRIMARY_ARTIST_SEPARATOR =
        Regex("""\s*[&,;+]\s*|\s+(?:feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)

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
        value += (item.uploadSpeedBytesPerSecond / SPEED_POINT_BYTES).toInt().coerceAtMost(MAX_SPEED_POINTS)
        value -= item.queueLength.coerceAtMost(MAX_QUEUE_PENALTY)
        value += (item.bitrateKbps ?: 0) / 8
        val ext = extensionOf(item.fileName)
        if (ext == "flac") value += 60
        if (preferLossless && ext in LOSSLESS_EXTENSIONS) value += 40
        if (item.sizeBytes <= 0L) value -= 2000
        return value
    }

    fun streamAlternates(
        target: SoulseekSearchItem,
        pool: List<SoulseekSearchItem>,
        limit: Int,
    ): List<SoulseekSearchItem> {
        val targetTokens = titleTokens(target)
        if (targetTokens.isEmpty() || limit <= 0) return emptyList()
        val targetPath = cleanForMatch(target.fileName)
        return pool.asSequence()
            .filter { it.username != target.username && it.sizeBytes > 0L }
            .filter { isAcceptableFormat(it, preferLossless = false) }
            .filter { durationsAgree(target.durationSeconds, it.durationSeconds) }
            .filter { coverage(targetTokens, cleanForMatch(it.fileName)) >= CONFIDENT_RATIO }
            .filter { coverage(titleTokens(it), targetPath) >= CONFIDENT_RATIO }
            .sortedWith(STREAM_ORDER)
            .distinctBy { it.username }
            .take(limit)
            .toList()
    }

    private fun coverage(tokens: List<String>, text: String): Double {
        if (tokens.isEmpty()) return 0.0
        val words = text.split(' ').toSet()
        return tokens.count { it in words }.toDouble() / tokens.size
    }

    /**
     * [swapNameOrder] says whether a bare "A - B" file name reads title first ("Pain - PinkPantheress"); null leaves
     * it to the name and its folders. [SoulseekNameOrientation] decides it across a whole result list.
     */
    fun parseTrackInfo(fileName: String, swapNameOrder: Boolean? = null): SoulseekTrackInfo =
        parseName(fileName, swapNameOrder).info

    /** [info] plus whether the name was a bare "A - B" that could be read either way round. */
    internal class ParsedName(val info: SoulseekTrackInfo, val twoPart: Boolean)

    internal fun parseName(fileName: String, swapNameOrder: Boolean?): ParsedName {
        val parts = fileName.split('\\', '/').filter { it.isNotBlank() }
        val rawBase = parts.lastOrNull().orEmpty().substringBeforeLast('.')
        UNDERSCORE_TRACK.matchEntire(rawBase)?.takeUnless { match -> match.groupValues[1].all(Char::isDigit) }?.let { match ->
            val (artist, album, title) = match.destructured
            return ParsedName(SoulseekTrackInfo(artist.trim(), title.replace('_', ' ').trim(), album.trim()), twoPart = false)
        }
        val baseName = rawBase.let(::cleanFileTitle)
        val folders = parts.dropLast(1).map(::cleanFolderName).filterNot { DISC_MARKER.matches(it) }
        val parent = folders.getOrNull(folders.size - 1)?.takeUnless(::isGenericFolder)
        val grandparent = folders.getOrNull(folders.size - 2)?.takeUnless(::isGenericFolder)
        val segments = splitOutsideBrackets(baseName)
            .filter { it.isNotBlank() && !it.all(Char::isDigit) && !DISC_MARKER.matches(it) }
            .map { it.replaceFirst(SEGMENT_TRACK_PREFIX, "").trim() }
            .filter { it.isNotBlank() }
            .let { found ->
                // Inside an album folder a lone leading number is the track number, even past 9 ("13 Boy's a liar").
                if (found.size == 1 && parent != null) listOf(found.single().replaceFirst(BARE_TRACK_NUMBER, "")) else found
            }
        val parentParts = parent?.split(DASH_SEPARATOR)?.map(String::trim)?.filter(String::isNotBlank).orEmpty()
        // "1997 - OK Computer" names a year and an album; "2022 - Artist - Album" a year, artist and album.
        val undated = if (parentParts.size >= 2 && YEAR.matches(parentParts.first())) parentParts.drop(1) else parentParts
        val namesArtist = undated.size >= 2
        val folderArtist = if (namesArtist) undated.first() else grandparent
        val folderAlbum = when {
            namesArtist -> undated.drop(1).joinToString(" - ")
            undated.size == 1 -> undated.single()
            else -> parent
        }
        // Scene releases: "13-kaytranada-lite_spots-5299971a", track, artist, title and an optional group or hash.
        SCENE_TRACK.matchEntire(rawBase)?.let { match ->
            val (artist, title) = match.destructured
            val info = SoulseekTrackInfo(artist.replace('_', ' ').trim(), title.replace('_', ' ').trim(), folderAlbum)
            return ParsedName(info, twoPart = false)
        }
        // Directly under a generic folder ("Music\Nirvana\01 - Song"), the only folder left is the artist.
        val impliedArtist = folderArtist ?: parent?.takeIf { parentParts.size < 2 }
        if (segments.size >= 2) {
            val first = segments.first()
            val last = segments.last()
            val twoPart = segments.size == 2
            if (twoPart && (swapNameOrder ?: readsTitleFirst(first, last, impliedArtist))) {
                return ParsedName(SoulseekTrackInfo(artist = last, title = tidyTitle(first), album = folderAlbum), twoPart)
            }
            // Chart rips name the act in brackets first: "(PinkPantheress, Ice Spice) 2023. Song - 07. Song".
            val artist = LEADING_CREDIT.find(first)?.groupValues?.get(1)?.trim() ?: first
            return ParsedName(SoulseekTrackInfo(artist = artist, title = tidyTitle(last), album = folderAlbum), twoPart)
        }
        val info = SoulseekTrackInfo(
            artist = impliedArtist,
            title = tidyTitle(segments.singleOrNull() ?: baseName.ifBlank { fileName }),
            album = folderAlbum.takeIf { folderArtist != null },
        )
        return ParsedName(info, twoPart = false)
    }

    /**
     * Most shares name files "Artist - Title", some "Title - Artist". A folder naming the artist settles it; otherwise
     * a bracketed "(feat. X)" marks the title side and a "; "-joined name list the artist side.
     */
    private fun readsTitleFirst(first: String, last: String, folderArtist: String?): Boolean {
        if (folderArtist != null) {
            val firstNamesIt = containsName(first, folderArtist)
            val lastNamesIt = containsName(last, folderArtist)
            if (firstNamesIt != lastNamesIt) return lastNamesIt
        }
        val firstCredited = FEATURE_CREDIT.containsMatchIn(first)
        if (firstCredited != FEATURE_CREDIT.containsMatchIn(last)) return firstCredited
        val lastListsNames = ';' in last
        if (lastListsNames != (';' in first)) return lastListsNames
        return false
    }

    /** True when every word of [name] appears in [text], ignoring bracketed credits such as "(feat. X)". */
    fun containsName(text: String, name: String): Boolean {
        val wanted = tokenize(name)
        if (wanted.isEmpty()) return false
        val words = tokenize(text).toSet()
        return wanted.all { it in words }
    }

    /**
     * A catalog hit for the original must not rename or re-cover a remix, live take or collaboration version: both
     * titles need the same version markers, and every word of the file's title must appear in the match.
     */
    fun isSameRecording(fileTitle: String, matchTitle: String, matchArtist: String): Boolean {
        if (TrackMatching.variantsOf(fileTitle) != TrackMatching.variantsOf(matchTitle)) return false
        val wanted = TrackMatching.coreWords(fileTitle)
        if (wanted.isEmpty()) return true
        val found = TrackMatching.coreWords("$matchTitle $matchArtist")
        val missing = wanted.count { it !in found }
        return missing == 0 || (wanted.size >= LONG_TITLE_WORDS && missing <= 1)
    }

    private fun splitOutsideBrackets(text: String): List<String> {
        val parts = ArrayList<String>()
        var depth = 0
        var start = 0
        var index = 0
        while (index < text.length) {
            when (text[index]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth = (depth - 1).coerceAtLeast(0)
            }
            if (depth == 0) {
                val separator = DASH_SEPARATOR.matchAt(text, index)
                if (separator != null) {
                    parts += text.substring(start, index).trim()
                    start = separator.range.last + 1
                    index = start
                    continue
                }
            }
            index++
        }
        parts += text.substring(start).trim()
        return parts
    }

    private fun tidyTitle(title: String): String = title
        .replace(TITLE_NOISE_BRACKET, " ")
        .replace(TRAILING_YEAR, "")
        .replace(COPY_MARKER, "")
        .let(::restoreUnderscores)
        .replace(MULTISPACE, " ")
        .trim()
        .ifBlank { title.trim() }

    /** Filenames cannot hold quotes or colons, so uploaders write `_quoted_` and `Title_ Subtitle` instead. */
    private fun restoreUnderscores(text: String): String = text
        .replace(UNDERSCORE_QUOTE, "“$1”")
        .replace(UNDERSCORE_COLON, ":")
        .trim('_', ' ')

    fun cleanFileTitle(name: String): String {
        val spaced = if (' ' !in name && name.count { it == '_' } > 2) name.replace('_', ' ') else name
        return spaced
            .replaceFirst(DISC_TRACK_PREFIX, "")
            .replaceFirst(TRACK_PREFIX, "")
            .replaceFirst(TRACK_BEFORE_ARTIST, "")
            .replaceFirst(TRACK_BEFORE_SYMBOL, "")
            .replaceFirst(LEADING_SYMBOLS, "")
            .replace(MULTISPACE, " ")
            .trim()
    }

    private fun cleanFolderName(name: String): String =
        restoreUnderscores(MULTISPACE.replace(BRACKET_GROUP.replace(name, " "), " ")).trim(*FOLDER_EDGE_CHARS)

    private fun isGenericFolder(name: String): Boolean =
        name.isBlank() || name.startsWith("@@") || name.lowercase() in GENERIC_FOLDERS || DISC_MARKER.matches(name) ||
            name.all { it.isDigit() || it.isWhitespace() || it == '-' }

    private fun titleTokens(item: SoulseekSearchItem): List<String> =
        tokenize(item.fileName.substringAfterLast('\\').substringAfterLast('/').substringBeforeLast('.'))
            .filter { token -> token.any(Char::isLetter) }

    private fun durationsAgree(first: Int?, second: Int?): Boolean =
        first == null || second == null || kotlin.math.abs(first - second) <= DURATION_TOLERANCE_SECONDS

    // MP4 files may keep their index at the end, which the player then has to wait for before the first note.
    private val STREAM_ORDER = compareByDescending<SoulseekSearchItem> { it.freeUploadSlot }
        .thenBy { it.queueLength }
        .thenBy { extensionOf(it.fileName) in MP4_EXTENSIONS }
        .thenByDescending { it.uploadSpeedBytesPerSecond }

    private val MP4_EXTENSIONS = setOf("m4a", "mp4", "alac")

    private const val SPEED_POINT_BYTES = 25_000L
    private const val MAX_SPEED_POINTS = 120
    private const val MAX_QUEUE_PENALTY = 100
    private const val DURATION_TOLERANCE_SECONDS = 4
    private const val LONG_TITLE_WORDS = 5
    private val DASH_SEPARATOR = Regex("\\s+[-–—]\\s+")
    private val YEAR = Regex("""(?:19|20)\d{2}""")
    private val UNDERSCORE_TRACK = Regex("""([^_]+)_([^_]+)_\d{1,3}_(.+)""")
    private val DISC_TRACK_PREFIX = Regex("""^\s*\d{1,2}\s*-\s*\d{1,2}\s*""")
    private val TRACK_PREFIX = Regex("""^\s*\d{1,3}\s*(?:[.-]\s*)+""")
    private val TRACK_BEFORE_SYMBOL = Regex("""^\d{1,3}\s*[☆★•·♪♫|~*#]+\s*""")
    private val LEADING_SYMBOLS = Regex("""^[☆★•·♪♫|~*#]+\s*""")
    private val BARE_TRACK_NUMBER = Regex("""^\d{1,2}\s+(?=\S)""")
    private val TRAILING_YEAR = Regex("""\s*[(\[](?:19|20)\d{2}[)\]]\s*$""")
    private val COPY_MARKER = Regex("""\s+\(\d\)\s*$""")
    private val UNDERSCORE_QUOTE = Regex("""(?<![\p{L}\p{N}])_([^_]+?)_(?![\p{L}\p{N}])""")
    private val UNDERSCORE_COLON = Regex("""(?<=[\p{L}\p{N})\]])_(?=\s)""")

    private val TRACK_BEFORE_ARTIST = Regex("""^\d{1,3}\s+(?=\S.*\s[-–—]\s)""")

    private val DISC_MARKER = Regex("""(?i)(?:cd|disc|disk|dvd|digital media)\s*[-_.]?\s*\d{1,2}""")

    private val SEGMENT_TRACK_PREFIX = Regex("""^(?:\d{1,3}[.)]|0\d(?=\s))\s*(?=\S)""")
    private val SCENE_TRACK = Regex("""(?i)\d{1,3}-([^-\s]+)-([^-\s]+)(?:-[0-9a-z]{2,12})?""")
    private val FEATURE_CREDIT = Regex("""(?i)[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s""")
    private val LEADING_CREDIT = Regex("""^\(([^)]+)\)\s*\S""")

    /** "(2023) - Heaven knows" loses its year to the bracket cleanup and must not keep the dangling dash. */
    private val FOLDER_EDGE_CHARS = charArrayOf(' ', '-', '–', '—', '_')
    private val GENERIC_FOLDERS = setOf(
        "music", "musik", "musikk", "musica", "musique", "mp3", "flac", "audio", "downloads", "download",
        "complete", "completed", "shared", "share", "soulseek", "albums", "album", "artists", "singles",
        "various", "various artists", "va", "misc", "unsorted", "new", "incoming", "lossless", "cd1", "cd2",
        "disc 1", "disc 2",
    )
}

data class SoulseekTrackInfo(
    val artist: String?,
    val title: String,
    val album: String?,
)
