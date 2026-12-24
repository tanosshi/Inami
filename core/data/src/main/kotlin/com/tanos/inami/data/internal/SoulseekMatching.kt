package com.tanos.inami.data.internal

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.HangulAlias
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.withSpeedTagsFrom
import com.tanos.inami.model.withoutSpeedTags
import java.text.Normalizer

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
    private val ORNAMENT_EDGES = Regex("^[\\s♪♫♬♩♡♥❤☆★✦✧•·|~*]+|[\\s♪♫♬♩♡♥❤☆★✦✧•·|~*]+$")
    private val SOUNDTRACK_CREDIT = Regex(
        "^(.+?)\\s+[-–—]\\s+([^|]*\\b(?:soundtrack|ost)\\b[^|]*)\\s+\\|\\s+([^|]+)$",
        RegexOption.IGNORE_CASE,
    )
    private val PIPED_QUOTED_SONG = Regex("^([^\"“”|]+?)\\s+[\"“]([^\"“”]+)[\"”]\\s+[|\\-–—]\\s+(.+)$")
    private const val BROADCASTERS =
        "(?:KBS|MBC|SBS|Mnet|JTBC|M\\s?COUNTDOWN|Music\\s*Bank|Inkigayo|Music\\s*Core|THE\\s+SHOW|Show\\s+Champion|인기가요|뮤직뱅크|음악중심)"
    // "MBC260321방송": a broadcaster glued to its air date still ends the name.
    private val BROADCAST_TAIL = Regex("\\s+\\|\\s+(?:[^|]*\\|)*?[^|]*\\b$BROADCASTERS(?![A-Za-z]).*$", RegexOption.IGNORE_CASE)
    private val PROGRAM = Regex(
        "M\\s?COUNTDOWN|Music\\s*Bank|Inkigayo|Music\\s*Core|THE\\s+SHOW|Show\\s+Champion|인기가요|뮤직뱅크|음악중심",
        RegexOption.IGNORE_CASE,
    )
    private val HASHTAG_TAIL = Regex("\\s+\\|\\s*(?:#\\S+\\s*)+$")
    // "캐치 캐치 (Catch Catch) - YENA(최예나)": a Latin name with its Hangul twin in brackets is the act, wherever it sits.
    private val ACT_WITH_HANGUL = Regex("^[^()（）]*\\p{IsLatin}[^()（）]*?\\s*[(（][\\p{IsHangul}\\s]+[)）]$")
    private val BROADCAST_AT = Regex("\\s+@\\s*[^@]*$BROADCASTERS(?![A-Za-z]).*$", RegexOption.IGNORE_CASE)
    private val BROADCAST_BARE = Regex(
        "\\s+(?:Show!?\\s*)?(?:M\\s?COUNTDOWN|Music\\s*Bank|Inkigayo|Music\\s*Core|Show\\s+Champion)\\s*\\d{6,8}\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val BROADCAST_BRACKET = Regex("\\s*\\[[^\\]]*$BROADCASTERS(?![A-Za-z])[^\\]]*]", RegexOption.IGNORE_CASE)
    private val BRACKETED_PAIR = Regex("^\\[([^\\]\\-–—]*[\\p{L}\\p{N}])\\s*[-–—]\\s+([^\\]]+)]\\s*(.*)$")
    private val QUOTED_TITLE = Regex("^['‘\"“]((?:[^'’\"”]|(?<=\\p{L})['’](?=\\p{L}))+)['’\"”]\\s*(.*)$")
    private val ARTIST_TAG = Regex("^\\s*(?:\\[(?:#[^\\]]*|[A-Z]{2,6})]|【[^】]*】)\\s*(?=\\S)")
    private val VERSION_BRACKET = Regex("[(\\[]([^)\\]]*(?:ver\\.?|version|remix|mix|live|edit|acoustic|instrumental)[^)\\]]*)[)\\]]", RegexOption.IGNORE_CASE)
    private val REAL_NAME_ALIAS = Regex("^(\\S+(?:\\s\\S+)?)\\s*\\(((?:\\p{Lu}[\\p{L}'-]*)(?:\\s\\p{Lu}[\\p{L}'-]*){1,2})\\)$")
    private val ARTIST_TRAILING_SEPARATOR = Regex("\\s+[-–—|:]\\s*$")
    private val EPISODE_TAG = Regex("\\s*\\[[^\\]]*\\bEP\\.?\\s*\\d+[^\\]]*]", RegexOption.IGNORE_CASE)
    private val FULLWIDTH_SLASH = Regex("\\s*／\\s*")
    private val BY_CREDIT = Regex("\\s*[(\\[]by\\s+([^)\\]]+)[)\\]]", RegexOption.IGNORE_CASE)
    private val SQUARE_TAG = Regex("\\[[^\\]]*]")
    private val QUOTED_VERSION_TAIL = Regex(
        "^[(\\[]([^)\\]]*(?:ver\\.?|version|remix|mix|live|edit|acoustic|instrumental)[^)\\]]*)[)\\]](.*)$",
        RegexOption.IGNORE_CASE,
    )
    private val GLUED_DASH = Regex("^([^\\s\\-–—][^\\-–—]*?[\\p{L}\\p{N}])[\\-–—]\\s+(\\S.*)$")
    private const val GLUED_LEAD_MAX_WORDS = 4
    private val FILE_EXTENSION = Regex("\\.(mp3|wav|flac|m4a|ogg|opus|aac)\\b", RegexOption.IGNORE_CASE)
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
    private val QUOTED_LEAD = Regex("^[^\\p{L}\\p{N}\"“”]*[\"“]([^\"“”]+)[\"”]\\W*$")
    // The lead keeps its "(아일릿)" or "(LOONA)" group for groupCredit; an apostrophe inside a word ("You’re") is no quote.
    private val QUOTED_SONG = Regex("^([^'‘’\"“”]+?)\\s['‘\"“]((?:[^'’\"”]|(?<=\\p{L})['’](?=\\p{L}))+)['’\"”](?=\\s|$)\\s*(.*)$")
    private val QUOTED_SONG_TAIL = Regex(
        "^(?:official|m/?v|music|video|performance|film|teaser|dance|practice|special|lyrics?|visuali[sz]er|clip|" +
            "choreography|[\\s\\-–—|:,.!()\\[\\]])*(?:with\\s+.+)?$",
        RegexOption.IGNORE_CASE,
    )
    private val TRANSLATION_GROUP = Regex("\\([^)]*\\)")
    private val COLLABORATION_X = Regex("\\s+[x×X]\\s+")
    private val VERSIONED_LEAD = Regex("\\b(?:version|ver\\.|edit|remix|mix|remaster(?:ed)?)\\s*\\)?\\s*$", RegexOption.IGNORE_CASE)
    private val ROMANIZED_ALIAS = Regex("^(.+?)\\s*[(（]\\s*([^()（）/／]+?)\\s*[/／]\\s*([^()（）/／]+?)\\s*[)）]$")
    private val ALIAS_FEATURE = Regex("^(.+?)\\s*(?:ft\\.?|feat\\.?|featuring)\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val DESCRIPTOR_TAIL = Regex(
        "^(?:an?\\s+)?(?:[\\p{L}\\p{N}'’]+\\s+){0,3}(?:parody|tribute|original\\s+song|original\\s+music\\s+video)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val SLASH_CREDIT = Regex("\\s+[/／]\\s+")
    private val TITLE_NOISE_BRACKET = Regex(
        "[\\(\\[\\{][^)\\]\\}]*(official|video|audio|lyric|lyrics|m/?v|visualizer|color\\s*coded|hd|4k)" +
            "[^)\\]\\}]*[\\)\\]\\}]",
        RegexOption.IGNORE_CASE,
    )
    private val TITLE_NOISE_WORD = Regex(
        "\\b(?:official|music\\s+video|video|audio|lyrics?|m/?v|visuali[sz]er|colou?r\\s*coded|hd|4k)\\b",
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

    // "(English Cover MV)" is packaging around a version: "(English Cover)" stays, or a cover reads as the original.
    private fun versionInNoise(bracket: MatchResult): String {
        val inner = MULTISPACE.replace(TITLE_NOISE_WORD.replace(bracket.value.drop(1).dropLast(1), " "), " ").trim()
            .trim(' ', '-', '–', '—', '|', ',')
        // "(2026 Edit - Official Audio)" is the 2026 edit; "(Official Version)" is nothing but packaging.
        val named = ' ' in inner && TrackMatching.isVersionSuffix(inner)
        return if (!named && (TrackMatching.variantsOf(inner) - "clean").isEmpty()) " " else " ($inner) "
    }

    private val ANY_BRACKET = Regex("[(\\[（【][^()\\[\\]（）【】]*[)\\]）】]")
    // "Song - (instrumental)": a bracket alone is no title.
    private val ONLY_BRACKETS = Regex("(?:\\s*[(\\[][^)\\]]*[)\\]])+\\s*")
    private val VERSION_END = Regex("\\b(?:ver\\.?|version|mix|edit)$", RegexOption.IGNORE_CASE)

    private fun cleanJapaneseUpload(title: String, artist: String): String {
        var value = JP_NOISE_BRACKET.replace(title, " ").trim()
        CORNER_QUOTE.findAll(value).lastOrNull()?.groupValues?.get(1)?.trim()?.takeIf(String::isNotBlank)?.let { return it }
        value = JP_NOISE_BARE.replace(value, "").trim()
        SLASH_CREDIT.find(value)?.let { slash ->
            val versions = versionsBehind(value.substring(slash.range.last + 1))
            value.substring(0, slash.range.first).trim().takeIf(String::isNotBlank)?.let { value = it + versions }
        }
        WHITE_CORNER_QUOTE.find(value)?.let { quote ->
            val outside = value.removeRange(quote.range).replace(artist, "", ignoreCase = true).trim()
            if (outside.isBlank()) return quote.groupValues[1].trim()
        }
        return value
    }

    // "Bad Apple!! / Alstroemeria Records 【REMIX】": the credit behind the slash goes, what kind of version it is stays.
    private fun versionsBehind(credit: String): String = ANY_BRACKET.findAll(credit)
        .map { it.value.drop(1).dropLast(1).trim() }
        .filter { TrackMatching.variantsOf("($it)").isNotEmpty() || VERSION_END.containsMatchIn(it) }
        .joinToString("") { " ($it)" }

    fun normalizeArtistTitle(artist: String, title: String): Pair<String, String> {
        val plainArtist = Normalizer.normalize(artist, Normalizer.Form.NFC)
        val plainTitle = Normalizer.normalize(title, Normalizer.Form.NFC)
        val (resolvedArtist, resolvedTitle) = normalizeWithoutSpeedTags(plainArtist, plainTitle.withoutSpeedTags())
        return resolvedArtist to resolvedTitle.withSpeedTagsFrom(plainTitle)
    }

    private fun normalizeWithoutSpeedTags(rawArtist: String, rawTitle: String): Pair<String, String> {
        val artist = FILE_EXTENSION.replace(rawArtist, "")
        val title = FILE_EXTENSION.replace(rawTitle, "")
        romanizedAlias(title)?.let { return it }
        var resolvedArtist = ARTIST_CHANNEL_NOISE.replace(artist.trim(), "").trim()
        var resolvedTitle = cleanJapaneseUpload(FULLWIDTH_SLASH.replace(title.trim(), " - "), resolvedArtist)
            .let { TITLE_NOISE_BRACKET.replace(it, ::versionInNoise) }
            .let { TITLE_NOISE_BARE.replace(it, " ") }
            .let { MULTISPACE.replace(it, " ") }
            .trim()
        resolvedTitle = withoutBroadcast(HASHTAG_TAIL.replace(resolvedTitle, ""))
        resolvedTitle = ORNAMENT_EDGES.replace(resolvedTitle, "").trim()
        BRACKETED_PAIR.matchEntire(resolvedTitle)?.let { pair ->
            // "[Red Velvet - Russian Roulette] Comeback Stage": a bracketed "Artist - Song" leads a broadcast clip.
            val (act, song, tail) = pair.destructured
            if (act.any(Char::isLetter) && song.isNotBlank()) return finishedArtist(act) to withContext(song.trim(), tail)
        }
        SOUNDTRACK_CREDIT.matchEntire(resolvedTitle)?.let { credit ->
            val (song, _, act) = credit.destructured
            if (act.any(Char::isLetter)) return act.trim() to song.trim()
        }
        BY_CREDIT.find(resolvedTitle)?.let { credit ->
            val act = credit.groupValues[1].trim()
            val rest = resolvedTitle.removeRange(credit.range).trim()
            if (act.any(Char::isLetter) && rest.isNotEmpty()) return act to rest
        }
        if (!TITLE_SPLIT.containsMatchIn(resolvedTitle)) {
            GLUED_DASH.matchEntire(resolvedTitle)?.let { glued ->
                val (lead, rest) = glued.destructured
                if (lead.any(Char::isLetter) && lead.split(' ').size <= GLUED_LEAD_MAX_WORDS) resolvedTitle = "$lead - $rest"
            }
        }
        // "Just Dance (EZEKIEL 'My Destiny' Edit)": a quote inside a bracket names no song.
        QUOTED_SONG.matchEntire(resolvedTitle)?.takeUnless { it.groupValues[1].count { c -> c == '(' } > it.groupValues[1].count { c -> c == ')' } }?.let { quoted ->
            val (lead, song, tail) = quoted.destructured
            if (lead.any(Char::isLetter) && song.isNotBlank() && QUOTED_SONG_TAIL.matches(tail.trim())) {
                return groupCredit(lead) to song.trim()
            }
            QUOTED_VERSION_TAIL.matchEntire(tail.trim())?.let { version ->
                val (tag, rest) = version.destructured
                if (lead.any(Char::isLetter) && song.isNotBlank() && QUOTED_SONG_TAIL.matches(rest.trim())) {
                    return groupCredit(lead) to "${song.trim()} (${tag.trim()})"
                }
            }
            // "TWICE "RIGHT HAND GIRL" Live Stage @ …": a short capitalised act before the quote still names it; the
            // tail is kept as context so the stage clip stays apart from the song.
            if (song.isNotBlank() && namesAnAct(lead) && tail.isNotBlank() && !TITLE_SPLIT.containsMatchIn(lead)) {
                return groupCredit(lead) to withContext(song.trim(), tail)
            }
        }
        PIPED_QUOTED_SONG.matchEntire(resolvedTitle)?.let { piped ->
            val (lead, song, context) = piped.destructured
            if (lead.any(Char::isLetter)) return groupCredit(lead) to "${song.trim()} (${context.trim()})"
        }
        val separators = topLevelSeparators(resolvedTitle)
        val segments = splitAt(resolvedTitle, separators).map(String::trim)
        val credits = segments.drop(1).map { CREDIT_SEGMENT.matchEntire(it) }
        val firstSeparator = separators.firstOrNull()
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
            val quotedLead = QUOTED_LEAD.matchEntire(before)?.groupValues?.get(1)?.trim()
            if (quotedLead != null && after.isNotBlank()) {
                resolvedTitle = quotedLead
            } else if (firstSeparator.value.trim() == "|" && VERSIONED_LEAD.containsMatchIn(before)) {
                // "Song (… Edit Version) | Album": a pipe after a versioned song name leads into context, not a title.
                resolvedTitle = before
            } else if (before.isNotBlank() && DESCRIPTOR_TAIL.containsMatchIn(after)) {
                resolvedTitle = before
            } else if (before.isNotBlank() && after.isNotBlank() && !TrackMatching.isVersionSuffix(after) && !ONLY_BRACKETS.matches(after)) {
                if (ACT_WITH_HANGUL.matches(after) && !ACT_WITH_HANGUL.matches(before)) {
                    resolvedArtist = after
                    resolvedTitle = before
                } else if (before.isMostlyNonLatin() && after.hasLatinLetters() && firstSeparator.value.trim() == "—") {
                    // "губам — DJ ZUP RAIii": an em dash after a native title names the act, it is not a translation.
                    resolvedArtist = after
                    resolvedTitle = before
                } else if (before.isMostlyNonLatin() && after.hasLatinLetters()) {
                    resolvedTitle = after
                } else {
                    resolvedArtist = before
                    resolvedTitle = after
                }
            }
        }
        QUOTED_TITLE.matchEntire(resolvedTitle)?.let { quoted ->
            val (song, tail) = quoted.destructured
            if (song.isNotBlank()) resolvedTitle = withContext(song.trim(), tail)
        }
        resolvedArtist = finishedArtist(resolvedArtist)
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

    /**
     * Air dates, channel and episode tags go; a weekly music show stays as context ("Catch Catch (Music Core)"), so
     * its stage clip never passes for the studio song when it is named or ranked. A bare channel name is dropped.
     */
    private fun withoutBroadcast(title: String): String {
        var program: String? = null
        var rest = title
        listOf(BROADCAST_TAIL, BROADCAST_AT, BROADCAST_BRACKET, BROADCAST_BARE).forEach { pattern ->
            pattern.find(rest)?.let { match ->
                program = program ?: programIn(match.value)
                rest = rest.removeRange(match.range)
            }
        }
        rest = MULTISPACE.replace(EPISODE_TAG.replace(rest, " "), " ").trim()
        return if (program != null && rest.isNotEmpty()) "$rest ($program)" else rest
    }

    private fun programIn(text: String): String? {
        val shows = PROGRAM.findAll(text).map { it.value.trim() }.toList()
        return shows.firstOrNull { show -> show.any { it in 'A'..'Z' || it in 'a'..'z' } } ?: shows.firstOrNull()
    }

    /** "[#MMA2026] YENA", "YENA (Choi Yena) -", "Red Velvet 레드벨벳": tags, dangling separators and Hangul twins go. */
    private fun finishedArtist(artist: String): String {
        val stripped = ARTIST_TRAILING_SEPARATOR.replace(ARTIST_TAG.replace(artist, ""), "").trim()
        HangulAlias.latinName(stripped)?.let { return it }
        // "YENA (Choi Yena)": a bracketed real name after a short stage name is an alias, not part of the act.
        return REAL_NAME_ALIAS.matchEntire(stripped)?.groupValues?.get(1)?.trim() ?: stripped
    }

    private fun namesAnAct(lead: String): Boolean {
        val words = lead.trim().split(MULTISPACE).filter { it.any(Char::isLetterOrDigit) }
        // One word may be lowercase ("aespa 'LEMONADE' …"); longer leads must read as a capitalised name.
        if (words.size == 1) return true
        return words.size in 1..QUOTED_ACT_MAX_WORDS && words.all { it.first().let { c -> c.isUpperCase() || c.isDigit() || !c.isLetter() } }
    }

    /** The song, plus whatever tail is more than packaging as a bracket: "Russian Roulette (Comeback Stage)". */
    private fun withContext(song: String, tail: String): String {
        VERSION_BRACKET.find(tail)?.let { version ->
            if (QUOTED_SONG_TAIL.matches(tail.removeRange(version.range).trim())) return "$song (${version.groupValues[1].trim()})"
        }
        val context = tail.trim().trim('-', '–', '—', '|', ':', ' ').replace("(", "").replace(")", "").let { MULTISPACE.replace(it, " ") }
        return if (context.isEmpty() || QUOTED_SONG_TAIL.matches(context)) song else "$song (${context.removeSurrounding("(", ")")})"
    }

    private fun groupCredit(lead: String): String {
        val withoutTranslations = TRANSLATION_GROUP.replace(SQUARE_TAG.replace(lead, " ")) { group ->
            if (group.value.any { it.isLetter() && it.code <= 0x02FF }) group.value else " "
        }
        return COLLABORATION_X.split(withoutTranslations)
            .map { MULTISPACE.replace(it, " ").trim() }
            .filter(String::isNotEmpty)
            .joinToString(", ")
            .let(::finishedArtist)
    }

    private fun topLevelSeparators(text: String): List<MatchResult> {
        val matches = TITLE_SPLIT.findAll(text).toList()
        if (matches.isEmpty()) return matches
        val depthAt = IntArray(text.length + 1)
        var depth = 0
        text.forEachIndexed { index, char ->
            depthAt[index] = depth
            when (char) {
                '(', '[', '{', '（', '【', '「', '『' -> depth++
                ')', ']', '}', '）', '】', '」', '』' -> depth = (depth - 1).coerceAtLeast(0)
            }
        }
        return matches.filter { depthAt[it.range.first] == 0 }
    }

    private fun splitAt(text: String, separators: List<MatchResult>): List<String> {
        if (separators.isEmpty()) return listOf(text)
        val parts = ArrayList<String>(separators.size + 1)
        var start = 0
        separators.forEach { separator ->
            parts += text.substring(start, separator.range.first)
            start = separator.range.last + 1
        }
        parts += text.substring(start)
        return parts
    }

    /** "うしろめたい / 雨良 feat.重音テト (Guilty / Amala ft.Kasane Teto)": catalogs list the bracketed Latin names. */
    private fun romanizedAlias(title: String): Pair<String, String>? {
        val alias = ROMANIZED_ALIAS.matchEntire(title.trim()) ?: return null
        val (native, song, credit) = alias.destructured
        if (!native.isMostlyNonLatin() || song.isMostlyNonLatin() || credit.isMostlyNonLatin()) return null
        if (!song.hasLatinLetters() || !credit.hasLatinLetters()) return null
        val featured = ALIAS_FEATURE.matchEntire(credit.trim())
        val act = featured?.groupValues?.get(1)?.trim() ?: credit.trim()
        val vocal = featured?.groupValues?.get(2)?.trim()
        return act to if (vocal.isNullOrEmpty()) song.trim() else "${song.trim()} (feat. $vocal)"
    }

    private fun String.isMostlyNonLatin(): Boolean {
        val letters = filter { it.isLetter() }
        if (letters.isEmpty()) return false
        return letters.count { it.code > 0x02FF }.toDouble() / letters.length > 0.5
    }

    private fun String.hasLatinLetters(): Boolean = any { it.isLetter() && it.code <= 0x02FF }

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

    fun streamCandidates(
        items: List<SoulseekSearchItem>,
        artist: String,
        title: String,
        durationMs: Long,
        limit: Int,
    ): List<SoulseekSearchItem> {
        val tokens = tokenize("$artist $title")
        if (tokens.isEmpty() || limit <= 0) return emptyList()
        val wantedVariants = TrackMatching.variantsOf(title)
        val wantedSeconds = (durationMs / 1000L).toInt().takeIf { it > 0 }
        return items.asSequence()
            .filter { it.sizeBytes > 0L && it.username.isNotBlank() }
            .filter { isAcceptableFormat(it, preferLossless = false) }
            .filter { pathMatchRatio(it, tokens) >= CONFIDENT_RATIO }
            .filter { TrackMatching.variantsOf(baseName(it)) == wantedVariants }
            .filter { lengthsAgree(wantedSeconds, it.durationSeconds) }
            .sortedWith(STREAM_ORDER.thenByDescending { extensionOf(it.fileName) in LOSSLESS_EXTENSIONS })
            .distinctBy { it.username.lowercase() }
            .take(limit)
            .toList()
    }

    private fun pathMatchRatio(item: SoulseekSearchItem, tokens: List<String>): Double {
        val tail = item.fileName.split('\\', '/').takeLast(STREAM_PATH_SEGMENTS).joinToString(" ")
        val text = cleanForMatch(tail)
        return tokens.count { text.contains(it) }.toDouble() / tokens.size
    }

    private fun baseName(item: SoulseekSearchItem): String =
        cleanFileTitle(item.fileName.substringAfterLast('\\').substringAfterLast('/').substringBeforeLast('.'))

    private fun lengthsAgree(wantedSeconds: Int?, fileSeconds: Int?): Boolean {
        if (wantedSeconds == null || fileSeconds == null || fileSeconds <= 0) return true
        val tolerance = maxOf(CATALOG_LENGTH_TOLERANCE_SECONDS, wantedSeconds * CATALOG_LENGTH_TOLERANCE_PERCENT / 100)
        return kotlin.math.abs(wantedSeconds - fileSeconds) <= tolerance
    }

    private fun coverage(tokens: List<String>, text: String): Double {
        if (tokens.isEmpty()) return 0.0
        val words = text.split(' ').toSet()
        return tokens.count { it in words }.toDouble() / tokens.size
    }

    fun parseTrackInfo(fileName: String, swapNameOrder: Boolean? = null): SoulseekTrackInfo =
        parseName(fileName, swapNameOrder).info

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
                if (found.size == 1 && parent != null) listOf(found.single().replaceFirst(BARE_TRACK_NUMBER, "")) else found
            }
        val parentParts = parent?.split(DASH_SEPARATOR)?.map(String::trim)?.filter(String::isNotBlank).orEmpty()
        val undated = if (parentParts.size >= 2 && YEAR.matches(parentParts.first())) parentParts.drop(1) else parentParts
        val namesArtist = undated.size >= 2
        val folderArtist = if (namesArtist) undated.first() else grandparent
        val folderAlbum = when {
            namesArtist -> undated.drop(1).joinToString(" - ")
            undated.size == 1 -> undated.single()
            else -> parent
        }
        SCENE_TRACK.matchEntire(rawBase)?.let { match ->
            val (artist, title) = match.destructured
            val info = SoulseekTrackInfo(artist.replace('_', ' ').trim(), title.replace('_', ' ').trim(), folderAlbum)
            return ParsedName(info, twoPart = false)
        }
        val impliedArtist = folderArtist ?: parent?.takeIf { parentParts.size < 2 }
        if (segments.size >= 2) {
            val first = segments.first()
            val last = segments.last()
            val twoPart = segments.size == 2
            if (twoPart && (swapNameOrder ?: readsTitleFirst(first, last, impliedArtist))) {
                return ParsedName(SoulseekTrackInfo(artist = last, title = tidyTitle(first), album = folderAlbum), twoPart)
            }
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
    private const val STREAM_PATH_SEGMENTS = 3
    private const val CATALOG_LENGTH_TOLERANCE_SECONDS = 6
    private const val CATALOG_LENGTH_TOLERANCE_PERCENT = 4
    private const val LONG_TITLE_WORDS = 5
    private const val QUOTED_ACT_MAX_WORDS = 3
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
