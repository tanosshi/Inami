package com.tanos.inami.common

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.HangulAlias
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.searchFold
import com.tanos.inami.model.searchReading
import com.tanos.inami.model.searchWordsMatch
import kotlin.math.abs

/** The rows a search shows up front and the ones it folds away behind "more results". */
data class FocusedResults(
    val shown: List<TrackGroup>,
    val tail: List<TrackGroup> = emptyList(),
)

/**
 * When the query names one song ("toromi hearts 2", "stan dido"), only that song and its few real namesakes
 * lead; covers, slowed edits, reuploads and unrelated hits drop into the tail. A query the lead does not
 * explain, or a list shaped like an artist's catalog, is left whole.
 */
fun focusResults(query: String, groups: List<TrackGroup>): FocusedResults {
    val whole = FocusedResults(groups)
    if (groups.size <= MIN_SHOWN) return whole
    val queryWords = words(query)
    if (queryWords.isEmpty()) return whole
    val lead = groups.first().lead
    val leadCore = coreWords(lead.title)
    if (leadCore.isEmpty()) return whole
    // Kana has no word breaks: "ゆめうつつ" reads "yumeutsutsu", typed as "yume utsutsu".
    val unspaced = leadCore.joinToString("").takeIf { searchReading(lead.title) != lead.title && it in queryWords.joinToString("") }.orEmpty()
    if (unspaced.isEmpty() && !leadCore.all { word -> queryWords.any { matches(it, word) } }) return whole
    val titleWords = words(lead.title)
    val creditWords = words(lead.artist.orEmpty())
    val unexplained = queryWords.filterNot { typed -> typed in unspaced || titleWords.any { matches(typed, it) } || creditWords.any { matches(typed, it) } }
    // One context word ("ddlc", "ost") may ride along when the rest of the query is the title itself.
    if (unexplained.size > MAX_CONTEXT_WORDS || (unexplained.isNotEmpty() && queryWords.size - unexplained.size < MIN_TITLE_WORDS)) {
        return whole
    }
    if (readsAsCatalog(groups, leadCore)) return whole

    val namedCredit = queryWords.any { typed -> typed !in unspaced && leadCore.none { matches(typed, it) } && creditWords.any { matches(typed, it) } }
    val kept = mutableListOf(0)
    fun copiesKept(index: Int) = kept.any { isSameRecording(groups[it].lead, groups[index].lead) }
    for (index in 1 until groups.size) {
        if (kept.size >= MAX_SHOWN) break
        if (!namedCredit && !copiesKept(index) && isNamesake(groups[index].lead, lead, leadCore)) kept += index
    }
    if (kept.size < MIN_SHOWN) runnerUp(groups, leadCore) { it !in kept && !copiesKept(it) }?.let(kept::add)
    kept.sort()

    val shown = kept.map { groups[it] }.toMutableList()
    val tail = ArrayList<TrackGroup>()
    groups.forEachIndexed { index, group ->
        if (index in kept) return@forEachIndexed
        val home = shown.indexOfFirst { isSameRecording(it.lead, group.lead) }
        if (home >= 0) {
            shown[home] = shown[home].copy(versions = shown[home].versions + group.lead + group.versions)
        } else {
            tail += group
        }
    }
    if (tail.size < MIN_TAIL) return FocusedResults(shown + tail)
    return FocusedResults(shown, tail)
}

/**
 * The second row when nothing else earns a place: the most heard clean upload of the same title, then a
 * catalogued version of it, then any row of it, then simply the next result.
 */
private inline fun runnerUp(groups: List<TrackGroup>, leadCore: List<String>, free: (Int) -> Boolean): Int? {
    val open = (1 until groups.size).filter(free)
    val window = open.take(RUNNER_UP_WINDOW)
    val lead = groups.first().lead
    val sameTitle = window.filter { coreWords(groups[it].lead.title) == leadCore && isFullLengthUpload(groups[it].lead) }
    val clean = sameTitle.filter {
        val title = groups[it].lead.title
        TrackMatching.variantsOf(title).isEmpty() && !TrackMatching.isOtherVersion(lead.title, title)
    }
    return clean.maxByOrNull { groups[it].lead.viewCount }
        ?: sameTitle.firstOrNull { groups[it].lead.namedByCatalog }
        ?: sameTitle.firstOrNull()
        ?: open.firstOrNull { isFullLengthUpload(groups[it].lead) }
        ?: open.firstOrNull()
}

/** Same title, no version tag, a full-length upload, and some sign it is an original rather than a copy. */
private fun isNamesake(track: RemoteTrack, lead: RemoteTrack, leadCore: List<String>): Boolean {
    if (coreWords(track.title) != leadCore || words(track.title) != coreWords(track.title)) return false
    if (TrackMatching.variantsOf(track.title).isNotEmpty() || TrackMatching.isOtherVersion(lead.title, track.title)) return false
    if (!isFullLengthUpload(track)) return false
    // Catalog naming alone is weak (covers get catalogued too); against a lead with a play count, a namesake must
    // be heard at least as much to count as its own original ("I Will Survive": Demi Lovato, then Gloria Gaynor).
    if (lead.viewCount > 0L) return track.viewCount >= lead.viewCount
    return track.namedByCatalog || track.youtubeInfo?.resultType == "song" || track.viewCount >= WELL_KNOWN_VIEWS
}

/** Neither a store preview clip nor a long-form mix or stream. */
fun isFullLengthUpload(track: RemoteTrack): Boolean = track.durationMs !in 1 until PREVIEW_MS && track.durationMs <= LONG_FORM_MS

/** Uploads of one recording under another channel: same title and length within a couple of seconds. */
fun isSameRecording(kept: RemoteTrack, other: RemoteTrack): Boolean {
    if (kept.durationMs <= 0L || other.durationMs <= 0L || abs(kept.durationMs - other.durationMs) > SAME_RECORDING_MS) return false
    if (TrackMatching.variantsOf(other.title) != TrackMatching.variantsOf(kept.title)) return false
    return coreWords(other.title) == coreWords(kept.title)
}

/**
 * Three of the first four rows by one act under different titles: the query is that act, not a song. Titles that
 * still carry the lead's title ("Freedom Dive in 4 different games") are that song again, not the act's catalog.
 */
private fun readsAsCatalog(groups: List<TrackGroup>, leadCore: List<String>): Boolean {
    val head = groups.take(CATALOG_HEAD).map { it.lead }
        .filterIndexed { index, track -> index == 0 || !words(track.title).containsAll(leadCore) }
    return head.groupBy { primaryAct(it) }.any { (act, tracks) ->
        act.isNotEmpty() && tracks.distinctBy { coreWords(it.title) }.size >= CATALOG_SAME_ACT
    }
}

private fun primaryAct(track: RemoteTrack): String =
    words(ArtistCredit.primary(track.artist.orEmpty())).joinToString(" ")

private fun coreWords(title: String): List<String> {
    val normalized = TrackMatching.normalize(title)
    val cut = CORE_END.find(normalized)?.range?.first ?: normalized.length
    val core = normalized.substring(0, cut)
    // "러시안 룰렛 Russian Roulette" is the song "Russian Roulette"; its Hangul twin is no extra title word.
    return words(HangulAlias.latinName(core) ?: core)
}

private fun words(text: String): List<String> =
    unstroked(searchFold(TrackMatching.normalize(searchReading(text)))).split(NON_WORD).filter(String::isNotEmpty)

// Letters with a stroke have no decomposed form, so "biały" never folds to "bialy" on its own.
private fun unstroked(text: String): String =
    if (text.none { it in STROKED }) text else text.map { STROKED[it] ?: it }.joinToString("")

private fun matches(typed: String, word: String): Boolean =
    searchWordsMatch(typed, word) ||
        (minOf(typed.length, word.length) >= PREFIX_MIN_LENGTH && (word.startsWith(typed) || typed.startsWith(word)))

private val CORE_END = Regex("\\s[-|•~]\\s|[(\\[{【（「『]|\\b(feat|ft|featuring)\\b\\.?")
private val STROKED = mapOf('ł' to 'l', 'đ' to 'd', 'ø' to 'o', 'ħ' to 'h')
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
// A lead from YouTube Music has no play count to compare with; this many plays speak for themselves.
private const val WELL_KNOWN_VIEWS = 1_000_000L
private const val MIN_SHOWN = 2
private const val MAX_SHOWN = 4
private const val MIN_TAIL = 2
private const val MAX_CONTEXT_WORDS = 1
private const val MIN_TITLE_WORDS = 2
private const val PREFIX_MIN_LENGTH = 4
private const val CATALOG_HEAD = 4
private const val CATALOG_SAME_ACT = 3
private const val RUNNER_UP_WINDOW = 8
private const val PREVIEW_MS = 45_000L
private const val LONG_FORM_MS = 15 * 60_000L
private const val SAME_RECORDING_MS = 2_000L
