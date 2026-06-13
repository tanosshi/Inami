package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.metaEncoded

data class TrackInfo(
    val listeners: Long?,
    val mbid: String?,
    val album: String?,
    val trackSmallInfo: String?,
    val trackBigInfo: String?,
)

class ListenersFetcher(
    private val http: MetadataHttp,
    private val apiKey: () -> String,
) {
    fun fetchListeners(name: String): Long? {
        if (name.isBlank()) return null
        return fromLastFm(name) ?: fromSoundCloud(name)
    }

    fun fetchTrackInfo(artist: String, track: String): TrackInfo? {
        val key = apiKey().trim()
        if (key.isBlank() || artist.isBlank() || track.isBlank()) return null
        val url = "https://ws.audioscrobbler.com/2.0/?method=track.getInfo&artist=${artist.metaEncoded()}" +
            "&track=${track.metaEncoded()}&api_key=${key.metaEncoded()}&format=json"
        val json = http.getJson(url, mapOf("User-Agent" to randomBrowserUserAgent())) ?: return null
        val trackObj = json.optJSONObject("track") ?: return null
        val listeners = trackObj.optStr("listeners")?.toLongOrNull()
        val mbid = trackObj.optJSONObject("artist")?.optStr("mbid")
        val album = trackObj.optJSONObject("album")?.optStr("title")
        val wiki = trackObj.optJSONObject("wiki")
        return TrackInfo(
            listeners = listeners,
            mbid = mbid,
            album = album,
            trackSmallInfo = wiki?.optStr("summary"),
            trackBigInfo = wiki?.optStr("content"),
        )
    }

    private fun fromLastFm(name: String): Long? {
        val urlName = name.replace(Regex("\\s+"), "+")
        val url = "https://www.last.fm/music/$urlName"
        val html = http.getText(url, mapOf("User-Agent" to randomBrowserUserAgent())) ?: return null
        val liRegex = Regex(
            "<li[^>]*class=\"[^\"]*header-metadata-tnew-item[^\"]*\"[^>]*>([\\s\\S]*?)</li>",
        )
        for (match in liRegex.findAll(html)) {
            val block = match.groupValues[1]
            if (Regex("Listeners", RegexOption.IGNORE_CASE).containsMatchIn(block)) {
                val abbr = Regex("<abbr[^>]*title=\"([\\d,]+)\"").find(block)?.groupValues?.getOrNull(1)
                if (abbr != null) return abbr.replace(",", "").toLongOrNull()
            }
        }
        return null
    }

    private fun fromSoundCloud(name: String): Long? {
        val urlName = name.replace(Regex("\\s+"), "-")
        val url = "https://soundcloud.com/$urlName"
        val html = http.getText(url, mapOf("User-Agent" to "Mozilla/5.0 (Mobile; Safari)")) ?: return null
        val match = Regex("\"followers_count\":(\\d+)").find(html)?.groupValues?.getOrNull(1)
        return match?.toLongOrNull()
    }
}
