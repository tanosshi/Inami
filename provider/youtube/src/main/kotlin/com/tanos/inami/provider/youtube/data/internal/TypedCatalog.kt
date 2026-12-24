package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.searchFold
import com.tanos.inami.model.searchReading

/**
 * What the catalog answers to the words the listener typed. An upload's own names can be too garbled to look up
 * ("Silver Forest Kero 9 Destiny" by "Remilia Scarlet"), while the typed query finds "ケロ⑨destiny" by Silver Forest.
 */
internal object TypedCatalog {

    /**
     * "ままく" by a singer whose own YouTube Music title reads "Mamaku" takes that spelling: it is the same name, and the
     * one listeners type and scrobble.
     */
    fun spelledLikeResults(query: String, songs: List<CoverMatch>, rows: List<RemoteTrack>): List<CoverMatch> {
        if (typedNative(query) || songs.none { searchReading(it.title) != it.title }) return songs
        val official = rows.filter { it.youtubeInfo?.resultType == "song" }
        return songs.map { song ->
            val own = official.firstOrNull { row ->
                sameReading(row.title, song.title) && readWords(ArtistCredit.primary(row.artist.orEmpty())) == readWords(ArtistCredit.primary(song.artist))
            }
            if (own == null) song else song.copy(displayTitle = own.title)
        }
    }

    /** Any native letter typed asks for native titles, also beside a Latin artist ("Mariko Goto ままく"). */
    fun typedNative(query: String): Boolean = query.any { it.isLetter() && it.code > 0x02FF }

    /** One name in two scripts: "Mamaku" and "ままく". */
    fun sameReading(latin: String, native: String): Boolean =
        latin.all { it.code <= 0x02FF } && searchReading(native) != native &&
            readWords(latin).joinToString("") == readWords(native).joinToString("")

    fun apply(track: RemoteTrack, songs: List<CoverMatch>): RemoteTrack {
        if (track.backend == StreamSource.SOULSEEK || track.namedByCatalog) return track
        val placed = if (track.youtubeInfo?.resultType == "song") track else unflipped(track, songs)
        val info = SearchNaming.lookupInfo(placed) ?: return placed
        val seconds = (placed.durationMs / 1000).toInt().takeIf { it > 0 }
        val match = songs.firstOrNull { TrackNamer.accepts(info, seconds, it) } ?: return placed
        val named = SearchNaming.namedBy(placed, match)
        return named.copy(thumbnailUrl = match.artworkUrl ?: named.thumbnailUrl, album = named.album ?: match.album)
    }

    /** "Catch Catch - YENA (Choi Yena)" splits into an artist called "Catch Catch"; the catalog says which side sings. */
    private fun unflipped(track: RemoteTrack, songs: List<CoverMatch>): RemoteTrack {
        val artistSlot = track.artist?.takeIf(String::isNotBlank) ?: return track
        val slotWords = readWords(BRACKETED.replace(artistSlot, " "))
        val creditWords = readWords(track.title)
        val song = songs.firstOrNull { song ->
            val title = readWords(BRACKETED.replace(song.title, " "))
            val lead = readWords(ArtistCredit.primary(song.artist))
            title.isNotEmpty() && lead.isNotEmpty() && lead.joinToString("") != title.joinToString("") && slotWords.names(title) &&
                creditWords.indexOfPhrase(lead) >= 0 && creditWords.indexOfPhrase(title) < 0
        } ?: return track
        val lead = ArtistCredit.primary(song.artist)
        val leadWords = readWords(lead).toSet()
        val tags = BRACKETED.findAll("$artistSlot ${track.title}").map { it.value }
            .filter { tag -> readWords(tag).let { words -> words.none { it in leadWords } && TrackMatching.variantsOf(tag).isNotEmpty() } }
            .toMutableList()
        val bareCredit = BRACKETED.replace(track.title, " ")
        if (TrackMatching.variantsOf(bareCredit).isNotEmpty()) {
            tags += "(" + bareCredit.replace(lead, " ", ignoreCase = true).trim { !it.isLetterOrDigit() } + ")"
        }
        return track.copy(title = (listOf(BRACKETED.replace(song.displayTitle ?: song.title, " ").trim()) + tags).joinToString(" "), artist = lead)
    }

    // The title alone, or a native title followed by its Latin reading ("強風オールバック Kyo-Fu All Back").
    private fun List<String>.names(title: List<String>): Boolean {
        if (joinToString("") == title.joinToString("")) return true
        return size > title.size && take(title.size) == title && title.all { !it.isLatin() } && drop(title.size).all { it.isLatin() }
    }

    /**
     * The upload says the catalog's artist and exactly its title, whatever the script, order or spacing:
     * "Silver Forest Kero ⑨ Destiny [English Subtitles]" is Silver Forest's "ケロ⑨destiny". Any other word left over
     * ("REVERSED", "MMD") means it is not plainly that song.
     */
    fun spells(uploadArtist: String, uploadTitle: String, song: CoverMatch): Boolean {
        val lead = readWords(ArtistCredit.primary(song.artist))
        val wanted = readWords(FEATURED.replace(song.title, " ")).joinToString("")
        if (lead.isEmpty() || wanted.isEmpty()) return false
        val title = readWords(SearchNaming.withoutPackaging(FEATURED.replace(uploadTitle, " "))).filter { it !in FILLER }
        val at = title.indexOfPhrase(lead)
        if (at < 0 && readWords(uploadArtist).indexOfPhrase(lead) < 0) return false
        val bare = if (at < 0) title else title.take(at) + title.drop(at + lead.size)
        val left = bare.ifEmpty { title }.joinToString("")
        return left == wanted || left == wanted + wanted
    }

    private fun List<String>.indexOfPhrase(phrase: List<String>): Int =
        if (phrase.isEmpty() || phrase.size > size) -1 else windowed(phrase.size).indexOf(phrase)

    private fun String.isLatin() = all { it.code <= 0x02FF }

    private fun readWords(text: String): List<String> =
        searchFold(searchReading(text).lowercase()).split(NON_WORD).filter(String::isNotEmpty)

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val BRACKETED = Regex("[(\\[（【][^)\\]）】]*[)\\]）】]")
    private val FEATURED = Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]|\s(?:feat|ft|featuring)\b\.?[^(\[]*""", RegexOption.IGNORE_CASE)
    private val FILLER = setOf("official", "mv", "pv", "audio", "video", "lyrics", "lyric", "hd", "hq", "4k", "download")
}
