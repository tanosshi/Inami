package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.albumsAgree
import com.tanos.inami.data.metadata.creditsShareAct
import com.tanos.inami.data.metadata.isMetaUnknownArtist
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.optStr
import com.tanos.inami.data.metadata.titlesAgree
import org.json.JSONObject
import kotlin.math.abs

class DeezerCoverFetcher(private val http: MetadataHttp) {

    fun fetchTrack(artist: String, title: String, durationMs: Long?): ArtworkResult? {
        if (artist.isMetaUnknownArtist() || title.isBlank()) return null
        val data = search("https://api.deezer.com/search?q=${"$artist $title".metaEncoded()}&limit=$CANDIDATES")
        val match = data.firstOrNull { track ->
            titlesAgree(title, track.optStr("title").orEmpty()) &&
                creditsShareAct(artist, track.optJSONObject("artist")?.optStr("name").orEmpty()) &&
                lengthsAgree(durationMs, track.optLong("duration", 0L).takeIf { it > 0L }?.times(1_000L))
        } ?: return null
        val cover = match.optJSONObject("album")?.coverUrl() ?: return null
        return ArtworkResult(cover, "Deezer track artwork", null)
    }

    fun fetchAlbum(artist: String, album: String): ArtworkResult? {
        if (album.isBlank()) return null
        val searchArtist = if (artist.isMetaUnknownArtist()) "" else artist
        val data = search("https://api.deezer.com/search/album?q=${"$searchArtist $album".trim().metaEncoded()}&limit=$CANDIDATES")
        val match = data.firstOrNull { entry ->
            albumsAgree(album, entry.optStr("title").orEmpty()) &&
                (searchArtist.isBlank() || creditsShareAct(searchArtist, entry.optJSONObject("artist")?.optStr("name").orEmpty()))
        } ?: return null
        val cover = match.coverUrl() ?: return null
        return ArtworkResult(cover, "Deezer album artwork", null)
    }

    private fun search(url: String): List<JSONObject> {
        val data = http.getJson(url, mapOf("User-Agent" to InamiConstants.USER_AGENT))?.optJSONArray("data")
            ?: return emptyList()
        return (0 until data.length()).mapNotNull(data::optJSONObject)
    }

    /** Albums without art still carry a `cover_xl` pointing at Deezer's placeholder, recognisable by an empty hash. */
    private fun JSONObject.coverUrl(): String? {
        if (optStr("md5_image") == null) return null
        return optStr("cover_xl") ?: optStr("cover_big")
    }

    private fun lengthsAgree(wantedMs: Long?, foundMs: Long?): Boolean =
        wantedMs == null || wantedMs <= 0L || foundMs == null || abs(wantedMs - foundMs) <= LENGTH_TOLERANCE_MS

    private companion object {
        /** Must match [RecordingIdentifier]'s search so the two share one request. */
        const val CANDIDATES = 10
        const val LENGTH_TOLERANCE_MS = 12_000L
    }
}
