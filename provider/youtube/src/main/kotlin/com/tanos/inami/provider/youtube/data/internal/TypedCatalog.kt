package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.searchFold
import com.tanos.inami.model.searchReading
import kotlin.math.abs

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

    fun apply(track: RemoteTrack, songs: List<CoverMatch>, query: String = ""): RemoteTrack {
        if (track.backend == StreamSource.SOULSEEK || track.namedByCatalog) return track
        val placed = if (track.youtubeInfo?.resultType == "song") track else unflipped(track, songs, query)
        val info = SearchNaming.lookupInfo(placed) ?: return placed
        val seconds = (placed.durationMs / 1000).toInt().takeIf { it > 0 }
        val match = songs.firstOrNull { TrackNamer.accepts(info, seconds, it) }
            ?: songs.firstOrNull { sameSong(placed, it, query) }
            ?: songs.firstNotNullOfOrNull { withLabel(placed, it, songs) }
            ?: return placed
        return named(placed, match)
    }

    private fun named(track: RemoteTrack, match: CoverMatch): RemoteTrack {
        val named = SearchNaming.namedBy(track, match)
        return named.copy(thumbnailUrl = match.artworkUrl ?: named.thumbnailUrl, album = named.album ?: match.album)
    }

    /** Names that do not spell the catalog's title, but where act, length and the typed words leave one song. */
    private fun sameSong(track: RemoteTrack, song: CoverMatch, query: String): Boolean {
        val wanted = joined(bareTitle(song.title))
        if (wanted.isEmpty() || !sameVersion(track.title, song.title)) return false
        val lead = readWords(ArtistCredit.primary(song.artist))
        val title = bareTitle(track.title)
        val sameAct = lead.isNotEmpty() && readWords(track.artist.orEmpty()).indexOfPhrase(lead) >= 0
        val typedTitle = wanted in joined(query)
        val official = track.youtubeInfo?.resultType == "song"
        return when {
            // YouTube Music lists "強風オールバック" by Yukopi, Spotify the same recording as "Kyoufuu All Back".
            official -> sameAct && typedTitle && typedNative(title) && !typedNative(song.title) && closeInLength(track, song)
            // "Aishite Aishite Aishite" by Kikuo is "愛して 愛して 愛して": the kana agree and so does the length.
            sameAct -> !typedNative(title) && kanaAgrees(title, song.title) && closeInLength(track, song)
            // "私を月まで連れて行って - bliss3three" posted by someone else, read as a song called "bliss3three".
            joined(title) == lead.joinToString("") -> typedTitle && closeInLength(track, song)
            else -> false
        }
    }

    /** "Alstroemeria Records Bad Apple!! feat. nomico": the catalog credits the singer, another answer the circle with them. */
    private fun withLabel(track: RemoteTrack, song: CoverMatch, songs: List<CoverMatch>): CoverMatch? {
        val wanted = joined(bareTitle(song.title))
        val lead = readWords(ArtistCredit.primary(song.artist))
        if (wanted.isEmpty() || lead.isEmpty() || !sameVersion(track.title, song.title) || !TrackNamer.lengthsAgree(track.durationMs, song.durationMs)) return null
        if (FEATURED.findAll(track.title).none { readWords(it.value).indexOfPhrase(lead) >= 0 }) return null
        val text = joined(bareTitle(track.title))
        val act = text.removeSuffix(wanted)
        if (act == text || act.isEmpty()) return null
        return songs.firstOrNull { other -> joined(bareTitle(other.title)).startsWith(wanted) && ArtistCredit.split(other.artist).any { joined(it) == act } }
            ?.let { song.copy(artist = it.artist) }
    }

    /**
     * The rows holding the catalog's first answer that the typed words spell out, act included. A name that is also the act
     * ("NewJeans") asks for the act, and a bracket nobody typed ("Leni (Crystal Castles vs GoodBooks)") is another song.
     */
    fun answers(query: String, songs: List<CoverMatch>, rows: List<RemoteTrack>): Set<String> {
        val typed = joined(query)
        val words = readWords(query).filter { it !in CREDIT_WORDS }
        songs.forEachIndexed { index, song ->
            val title = joined(bareTitle(BRACKETED.replace(song.title, " ")))
            val extra = BRACKETED.findAll(FEATURED.replace(song.title, " ")).flatMap { readWords(it.value) }.filter { it !in words && it !in SAME_SONG_WORDS }
            if (title.isEmpty() || title !in typed || extra.any() || joined(ArtistCredit.primary(song.artist)) == typed) return@forEachIndexed
            // A bare title is the first answer or none; behind it stand namesakes ("Red Velvet" by Jutes) and covers.
            if ((index > 0 && title == typed) || TrackMatching.variantsOf(song.title).isNotEmpty()) return@forEachIndexed
            val credits = songs.filter { joined(bareTitle(it.title)).startsWith(title) }.flatMap { ArtistCredit.split(it.artist) }
            val credited = credits.flatMap(::readWords).toSet()
            val titleWords = readWords(song.title).toSet()
            if (title != typed && words.any { it !in titleWords && it !in credited && it !in title }) return@forEachIndexed
            val leads = if (title == typed) setOf(joined(ArtistCredit.primary(song.artist))) else credits.map(::joined).toSet()
            return rows.filter { row ->
                row.backend != StreamSource.SOULSEEK && joined(ArtistCredit.primary(row.artist.orEmpty())) in leads &&
                    joined(bareTitle(row.title)).let { it == title || it == joined(bareTitle(song.title)) } &&
                    TrackMatching.variantsOf(row.title) == TrackMatching.variantsOf(song.title) &&
                    TrackNamer.lengthsAgree(row.durationMs, song.durationMs)
            }.mapTo(HashSet()) { it.sourceId }
        }
        return emptySet()
    }

    /** Rows of an official song that took the catalog's name take it too: "Yukopi - 強風オールバック (feat. 歌愛ユキ)". */
    fun applyLikeOfficial(
        before: Map<StreamSource, List<RemoteTrack>>,
        after: Map<StreamSource, List<RemoteTrack>>,
    ): Map<StreamSource, List<RemoteTrack>> {
        fun keyOf(track: RemoteTrack) = joined(bareTitle(track.title)) + "|" + joined(ArtistCredit.primary(track.artist.orEmpty()))
        val renamed = HashMap<String, RemoteTrack>()
        before.forEach { (source, rows) ->
            rows.zip(after[source].orEmpty()).forEach { (old, new) ->
                if (old.youtubeInfo?.resultType == "song" && new.namedByCatalog && old.title != new.title) renamed.putIfAbsent(keyOf(old), new)
            }
        }
        if (renamed.isEmpty()) return after
        return after.mapValues { (source, rows) ->
            if (source == StreamSource.SOULSEEK) return@mapValues rows
            rows.map { row ->
                val official = if (row.namedByCatalog) null else renamed[keyOf(row)]
                if (official == null || !sameVersion(row.title, official.title) || !TrackNamer.lengthsAgree(row.durationMs, official.durationMs)) row
                else row.copy(title = official.title, artist = official.artist, thumbnailUrl = official.thumbnailUrl ?: row.thumbnailUrl, namedByCatalog = true)
            }
        }
    }

    /**
     * "1.08. 追求 ～追いつめられて" by "user778312842": the uploader is nobody, but the listener typed act and title, and
     * title and length are exactly the catalog's. Only while no row carries the song already, so a cover never joins it.
     */
    fun applyWithoutCredit(rows: Map<StreamSource, List<RemoteTrack>>, songs: List<CoverMatch>, query: String): Map<StreamSource, List<RemoteTrack>> {
        val typed = readWords(query)
        val rows = withoutCreditByTitle(rows, songs, query)
        val song = songs.firstOrNull { typed.indexOfPhrase(readWords(ArtistCredit.primary(it.artist))) >= 0 && joined(bareTitle(it.title)) in joined(query) }
            ?: return rows
        val wanted = joined(bareTitle(song.title))
        val lead = readWords(ArtistCredit.primary(song.artist))
        val present = rows.values.flatten().any { row ->
            joined(bareTitle(row.title)) == wanted && readWords(row.artist.orEmpty()).indexOfPhrase(lead) >= 0 && closeInLength(row, song)
        }
        if (present) return rows
        return rows.mapValues { (source, tracks) ->
            if (source == StreamSource.SOULSEEK) return@mapValues tracks
            tracks.map { row ->
                // "追求 ～追いつめられて／バリエーション" was split at its slash, so its halves are read together too.
                val spelled = joined(bareTitle(withoutAlias(row.title))) == wanted || joined("${row.artist.orEmpty()} ${row.title}") == wanted
                val same = !row.namedByCatalog && row.youtubeInfo?.resultType != "song" && spelled &&
                    sameVersion(row.title, song.title) && closeInLength(row, song)
                if (same) named(row, song) else row
            }
        }
    }

    /**
     * "Bad Apple!!" by "-Miku" on SoundCloud, as long as the catalog's first answer to "Bad Apple" to the second, is that
     * recording under a reposter's name. YouTube Music has to list the song too.
     */
    private fun withoutCreditByTitle(rows: Map<StreamSource, List<RemoteTrack>>, songs: List<CoverMatch>, query: String): Map<StreamSource, List<RemoteTrack>> {
        val song = songs.firstOrNull()?.takeIf { joined(bareTitle(it.title)) == joined(query) } ?: return rows
        val reposts = rows[StreamSource.SOUNDCLOUD] ?: return rows
        val released = rows.values.flatten().any { row ->
            row.youtubeInfo?.resultType == "song" && closeInLength(row, song) && joined(bareTitle(row.title)) == joined(query) &&
                joined(ArtistCredit.primary(row.artist.orEmpty())) == joined(ArtistCredit.primary(song.artist))
        }
        if (!released) return rows
        return rows + (StreamSource.SOUNDCLOUD to reposts.map { row ->
            val same = !row.namedByCatalog && joined(bareTitle(row.title)) == joined(query) && sameVersion(row.title, song.title) &&
                abs(row.durationMs - song.durationMs) <= SAME_RECORDING_MS
            if (same) named(row, song) else row
        })
    }

    /** The same name in the other script: "裏表ラバーズ (Ura-Omote Lovers)", "Show（唱）". */
    private fun withoutAlias(title: String): String {
        val outside = BRACKETED.replace(title, " ")
        val native = typedNative(outside)
        return BRACKETED.replace(title) { bracket ->
            val letters = bracket.value.filter(Char::isLetter)
            val other = letters.isNotEmpty() && letters.all { (it.code > 0x02FF) != native }
            val plain = TrackMatching.variantsOf(bracket.value).isEmpty() && !TrackMatching.isVersionSuffix(bracket.value.drop(1).dropLast(1)) &&
                !FEATURED.containsMatchIn(bracket.value)
            if (other && plain) " " else bracket.value
        }
    }

    private fun closeInLength(track: RemoteTrack, song: CoverMatch): Boolean =
        track.durationMs > 0L && song.durationMs > 0L && abs(track.durationMs - song.durationMs) <= SAME_LENGTH_MS

    private fun sameVersion(upload: String, song: String): Boolean {
        if (TrackMatching.variantsOf(upload) != TrackMatching.variantsOf(song)) return false
        val songWords = joined(song)
        return BRACKETED.findAll(upload).map { it.value.drop(1).dropLast(1) }.none { TrackMatching.isVersionSuffix(it) && joined(it) !in songWords }
    }

    /** Every kana run of [native] is heard in [latin], in order; kanji are skipped because they have no fixed reading. */
    private fun kanaAgrees(latin: String, native: String): Boolean {
        val heard = joined(latin)
        var from = 0
        var letters = 0
        KANA_RUN.findAll(native).forEach { run ->
            val sound = joined(run.value)
            val at = heard.indexOf(sound, from)
            if (at < 0) return false
            from = at + sound.length
            letters += sound.length
        }
        return letters >= KANA_MIN_LETTERS
    }

    private fun bareTitle(title: String): String =
        readWords(SearchNaming.withoutPackaging(FEATURED.replace(title, " "))).filter { it !in FILLER }.joinToString(" ")

    private fun joined(text: String): String = readWords(text).joinToString("")

    /** "Catch Catch - YENA (Choi Yena)" splits into an artist called "Catch Catch"; the catalog says which side sings. */
    private fun unflipped(track: RemoteTrack, songs: List<CoverMatch>, query: String): RemoteTrack {
        val artistSlot = track.artist?.takeIf(String::isNotBlank) ?: return track
        val slotWords = readWords(BRACKETED.replace(artistSlot, " "))
        val creditWords = readWords(track.title)
        val song = songs.firstOrNull { song ->
            val title = readWords(BRACKETED.replace(song.title, " "))
            val lead = readWords(ArtistCredit.primary(song.artist))
            title.isNotEmpty() && lead.isNotEmpty() && lead.joinToString("") != title.joinToString("") && slotWords.names(title) &&
                creditWords.indexOfPhrase(lead) >= 0 && creditWords.indexOfPhrase(title) < 0
        } ?: return unflippedByTitle(track, songs, slotWords, creditWords, query)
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

    /**
     * "The Cruel Angel's Thesis | Evangelion Finally": the typed song sits in the artist slot and the other side names no
     * act the catalog knows. An album name still leads to the act; anything else becomes the credit as uploaded.
     */
    private fun unflippedByTitle(track: RemoteTrack, songs: List<CoverMatch>, slot: List<String>, credit: List<String>, query: String): RemoteTrack {
        if (credit.isEmpty() || songs.any { joined(ArtistCredit.primary(it.artist)) == slot.joinToString("") }) return track
        val matches = songs.filter { song ->
            val title = readWords(BRACKETED.replace(song.title, " "))
            title.isNotEmpty() && title.joinToString("") == joined(query) && slot.filter { it !in FILLER }.names(title)
        }
        val song = matches.firstOrNull { it.album != null && joined(it.album!!) == credit.joinToString("") } ?: matches.firstOrNull() ?: return track
        val byAlbum = song.album != null && joined(song.album!!) == credit.joinToString("")
        // A short name ("Stan", "Lame Fukk") is as likely the uploader as the song.
        if (credit.joinToString("") == joined(song.title) || (!byAlbum && readWords(song.title).size < SWAP_MIN_TITLE_WORDS)) return track
        if (byAlbum) return track.copy(title = song.title, artist = ArtistCredit.primary(song.artist))
        // "OH MY LITTLE BABY BOY (SLOWED) - BEST PART": a version label is no act either.
        if (TrackMatching.variantsOf(track.title).isNotEmpty() || VERSION_LABEL.containsMatchIn(track.title)) return track
        return track.copy(title = track.artist.orEmpty(), artist = track.title)
    }

    // The title alone, or a native title followed by its Latin reading ("強風オールバック Kyo-Fu All Back").
    private fun List<String>.names(title: List<String>): Boolean {
        if (joinToString("") == title.joinToString("")) return true
        val native = title.none { it.isLatin() }
        return size > title.size && take(title.size) == title && (native || title.all { it.isLatin() }) && drop(title.size).all { it.isLatin() == native }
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
        return left == wanted || left == wanted + wanted || joined(bareTitle(withoutAlias(uploadTitle))) == wanted
    }

    private fun List<String>.indexOfPhrase(phrase: List<String>): Int =
        if (phrase.isEmpty() || phrase.size > size) -1 else windowed(phrase.size).indexOf(phrase)

    private fun String.isLatin() = all { it.code <= 0x02FF }

    private fun readWords(text: String): List<String> =
        searchFold(searchReading(text).lowercase()).split(NON_WORD).filter(String::isNotEmpty)

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val BRACKETED = Regex("[(\\[（【][^)\\]）】]*[)\\]）】]")
    private val FEATURED = Regex("""[(\[]\s*(?:(?:feat|ft)\.|(?:feat|ft|featuring|with)\s)[^)\]]*[)\]]|\s(?:feat|ft|featuring)\b\.?[^(\[]*""", RegexOption.IGNORE_CASE)
    private val KANA_RUN = Regex("[ぁ-ゖァ-ヺー]+")
    private val VERSION_LABEL = Regex("\\b(?:best part|loop(?:ed)?|ver\\.?|version|hard\\s?style|hard\\s?tekk?|full|part)\\b", RegexOption.IGNORE_CASE)
    private const val SWAP_MIN_TITLE_WORDS = 3
    private const val KANA_MIN_LETTERS = 4
    private val CREDIT_WORDS = setOf("feat", "ft", "featuring", "by", "x")
    private val SAME_SONG_WORDS = setOf("original", "mix", "remaster", "remastered", "single", "album", "version", "ver")
    private const val SAME_RECORDING_MS = 1_500L
    private const val SAME_LENGTH_MS = 3_000L
    private val FILLER = setOf("official", "mv", "pv", "audio", "video", "lyrics", "lyric", "hd", "hq", "4k", "download")
}
