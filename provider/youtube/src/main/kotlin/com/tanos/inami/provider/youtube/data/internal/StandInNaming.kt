package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.metadata.catalogWords
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.model.withoutUploadLabels

internal fun actNamedIn(videoTitle: String, songTitle: String): String? {
    val songWords = catalogWords(songTitle.replace(GUEST_CREDIT, " "))
    if (songWords.isEmpty()) return null
    val cleaned = videoTitle.withoutUploadLabels().replace(TRAILING_MV, "").trim()
    for (pattern in listOf(QUOTED_SONG, SEPARATED_SONG)) {
        val match = pattern.find(cleaned) ?: continue
        val act = match.groupValues[1].replace(NATIVE_NAME, "").trim().trim('-', '|', ':').trim().visibleTextOrNull() ?: continue
        val rest = match.groupValues[2]
        val actWords = catalogWords(act)
        // "Strategy - TWICE" would make the song the act; the act must be something other than the song's words.
        if (actWords.isEmpty() || songWords.containsAll(actWords)) continue
        if (catalogWords(rest).containsAll(songWords)) return act
    }
    return null
}

private val GUEST_CREDIT = Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val TRAILING_MV = Regex("""\s+(?:M/?V|MV|Official\s+Audio)\s*$""", RegexOption.IGNORE_CASE)

private val NATIVE_NAME = Regex("""\s*[(\[][^)\]]*[)\]]\s*$""")
private val QUOTED_SONG = Regex("""^(.+?)\s*["'‘’“”「『《](.+?)["'‘’“”」』》]""")
private val SEPARATED_SONG = Regex("""^(.+?)\s+[-–—|:]\s+(.+)$""")
