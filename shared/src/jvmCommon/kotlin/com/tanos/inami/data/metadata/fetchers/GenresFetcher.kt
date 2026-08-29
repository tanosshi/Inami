package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.JSONObject
import com.tanos.inami.data.metadata.optStr

class GenresFetcher(
    private val http: MetadataHttp,
    private val apiKey: () -> String,
) {
    fun fetch(
        artist: String,
        fallback: String,
        itunesGenre: String?,
        useLastFm: Boolean = true,
        useItunes: Boolean = true,
    ): GenresOutcome {
        val notes = mutableListOf<String>()
        val key = apiKey().trim()
        val lastFmGenres = if (!useLastFm) {
            emptyList()
        } else if (key.isBlank()) {
            notes += "Last.fm top tags skipped (no API key configured)."
            emptyList()
        } else {
            var genres = getGenres(artist, key)
            if (genres.isEmpty() && fallback.isNotBlank() && fallback != "Unknown Artist") {
                genres = getGenres(fallback, key)
            }
            if (genres.isEmpty()) notes += "Last.fm returned no usable top tags."
            genres
        }
        val combined = LinkedHashSet<String>()
        if (useItunes) itunesGenre?.lowercase()?.takeIf { it.isNotBlank() }?.let { combined += it }
        combined += lastFmGenres
        return GenresOutcome(combined.toList(), notes)
    }

    private fun getGenres(artist: String, key: String): List<String> {
        if (artist.isBlank()) return emptyList()
        val url = "https://ws.audioscrobbler.com/2.0/?method=artist.gettoptags&artist=${artist.metaEncoded()}" +
            "&api_key=${key.metaEncoded()}&format=json"
        val json = http.getJson(url, mapOf("User-Agent" to randomBrowserUserAgent())) ?: return emptyList()
        val tags = json.optJSONObject("toptags")?.optJSONArray("tag") ?: return emptyList()
        val genres = mutableListOf<String>()
        var i = 0
        while (i < tags.length() && genres.size < 5) {
            val name = tags.optJSONObject(i)?.optStr("name")?.trim()
            if (!name.isNullOrBlank() && !Regex("test", RegexOption.IGNORE_CASE).containsMatchIn(name)) {
                genres += name
            }
            i++
        }
        return genres
    }
}

data class GenresOutcome(
    val genres: List<String>,
    val notes: List<String>,
)
