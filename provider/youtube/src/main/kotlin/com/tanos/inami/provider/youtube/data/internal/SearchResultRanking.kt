package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.HangulAlias
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.searchFold
import com.tanos.inami.model.searchPhrasesMatch
import com.tanos.inami.model.searchReading
import com.tanos.inami.model.searchWordsMatch
import kotlin.math.abs
import kotlin.math.log10

/**
 * Orders mixed search results by how well they answer the query instead of by provider turn.
 * The same song found on YouTube Music and SoundCloud collapses into one row that plays from SoundCloud
 * (which already falls back to YouTube); Soulseek files stay separate because each one is a distinct download.
 */
internal object SearchResultRanking {

    /**
     * [aliases] holds, by source id, the words a renamed row was uploaded under; they answer the query as well.
     * [answers] are the rows of the song the catalog puts first for the typed words.
     */
    fun rank(
        query: String,
        results: Map<StreamSource, List<RemoteTrack>>,
        aliases: Map<String, String> = emptyMap(),
        answers: Set<String> = emptySet(),
    ): List<RemoteTrack> {
        val normalizedQuery = normalize(query)
        val queryTokens = normalizedQuery.split(' ').filter(String::isNotEmpty).distinct()
        // Providers repeat a hit now and then (SoundCloud reuploads share one slug); a row must appear once.
        val streaming = STREAMING_SOURCES.flatMap { source ->
            results[source].orEmpty().distinctBy { it.sourceUrl }.mapIndexed { position, track -> Entry(track, position, aliases[track.sourceId]) }
        }
        val soulseek = results[StreamSource.SOULSEEK].orEmpty().distinctBy { it.sourceUrl }.mapIndexed { position, track ->
            Entry(track, position)
        }
        val intent = catalogIntent(streaming)?.takeUnless { shufflesTypedWords(it, streaming, normalizedQuery) || yieldsToNamedRow(it, streaming, normalizedQuery, queryTokens) }
        val scored = (mergeStreaming(streaming) + soulseek.map(::Merged)).map { merged ->
            val answered = if (merged.members.any { it.track.sourceId in answers }) CATALOG_ANSWER_BONUS else 0.0
            Scored(merged, answered + score(merged, normalizedQuery, queryTokens, intent != null && intent in merged.members))
        }
        val seen = HashMap<String, Int>()
        return scored
            .sortedByDescending { it.score }
            .map { item ->
                val repeat = seen.merge(item.merged.lead.songKey, 1, Int::plus)!! - 1
                item to item.score - repeat * REPEAT_PENALTY
            }
            .sortedByDescending { (_, adjusted) -> adjusted }
            .map { (item, _) -> item.merged.toTrack() }
    }

    internal fun mergeStreaming(entries: List<Entry>): List<Merged> {
        val groups = ArrayList<MutableList<Entry>>()
        entries.forEach { entry ->
            val group = groups.firstOrNull { members -> members.any { sameSong(it, entry) } }
            if (group != null) group += entry else groups += mutableListOf(entry)
        }
        return groups.map { members ->
            // A catalog-named copy carries the real title ("러시안 룰렛 Russian Roulette"), so it leads its source.
            val leadOrder = compareBy<Entry>({ !it.track.namedByCatalog }, { it.position })
            val lead = members.filter { it.track.backend == StreamSource.SOUNDCLOUD }.minWithOrNull(leadOrder)
                ?: members.minWith(leadOrder)
            Merged(lead, members)
        }
    }

    private fun sameSong(a: Entry, b: Entry): Boolean {
        // "ゆめうつつ" reads "yumeutsutsu"; the same act's "Yume Utsutsu" is that song.
        if (a.titleKey.isEmpty() || a.unspacedTitle != b.unspacedTitle) return false
        if (a.artistKeys.isEmpty() || b.artistKeys.isEmpty()) return false
        val artistsOverlap = a.artistKeys.first() in b.artistKeys || b.artistKeys.first() in a.artistKeys ||
            leadsNest(a.artistKeys.first(), b.artistKeys.first())
        val durationsAgree = a.track.durationMs <= 0L || b.track.durationMs <= 0L ||
            abs(a.track.durationMs - b.track.durationMs) <= DURATION_TOLERANCE_MS
        return artistsOverlap && durationsAgree
    }

    // "CA7RIEL & Paco Amoroso" splits in two alone but stays whole in a catalog list; either lead names the act.
    private fun leadsNest(a: String, b: String): Boolean {
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return long.split(' ').containsAll(short.split(' '))
    }

    /**
     * YouTube Music's top song when regular YouTube agrees within its first rows: both engines read lyrics and
     * descriptions, so "and im going back to 505" or "marisa stole the precious thing" still lands on the song
     * whose name shares few words with the query. One engine alone is not trusted.
     */
    private fun catalogIntent(entries: List<Entry>): Entry? {
        val top = entries.firstOrNull { it.track.youtubeInfo?.catalogRank == 0 && it.track.backend in YOUTUBE_SOURCES } ?: return null
        if ((top.track.youtubeInfo?.videoRank ?: Int.MAX_VALUE) < INTENT_HEAD_ROWS) return top
        val head = entries.filter { video ->
            video !== top && video.track.backend in YOUTUBE_SOURCES && (video.track.youtubeInfo?.videoRank ?: Int.MAX_VALUE) < INTENT_HEAD_ROWS
        }
        return top.takeIf { head.any { video -> agrees(top, video) } }
    }

    /**
     * "Snafu why as soon as we become so close…" names an upload YouTube lacks, so both engines fall back to the
     * artist's hit. A row whose artist and title spell out the whole query outranks a catalog guess that does not.
     * When the guess covers the query too ("Nightcore How Do You Do"), only a named row regular YouTube also put
     * first outranks it; a lone SoundCloud split ("Dark Night - Kara" as artist "Dark Night") does not.
     */
    private fun yieldsToNamedRow(intent: Entry, entries: List<Entry>, query: String, queryTokens: List<String>): Boolean {
        if (queryTokens.isEmpty()) return false
        val guessCovers = covers(intent, queryTokens)
        return entries.any { entry ->
            if (guessCovers && (entry.track.youtubeInfo?.videoRank ?: Int.MAX_VALUE) >= INTENT_HEAD_ROWS) return@any false
            val lead = entry.artistKeys.firstOrNull()
            val typed = query.split(' ')
            val titleWords = (entry.alias?.let(::titleKey) ?: entry.titleKey).split(' ').filter(String::isNotEmpty)
            entry !== intent && lead != null && titleWords.isNotEmpty() && containsPhrase(typed, lead.split(' ')) &&
                containsPhrase(typed, titleWords) && covers(entry, queryTokens)
        }
    }

    /** "Dark Circus Woods" does not answer "machigerita dark woods circus" while other rows are called "Dark Woods Circus". */
    private fun shufflesTypedWords(intent: Entry, entries: List<Entry>, query: String): Boolean {
        val typed = query.split(' ')
        val title = intent.titleKey.split(' ').filter(String::isNotEmpty)
        if (title.size < 2 || !typed.containsAll(title) || containsPhrase(typed, title)) return false
        return entries.any { entry ->
            val words = entry.titleKey.split(' ')
            words != title && words.sorted() == title.sorted() && containsPhrase(typed, words)
        }
    }

    private fun covers(entry: Entry, queryTokens: List<String>): Boolean {
        val words = "${normalize(entry.track.title)} ${normalize(entry.alias.orEmpty())} ${entry.artistKeys.joinToString(" ")}".split(' ').filter(String::isNotEmpty).toSet()
        return queryTokens.all { token -> token in words || words.any { it.startsWith(token) || searchWordsMatch(token, it) } }
    }

    private fun agrees(song: Entry, video: Entry): Boolean {
        val songWords = song.titleKey.split(' ').filter(String::isNotEmpty)
        if (!containsPhrase(video.titleKey.split(' '), songWords)) return false
        val lead = song.artistKeys.firstOrNull()
        val sameArtist = lead != null && video.artistKeys.any { it == lead || leadsNest(it, lead) }
        val sameLength = song.track.durationMs > 0L && video.track.durationMs > 0L &&
            abs(song.track.durationMs - video.track.durationMs) <= INTENT_DURATION_TOLERANCE_MS
        return sameArtist || sameLength
    }

    private fun score(merged: Merged, query: String, queryTokens: List<String>, intended: Boolean): Double {
        val track = merged.lead.track
        val title = normalize(track.title)
        val artist = normalize(merged.artist)
        val primary = merged.lead.artistKeys.firstOrNull().orEmpty()
        val alias = merged.members.firstNotNullOfOrNull { it.alias }
        val aliasKey = alias?.let(::titleKey).orEmpty()
        val words = "$title $artist $aliasKey".split(' ').filter(String::isNotEmpty).toSet()
        // Kana has no word breaks: "ゆめうつつ" reads "yumeutsutsu" and answers "yume utsutsu".
        val unspaced = if (searchReading(track.title) == track.title) "" else title.replace(" ", "")
        var score = 0.0
        val hits = queryTokens.filter { token ->
            token in words || words.any { it.startsWith(token) || searchWordsMatch(token, it) } ||
                (token.length >= UNSPACED_MIN_LENGTH && token in unspaced)
        }
        val matched = hits.size
        val versionTokens = queryTokens.count { it in VERSION_WORDS }
        val coreTokens = queryTokens.size - versionTokens
        if (versionTokens == 0 || coreTokens == 0) {
            if (queryTokens.isNotEmpty()) score += MATCH_WEIGHT * matched / queryTokens.size
        } else {
            val coreHits = hits.count { it !in VERSION_WORDS }
            score += CORE_MATCH_WEIGHT * coreHits / coreTokens + VERSION_MATCH_WEIGHT * (matched - coreHits) / versionTokens
            if (coreHits == 0) score -= NO_CORE_MATCH_PENALTY
        }
        if (queryTokens.isNotEmpty() && matched == queryTokens.size) {
            merged.youTubePosition?.let { position -> score += YOUTUBE_HEAD_BONUS.getOrElse(position) { 0.0 } }
        }
        if (intended && queryTokens.isNotEmpty()) {
            score += CATALOG_INTENT_BONUS + YOUTUBE_HEAD_BONUS.first()
            // "チルノのパーフェクトさんすう教室 - Cirno's Perfect Math Class" was typed by its other half.
            if (merged.members.any { entry -> entry.track.youtubeInfo?.otherTitle?.let { searchPhrasesMatch(queryTokens, titleKey(it).split(' ')) } == true }) score += TITLE_EXACT_BONUS + TITLE_CONTAINS_BONUS
            if (matched < queryTokens.size) score += MATCH_WEIGHT * (queryTokens.size - matched) / queryTokens.size
        }
        score += popularityBonus(merged.viewCount)
        if (primary == query || artist == query) score += ARTIST_EXACT_BONUS
        val titleKeyWords = merged.lead.titleKey.split(' ')
        if (merged.lead.titleKey == query || searchPhrasesMatch(queryTokens, titleKeyWords) ||
            isVersionOf(queryTokens, titleKeyWords) || (aliasKey.isNotEmpty() && aliasKey == query) ||
            (unspaced.isNotEmpty() && merged.lead.unspacedTitle == query.replace(" ", ""))
        ) {
            score += TITLE_EXACT_BONUS
        }
        if ("$primary $title" == query || "$title $primary" == query || (aliasKey.isNotEmpty() && "$primary $aliasKey" == query)) score += FULL_EXACT_BONUS
        if (query.isNotEmpty() && (title.contains(query) || containsPhrase(title.split(' '), queryTokens))) {
            score += TITLE_CONTAINS_BONUS
        }
        NOISE.forEach { (pattern, penalty) ->
            if (pattern.containsMatchIn(title) && !pattern.containsMatchIn(query)) score -= penalty
        }
        val duration = merged.durationMs
        if (duration > LONG_TRACK_MS && !LONG_FORM_QUERY.containsMatchIn(query)) score -= LONG_TRACK_PENALTY
        if (duration in 1 until PREVIEW_MS) score -= PREVIEW_PENALTY
        score -= merged.position * POSITION_WEIGHT
        score += (merged.sourceCount - 1) * CORROBORATION_BONUS
        track.soulseekItem?.let { item ->
            if (item.fileName.endsWith(".flac", ignoreCase = true)) score += LOSSLESS_BONUS
            if (item.freeUploadSlot) score += FREE_SLOT_BONUS
        }
        return score
    }

    // "KOMM, SUSSER TOD - M-10 Director's Edit Version" is still the song typed as "komm susser tod".
    private fun isVersionOf(typed: List<String>, titleWords: List<String>): Boolean {
        val tail = titleWords.size - typed.size
        return typed.isNotEmpty() && tail in 1..VERSION_TAIL_MAX_WORDS && titleWords.last() in EDITION_WORDS &&
            searchPhrasesMatch(typed, titleWords.take(typed.size))
    }

    private fun containsPhrase(words: List<String>, phrase: List<String>): Boolean =
        phrase.isNotEmpty() && words.windowed(phrase.size).any { searchPhrasesMatch(phrase, it) }

    /** Log-scaled so popularity breaks ties between equal text matches but cannot carry an unrelated hit. */
    private fun popularityBonus(views: Long): Double {
        if (views <= 0L) return 0.0
        return (POPULARITY_WEIGHT * (log10(views.toDouble()) - POPULARITY_PIVOT_LOG))
            .coerceIn(-POPULARITY_FLOOR, POPULARITY_CAP)
    }

    internal fun normalize(text: String): String =
        NON_WORD.replace(searchFold(searchReading(text).lowercase()), " ").trim().replace(MULTISPACE, " ")

    private fun titleKey(title: String): String {
        val stripped = title.lowercase()
            .let { FEATURE_BRACKET.replace(it, " ") }
            .let { NOISE_BRACKET.replace(it, " ") }
            .let { SOURCE_BRACKET.replace(it, " ") }
            .let { FEATURE_TAIL.replace(it, " ") }
        // "캐치 캐치 (Catch Catch)" and "Catch Catch" are one song; the Hangul twin of a title does not count.
        return normalize(HangulAlias.latinName(stripped) ?: stripped)
    }


    internal class Entry(val track: RemoteTrack, val position: Int, val alias: String? = null) {
        val titleKey = titleKey(track.title)
        val unspacedTitle = titleKey.replace(" ", "")
        val artistKeys = ArtistCredit.split(track.artist.orEmpty()).map(::normalize).filter(String::isNotEmpty)
        val songKey = "$titleKey|${artistKeys.firstOrNull().orEmpty()}"
    }

    internal class Merged(val lead: Entry, val members: List<Entry> = listOf(lead)) {
        val artist: String = run {
            val leadCredit = lead.track.artist.orEmpty()
            val richest = members.map { it.track.artist.orEmpty() }.maxBy { ArtistCredit.split(it).size }
            if (ArtistCredit.split(richest).size > ArtistCredit.split(leadCredit).size) richest else leadCredit
        }
        val durationMs = lead.track.durationMs.takeIf { it > 0L }
            ?: members.firstNotNullOfOrNull { it.track.durationMs.takeIf { duration -> duration > 0L } } ?: 0L
        val position = members.minOf { it.position }
        val sourceCount = members.mapTo(HashSet()) { it.track.backend }.size
        val viewCount = members.maxOf { it.track.viewCount }
        val youTubePosition = members.filter { it.track.backend in YOUTUBE_SOURCES }.minOfOrNull { it.position }
        private val album = lead.track.album ?: members.firstNotNullOfOrNull { it.track.album }
        private val thumbnail = lead.track.thumbnailUrl ?: members.firstNotNullOfOrNull { it.track.thumbnailUrl }

        fun toTrack(): RemoteTrack {
            val track = lead.track
            if (
                artist == track.artist.orEmpty() && durationMs == track.durationMs &&
                album == track.album && thumbnail == track.thumbnailUrl
            ) {
                return track
            }
            return track.copy(
                artist = artist.ifBlank { null },
                durationMs = durationMs,
                album = album,
                thumbnailUrl = thumbnail,
            )
        }
    }

    private class Scored(val merged: Merged, val score: Double)

    private val STREAMING_SOURCES = listOf(StreamSource.SOUNDCLOUD, StreamSource.NEWPIPE, StreamSource.YT_DLP)
    private val YOUTUBE_SOURCES = setOf(StreamSource.NEWPIPE, StreamSource.YT_DLP)
    private val YOUTUBE_HEAD_BONUS = listOf(12.0, 6.0, 3.0)
    private val VERSION_WORDS = setOf(
        "game", "version", "ver", "edit", "remix", "mix", "live", "acoustic", "instrumental", "inst", "extended",
        "tv", "size", "ost", "cover", "remaster", "remastered", "radio", "sped", "slowed", "nightcore",
        "lyrics", "lyric", "official", "audio", "video", "mv",
    )
    private val EDITION_WORDS = setOf("version", "ver", "edit", "remaster", "remastered", "extended", "radio")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val MULTISPACE = Regex("\\s+")
    private val FEATURE_BRACKET = Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]""")
    private val FEATURE_TAIL = Regex("""\s(?:feat\.?|ft\.?|featuring)\s.*$""")
    private val NOISE_BRACKET = Regex(
        """[(\[][^)\]]*(?:official|video|audio|lyric|visuali[sz]er|\bhd\b|\b4k\b|\bm/?v\b|explicit|clean)[^)\]]*[)\]]""",
    )
    private val SOURCE_BRACKET = Regex("""[(\[]\s*(?:from|taken from|as heard in)\s[^)\]]*[)\]]""")
    private val LONG_FORM_QUERY = Regex("""\b(?:mix|set|live|concert|album|hour)\b""")
    private val NOISE = listOf(
        Regex("""\b(?:full set|dj set|live set|livestream|live stream|full album|full concert|full show)\b""") to 30.0,
        Regex("""\b(?:reaction|reacts|review|tutorial|lesson|karaoke)\b""") to 30.0,
        Regex("""\b(?:\d+ hours?|hour loop|loop)\b""") to 25.0,
        Regex("""\b(?:8d|slowed|sped up|nightcore|reverb|bass boosted)\b""") to 18.0,
        Regex("""\bmix\b""") to 15.0,
        Regex("""\bcover\b""") to 12.0,
        Regex("""\blive\b""") to 8.0,
        Regex("""\b(?:remix|edit|bootleg|flip|vip)\b""") to 6.0,
    )

    private const val UNSPACED_MIN_LENGTH = 3
    private const val MATCH_WEIGHT = 60.0
    private const val CORE_MATCH_WEIGHT = 50.0
    private const val VERSION_MATCH_WEIGHT = 10.0
    private const val NO_CORE_MATCH_PENALTY = 30.0
    private const val ARTIST_EXACT_BONUS = 20.0
    private const val TITLE_EXACT_BONUS = 25.0
    private const val FULL_EXACT_BONUS = 25.0
    private const val TITLE_CONTAINS_BONUS = 8.0
    private const val CATALOG_ANSWER_BONUS = 60.0
    private const val CATALOG_INTENT_BONUS = 30.0
    private const val INTENT_HEAD_ROWS = 3
    private const val INTENT_DURATION_TOLERANCE_MS = 3_000L
    private const val VERSION_TAIL_MAX_WORDS = 6
    private const val POSITION_WEIGHT = 1.5
    private const val CORROBORATION_BONUS = 4.0
    private const val LOSSLESS_BONUS = 3.0
    private const val FREE_SLOT_BONUS = 2.0
    private const val REPEAT_PENALTY = 12.0
    private const val LONG_TRACK_MS = 15 * 60_000L
    private const val LONG_TRACK_PENALTY = 30.0
    private const val PREVIEW_MS = 45_000L
    private const val PREVIEW_PENALTY = 15.0
    private const val DURATION_TOLERANCE_MS = 6_000L
    private const val POPULARITY_WEIGHT = 3.0
    private const val POPULARITY_PIVOT_LOG = 4.0
    private const val POPULARITY_FLOOR = 6.0
    private const val POPULARITY_CAP = 15.0
}
