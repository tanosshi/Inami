package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.isMetaUnknownArtist
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.JSONObject
import com.tanos.inami.data.metadata.optStr

data class ArtworkResult(
    val imageUrl: String?,
    val source: String?,
    val releaseDate: String?,
)

class ArtworkFetcher(private val http: MetadataHttp) {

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

    fun fetchMusicBrainzCover(releaseId: String): ArtworkResult {
        if (releaseId.isBlank()) return ArtworkResult(null, null, null)
        val url = http.finalUrl(
            "https://coverartarchive.org/release/${releaseId.metaEncoded()}/front-1200",
            mapOf("User-Agent" to randomBrowserUserAgent()),
        )
        return ArtworkResult(url, url?.let { "Cover Art Archive" }, null)
    }

    private fun fetchItunesAlbumCover(artist: String, album: String): Pair<String, String?>? {
        val searchArtist = if (artist.isMetaUnknownArtist()) "" else artist
        val term = "$searchArtist $album".trim()
        if (term.isBlank()) return null
        val json = http.getJson(
            "https://itunes.apple.com/search?term=${term.metaEncoded()}&entity=album&limit=1",
            mapOf("User-Agent" to randomBrowserUserAgent()),
        )
        val result = json?.optJSONArray("results")?.optJSONObject(0) ?: return null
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
