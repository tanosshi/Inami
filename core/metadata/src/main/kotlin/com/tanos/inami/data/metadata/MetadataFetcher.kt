package com.tanos.inami.data.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.math.min

class MetadataFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetch(input: MetadataInput): MetadataResult = withContext(Dispatchers.IO) {
        val notes = mutableListOf<String>()
        val sources = mutableListOf<String>()
        var title = input.title.cleanTitle()
        var artist = input.artist.trim()
        var album = input.album.trim()

        if (artist.isUnknownArtist()) {
            splitTitle(title)?.let { split ->
                artist = split.first
                title = split.second
                notes += "Split artist/title from the title, matching the legacy fallback."
            }
        }

        val songLookup = fetchItunesSong(artist, title)
        if (songLookup != null) {
            sources += "iTunes song search"
            val result = songLookup.optJSONArray("results")?.optJSONObject(0)
            if (result != null) {
                val iTunesArtist = result.optStringOrNull("artistName")
                val iTunesTitle = result.optStringOrNull("trackName")
                val iTunesAlbum = result.optStringOrNull("collectionName")
                val similarity = similarity("$artist $title", "${iTunesArtist.orEmpty()} ${iTunesTitle.orEmpty()}")
                if (similarity >= 0.35 || artist.isUnknownArtist()) {
                    artist = iTunesArtist ?: artist
                    title = iTunesTitle ?: title
                    album = if (album.isBlank() || album.equals("Unknown Album", true)) iTunesAlbum.orEmpty() else album
                } else {
                    notes += "iTunes result looked weak, so input title/artist were preserved."
                }
            }
        }

        val songResult = songLookup?.optJSONArray("results")?.optJSONObject(0)
        val releaseDate = songResult?.optStringOrNull("releaseDate")
        val genre = songResult?.optStringOrNull("primaryGenreName")?.lowercase()
        var artworkUrl = songResult?.optStringOrNull("artworkUrl100")?.toLargeArtworkUrl()

        if (artworkUrl == null && album.isNotBlank()) {
            artworkUrl = fetchItunesAlbumCover(artist, album)?.also {
                sources += "iTunes album artwork"
            }
        }

        val lyrics = fetchLyrics(artist, title)?.also {
            sources += "LRCLIB lyrics"
        }

        val artistInfo = fetchArtistInfo(artist)?.also {
            sources += "MusicBrainz artist search"
        }

        MetadataResult(
            title = title.ifBlank { null },
            artist = artist.ifBlank { null },
            album = album.ifBlank { null },
            artworkUrl = artworkUrl,
            lyrics = lyrics,
            releaseDate = releaseDate,
            genres = listOfNotNull(genre).distinct(),
            artistMbid = artistInfo?.first,
            artistCountry = artistInfo?.second,
            sources = sources.distinct(),
            notes = notes
        )
    }

    private fun fetchItunesSong(artist: String, title: String): JSONObject? {
        val term = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
        if (term.isBlank()) return null
        return getJson("https://itunes.apple.com/search?term=${term.encoded()}&entity=song&limit=1")
    }

    private fun fetchItunesAlbumCover(artist: String, album: String): String? {
        val searchArtist = if (artist.isUnknownArtist()) "" else artist
        val term = "$searchArtist $album".trim()
        if (term.isBlank()) return null
        val json = getJson("https://itunes.apple.com/search?term=${term.encoded()}&entity=album&limit=1")
        return json
            ?.optJSONArray("results")
            ?.optJSONObject(0)
            ?.optStringOrNull("artworkUrl100")
            ?.toLargeArtworkUrl()
    }

    private fun fetchLyrics(artist: String, title: String): String? {
        if (artist.isBlank() || title.isBlank()) return null
        val url = "https://lrclib.net/api/get?artist_name=${artist.encoded()}&track_name=${title.encoded()}"
        val json = getJson(url) ?: return null
        if (json.optBoolean("instrumental", false)) return "instrumental"
        val rawLyrics = json.optStringOrNull("syncedLyrics") ?: json.optStringOrNull("plainLyrics")
        return rawLyrics?.cleanLyrics()
    }

    private fun fetchArtistInfo(artist: String): Pair<String?, String?>? {
        if (artist.isBlank() || artist.isUnknownArtist()) return null
        val url = "https://musicbrainz.org/ws/2/artist?query=artist:${artist.encoded()}&fmt=json&limit=1"
        val artistJson = getJson(url)
            ?.optJSONArray("artists")
            ?.optJSONObject(0)
            ?: return null
        return artistJson.optStringOrNull("id") to artistJson.optStringOrNull("country")
    }

    private fun getJson(url: String): JSONObject? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Inami/1.0 metadata-debug (https://github.com/tanos/Inami)")
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                JSONObject(response.body?.string() ?: return null)
            }
        }.getOrNull()
    }
}

private fun String.cleanTitle(): String {
    return trim().replace(Regex("\\.(opus|mp3|flac|m4a|wav)$", RegexOption.IGNORE_CASE), "")
}

private fun String.cleanLyrics(): String {
    val lines = replace("\\n", "\n")
        .replace("\r\n", "\n")
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .filterNot { it.contains("[by:") || Regex("(作词|作曲|Producer|Writer)\\s*[:：]", RegexOption.IGNORE_CASE).containsMatchIn(it) }

    val seenTimestamps = mutableSetOf<String>()
    val cleaned = mutableListOf<String>()
    for (line in lines) {
        val timestamp = Regex("^\\[(\\d{2}:\\d{2}\\.\\d{2,3})]").find(line)?.groupValues?.getOrNull(1)
        if (timestamp != null && !seenTimestamps.add(timestamp)) break
        cleaned += line
    }
    return cleaned.joinToString("\n").ifBlank { this.trim() }
}

private fun String.isUnknownArtist(): Boolean {
    return isBlank() || equals("Unknown Artist", true) || equals("Various Artists", true) || equals("<Unknown>", true)
}

private fun splitTitle(title: String): Pair<String, String>? {
    val parts = title.split(Regex("\\s[-–—]{1,2}\\s"), limit = 2).map { it.trim() }
    if (parts.size < 2 || parts.any { it.isBlank() }) return null
    return parts[0] to parts[1]
}

private fun String.toLargeArtworkUrl(): String {
    return replace("100x100", "1000x1000")
}

private fun JSONObject.optStringOrNull(name: String): String? {
    return optString(name, "").trim().takeIf { it.isNotBlank() }
}

private fun String.encoded(): String {
    return URLEncoder.encode(this, StandardCharsets.UTF_8.toString())
}

private fun similarity(a: String, b: String): Double {
    val left = a.lowercase()
    val right = b.lowercase()
    val longer = if (left.length > right.length) left else right
    val shorter = if (left.length > right.length) right else left
    if (longer.isEmpty()) return 1.0
    return (longer.length - editDistance(longer, shorter)).toDouble() / longer.length
}

private fun editDistance(a: String, b: String): Int {
    val costs = IntArray(b.length + 1)
    for (i in 0..a.length) {
        var lastValue = i
        for (j in 0..b.length) {
            if (i == 0) {
                costs[j] = j
            } else if (j > 0) {
                var newValue = costs[j - 1]
                if (a[i - 1] != b[j - 1]) {
                    newValue = min(min(newValue, lastValue), costs[j]) + 1
                }
                costs[j - 1] = lastValue
                lastValue = newValue
            }
        }
        if (i > 0) costs[b.length] = lastValue
    }
    return costs[b.length]
}
