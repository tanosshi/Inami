package com.tanos.inami.data.metadata.translation

import java.lang.Character.UnicodeScript

/** Letters in a script none of the known languages use. */
const val UNKNOWN_LANGUAGE = "und"

private const val MIN_FOREIGN_LETTERS = 4

/** The main language of the non-Latin part of [text], or null when there is next to nothing to romanize. */
fun foreignScriptLanguage(text: String): String? {
    val foreign = text.filter { !it.isLetter() || it.isForeignLetter() }
    if (foreign.count(Char::isForeignLetter) < MIN_FOREIGN_LETTERS) return null
    return detectLyricsLanguage(foreign) ?: UNKNOWN_LANGUAGE
}

/** A stretch of foreign writing inside a line, without the Latin words around it. */
data class ForeignRun(val text: String, val language: String)

fun foreignRuns(line: String, songLanguage: String): List<ForeignRun> =
    piecesOf(line).filter { it.foreign }.map { ForeignRun(it.text.trim(), it.languageIn(songLanguage)) }

/**
 * [line] with every foreign run replaced by what [read] makes of it. Latin words stay as they are, since readers of
 * whole lines respell them ("Baby" comes back as "bebī"). A line with an unreadable run is left alone.
 */
fun romanizeLine(line: String, songLanguage: String, read: (ForeignRun) -> String?): String {
    val pieces = piecesOf(line)
    if (pieces.none { it.foreign }) return line
    val out = StringBuilder()
    for (piece in pieces) {
        val text = if (piece.foreign) {
            read(ForeignRun(piece.text.trim(), piece.languageIn(songLanguage)))?.trim()?.takeIf { it.isNotEmpty() } ?: return line
        } else {
            piece.text
        }
        if (out.isNotEmpty() && !out.last().isWhitespace() && (piece.foreign || text.first().isLetterOrDigit())) out.append(' ')
        out.append(text)
        if (piece.foreign && piece.text.last().isWhitespace()) out.append(' ')
    }
    return out.toString().withLatinPunctuation().trim().capitalized()
}

/** Reads the scripts whose spelling says how they sound. Null for all others. */
fun romanizeOnDevice(run: ForeignRun): String? = when (run.language) {
    "ko" -> romanizeKorean(run.text)
    "ru" -> romanizeCyrillic(run.text)
    "el" -> romanizeGreek(run.text)
    "ja" -> romanizeKana(run.text)
    else -> null
}

private class Piece(val text: String, val foreign: Boolean) {
    /** Kanji and hanzi share their characters, so the rest of the song decides between them. */
    fun languageIn(song: String): String {
        val own = detectLyricsLanguage(text) ?: UNKNOWN_LANGUAGE
        return if (own == "zh" && song == "ja") "ja" else own
    }
}

private fun piecesOf(line: String): List<Piece> {
    val pieces = mutableListOf<Piece>()
    var start = 0
    var foreign: Boolean? = null
    line.forEachIndexed { index, char ->
        if (!char.isLetter()) return@forEachIndexed
        val isForeign = char.isForeignLetter() || (foreign == true && char.isSharedMark())
        if (foreign != null && foreign != isForeign) {
            pieces += Piece(line.substring(start, index), foreign == true)
            start = index
        }
        foreign = isForeign
    }
    if (start < line.length) pieces += Piece(line.substring(start), foreign == true)
    return pieces
}

private fun Char.isForeignLetter(): Boolean = isLetter() && when (UnicodeScript.of(code)) {
    UnicodeScript.LATIN, UnicodeScript.COMMON, UnicodeScript.INHERITED, UnicodeScript.UNKNOWN -> false
    else -> true
}

/** The Japanese long vowel mark counts as a letter of no script. */
private fun Char.isSharedMark(): Boolean = UnicodeScript.of(code) == UnicodeScript.COMMON

private val LATIN_PUNCTUATION = mapOf(
    '、' to ", ", '。' to ". ", '，' to ", ", '．' to ". ", '！' to "! ", '？' to "? ", '：' to ": ", '；' to "; ",
    '「' to " “", '」' to "” ", '『' to " “", '』' to "” ", '（' to " (", '）' to ") ", '・' to " ", '　' to " ", '〜' to "~",
)
private val REPEATED_SPACES = Regex(" {2,}")
private val SPACE_BEFORE_MARK = Regex(" +([,.!?:;)”])")

private fun String.withLatinPunctuation(): String {
    if (none { it in LATIN_PUNCTUATION }) return this
    return buildString { for (char in this@withLatinPunctuation) append(LATIN_PUNCTUATION[char] ?: char) }
        .replace(REPEATED_SPACES, " ")
        .replace(SPACE_BEFORE_MARK, "$1")
}

private fun String.capitalized(): String {
    val first = indexOfFirst(Char::isLetter)
    return if (first < 0) this else substring(0, first) + this[first].titlecaseChar() + substring(first + 1)
}
