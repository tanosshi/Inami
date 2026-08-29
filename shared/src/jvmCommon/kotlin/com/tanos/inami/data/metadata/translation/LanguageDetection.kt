package com.tanos.inami.data.metadata.translation

/**
 * Minimum confidence for the primary lyric language. Below this, nothing is stored.
 * Secondary languages may use [MIN_SECONDARY_LANGUAGE_CONFIDENCE].
 */
const val MIN_LANGUAGE_CONFIDENCE = 0.60f

/** Minimum share for a second lyric language once a confident primary exists. */
const val MIN_SECONDARY_LANGUAGE_CONFIDENCE = 0.15f

data class DetectedLanguage(
    val code: String,
    val confidence: Float,
)

/**
 * Shared lyric-language detection used by the indexer (and online language filters).
 * Implementations must not translate lyrics — only identify languages from the original text.
 */
interface LyricsLanguageDetector {
    suspend fun detectTopLanguages(lyrics: String): List<DetectedLanguage>
}

/** Default detector: Unicode-script heuristics plus Latin stopword scoring. */
class DefaultLyricsLanguageDetector : LyricsLanguageDetector {
    override suspend fun detectTopLanguages(lyrics: String): List<DetectedLanguage> =
        detectTopLyricsLanguages(lyrics)
}

/**
 * Zero-dependency Unicode-script heuristic for lyric text. Returns an ISO-639-1 code, or null
 * for Latin/undetermined text (an English-targeting user doesn't need those translated, and
 * online translators handle `sl=auto` when they do).
 *
 * Rules: any kana → Japanese; Hangul → Korean; CJK ideographs without kana → Chinese;
 * otherwise the majority non-Latin script wins. Digits/punctuation/whitespace are ignored.
 *
 * For ranked search indexing (including Latin languages), use [detectTopLyricsLanguages].
 */
fun detectLyricsLanguage(text: String): String? {
    if (text.isBlank()) return null
    return primaryNonLatinLanguage(countScripts(text))
}

/**
 * Ranked lyric languages for indexing / `language:` search.
 *
 * Confidence is the letter-share of that language's script (or Latin-classifier evidence share).
 * Returns at most two ISO 639-1 codes, highest confidence first, with no duplicates.
 */
fun detectTopLyricsLanguages(
    text: String,
    minPrimaryConfidence: Float = MIN_LANGUAGE_CONFIDENCE,
    minSecondaryConfidence: Float = MIN_SECONDARY_LANGUAGE_CONFIDENCE,
): List<DetectedLanguage> {
    if (text.isBlank()) return emptyList()
    val counts = countScripts(text)
    val total = counts.totalLetters
    if (total == 0) return emptyList()

    val candidates = linkedMapOf<String, Float>()

    val nonLatin = primaryNonLatinLanguage(counts)
    if (nonLatin != null) {
        candidates[nonLatin] = nonLatinLetterShare(nonLatin, counts) / total.toFloat()
    }

    // Additional non-Latin scripts that still have meaningful presence (mixed-script songs).
    for ((code, count) in listOf(
        "ja" to (if (counts.kana > 0) counts.kana + counts.han else 0),
        "zh" to (if (counts.kana == 0) counts.han else 0),
        "ko" to counts.hangul,
        "ru" to counts.cyrillic,
        "el" to counts.greek,
        "th" to counts.thai,
        "he" to counts.hebrew,
        "ar" to counts.arabic,
        "hi" to counts.devanagari,
    )) {
        if (count <= 0) continue
        val share = count / total.toFloat()
        candidates[code] = maxOf(candidates[code] ?: 0f, share)
    }

    if (counts.latin > 0) {
        for (latin in classifyLatinLanguages(text, counts.latin, total)) {
            candidates[latin.code] = maxOf(candidates[latin.code] ?: 0f, latin.confidence)
        }
    }

    val ranked = candidates.entries
        .map { DetectedLanguage(it.key, it.value) }
        .sortedByDescending { it.confidence }

    val primary = ranked.firstOrNull()?.takeIf { it.confidence >= minPrimaryConfidence }
        ?: return emptyList()
    val secondary = ranked.asSequence()
        .drop(1)
        .firstOrNull { it.code != primary.code && it.confidence >= minSecondaryConfidence }

    return listOfNotNull(primary, secondary)
}

internal data class ScriptCounts(
    var kana: Int = 0,
    var han: Int = 0,
    var hangul: Int = 0,
    var cyrillic: Int = 0,
    var greek: Int = 0,
    var thai: Int = 0,
    var hebrew: Int = 0,
    var arabic: Int = 0,
    var devanagari: Int = 0,
    var latin: Int = 0,
) {
    val totalLetters: Int
        get() = kana + han + hangul + cyrillic + greek + thai + hebrew + arabic + devanagari + latin
}

internal fun countScripts(text: String): ScriptCounts {
    val counts = ScriptCounts()
    for (ch in text) {
        val code = ch.code
        when {
            code in 0x3040..0x309F || code in 0x30A0..0x30FF -> counts.kana++
            code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF -> counts.han++
            code in 0xAC00..0xD7AF || code in 0x1100..0x11FF || code in 0x3130..0x318F -> counts.hangul++
            code in 0x0400..0x04FF -> counts.cyrillic++
            code in 0x0370..0x03FF -> counts.greek++
            code in 0x0E00..0x0E7F -> counts.thai++
            code in 0x0590..0x05FF -> counts.hebrew++
            code in 0x0600..0x06FF || code in 0x0750..0x077F -> counts.arabic++
            code in 0x0900..0x097F -> counts.devanagari++
            ch.isLetter() -> counts.latin++
        }
    }
    return counts
}

/** Same majority rules as the historical single-code detector (Latin → null). */
internal fun primaryNonLatinLanguage(counts: ScriptCounts): String? {
    if (counts.kana > 0 && counts.kana + counts.han >= counts.hangul) return "ja"

    val scripts = listOf(
        "zh" to counts.han,
        "ko" to counts.hangul,
        "ru" to counts.cyrillic,
        "el" to counts.greek,
        "th" to counts.thai,
        "he" to counts.hebrew,
        "ar" to counts.arabic,
        "hi" to counts.devanagari,
    )
    val (language, count) = scripts.maxByOrNull { it.second } ?: return null
    if (count == 0) return null
    return language.takeIf { count >= counts.latin }
}

private fun nonLatinLetterShare(code: String, counts: ScriptCounts): Int = when (code) {
    "ja" -> counts.kana + counts.han
    "zh" -> counts.han
    "ko" -> counts.hangul
    "ru" -> counts.cyrillic
    "el" -> counts.greek
    "th" -> counts.thai
    "he" -> counts.hebrew
    "ar" -> counts.arabic
    "hi" -> counts.devanagari
    else -> 0
}

/**
 * Scores Latin-script lyrics with stopword + diacritic cues.
 * The winning Latin language receives the Latin letter-share as confidence so it composes
 * with non-Latin script shares (mixed songs).
 */
internal fun classifyLatinLanguages(
    text: String,
    latinLetters: Int,
    totalLetters: Int,
): List<DetectedLanguage> {
    if (latinLetters <= 0 || totalLetters <= 0) return emptyList()
    val words = TEXT_WORD_SPLIT.split(text.lowercase()).filter { it.length >= 2 }
    if (words.isEmpty()) return emptyList()

    val scores = mutableMapOf<String, Float>()
    for ((code, stopwords) in LATIN_STOPWORDS) {
        var hits = 0
        for (word in words) {
            if (word in stopwords) hits++
        }
        if (hits > 0) scores[code] = hits.toFloat()
    }

    val lower = text.lowercase()
    if (lower.any { it == 'ñ' }) scores["es"] = (scores["es"] ?: 0f) + 3f
    if (lower.any { it == 'ß' }) scores["de"] = (scores["de"] ?: 0f) + 3f
    if (lower.any { it == 'ç' }) {
        scores["fr"] = (scores["fr"] ?: 0f) + 1.5f
        scores["pt"] = (scores["pt"] ?: 0f) + 1.5f
        scores["tr"] = (scores["tr"] ?: 0f) + 1.5f
    }
    if (lower.any { it == 'ı' || it == 'ğ' || it == 'ş' }) scores["tr"] = (scores["tr"] ?: 0f) + 3f
    if (lower.any { it == 'ã' || it == 'õ' }) scores["pt"] = (scores["pt"] ?: 0f) + 3f
    if (lower.any { it == 'ø' || it == 'æ' }) scores["nl"] = (scores["nl"] ?: 0f) + 1f

    val latinShare = latinLetters / totalLetters.toFloat()
    if (scores.isEmpty()) {
        return listOf(DetectedLanguage("en", latinShare))
    }

    val ranked = scores.entries.sortedByDescending { it.value }
    val winner = ranked.first()
    // Too few stopword hits → fall back to English at the Latin share.
    if (winner.value < MIN_LATIN_STOPWORD_HITS) {
        return listOf(DetectedLanguage("en", latinShare))
    }

    val results = mutableListOf(DetectedLanguage(winner.key, latinShare))
    ranked.getOrNull(1)?.takeIf {
        it.key != winner.key && it.value >= MIN_LATIN_STOPWORD_HITS
    }?.let { second ->
        val secondShare = latinShare * (second.value / (winner.value + second.value))
        results += DetectedLanguage(second.key, secondShare)
    }
    return results
}

private const val MIN_LATIN_STOPWORD_HITS = 3f

private val TEXT_WORD_SPLIT = Regex("[^\\p{L}]+")

private val LATIN_STOPWORDS: Map<String, Set<String>> = mapOf(
    "en" to setOf(
        "the", "and", "you", "that", "for", "with", "this", "have", "from", "your",
        "not", "are", "was", "but", "what", "all", "when", "can", "his", "her",
        "love", "know", "just", "like", "want", "dont", "won't", "it's", "im",
    ),
    "es" to setOf(
        "que", "los", "las", "del", "una", "por", "con", "para", "como", "más",
        "pero", "sus", "este", "esta", "todo", "cuando", "sin", "sobre", "mi", "te",
        "amor", "vida", "corazón", "yo", "tú", "hoy", "siempre",
    ),
    "fr" to setOf(
        "les", "des", "une", "dans", "pour", "qui", "que", "avec", "sur", "pas",
        "plus", "tout", "cette", "mais", "nous", "vous", "elle", "mon", "ton",
        "amour", "quand", "comme", "être", "sont",
    ),
    "de" to setOf(
        "und", "der", "die", "das", "nicht", "ich", "ist", "ein", "eine", "mit",
        "auf", "den", "dem", "von", "zu", "sich", "auch", "wie", "noch", "nur",
        "liebe", "wenn", "mein", "dein",
    ),
    "it" to setOf(
        "che", "non", "una", "per", "con", "sono", "come", "più", "ma", "della",
        "dei", "delle", "questo", "questa", "anche", "tutto", "amore", "mio", "tua",
        "quando", "sei", "mio",
    ),
    "pt" to setOf(
        "que", "não", "uma", "para", "com", "por", "como", "mais", "dos", "das",
        "mas", "seu", "sua", "quando", "tudo", "amor", "você", "meu", "minha",
        "sem", "sobre", "esta",
    ),
    "nl" to setOf(
        "dat", "een", "van", "niet", "met", "voor", "zijn", "deze", "maar", "als",
        "nog", "ook", "naar", "heb", "mijn", "jouw", "liefde", "wanneer",
    ),
    "tr" to setOf(
        "bir", "ve", "bu", "için", "ile", "değil", "var", "ama", "gibi", "çok",
        "ben", "sen", "benim", "senin", "aşk", "kalp", "zaman", "daha",
    ),
)
