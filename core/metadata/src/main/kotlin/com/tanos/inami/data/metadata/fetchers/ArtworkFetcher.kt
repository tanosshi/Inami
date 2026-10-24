package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.sources.AlbumCoverSource
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.albumsAgree
import com.tanos.inami.data.metadata.creditsShareAct
import com.tanos.inami.data.metadata.isMetaUnknownArtist
import com.tanos.inami.data.metadata.metaEncoded
import org.json.JSONObject
import com.tanos.inami.data.metadata.optStr

data class ArtworkResult(
    val imageUrl: String?,
    val source: String?,
    val releaseDate: String?,
)

class ArtworkFetcher(
    private val http: MetadataHttp,
    private val extraCovers: List<AlbumCoverSource> = emptyList(),
) {
    private companion object {
        const val ALBUM_CANDIDATES = 10
    }

    fun fetchMatchedTrack(artist: String, title: String, album: String, durationMs: Long): String? {
        if (artist.isMetaUnknownArtist() || title.isBlank()) return null
        val json = http.getJson(
            "https://itunes.apple.com/search?term=${"$artist $title".metaEncoded()}&entity=song&limit=12",
        ) ?: return null
        val results = json.optJSONArray("results") ?: return null
        return (0 until results.length()).mapNotNull { results.optJSONObject(it) }
            .filter { candidate ->
                val actualArtist = candidate.optStr("artistName").orEmpty()
                val actualTitle = candidate.optStr("trackName").orEmpty()
                val actualAlbum = candidate.optStr("collectionName").orEmpty()
                val actualDuration = candidate.optLong("trackTimeMillis", 0)
                matchesTrackArtwork(artist, title, album, durationMs, actualArtist, actualTitle, actualAlbum, actualDuration)
            }
            .firstNotNullOfOrNull { it.optStr("artworkUrl100")?.replace("100x100", "1400x1400") }
    }

    fun fetch(artist: String, album: String, useItunes: Boolean = true, useBandcamp: Boolean = true): ArtworkResult {
        val itunes = if (useItunes) fetchItunesAlbumCover(artist, album) else null
        if (itunes != null) {
            return ArtworkResult(itunes.first, "iTunes album artwork", itunes.second)
        }
        if (useBandcamp) {
            extraCovers.firstNotNullOfOrNull { source ->
                source.albumCover(artist, album, http)?.let { ArtworkResult(it, "${source.label} album artwork", null) }
            }?.let { return it }
        }
        return ArtworkResult(null, null, null)
    }

    private fun fetchItunesAlbumCover(artist: String, album: String): Pair<String, String?>? {
        val searchArtist = if (artist.isMetaUnknownArtist()) "" else artist
        val term = "$searchArtist $album".trim()
        if (term.isBlank()) return null
        val json = http.getJson(
            "https://itunes.apple.com/search?term=${term.metaEncoded()}&entity=album&limit=$ALBUM_CANDIDATES",
            mapOf("User-Agent" to InamiConstants.USER_AGENT),
        )
        val results = json?.optJSONArray("results") ?: return null
        // The top hit is the most popular album with similar words, often another act's; it must be this one.
        val result = (0 until results.length()).mapNotNull(results::optJSONObject).firstOrNull { candidate ->
            albumsAgree(album, candidate.optStr("collectionName").orEmpty()) &&
                (searchArtist.isBlank() || creditsShareAct(searchArtist, candidate.optStr("artistName").orEmpty()))
        } ?: return null
        val artwork = result.optStr("artworkUrl100")?.replace("100x100", "1400x1400") ?: return null
        return artwork to result.optStr("releaseDate")
    }
}

internal fun matchesTrackArtwork(
    artist: String, title: String, album: String, durationMs: Long,
    actualArtist: String, actualTitle: String, actualAlbum: String, actualDurationMs: Long,
): Boolean {
    fun normalize(value: String) = value.lowercase()
        .replace(Regex("""\s*[\[(](?:official (?:music )?video|official audio|lyrics?|audio|video)[\])]\s*"""), " ")
        .replace(Regex("(?i)\\s*[-–]?\\s*(official (music )?video|official audio|lyrics|vevo|topic)\\s*$"), "")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    fun close(a: String, b: String) =
        a.isNotBlank() && b.isNotBlank() &&
            com.tanos.inami.data.metadata.metaSimilarity(normalize(a), normalize(b)) >= 0.9
    return close(artist, actualArtist) && close(title, actualTitle) &&
        (album.isBlank() || close(album, actualAlbum)) &&
        (durationMs <= 0 || actualDurationMs <= 0 || kotlin.math.abs(durationMs - actualDurationMs) <= 12_000)
}
