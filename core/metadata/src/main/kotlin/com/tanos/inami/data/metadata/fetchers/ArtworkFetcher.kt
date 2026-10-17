package com.tanos.inami.data.metadata.fetchers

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

class ArtworkFetcher(private val http: MetadataHttp) {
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
        val bandcamp = if (useBandcamp) fetchBandcampAlbumCover(artist, album) else null
        if (bandcamp != null) {
            return ArtworkResult(bandcamp, "Bandcamp album artwork", null)
        }
        return ArtworkResult(null, null, null)
    }

    private fun fetchItunesAlbumCover(artist: String, album: String): Pair<String, String?>? {
        val searchArtist = if (artist.isMetaUnknownArtist()) "" else artist
        val term = "$searchArtist $album".trim()
        if (term.isBlank()) return null
        val json = http.getJson(
            "https://itunes.apple.com/search?term=${term.metaEncoded()}&entity=album&limit=$ALBUM_CANDIDATES",
            mapOf("User-Agent" to randomBrowserUserAgent()),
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

    private fun fetchBandcampAlbumCover(artist: String, album: String): String? {
        if (artist.isBlank() || album.isBlank()) return null
        val host = artist.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (host.isBlank()) return null
        tryBandcamp(host, album)?.let { return it }
        val cleaned = album.split("-").firstOrNull()?.trim()
        if (!cleaned.isNullOrBlank() && cleaned != album) {
            tryBandcamp(host, cleaned)?.let { return it }
        }
        return null
    }

    private fun tryBandcamp(host: String, album: String): String? {
        val slug = album.lowercase()
            .replace(Regex("[^a-z0-9\\s-]"), "")
            .trim()
            .replace(Regex("\\s+"), "-")
        if (slug.isBlank()) return null
        val url = "https://$host.bandcamp.com/album/$slug"
        val headers = mapOf(
            "User-Agent" to randomBrowserUserAgent(),
            "Accept" to "text/html",
            "Accept-Language" to "en-US,en;q=0.9",
        )
        val html = http.getText(url, headers) ?: return null
        if (html.contains("bio-pic placeholder")) return null
        return Regex("<meta property=\"og:image\" content=\"([^\"]+)\"").find(html)?.groupValues?.getOrNull(1)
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
