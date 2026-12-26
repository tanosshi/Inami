package com.tanos.inami.data.metadata.translation

/**
 * Revised Romanization of Korean as it sounds: final consonants move to a following vowel, and neighbours change each
 * other (독립 is "dongnip", 같이 is "gachi").
 */
internal fun romanizeKorean(text: String): String = HANGUL_WORD.replace(text) { readWord(it.value) }

private val HANGUL_WORD = Regex("[\uAC00-\uD7A3]+")
private const val FIRST_SYLLABLE = 0xAC00

private val ONSETS = arrayOf("g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h")
private val VOWELS = arrayOf(
    "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i",
)

private const val O_N = 2
private const val O_R = 5
private const val O_M = 6
private const val O_S = 9
private const val O_SS = 10
private const val O_NONE = 11
private const val O_CH = 14
private const val O_K = 15
private const val O_T = 16
private const val O_P = 17
private const val O_H = 18
private const val VOWEL_I = 20

private const val C_NG = 21
private const val C_H = 27

/** For each final consonant before a vowel: what stays, and what the next syllable starts with. */
private val LIAISON = arrayOf(
    0 to O_NONE, 0 to 0, 0 to 1, 1 to 9, 0 to 2, 4 to 12, 0 to 2, 0 to 3, 0 to 5, 8 to 0, 8 to 6, 8 to 7, 8 to 9, 8 to 16,
    8 to 17, 0 to 5, 0 to 6, 0 to 7, 17 to 9, 0 to 9, 0 to 10, C_NG to O_NONE, 0 to 12, 0 to 14, 0 to 15, 0 to 16, 0 to 17,
    0 to O_NONE,
)

/** What a final consonant sounds like when nothing follows, by coda index. */
private const val CODA_SOUNDS = "-KKKNNNTLKMLLLPLMPPTTGTTKTPT"

private fun readWord(word: String): String {
    val size = word.length
    val onset = IntArray(size) { (word[it].code - FIRST_SYLLABLE) / 588 }
    val vowel = IntArray(size) { (word[it].code - FIRST_SYLLABLE) % 588 / 28 }
    val coda = IntArray(size) { (word[it].code - FIRST_SYLLABLE) % 28 }
    val out = StringBuilder()
    var start: String? = null
    for (i in 0 until size) {
        out.append(start ?: ONSETS[onset[i]]).append(VOWELS[vowel[i]])
        start = null
        if (i < size - 1) join(coda, onset, i, vowel[i + 1])
        val next = if (i < size - 1) onset[i + 1] else -1
        val sound = CODA_SOUNDS[coda[i]]
        val stop = sound == 'K' || sound == 'T' || sound == 'P'
        val heard = when {
            stop && (next == O_N || next == O_M || next == O_R) -> if (sound == 'K') 'G' else if (sound == 'T') 'N' else 'M'
            sound == 'N' && next == O_R -> 'L'
            else -> sound
        }
        start = when {
            heard == 'L' && (next == O_R || next == O_N) -> "l"
            next == O_R && (stop || sound == 'M' || sound == 'G') -> "n"
            else -> null
        }
        out.append(
            when (heard) {
                '-' -> ""
                'G' -> "ng"
                else -> heard.lowercase()
            },
        )
    }
    return out.toString()
}

private fun join(coda: IntArray, onset: IntArray, i: Int, nextVowel: Int) {
    val last = coda[i]
    if (last == 0) return
    when (onset[i + 1]) {
        O_NONE -> {
            val (stays, moves) = LIAISON[last]
            coda[i] = stays
            onset[i + 1] = when {
                nextVowel == VOWEL_I && last == 7 -> 12
                nextVowel == VOWEL_I && (last == 25 || last == 13) -> O_CH
                else -> moves
            }
        }
        O_H -> {
            val (stays, aspirated) = when (last) {
                1, 2, 24 -> 0 to O_K
                9 -> 8 to O_K
                7, 19, 20, 23, 25 -> 0 to O_T
                22 -> 0 to O_CH
                5 -> 4 to O_CH
                17, 18, 26 -> 0 to O_P
                11 -> 8 to O_P
                else -> return
            }
            coda[i] = stays
            onset[i + 1] = aspirated
        }
        else -> if (last == C_H || last == 6 || last == 15) {
            val aspirated = when (onset[i + 1]) {
                0 -> O_K
                3 -> O_T
                12 -> O_CH
                O_S -> O_SS
                else -> return
            }
            coda[i] = when (last) {
                6 -> 4
                15 -> 8
                else -> 0
            }
            onset[i + 1] = aspirated
        }
    }
}
