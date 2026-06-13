package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.metaEncoded
import org.json.JSONObject

data class AlbumFromTrack(
    val colName: String?,
    val songResult: JSONObject?,
)

class AlbumFromTrackFetcher(
    private val http: MetadataHttp,
    private val mbRateLimit: suspend () -> Unit,
) {
    suspend fun fetch(artist: String, track: String): AlbumFromTrack? {
        val term = "$artist $track".trim()
        if (term.isBlank()) return null
        val ua = randomBrowserUserAgent()
        val data = http.getJson(
            "https://itunes.apple.com/search?term=${term.metaEncoded()}&entity=song&limit=1",
            mapOf("User-Agent" to ua),
        )
        val first = data?.optJSONArray("results")?.optJSONObject(0)
        if (first == null) {
            return fetchMusicBrainzFallback(artist, track, ua)
        }
        val colName = first.optStr("collectionName")
        if (colName == null) {
            return fetchMusicBrainzFallback(artist, track, ua)
        }
        return AlbumFromTrack(colName = colName, songResult = first)
    }

    private suspend fun fetchMusicBrainzFallback(artist: String, track: String, ua: String): AlbumFromTrack? {
        mbRateLimit()
        val url = "https://musicbrainz.org/ws/2/recording?query=artist:${artist.metaEncoded()}" +
            "%20AND%20recording:${track.metaEncoded()}&fmt=json"
        val mb = http.getJson(url, mapOf("User-Agent" to ua)) ?: return null
        val recordings = mb.optJSONArray("recordings") ?: return null
        val firstRecording = recordings.optJSONObject(0) ?: return null
        val releases = firstRecording.optJSONArray("releases") ?: return null
        val title = releases.optJSONObject(0)?.optStr("title") ?: return null
        return AlbumFromTrack(colName = title, songResult = null)
    }
}
