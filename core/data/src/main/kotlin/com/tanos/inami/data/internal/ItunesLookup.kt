package com.tanos.inami.data.internal

import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import com.tanos.inami.model.CatalogTrack

@Singleton
class ItunesLookup @Inject constructor(
    private val client: OkHttpClient,
) {
    suspend fun canonicalArtist(artist: String): String? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        if (cleanArtist.isBlank()) return@withContext null
        val encoded = URLEncoder.encode(cleanArtist, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&entity=musicArtist&limit=5"
        val body = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull() ?: return@withContext null

        val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull()
            ?: return@withContext null
        (0 until results.length())
            .asSequence()
            .mapNotNull { results.optJSONObject(it)?.optString("artistName")?.trim() }
            .filter { it.isNotBlank() }
            .firstOrNull { sharesSignificantTokens(cleanArtist, it) }
    }

    suspend fun albumTracks(artist: String, album: String): List<CatalogTrack> = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        if (cleanAlbum.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(listOf(cleanArtist, cleanAlbum).filter(String::isNotBlank).joinToString(" "), "UTF-8")
        val albums = requestJson("https://itunes.apple.com/search?term=$encoded&entity=album&limit=8")
            ?.optJSONArray("results")
        val collectionId = albums?.let { candidates ->
            (0 until candidates.length()).asSequence()
                .mapNotNull(candidates::optJSONObject)
                .firstOrNull { candidate ->
                    sharesSignificantTokens(cleanAlbum, candidate.optString("collectionName"))
                }
                ?.optLong("collectionId")
                ?.takeIf { it > 0L }
        }
        val results = collectionId?.let {
            requestJson("https://itunes.apple.com/lookup?id=$it&entity=song&limit=200")?.optJSONArray("results")
        }
        fun parse(source: org.json.JSONArray?) = if (source == null) emptyList() else {
            (0 until source.length()).mapNotNull { index ->
                val item = source.optJSONObject(index) ?: return@mapNotNull null
                if (item.optString("wrapperType") != "track") return@mapNotNull null
                if (!sharesSignificantTokens(cleanAlbum, item.optString("collectionName"))) return@mapNotNull null
                val title = item.optString("trackName").trim()
                val trackArtist = item.optString("artistName").trim().ifBlank { cleanArtist }
                if (title.isBlank()) {
                    null
                } else {
                    CatalogTrack(title, trackArtist, item.optInt("trackNumber"), item.optLong("trackTimeMillis").coerceAtLeast(0L))
                }
            }
        }
        val tracks = parse(results).ifEmpty {
            parse(
                requestJson("https://itunes.apple.com/search?term=$encoded&entity=song&limit=200")
                    ?.optJSONArray("results"),
            )
        }
        tracks.sortedWith(compareBy<CatalogTrack> { it.trackNumber.takeIf { number -> number > 0 } ?: Int.MAX_VALUE }.thenBy { it.title })
    }

    data class VerifiedTrack(
        val artist: String,
        val title: String,
        val albumName: String? = null,
        val artworkUrl: String? = null,
        val durationMs: Long = 0L,
    )

    suspend fun verify(artist: String, title: String): VerifiedTrack? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext null
        val term = listOf(cleanArtist, cleanTitle).filter { it.isNotBlank() }.joinToString(" ")
        val encoded = URLEncoder.encode(term, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&entity=song&limit=1"
        val body = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull() ?: return@withContext null

        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
        val first = json.optJSONArray("results")?.optJSONObject(0) ?: return@withContext null
        val itunesArtist = first.optString("artistName").trim()
        val itunesTitle = first.optString("trackName").trim()
        if (itunesTitle.isBlank() || itunesArtist.isBlank()) return@withContext null

        if (!sharesSignificantTokens(cleanTitle, itunesTitle)) return@withContext null
        val artwork = first.optString("artworkUrl100").trim()
            .takeIf { it.isNotBlank() }
            ?.replace("100x100", "600x600")
        VerifiedTrack(
            artist = itunesArtist,
            title = itunesTitle,
            albumName = first.optString("collectionName").trim().takeIf { it.isNotBlank() },
            artworkUrl = artwork,
            durationMs = first.optLong("trackTimeMillis").coerceAtLeast(0L),
        )
    }

    private fun requestJson(url: String): JSONObject? {
        val body = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull() ?: return null
        return runCatching { JSONObject(body) }.getOrNull()
    }

    private fun sharesSignificantTokens(query: String, candidate: String): Boolean {
        val queryTokens = SoulseekMatching.tokenize(query).toSet()
        if (queryTokens.isEmpty()) return false
        val candidateTokens = SoulseekMatching.tokenize(candidate).toSet()
        if (candidateTokens.isEmpty()) return false
        val shared = queryTokens.count { candidateTokens.contains(it) }
        return shared.toDouble() / queryTokens.size >= 0.5
    }
}
