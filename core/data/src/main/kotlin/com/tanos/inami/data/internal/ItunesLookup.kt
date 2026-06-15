package com.tanos.inami.data.internal

import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

@Singleton
class ItunesLookup @Inject constructor(
    private val client: OkHttpClient,
) {
    suspend fun verify(artist: String, title: String): Pair<String, String>? = withContext(Dispatchers.IO) {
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
        itunesArtist to itunesTitle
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
