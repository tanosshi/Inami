package com.tanos.inami.data.metadata

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.visibleTextOrNull
import java.text.Normalizer

fun creditsShareAct(wanted: String, candidate: String): Boolean {
    val candidateActs = actsOf(candidate)
    return actsOf(wanted).any { act -> candidateActs.any { other -> sameAct(act, other) } }
}

/** Catalogs often credit only the lead: [found] names some of the acts in [own], nobody new, and leaves the rest out. */
fun leavesOutActs(own: String, found: String): Boolean {
    val ownActs = actsOf(own)
    val foundActs = actsOf(found)
    return foundActs.isNotEmpty() && foundActs.size < ownActs.size && ownActs.containsAll(foundActs)
}

fun titlesAgree(wanted: String, candidate: String): Boolean {
    val wantedWords = titleWords(wanted)
    val candidateWords = titleWords(candidate)
    if (wantedWords.isEmpty() || candidateWords.isEmpty()) return false
    val sameWords = candidateWords.containsAll(wantedWords) || wantedWords.containsAll(candidateWords)
    return sameWords && versionWords(wanted) == versionWords(candidate)
}

fun albumsAgree(wanted: String, candidate: String): Boolean {
    val wantedWords = albumWords(wanted)
    val candidateWords = albumWords(candidate)
    if (wantedWords.isEmpty() || candidateWords.isEmpty()) return false
    return candidateWords.containsAll(wantedWords) || wantedWords.containsAll(candidateWords)
}

fun catalogWords(text: String): Set<String> {
    val visible = text.visibleTextOrNull() ?: return emptySet()
    val folded = Normalizer.normalize(visible.lowercase(), Normalizer.Form.NFD).replace(COMBINING_MARKS, "")
    return WORD.findAll(folded).map { it.value }.toSet()
}

private fun actsOf(credit: String): List<Set<String>> =
    ArtistCredit.splitOn(credit, CREDIT_SEPARATOR)
        .map { catalogWords(it) - CREDIT_NOISE }
        .filter { it.isNotEmpty() }

private fun sameAct(a: Set<String>, b: Set<String>): Boolean =
    if (a.size <= b.size) b.containsAll(a) else a.containsAll(b)

private fun titleWords(title: String): Set<String> =
    catalogWords(title.replace(FEATURE_CREDIT, " ")) - TITLE_NOISE - VERSION_WORDS

private fun versionWords(title: String): Set<String> =
    catalogWords(title.replace(FEATURE_CREDIT, " ")).intersect(VERSION_WORDS)

private fun albumWords(album: String): Set<String> = catalogWords(album.replace(RELEASE_LABEL, " ")) - ALBUM_NOISE

private val WORD = Regex("[\\p{L}\\p{N}]+")
private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val CREDIT_SEPARATOR = Regex(
    """\s*(?:,|&|/|;|\+|\bfeat\.?|\bft\.?|\bfeaturing\b|\bwith\b|\band\b|\bx\b|\bvs\.?)\s*""",
    RegexOption.IGNORE_CASE,
)
private val FEATURE_CREDIT = Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val RELEASE_LABEL = Regex(
    """\s*(?:-\s*(?:single|ep)\b|[(\[][^)\]]*(?:deluxe|edition|remaster|expanded|bonus)[^)\]]*[)\]])""",
    RegexOption.IGNORE_CASE,
)
private val CREDIT_NOISE = setOf("the", "official", "topic", "vevo")
private val TITLE_NOISE = setOf(
    "official", "video", "audio", "music", "lyric", "lyrics", "visualizer", "mv", "hd", "hq",
    "remaster", "remastered", "explicit", "clean",
)
private val ALBUM_NOISE = setOf("the", "single", "ep")

private val VERSION_WORDS = setOf(
    "live", "remix", "rmx", "acoustic", "instrumental", "inst", "karaoke", "cover", "demo", "sped", "slowed",
    "reverb", "nightcore", "reprise", "orchestral", "piano", "edit", "mashup", "bootleg",
)
