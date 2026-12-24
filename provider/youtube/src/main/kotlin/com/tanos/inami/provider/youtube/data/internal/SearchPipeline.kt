package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.OnlineRowPurpose
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.collapseTrackVersions
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.searchFold
import com.tanos.inami.model.searchReading
import com.tanos.inami.provider.youtube.data.impl.applyStrictYouTubeSearch

internal object SearchPipeline {

    fun cleanProviderRows(query: String, rows: List<RemoteTrack>, strict: Boolean, musicOnly: Boolean): List<RemoteTrack> =
        MusicResultFilter.apply(applyStrictYouTubeSearch(query, rows, strict), musicOnly, query).map { normalizedDisplay(it, query) }

    /** The search screen's clean-up without its filters; the caller decides which rows fit. */
    fun cleanVideoRows(query: String, rows: List<RemoteTrack>): List<RemoteTrack> =
        cleanProviderRows(query, rows, strict = false, musicOnly = false)

    /** See [com.tanos.inami.data.StreamingRepository.cleanOnlineRows]; [purpose] decides whether rows may drop or fold. */
    fun cleanOnlineRows(rows: List<RemoteTrack>, purpose: OnlineRowPurpose): List<RemoteTrack> {
        if (rows.isEmpty()) return rows
        if (purpose == OnlineRowPurpose.COLLECTION) return rows.map { normalizedDisplay(it) }
        val named = rows.filterNot(MusicResultFilter::isTalk).map { normalizedDisplay(it) }
        return collapseTrackVersions(agreedInOrder(named))
    }

    // Credit agreement works per source and keeps each source's rows in place, so the mixed order can be rebuilt.
    private fun agreedInOrder(rows: List<RemoteTrack>): List<RemoteTrack> {
        val agreed = SearchCreditConsensus.apply(rows.groupBy(RemoteTrack::backend)).mapValues { it.value.iterator() }
        return rows.map { agreed.getValue(it.backend).next() }
    }

    /** [query] picks the script of a bilingual catalog title: whatever the listener typed in wins. */
    fun normalizedDisplay(track: RemoteTrack, query: String? = null): RemoteTrack {
        if (track.namedByCatalog) return track
        if (track.youtubeInfo?.resultType == "song") return catalogSongDisplay(track, query)
        val (cleanArtist, cleanTitle) = SoulseekMatching.normalizeArtistTitle(track.artist.orEmpty(), withoutEcho(withWholeDuo(withActFirst(track.title.replace(LEADING_NOISE, "").replace(SPACED_UNDERSCORE, " - ")), query)))
        val (artist, banded) = withBandFromChannel(cleanArtist, cleanTitle)
        val title = withoutTrailingLyrics(withoutByline(withoutLeadingAct(banded, artist), artist), query)
        return track.copy(
            artist = artist.takeIf { it.isNotBlank() } ?: track.artist,
            title = title.takeIf { it.isNotBlank() } ?: track.title,
        )
    }

    // A member's channel "大島亮介（神聖かまってちゃん）" names the band it posts for; the title repeats the band.
    private fun withBandFromChannel(artist: String, title: String): Pair<String, String> {
        val band = CHANNEL_BAND.matchEntire(artist.trim())?.groupValues?.get(1)?.trim() ?: return artist to title
        if (band.isEmpty() || !title.contains(band, ignoreCase = true)) return artist to title
        val bare = title.replace(band, " ", ignoreCase = true).replace(EDGE_SPACES, "").replace(TRAILING_PV, "").trim()
        return band to bare.ifEmpty { title }
    }

    /**
     * "QIREXX / slippymudman - SPEEDRUNNING A 0 ON RYM": a slash usually ends the title, but here the typed song stands
     * behind the dash, so both names before it are the act.
     */
    private fun withWholeDuo(title: String, query: String?): String {
        val (first, second, song) = DUO_LEAD.matchEntire(title)?.destructured ?: return title
        val typed = keyWords(query ?: return title).toSet()
        val named = keyWords(song).isNotEmpty() && typed.containsAll(keyWords(song)) && keyWords(first).none { it in typed }
        return if (named) "$first & $second - $song" else title
    }

    /**
     * "Bad Apple!! feat.nomico (Nhato Remix) 「Alstroemeria Records」" quotes the act, not the song: the song already has its
     * guest or version in front. "The Real Slim Shady by Eminem | Eminem" names the act twice.
     */
    private fun withActFirst(title: String): String {
        TWICE_CREDITED.matchEntire(title.trim())?.destructured?.let { (song, act) -> return "$act - $song" }
        val (song, act) = QUOTED_ACT.matchEntire(title.trim())?.destructured ?: return title
        return if (GUEST_OR_VERSION.containsMatchIn(song)) "$act - ${song.trim()}" else title
    }

    // "【Ado】 Show" by Ado is "Show".
    private fun withoutLeadingAct(title: String, artist: String): String {
        val (tag, rest) = LEADING_TAG.matchEntire(title)?.destructured ?: return title
        return if (artist.isNotBlank() && keyWords(tag) == keyWords(ArtistCredit.primary(artist))) rest.trim() else title
    }

    // "Leni Lyrics" is "Leni" when "leni" was typed; a song really called "… Lyrics" is typed that way.
    private fun withoutTrailingLyrics(title: String, query: String?): String {
        val bare = TRAILING_LYRICS.matchEntire(title)?.groupValues?.get(1) ?: return title
        val typed = keyWords(query ?: return title)
        return if (typed.none { it.startsWith("lyric") } && typed.containsAll(keyWords(bare))) bare else title
    }

    private fun keyWords(text: String): List<String> = searchFold(text.lowercase()).split(NON_WORD).filter(String::isNotEmpty)

    /**
     * "repeat by ɖʝ ʐʊք ʀǟɨɨɨ": a byline repeating the credited act, often in decorative letters, is not part of the title.
     */
    private fun withoutByline(title: String, artist: String): String {
        val match = BYLINE.matchEntire(title) ?: return title
        val (song, by) = match.destructured
        if (artist.isBlank() || song.isBlank()) return title
        val sameAct = searchFold(by.lowercase()).replace(NON_WORD, " ").trim() ==
            searchFold(ArtistCredit.primary(artist).lowercase()).replace(NON_WORD, " ").trim()
        return if (sameAct || by.isDecorative()) song.trim() else title
    }

    private fun String.isDecorative(): Boolean {
        val letters = codePoints().toArray().filter(Character::isLetter)
        return letters.isNotEmpty() && letters.count { cp -> DECORATIVE_BLOCKS.any { cp in it } } * 2 > letters.size
    }

    /**
     * Catalog naming spells an act its own way ("DJ ZUP RAlii") while uploads use a look-alike ("DJ ZUP RAIii");
     * every row of that act takes the catalog spelling so one artist never reads two ways in one list.
     */
    private fun withCatalogSpelling(results: Map<StreamSource, List<RemoteTrack>>): Map<StreamSource, List<RemoteTrack>> {
        val spellings = results.values.flatten().filter { it.namedByCatalog }
            .mapNotNull { track -> track.artist?.let(ArtistCredit::primary)?.takeIf(String::isNotBlank) }
            .groupBy(::lookAlikeKey)
            .mapValues { (_, names) -> names.groupingBy { it }.eachCount().maxBy { it.value }.key }
        if (spellings.isEmpty()) return results
        return results.mapValues { (source, tracks) ->
            if (source == StreamSource.SOULSEEK) return@mapValues tracks
            tracks.map { track ->
                val lead = track.artist?.let(ArtistCredit::primary)?.takeIf(String::isNotBlank)
                val spelling = lead?.let { spellings[lookAlikeKey(it)] }
                if (track.namedByCatalog || spelling == null || spelling == lead) track
                else track.copy(artist = track.artist!!.replaceFirst(lead, spelling))
            }
        }
    }

    private fun lookAlikeKey(name: String): String =
        searchFold(name.lowercase()).replace('l', 'i').replace('1', 'i').replace('0', 'o').replace(NON_WORD, " ").trim()

    fun agreed(results: Map<StreamSource, List<RemoteTrack>>): Map<StreamSource, List<RemoteTrack>> =
        SearchCreditConsensus.apply(withoutPreviewCopies(results))

    private fun withoutPreviewCopies(results: Map<StreamSource, List<RemoteTrack>>): Map<StreamSource, List<RemoteTrack>> {
        val previews = results[StreamSource.SOUNDCLOUD]?.filter { it.durationMs in PREVIEW_MS }.orEmpty()
        if (previews.isEmpty()) return results
        val full = results.values.flatten().filter { it.durationMs > PREVIEW_MS.last }.mapTo(HashSet()) { songKey(it.title) }
        val copies = previews.filter { songKey(it.title) in full }.mapTo(HashSet()) { it.sourceId }
        if (copies.isEmpty()) return results
        return results.mapValues { (source, tracks) ->
            if (source == StreamSource.SOUNDCLOUD) tracks.filterNot { it.sourceId in copies } else tracks
        }
    }

    private fun songKey(title: String): String =
        title.replace(BRACKETED, " ").lowercase().replace(NON_WORD, " ").trim()

    fun rank(query: String, results: Map<StreamSource, List<RemoteTrack>>, covers: Map<String, CoverMatch>, typed: List<CoverMatch> = emptyList()): List<RemoteTrack> {
        val agreed = agreed(results)
        val songs = TypedCatalog.spelledLikeResults(query, typed, agreed.values.flatten())
        val named = if (covers.isEmpty() && typed.isEmpty()) agreed else agreed.mapValues { (_, tracks) ->
            tracks.map { named(it, covers, songs, query) }
        }
        val vouched = TypedCatalog.applyWithoutCredit(TypedCatalog.applyLikeOfficial(agreed, named), songs, query)
        // A renamed row still answers the words that found it: Latin ones behind a native title, a circle's name in front.
        // Not needed while another row reads like the query ("Matryoshka" by hachi beside "マトリョシカ - ORIGINAL").
        val before = agreed.values.flatten().associateBy { it.sourceId }
        val rows = vouched.values.flatten()
        val aliases = if (rows.any { (it.namedByCatalog && answers(query, it.title, it.artist) && query.asksForVersionsOf(it.title)) || spellsOut(query, it) }) emptyMap() else rows.mapNotNull { row ->
            val old = before[row.sourceId]
            if (row.namedByCatalog && old != null && old.title != row.title && answers(query, old.title, old.artist)) row.sourceId to old.title else null
        }.toMap()
        val answers = TypedCatalog.answers(query, songs, rows)
        return withoutStrangers(query, SearchResultRanking.rank(query, withCatalogSpelling(vouched), aliases, answers))
    }

    private fun String.asksForVersionsOf(title: String) = TrackMatching.variantsOf(this).containsAll(TrackMatching.variantsOf(title))

    private fun spellsOut(query: String, row: RemoteTrack): Boolean =
        keyWords("${row.title} ${ArtistCredit.primary(row.artist.orEmpty())}").sorted() == keyWords(query).sorted()

    private fun answers(query: String, title: String, artist: String?): Boolean =
        keyWords("$title ${artist.orEmpty()}").containsAll(keyWords(query))

    private fun named(track: RemoteTrack, covers: Map<String, CoverMatch>, songs: List<CoverMatch>, query: String): RemoteTrack {
        // The catalog's answer to the listener's own words beats the answer to one upload's names.
        val typed = keepingTypedAct(track, TypedCatalog.apply(track, songs, query), query)
        val covered = keepingTypedAct(track, SearchNaming.withCover(track, covers), query)
        if (typed.namedByCatalog) {
            // The same name in another script ("ゆめうつつ", "Yume Utsutsu"): the catalog's own spelling stays.
            return if (covered.namedByCatalog && TypedCatalog.sameReading(typed.title, covered.title)) covered else typed
        }
        return if (covered.namedByCatalog) covered else keepingTypedAct(covered, TypedCatalog.apply(covered, songs, query), query)
    }

    /**
     * YouTube Music's own "Bad Apple!! (feat. nomico)" by Alstroemeria Records, searched by that name, does not become a song
     * by nomico alone; only its cover is taken.
     */
    private fun keepingTypedAct(before: RemoteTrack, after: RemoteTrack, query: String): RemoteTrack {
        if (!after.namedByCatalog || before.youtubeInfo?.resultType != "song") return after
        val act = keyWords(ArtistCredit.primary(before.artist.orEmpty()))
        val typedAct = act.isNotEmpty() && keyWords(query).windowed(act.size).any { it == act }
        val credited = keyWords(after.artist.orEmpty()).containsAll(act) || !keyWords(before.title).containsAll(keyWords(after.title))
        return if (typedAct && !credited && !TypedCatalog.typedNative(after.artist.orEmpty())) before.copy(thumbnailUrl = after.thumbnailUrl, album = after.album) else after
    }

    /** A guess such as "Hat Rescue" goes once the first row spells out a long query the guess shares no word with. */
    private fun withoutStrangers(query: String, rows: List<RemoteTrack>): List<RemoteTrack> {
        val typed = keyWords(query)
        val first = rows.firstOrNull() ?: return rows
        if (typed.size < STRANGER_MIN_QUERY_WORDS || !keyWords("${first.title} ${first.artist.orEmpty()}").containsAll(typed)) return rows
        return rows.filter { row ->
            // Decorative letters ("𝙧𝙚𝙢𝙚𝙢𝙗𝙚𝙧") are read as plain ones.
            val text = java.text.Normalizer.normalize("${row.title} ${row.artist.orEmpty()}", java.text.Normalizer.Form.NFKC)
            row.backend == StreamSource.SOULSEEK || TypedCatalog.typedNative(text) || keyWords(text).any { it in typed }
        }
    }

    /**
     * Regular YouTube rows first, then YouTube Music catalog songs it missed: songs with no fitting video
     * upload ("QIREXX - WHY DO THE SCENE POLICE HATE CASEY ANTHONY") only exist there.
     */
    fun withCatalogSongs(regular: List<RemoteTrack>, songs: List<RemoteTrack>): List<RemoteTrack> {
        if (songs.isEmpty()) return regular
        val ranked = songs.mapIndexed { rank, song -> song.copy(youtubeInfo = (song.youtubeInfo ?: YouTubeMusicResultInfo()).copy(catalogRank = rank)) }
        val byVideo = ranked.filter { it.youtubeInfo?.videoId != null }.associateBy { it.youtubeInfo!!.videoId!! }
        // A video both searches returned keeps its regular place but takes the catalog's credit and title.
        val merged = regular.mapIndexed { rank, video ->
            val placed = video.copy(youtubeInfo = (video.youtubeInfo ?: YouTubeMusicResultInfo()).copy(videoRank = rank))
            video.youtubeInfo?.videoId?.let(byVideo::get)?.let { song -> asCatalogSong(placed, song) } ?: placed
        }
        val seen = regular.mapNotNullTo(HashSet()) { it.youtubeInfo?.videoId }
        return merged + ranked.filter { song -> song.youtubeInfo?.videoId?.let(seen::add) ?: true }.take(CATALOG_SONG_LIMIT)
    }

    private fun asCatalogSong(video: RemoteTrack, song: RemoteTrack): RemoteTrack =
        video.copy(
            title = song.title.ifBlank { video.title },
            artist = song.artist ?: video.artist,
            durationMs = video.durationMs.takeIf { it > 0L } ?: song.durationMs,
            youtubeInfo = song.youtubeInfo?.copy(videoRank = video.youtubeInfo?.videoRank),
        )

    /**
     * Catalog song titles are already clean; splitting them at a dash turns "Not Just a Machine - Kara" into an
     * artist. Only the romanized tail ("魔理沙は大変なものを盗んでいきました - Marisa Stole Precious Thing") and
     * doubled brackets go.
     */
    private fun catalogSongDisplay(track: RemoteTrack, query: String?): RemoteTrack {
        var title = DOUBLED_OPEN.replace(DOUBLED_CLOSE.replace(track.title, ")"), "(").trim()
        TRANSLATED_TAIL.matchEntire(title)?.let { match ->
            val (native, tail) = match.destructured
            if (native.isMostlyNonLatin() && !tail.isMostlyNonLatin() && tail.any { it.isLetter() }) {
                // A romanization ("ままく - Mamaku") is how listeners type and scrobble it; a translation is not.
                val typedNative = query != null && TypedCatalog.typedNative(query)
                title = if (isRomaji(tail) && !typedNative) withVersionOf(native, tail.trim()) else native.trim()
            }
        }
        title = withoutEcho(title)
        if (title == track.title) return track
        val other = TRANSLATED_TAIL.matchEntire(track.title)?.destructured?.let { (native, tail) -> if (title == native.trim()) tail else null }
        return track.copy(title = title, youtubeInfo = track.youtubeInfo?.copy(otherTitle = other?.trim()))
    }

    // "ウサテイ (2011) - Usatei" is the 2011 recording under either name.
    private fun withVersionOf(native: String, tail: String): String {
        val version = BRACKETED.findAll(native).joinToString(" ") { it.value }
        return if (version.isEmpty() || BRACKETED.containsMatchIn(tail) || TypedCatalog.typedNative(version)) tail else "$tail $version"
    }

    /** "ケロ⑨destiny - kero9destiny" says one name twice; the original spelling stays. */
    private fun withoutEcho(title: String): String {
        val (native, tail) = TRANSLATED_TAIL.matchEntire(title)?.destructured ?: return title
        val name = native.replace(BRACKETED, " ")
        if (name.all { it.code <= 0x02FF } || tail.any { it.code > 0x02FF }) return title
        return if (squashed(searchReading(name)) == squashed(tail)) native.trim() else title
    }

    private fun squashed(text: String): String = searchFold(text.lowercase()).replace(NON_WORD, "")

    private fun isRomaji(text: String): Boolean {
        val words = LATIN_WORD.findAll(text.lowercase()).map { it.value }.toList()
        return words.isNotEmpty() && words.count(ROMAJI_WORD::matches) * 2 > words.size
    }

    private fun String.isMostlyNonLatin(): Boolean {
        val letters = filter(Char::isLetter)
        return letters.isNotEmpty() && letters.count { it.code > 0x02FF } * 2 > letters.length
    }

    private const val CATALOG_SONG_LIMIT = 6
    private const val STRANGER_MIN_QUERY_WORDS = 4
    private val DUO_LEAD = Regex("^([^/]+?)\\s+/\\s+([^/]+?)\\s+[-–—]\\s+(.+)$")
    private val TRAILING_LYRICS = Regex("^(.*\\S)\\s+lyrics?$", RegexOption.IGNORE_CASE)
    private val QUOTED_ACT = Regex("^(?:【[^】]*】\\s*)?([^「」]+?)\\s*「([^「」]+)」\\s*(?:【[^】]*】)?$")
    private val GUEST_OR_VERSION = Regex("\\bfeat\\b|\\bft\\b|\\b(?:remix|mix|edit|cover|ver\\.?|version)\\s*[)\\]]", RegexOption.IGNORE_CASE)
    private val TWICE_CREDITED = Regex("^(.+?)\\s+by\\s+(.+?)\\s+\\|\\s+\\2$", RegexOption.IGNORE_CASE)
    private val LEADING_TAG = Regex("^\\s*[【\\[]([^】\\]]+)[】\\]]\\s*(\\S.*)$")
    private val TRAILING_PV = Regex("[\\s\\u3000]+(?:PV|MV)$", RegexOption.IGNORE_CASE)
    // A dangling dash or a playlist's track number ("10. ケロ⑨destiny").
    private val LEADING_NOISE = Regex("^\\s*(?:[-–—]\\s+|(?:\\d{1,2}\\.)?\\d{1,3}\\.\\s+(?=\\p{L}))")
    private val SPACED_UNDERSCORE = Regex("\\s_\\s")
    private val BYLINE = Regex("^(.+?)\\s+by\\s+(\\S.*)$", RegexOption.IGNORE_CASE)
    private val DECORATIVE_BLOCKS = listOf(
        0x0180..0x024F, 0x0250..0x02AF, 0x0530..0x058F, 0x1D00..0x1DBF, 0x1D400..0x1D7FF, 0x24B6..0x24E9, 0xFF21..0xFF5A,
    )
    private val CHANNEL_BAND = Regex("^[^（(]+[（(]([^）)]+)[）)]$")
    private val EDGE_SPACES = Regex("^[\\s\\u3000]+|[\\s\\u3000]+$")
    private val DOUBLED_OPEN = Regex("\\(\\(")
    private val DOUBLED_CLOSE = Regex("\\)\\)")
    private val LATIN_WORD = Regex("[a-z]+")
    private val ROMAJI_WORD = Regex("(?:(?:[kgsztdnhbpmyrwfjc]{1,2}|sh|ch|ts)?[aiueo]+|n)+")
    private val TRANSLATED_TAIL = Regex("^(.+?)\\s[-–—]\\s(.+)$")
    private val PREVIEW_MS = 29_000L..31_000L
    private val BRACKETED = Regex("[(\\[][^)\\]]*[)\\]]")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
}
