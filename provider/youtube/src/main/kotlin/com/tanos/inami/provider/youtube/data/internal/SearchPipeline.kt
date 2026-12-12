package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.provider.youtube.data.impl.applyStrictYouTubeSearch

internal object SearchPipeline {

    fun cleanProviderRows(query: String, rows: List<RemoteTrack>, strict: Boolean, musicOnly: Boolean): List<RemoteTrack> =
        MusicResultFilter.apply(applyStrictYouTubeSearch(query, rows, strict), musicOnly).map(::normalizedDisplay)

    fun normalizedDisplay(track: RemoteTrack): RemoteTrack {
        if (track.namedByCatalog) return track
        val (artist, title) = SoulseekMatching.normalizeArtistTitle(track.artist.orEmpty(), track.title)
        return track.copy(
            artist = artist.takeIf { it.isNotBlank() } ?: track.artist,
            title = title.takeIf { it.isNotBlank() } ?: track.title,
        )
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
        val seen = regular.mapNotNullTo(HashSet()) { it.youtubeInfo?.videoId }
        return regular + songs.filter { song -> song.youtubeInfo?.videoId?.let(seen::add) ?: true }.take(CATALOG_SONG_LIMIT)
    }

    private const val CATALOG_SONG_LIMIT = 6
    private val PREVIEW_MS = 29_000L..31_000L
    private val BRACKETED = Regex("[(\\[][^)\\]]*[)\\]]")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
}
