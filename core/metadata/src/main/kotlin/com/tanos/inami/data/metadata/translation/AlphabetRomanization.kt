package com.tanos.inami.data.metadata.translation

import java.text.Normalizer

private val CYRILLIC = mapOf(
    'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "i",
    'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
    'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "",
    'э' to "e", 'ю' to "yu", 'я' to "ya", 'і' to "i", 'ї' to "yi", 'є' to "ye", 'ґ' to "g", 'ў' to "w", 'ђ' to "dj", 'ј' to "j",
    'љ' to "lj", 'њ' to "nj", 'ћ' to "ć", 'џ' to "dž", 'ѓ' to "gj", 'ќ' to "kj", 'ѕ' to "dz", 'ә' to "a", 'ғ' to "gh", 'қ' to "q",
    'ң' to "ng", 'ө' to "o", 'ұ' to "u", 'ү' to "u", 'һ' to "h",
)

internal fun romanizeCyrillic(text: String): String {
    val out = StringBuilder(text.length + 8)
    var i = 0
    while (i < text.length) {
        // "новый" ends in one y, not two.
        if (text.startsWith("ый", i, ignoreCase = true)) {
            out.appendCased("y", text, i, 2)
            i += 2
        } else {
            val latin = CYRILLIC[text[i].lowercaseChar()]
            if (latin == null) out.append(text[i]) else out.appendCased(latin, text, i, 1)
            i++
        }
    }
    return out.toString()
}

private val GREEK = mapOf(
    'α' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e", 'ζ' to "z", 'η' to "i", 'θ' to "th", 'ι' to "i", 'κ' to "k",
    'λ' to "l", 'μ' to "m", 'ν' to "n", 'ξ' to "x", 'ο' to "o", 'π' to "p", 'ρ' to "r", 'σ' to "s", 'ς' to "s", 'τ' to "t",
    'υ' to "y", 'φ' to "f", 'χ' to "ch", 'ψ' to "ps", 'ω' to "o",
)
private const val GREEK_VOICELESS = "θκξπσςτφχψ"
private val STRESS = Regex("[\u0300\u0301\u0313\u0314\u0342\u0345]")

internal fun romanizeGreek(text: String): String {
    val plain = Normalizer.normalize(Normalizer.normalize(text, Normalizer.Form.NFD).replace(STRESS, ""), Normalizer.Form.NFC)
    val out = StringBuilder(plain.length + 8)
    var i = 0
    while (i < plain.length) {
        val pair = plain.substring(i, minOf(i + 2, plain.length)).lowercase()
        val wordStart = i == 0 || !plain[i - 1].isLetter()
        val double = when (pair) {
            "ου" -> "ou"
            "αυ", "ευ", "ηυ" -> {
                val after = plain.getOrNull(i + 2)?.lowercaseChar()
                GREEK.getValue(pair[0]) + if (after == null || !after.isLetter() || after in GREEK_VOICELESS) "f" else "v"
            }
            "μπ" -> if (wordStart) "b" else "mp"
            "ντ" -> if (wordStart) "d" else "nt"
            "γκ" -> if (wordStart) "g" else "ng"
            "γγ" -> "ng"
            "γχ" -> "nch"
            else -> null
        }
        val latin = double ?: GREEK[pair[0]]
        val taken = if (double != null) 2 else 1
        when {
            latin != null -> out.appendCased(latin, plain, i, taken)
            plain[i] == 'ϊ' || plain[i] == 'ϋ' -> out.append(if (plain[i] == 'ϊ') 'i' else 'y')
            else -> out.append(plain[i])
        }
        i += taken
    }
    return out.toString()
}

/** One capital can become two letters: "Я" opens a word as "Ya", and stands in "МОЯ" as "YA". */
private fun StringBuilder.appendCased(latin: String, source: String, at: Int, length: Int) {
    if (!source[at].isUpperCase()) {
        append(latin)
        return
    }
    val neighbour = source.getOrNull(at + length)?.takeIf(Char::isLetter) ?: source.getOrNull(at - 1)
    append(if (neighbour?.isUpperCase() == true) latin.uppercase() else latin.replaceFirstChar(Char::titlecaseChar))
}
