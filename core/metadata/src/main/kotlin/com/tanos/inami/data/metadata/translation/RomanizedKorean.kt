package com.tanos.inami.data.metadata.translation

/**
 * Romanized Korean lyrics are Latin script, so script detection reads them as undetermined and
 * `sl=auto` translators echo them back. These helpers spot them and rebuild Hangul so providers
 * receive real Korean. Reconstruction is phonetic (RR has no spelling for batchim sound changes),
 * which translators tolerate far better than romanization.
 */

/** Script language, falling back to Korean for romanized Korean lyrics. */
fun detectLyricsSourceLanguage(text: String): String? =
    detectLyricsLanguage(text) ?: "ko".takeIf { isLikelyRomanizedKorean(text) }

fun isLikelyRomanizedKorean(text: String): Boolean {
    val words = ROMAN_WORD.findAll(text.lowercase()).map { it.value }.filter { it.length >= 2 }.toList()
    if (words.size < MIN_WORDS) return false
    val candidates = words.filterNot { it in ENGLISH_WORDS }
    if (candidates.isEmpty()) return false
    val markers = candidates.count { it in KOREAN_WORDS || KOREAN_MARKER.containsMatchIn(it) }
    if (markers < MIN_MARKERS || markers < words.size * MIN_MARKER_SHARE) return false
    val parsable = candidates.count { segment(it) != null }
    if (parsable < candidates.size * MIN_PARSABLE_SHARE) return false
    val europeanHits = words.count { word -> EUROPEAN_STOPWORDS.any { word in it } }
    return europeanHits < markers
}

/** Rewrites every romanized-Korean word of [line] in Hangul; English words and punctuation stay. */
fun romanizedKoreanToHangul(line: String): String = ROMAN_WORD.replace(line) { match ->
    val word = match.value.lowercase()
    if (word.length < 2 || word in ENGLISH_WORDS) return@replace match.value
    segment(word)?.joinToString("") { it.toHangul().toString() } ?: match.value
}

private data class Syllable(val onset: Int, val vowel: Int, val coda: Int) {
    fun toHangul(): Char = (HANGUL_BASE + (onset * VOWEL_COUNT + vowel) * CODA_COUNT + coda).toChar()
}

private data class Parse(val cost: Int, val syllables: List<Syllable>)

/** Cheapest split into RR syllables: fewest syllables, then fewest codas and onset-less syllables. */
private fun segment(word: String): List<Syllable>? {
    val best = arrayOfNulls<Parse>(word.length + 1)
    best[0] = Parse(0, emptyList())
    for (start in word.indices) {
        val base = best[start] ?: continue
        for ((onsetText, onset) in ONSETS_WITH_EMPTY) {
            if (!word.startsWith(onsetText, start)) continue
            val vowelStart = start + onsetText.length
            for ((vowelText, vowel) in VOWELS) {
                if (!word.startsWith(vowelText, vowelStart)) continue
                val codaStart = vowelStart + vowelText.length
                for ((codaText, coda) in CODAS_WITH_EMPTY) {
                    if (!word.startsWith(codaText, codaStart)) continue
                    val end = codaStart + codaText.length
                    val cost = base.cost + SYLLABLE_COST +
                        (if (coda != 0) CODA_COST else 0) +
                        (if (onsetText.isEmpty() && start > 0) EMPTY_ONSET_COST else 0)
                    val current = best[end]
                    if (current == null || cost < current.cost) {
                        best[end] = Parse(cost, base.syllables + Syllable(onset, vowel, coda))
                    }
                }
            }
        }
    }
    return best[word.length]?.syllables
}

private const val HANGUL_BASE = 0xAC00
private const val VOWEL_COUNT = 21
private const val CODA_COUNT = 28
private const val SYLLABLE_COST = 10
private const val CODA_COST = 1
private const val EMPTY_ONSET_COST = 2
private const val MIN_WORDS = 6
private const val MIN_MARKERS = 3
private const val MIN_MARKER_SHARE = 0.15f
private const val MIN_PARSABLE_SHARE = 0.7f

private val ROMAN_WORD = Regex("[A-Za-z]+")
private val KOREAN_MARKER = Regex("eo|eu|ae|ui|yeo|kk|jj|ss[aeiou]|tt[aeiou]|ng[aeiou]")

private fun table(vararg pairs: Pair<String, Int>): List<Pair<String, Int>> = pairs.sortedByDescending { it.first.length }

private val ONSETS_WITH_EMPTY = table(
    "kk" to 1, "tt" to 4, "pp" to 8, "ss" to 10, "jj" to 13, "ch" to 14,
    "g" to 0, "n" to 2, "d" to 3, "r" to 5, "l" to 5, "m" to 6, "b" to 7, "s" to 9,
    "j" to 12, "k" to 15, "t" to 16, "p" to 17, "h" to 18, "" to 11,
)

private val VOWELS = table(
    "a" to 0, "ae" to 1, "ya" to 2, "yae" to 3, "eo" to 4, "e" to 5, "yeo" to 6, "ye" to 7,
    "o" to 8, "wa" to 9, "wae" to 10, "oe" to 11, "yo" to 12, "u" to 13, "wo" to 14,
    "we" to 15, "wi" to 16, "yu" to 17, "eu" to 18, "ui" to 19, "i" to 20,
)

private val CODAS_WITH_EMPTY = table(
    "k" to 1, "g" to 1, "kk" to 2, "n" to 4, "t" to 19, "d" to 7, "l" to 8, "r" to 8,
    "m" to 16, "p" to 17, "b" to 17, "ss" to 20, "ng" to 21, "" to 0,
)

private val KOREAN_WORDS = setOf(
    "nan", "nal", "nae", "naega", "naneun", "nareul", "naui", "nado", "neo", "neol", "neon",
    "neoui", "nega", "neoneun", "neoreul", "neodo", "uri", "urin", "uriga", "geu", "geuge",
    "geurae", "geureon", "geurigo", "hajiman", "sarang", "saranghae", "jigeum",
    "maeil", "modeun", "gachi", "hamkke", "dasi", "ajik", "eonjena", "hana", "maeum", "nunmul",
    "kkum", "bam", "haneul", "baram", "sesang", "wae", "mwo", "mwoya", "eodi", "eonje", "nugu",
    "aniya", "deo", "jom", "jal", "mot", "isseo", "eobseo", "hae", "haeyo", "hago", "boda",
    "naege", "neoege", "jeongmal", "ireon", "jeoreon", "eotteoke", "ijen", "ige", "igeon",
    "geuneun", "geunyeo", "ttae", "sigan", "ojik", "cheoeum", "majimak", "mareul", "malhae",
)

private val ENGLISH_WORDS = setOf(
    "the", "and", "you", "your", "that", "for", "with", "this", "have", "from", "not", "are",
    "was", "but", "what", "all", "when", "can", "his", "her", "love", "know", "just", "like",
    "want", "dont", "im", "me", "my", "we", "us", "so", "oh", "ah", "yeah", "baby", "go", "no",
    "one", "be", "do", "to", "in", "on", "it", "is", "of", "up", "down", "let", "say", "hey",
    "girl", "boy", "night", "time", "heart", "come", "get", "got", "make", "take", "feel",
    "home", "hold", "tell", "need", "only", "now", "never", "ever", "more", "she", "he", "they",
    "them", "out", "cant", "wont", "la", "na", "da", "eh", "ooh", "uh", "yo", "hi",
    "bye", "dance", "danger", "game", "same", "name", "run", "gun", "fun", "sun", "man",
)

private val EUROPEAN_STOPWORDS: List<Set<String>> = listOf(
    setOf("que", "los", "las", "del", "una", "por", "con", "para", "como", "pero", "yo", "mi", "te"),
    setOf("les", "des", "une", "dans", "pour", "qui", "avec", "sur", "pas", "mais", "nous", "vous"),
    setOf("und", "der", "die", "das", "nicht", "ich", "ist", "ein", "eine", "mit", "auf", "den"),
    setOf("che", "non", "per", "sono", "come", "della", "questo", "anche", "tutto", "amore"),
    setOf("eu", "voce", "meu", "minha", "nao", "uma", "mais", "seu", "sua", "tudo", "sem"),
    setOf("watashi", "anata", "kimi", "boku", "kokoro", "mada", "dakara", "shite", "koto", "nai"),
)
