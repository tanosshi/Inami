package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import org.json.JSONArray
import org.json.JSONObject

data class AlbumFromTrack(
    val colName: String?,
    val songResult: JSONObject?,
    val confidence: Double = if (songResult != null) 1.0 else 0.5,
)

class AlbumFromTrackFetcher(
    private val http: MetadataHttp,
    private val mbRateLimit: suspend () -> Unit,
) {
    suspend fun fetch(
        artist: String,
        track: String,
        allowMusicBrainzFallback: Boolean = true,
    ): AlbumFromTrack? {
        if (artist.isBlank() && track.isBlank()) return null
        val ua = randomBrowserUserAgent()
        val primaryArtist = artist.substringBeforeContributorSeparator()
        fetchItunes(primaryArtist, track, ua)?.let { return it }
        if (!primaryArtist.equals(artist.trim(), ignoreCase = true)) {
            fetchItunes(artist.trim(), track, ua)?.let { return it }
        }
        return if (allowMusicBrainzFallback) fetchMusicBrainzFallback(artist, track, ua) else null
    }

    private fun fetchItunes(artist: String, track: String, ua: String): AlbumFromTrack? {
        val term = "$artist $track".trim()
        if (term.isBlank()) return null
        val data = http.getJson(
            "https://itunes.apple.com/search?term=${term.metaEncoded()}&entity=song&limit=$ITUNES_RESULT_LIMIT",
            mapOf("User-Agent" to ua),
        )
        val best = selectBestItunesSong(data?.optJSONArray("results"), artist, track) ?: return null
        return AlbumFromTrack(
            colName = best.result.optStr("collectionName"),
            songResult = best.result,
            confidence = best.confidence,
        )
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

    internal data class RankedSong(val result: JSONObject, val confidence: Double)

    internal companion object {
        const val ITUNES_RESULT_LIMIT = 10
        const val MIN_TITLE_SCORE = 0.70
        const val MIN_ARTIST_SCORE = 0.55

        fun selectBestItunesSong(results: JSONArray?, artist: String, track: String): RankedSong? {
            if (results == null) return null
            return (0 until results.length())
                .mapNotNull { results.optJSONObject(it) }
                .mapNotNull { result ->
                    val candidateTitle = result.optStr("trackName") ?: return@mapNotNull null
                    val candidateArtist = result.optStr("artistName") ?: return@mapNotNull null
                    val titleScore = metaSimilarity(track.forItunesMatch(), candidateTitle.forItunesMatch())
                    val artistScore = metaSimilarity(artist.forItunesMatch(), candidateArtist.forItunesMatch())
                    if (titleScore < MIN_TITLE_SCORE || artistScore < MIN_ARTIST_SCORE) return@mapNotNull null
                    RankedSong(result, titleScore * 0.72 + artistScore * 0.28)
                }
                .maxByOrNull { it.confidence }
        }
    }
}

internal fun String.substringBeforeContributorSeparator(): String {
    val separator = indexOfAny(charArrayOf('&', ','))
    return if (separator > 0) substring(0, separator).trim() else trim()
}

private fun String.forItunesMatch(): String = lowercase()
    .replace(Regex("\\b(feat(?:uring)?|ft|with)\\b.*$"), " ")
    .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
    .trim()
    .replace(Regex("\\s+"), " ")
