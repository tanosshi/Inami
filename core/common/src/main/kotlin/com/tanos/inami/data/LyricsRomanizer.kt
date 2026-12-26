package com.tanos.inami.data

import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.ReadingsAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Writes foreign lyrics in Latin letters, as chosen in the settings. */
interface LyricsRomanizer {
    /** Null while romanization is off or the lyrics need none. */
    fun observe(lyrics: Lyrics): Flow<RomanizedLyrics?>
}

/** [lines] match the lines of the original; a line that couldn't be read keeps its own text. */
data class RomanizedLyrics(
    val lines: List<String>,
    /** Who read them, when that wasn't the phone itself. */
    val provider: String? = null,
    /** Set when lines are missing: [ReadingsAccess.OPEN] means the request failed. */
    val missingBecause: ReadingsAccess? = null,
)

object NoLyricsRomanizer : LyricsRomanizer {
    override fun observe(lyrics: Lyrics): Flow<RomanizedLyrics?> = flowOf(null)
}
