package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.provider.youtube.data.impl.applyStrictYouTubeSearch

internal object SearchPipeline {

    fun cleanProviderRows(query: String, rows: List<RemoteTrack>, strict: Boolean, musicOnly: Boolean): List<RemoteTrack> =
        MusicResultFilter.apply(applyStrictYouTubeSearch(query, rows, strict), musicOnly).map { normalizedDisplay(it, query) }

    /** [query] picks the script of a bilingual catalog title: whatever the listener typed in wins. */
    fun normalizedDisplay(track: RemoteTrack, query: String? = null): RemoteTrack {
        if (track.namedByCatalog) return track
        if (track.youtubeInfo?.resultType == "song") return catalogSongDisplay(track, query)
        val (cleanArtist, cleanTitle) = SoulseekMatching.normalizeArtistTitle(track.artist.orEmpty(), track.title)
        val (artist, title) = withBandFromChannel(cleanArtist, cleanTitle)
        return track.copy(
            artist = artist.takeIf { it.isNotBlank() } ?: track.artist,
            title = title.takeIf { it.isNotBlank() } ?: track.title,
        )
    }

    // A member's channel "大島亮介（神聖かまってちゃん）" names the band it posts for; the title repeats the band.
    private fun withBandFromChannel(artist: String, title: String): Pair<String, String> {
        val band = CHANNEL_BAND.matchEntire(artist.trim())?.groupValues?.get(1)?.trim() ?: return artist to title
        if (band.isEmpty() || !title.contains(band, ignoreCase = true)) return artist to title
        val bare = title.replace(band, " ", ignoreCase = true).replace(EDGE_SPACES, "").trim()
        return band to bare.ifEmpty { title }
    }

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

    fun rank(query: String, results: Map<StreamSource, List<RemoteTrack>>, covers: Map<String, CoverMatch>): List<RemoteTrack> {
        val agreed = agreed(results)
        val named = if (covers.isEmpty()) agreed else agreed.mapValues { (_, tracks) -> tracks.map { SearchNaming.withCover(it, covers) } }
        return SearchResultRanking.rank(query, named)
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
                val typedNative = query != null && query.isMostlyNonLatin()
                title = if (isRomaji(tail) && !typedNative) tail.trim() else native.trim()
            }
        }
        return if (title == track.title) track else track.copy(title = title)
    }

    private fun isRomaji(text: String): Boolean {
        val words = LATIN_WORD.findAll(text.lowercase()).map { it.value }.toList()
        return words.isNotEmpty() && words.count(ROMAJI_WORD::matches) * 2 > words.size
    }

    private fun String.isMostlyNonLatin(): Boolean {
        val letters = filter(Char::isLetter)
        return letters.isNotEmpty() && letters.count { it.code > 0x02FF } * 2 > letters.length
    }

    private const val CATALOG_SONG_LIMIT = 6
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
