package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyImportTrack
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Picks the closest YouTube Music search result for a Spotify song: exact titles win, artist agreement
 * confirms them, and a near-identical duration breaks ties. A wrong cover cannot outrank the real song
 * on title alone when its artist or duration disagrees.
 */
internal fun spotifyMatchScore(
    candidate: RemoteTrack,
    track: SpotifyImportTrack,
    standsOut: Boolean = false,
    upload: Boolean = false,
): Int {
    if (!upload) return scoreAsNamed(candidate, track, standsOut, upload = false)
    // Upload names are split from free text and sometimes come out reversed ("hkmori - am i overreacting").
    val reversed = candidate.artist?.takeIf { it.isNotBlank() }?.let { candidate.copy(title = it, artist = candidate.title) }
    return maxOf(
        scoreAsNamed(candidate, track, standsOut, upload = true),
        reversed?.let { scoreAsNamed(it, track, standsOut, upload = true) } ?: 0,
    )
}

private fun scoreAsNamed(candidate: RemoteTrack, track: SpotifyImportTrack, standsOut: Boolean, upload: Boolean): Int {
    if (isUnrequestedVersion(candidate.title, track.title)) return 0
    val wanted = titleVariants(track.title)
    val creditedInTitle = withoutLeadingArtist(candidate.title, track.artist)
    val offered = titleVariants(candidate.title) + creditedInTitle?.let(::titleVariants).orEmpty()
    if (wanted.isEmpty() || offered.isEmpty()) return 0
    val durationScore = durationScore(candidate.durationMs, track.durationMs)
    // Uploads include breakdowns, edits and loops under the song's exact name; only the song's length tells.
    if (upload && durationScore == 0) return 0
    val artistScore = when {
        artistAgrees(candidate.artist, track.artist) || creditedInTitle != null -> ARTIST_MATCH
        // "ミドリ" and "Midori" cannot be compared letter by letter; only a result that stands out at about
        // the same length may claim to be the same act.
        standsOut && durationScore > 0 && writtenInDifferentScripts(track.artist, candidate.artist.orEmpty()) ->
            ARTIST_CROSS_SCRIPT
        else -> 0
    }
    val titleScore = when {
        wanted.any { it in offered } -> TITLE_EXACT
        wanted.any { w -> offered.any { o -> containsMostOf(o, w) } } -> TITLE_CONTAINS
        sharesLatinPart(track.title, candidate.title) -> TITLE_CONTAINS
        sameWordsLoosely(track.title, candidate.title) -> TITLE_CONTAINS
        // "Amanojaku" and "天ノ弱" are one song written in two scripts; only the same artist at the same
        // length is allowed to vouch for that.
        artistScore > 0 && durationScore == DURATION_CLOSE && writtenInDifferentScripts(track.title, candidate.title) ->
            TITLE_CROSS_SCRIPT
        else -> return 0
    }
    // Same title alone is not enough: karaoke, covers and live versions share titles.
    if (artistScore == 0 && durationScore == 0) return 0
    return titleScore + artistScore + durationScore
}

/** Artist and title as YouTube Music indexes them: lead artist only, no featuring credits or edition text. */
internal fun spotifySearchQuery(track: SpotifyImportTrack): String {
    val leadArtist = track.artist.split(',').firstOrNull()?.trim().orEmpty()
    val title = stripEditionText(track.title).trim().ifBlank { track.title }
    return listOf(leadArtist, title).filter(String::isNotBlank).joinToString(" ")
}

internal fun normalizeForMatch(value: String): String {
    val decomposed = Normalizer.normalize(stripEditionText(value), Normalizer.Form.NFKD)
    return foldKana(COMBINING_MARK.replace(decomposed, ""))
        .replace(NON_WORD, " ")
        .lowercase(Locale.ROOT)
        .trim()
        .replace(WHITESPACE, " ")
}

/** "モニタリング - Monitoring (feat. Hatsune Miku)" also answers to "モニタリング" and "Monitoring". */
private fun titleVariants(title: String): Set<String> {
    val cleaned = stripEditionText(title)
    val parts = cleaned.split(TITLE_SEPARATOR)
    return buildSet {
        add(normalizeForMatch(cleaned))
        if (parts.size == 2) parts.forEach { add(normalizeForMatch(it)) }
    }.filterTo(LinkedHashSet()) { it.isNotBlank() }
}

private fun stripEditionText(value: String): String =
    FEATURING.replace(TRAILING_QUALIFIER.replace(BRACKETED.replace(value, " "), " "), " ")

private fun isUnrequestedVersion(candidateTitle: String, wantedTitle: String): Boolean {
    val offeredTags = VERSION_TAG.findAll(candidateTitle.lowercase(Locale.ROOT)).map { it.value.filterNot(Char::isWhitespace) }.toSet()
    if (offeredTags.isEmpty()) return false
    val wantedTags = VERSION_TAG.findAll(wantedTitle.lowercase(Locale.ROOT)).map { it.value.filterNot(Char::isWhitespace) }.toSet()
    return (offeredTags - wantedTags).isNotEmpty()
}

/** Native scripts compared without stray Latin: "桃月学園1年C組" is still written in Japanese. */
private fun writtenInDifferentScripts(first: String, second: String): Boolean {
    val a = scriptsOf(stripEditionText(first))
    val b = scriptsOf(stripEditionText(second))
    if (a.isEmpty() || b.isEmpty()) return false
    val nativeA = a - Character.UnicodeScript.LATIN
    val nativeB = b - Character.UnicodeScript.LATIN
    if (nativeA.isEmpty() && nativeB.isEmpty()) return false
    return nativeA.intersect(nativeB).isEmpty()
}

/** "FUCKING HEAD OFF WITH A M80" and "F*CKING HEAD OFF WITH AN M80": censored letters and articles aside, same words. */
private fun sameWordsLoosely(wanted: String, offered: String): Boolean {
    val a = looseWords(wanted)
    val b = looseWords(offered)
    if (a.size < LOOSE_MIN_WORDS || a.size != b.size) return false
    return a.zip(b).all { (x, y) ->
        x.length == y.length && x.indices.all { i -> x[i] == y[i] || x[i] == '*' || y[i] == '*' }
    }
}

private fun looseWords(title: String): List<String> =
    Normalizer.normalize(stripEditionText(title), Normalizer.Form.NFKD)
        .let { COMBINING_MARK.replace(it, "") }
        .lowercase(Locale.ROOT)
        .split(LOOSE_SEPARATOR)
        .filter { it.isNotEmpty() && it !in ARTICLES }

/** "Perfume-GAME" uploaded by a fan: the act glued to the front of the title, returned without it. */
private fun withoutLeadingArtist(candidateTitle: String, wantedArtist: String): String? {
    val lead = normalizeForMatch(wantedArtist.split(',').first())
    if (lead.length < LEAD_ARTIST_MIN_CHARS) return null
    val title = normalizeForMatch(candidateTitle)
    if (!title.startsWith("$lead ")) return null
    return title.removePrefix(lead).trim().takeIf { it.isNotEmpty() }
}

/** "悲しみがとまらない I CAN'T STOP THE LONELINESS" and its romanized copy share the English half. */
private fun sharesLatinPart(wanted: String, offered: String): Boolean {
    if ((scriptsOf(wanted) - Character.UnicodeScript.LATIN).isEmpty()) return false
    val latin = normalizeForMatch(NON_LATIN_LETTERS.replace(wanted, " "))
    if (latin.length < LATIN_PART_MIN_CHARS || latin.count { it == ' ' } < 1) return false
    return normalizeForMatch(offered).contains(latin)
}

private fun scriptsOf(value: String): Set<Character.UnicodeScript> =
    value.codePoints().toArray().asSequence()
        .filter(Character::isLetter)
        .map { cp ->
            when (val script = Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HAN ->
                    Character.UnicodeScript.HAN
                else -> script
            }
        }
        .toSet()

private fun foldKana(value: String): String {
    if (value.none { it in KATAKANA_START..KATAKANA_END }) return value
    return buildString(value.length) {
        value.forEach { char -> append(if (char in KATAKANA_START..KATAKANA_END) char - KANA_OFFSET else char) }
    }
}

private fun containsMostOf(candidate: String, wanted: String): Boolean {
    if (!candidate.contains(wanted) && !wanted.contains(candidate)) return false
    val shorter = minOf(candidate.length, wanted.length)
    val longer = maxOf(candidate.length, wanted.length)
    return longer > 0 && shorter * 100 / longer >= 70
}

private fun artistAgrees(candidate: String?, wanted: String): Boolean {
    val allWantedTokens = normalizeForMatch(wanted).split(' ')
    // Short stage names (U2, AC/DC) keep their tokens instead of becoming unmatchable.
    val wantedTokens = allWantedTokens
        .filter { it.length >= 3 && it != "the" }
        .ifEmpty { allWantedTokens }
    val candidateTokens = normalizeForMatch(candidate.orEmpty()).split(' ').toSet()
    return wantedTokens.any { wantedToken ->
        candidateTokens.any { candidateToken ->
            candidateToken == wantedToken || isNearSpelling(candidateToken, wantedToken)
        }
    }
}

/** "Beatle"/"Beatles" yes, "Radio"/"Radiohead" no. */
private fun isNearSpelling(candidate: String, wanted: String): Boolean {
    if (candidate.length < 4 || wanted.length < 4) return false
    if (abs(candidate.length - wanted.length) > 2) return false
    return candidate.startsWith(wanted) || wanted.startsWith(candidate)
}

private fun durationScore(candidateMs: Long, wantedMs: Long): Int {
    if (candidateMs <= 0L || wantedMs <= 0L) return 0
    return when {
        abs(candidateMs - wantedMs) <= 2_000L -> DURATION_CLOSE
        abs(candidateMs - wantedMs) <= 10_000L -> DURATION_NEAR
        else -> 0
    }
}

/** Below this score a search result is more likely a different recording than the requested song. */
internal const val SPOTIFY_MATCH_THRESHOLD = 55
internal const val SPOTIFY_MATCH_CONCURRENCY = 4

/** Rounds of re-searching songs YouTube Music refused, each after its cooldown. */
internal const val SPOTIFY_SEARCH_RETRIES = 2

private const val SPOTIFY_RETRY_MIN_MS = 15_000L
private const val SPOTIFY_RETRY_FALLBACK_MS = 30_000L
private const val SPOTIFY_RETRY_MAX_MS = 6 * 60_000L

/** Songs whose search could not run, and when YouTube Music takes searches again (null when unknown). */
internal class SpotifySearchBacklog(
    val tracks: List<SpotifyImportTrack>,
    val retryAtMillis: Long?,
)

/**
 * Spotify's stand-in for a playlist without a cover: a 2x2 of four song covers, frozen at import. Skipping it
 * lets the cover follow the playlist's own songs instead.
 */
internal fun isSpotifyMosaic(url: String): Boolean = "mosaic.scdn.co" in url

internal fun isSpotifyImage(url: String): Boolean = "scdn.co" in url || "spotifycdn.com" in url

internal fun spotifyRetryDelayMillis(retryAtMillis: Long?, nowMillis: Long): Long =
    retryAtMillis?.let { (it - nowMillis + 1_000L).coerceIn(SPOTIFY_RETRY_MIN_MS, SPOTIFY_RETRY_MAX_MS) }
        ?: SPOTIFY_RETRY_FALLBACK_MS

/** One search the matcher ran for a song, with every result it scored. */
class SpotifyMatchAttempt(
    val query: String,
    val videos: Boolean,
    val scored: List<Pair<RemoteTrack, Int>>,
)

/**
 * Finds the YouTube Music song for a Spotify track. The app and the playlist probe both go through here,
 * so a probe run picks exactly what the app would. Catalog songs come first; plain uploads, cleaned like the
 * search screen shows them, only when the catalog has nothing fitting.
 */
class SpotifyTrackMatcher(
    private val searchSongs: suspend (query: String, limit: Int) -> Result<List<RemoteTrack>>,
    private val searchVideos: suspend (query: String, limit: Int) -> Result<List<RemoteTrack>>,
) {
    /**
     * Success holds the match, or null when nothing fits; failure means a search never ran. The match keeps
     * Spotify's own title and artist, which are the proper names.
     */
    suspend fun match(
        track: SpotifyImportTrack,
        onAttempt: (SpotifyMatchAttempt) -> Unit = {},
    ): Result<RemoteTrack?> {
        val focused = spotifySearchQuery(track)
        if (focused.isBlank()) return Result.success(null)
        // The full credit list sometimes finds what the lead artist alone does not.
        val full = listOf(track.artist, track.title).filter(String::isNotBlank).joinToString(" ")
        val plan = buildList {
            add(focused to false)
            if (full != focused) add(full to false)
            add(focused to true)
        }
        for ((query, videos) in plan) {
            bestCandidate(query, videos, track, onAttempt).fold(
                onSuccess = { match ->
                    if (match != null) {
                        return Result.success(match.copy(title = track.title, artist = track.artist, namedByCatalog = true))
                    }
                },
                onFailure = { return Result.failure(it) },
            )
        }
        return Result.success(null)
    }

    private suspend fun bestCandidate(
        query: String,
        videos: Boolean,
        track: SpotifyImportTrack,
        onAttempt: (SpotifyMatchAttempt) -> Unit,
    ): Result<RemoteTrack?> {
        val found = try {
            if (videos) searchVideos(query, SPOTIFY_VIDEO_CANDIDATES) else searchSongs(query, SPOTIFY_SEARCH_CANDIDATES)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
        return found.map { candidates ->
            // The top result, or the only one at the song's length, may vouch for a name in another script.
            val sameLength = candidates.count { abs(it.durationMs - track.durationMs) <= SAME_LENGTH_MS }
            val scored = candidates.mapIndexed { index, candidate ->
                val alone = sameLength == 1 && abs(candidate.durationMs - track.durationMs) <= SAME_LENGTH_MS
                candidate to spotifyMatchScore(candidate, track, standsOut = index == 0 || alone, upload = videos)
            }
            onAttempt(SpotifyMatchAttempt(query, videos, scored))
            scored.filter { (_, score) -> score >= SPOTIFY_MATCH_THRESHOLD }.maxByOrNull { (_, score) -> score }?.first
        }
    }

    companion object {
        const val PARALLEL_SEARCHES = SPOTIFY_MATCH_CONCURRENCY
        const val ACCEPT_SCORE = SPOTIFY_MATCH_THRESHOLD
    }
}
internal const val SPOTIFY_SEARCH_CANDIDATES = 5
internal const val SPOTIFY_VIDEO_CANDIDATES = 8

/** Matched-song progress is written to the link every this many songs, plus once at the end. */
internal const val SPOTIFY_LINK_SAVE_STEP = 5

/** A Spotify playlist opened again after this long is re-read for songs added since. */
internal const val SPOTIFY_REFRESH_AFTER_SEC = 6 * 60 * 60L

private const val TITLE_EXACT = 60
private const val TITLE_CONTAINS = 40
private const val TITLE_CROSS_SCRIPT = 20
private const val ARTIST_CROSS_SCRIPT = 20
private const val LATIN_PART_MIN_CHARS = 8
private const val LEAD_ARTIST_MIN_CHARS = 3
private const val SAME_LENGTH_MS = 2_000L
private const val LOOSE_MIN_WORDS = 3
private val LOOSE_SEPARATOR = Regex("[^\\p{L}\\p{N}*]+")
private val ARTICLES = setOf("a", "an", "the")
private val NON_LATIN_LETTERS = Regex("[\\p{L}&&[^\\p{IsLatin}]]+")
private const val ARTIST_MATCH = 25
private const val DURATION_CLOSE = 15
private const val DURATION_NEAR = 8

private const val KATAKANA_START = '\u30A1'
private const val KATAKANA_END = '\u30F6'
private const val KANA_OFFSET = 0x60

private val BRACKETED = Regex("[\\(\\[（【].*?[\\)\\]）】]")
private val FEATURING = Regex("\\s+(?:feat\\.|ft\\.|featuring)\\s+.*$", RegexOption.IGNORE_CASE)
private val TITLE_SEPARATOR = Regex("\\s+[-–—]\\s+")

/** Edition text that YouTube results usually drop: "Dreams - 2004 Remaster" matches "Dreams". */
private val TRAILING_QUALIFIER = Regex(
    "\\s+-\\s+(?:(?:\\d{4}\\s+)?(?:remaster(?:ed)?|live|radio|edit|version|mix|demo|acoustic|mono|stereo|deluxe|bonus|from|instrumental|soundtrack|single|album|explicit|clean|remix)\\b).*$",
    RegexOption.IGNORE_CASE,
)

/** Recordings that share a title with the song but are not it, unless the Spotify title asks for one. */
private val VERSION_TAG = Regex(
    "\\b(?:cover|karaoke|instrumental|off\\s*vocal|nightcore|sped\\s*up|slowed|reverb|remix|live|acoustic|piano\\s*ver|8d)\\b|歌ってみた|弾いてみた",
)
private val COMBINING_MARK = Regex("\\p{M}+")
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
private val WHITESPACE = Regex("\\s+")
