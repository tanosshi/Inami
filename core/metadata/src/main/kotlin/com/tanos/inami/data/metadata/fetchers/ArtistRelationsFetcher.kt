package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import org.json.JSONObject
import com.tanos.inami.data.metadata.optStr

data class ArtistRelations(
    val mbid: String?,
    val wikidataId: String?,
    val tumblrUrl: String?,
    val bandcampUrl: String?,
    val genres: List<String> = emptyList(),
)

class ArtistRelationsFetcher(
    private val http: MetadataHttp,
    private val mbRateLimit: suspend () -> Unit,
) {
    suspend fun fetch(name: String): ArtistRelations {
        val empty = ArtistRelations(null, null, null, null)
        if (name.isBlank()) return empty
        val ua = InamiConstants.USER_AGENT
        mbRateLimit()
        val searchUrl = "https://musicbrainz.org/ws/2/artist?query=artist:${name.metaEncoded()}&fmt=json&limit=5"
        val searchData = http.getJson(searchUrl, mapOf("User-Agent" to ua)) ?: return empty
        val artists = searchData.optJSONArray("artists") ?: return empty
        
        val bestMatch = (0 until artists.length())
            .mapNotNull { artists.optJSONObject(it) }
            .map { candidate ->
                val candidateName = candidate.optStr("name") ?: ""
                val score = metaSimilarity(name.lowercase(), candidateName.lowercase())
                candidate to score
            }
            .filter { it.second >= 0.75 }
            .maxByOrNull { it.second }
            ?.first
            
        val mbid = bestMatch?.optStr("id") ?: return empty

        mbRateLimit()
        val relUrl = "https://musicbrainz.org/ws/2/artist/$mbid?inc=url-rels+genres&fmt=json"
        val relData = http.getJson(relUrl, mapOf("User-Agent" to ua))
            ?: return ArtistRelations(mbid, null, null, null)
        val genres = relData.genres()
        val relations = relData.optJSONArray("relations")
            ?: return ArtistRelations(mbid, null, null, null, genres)

        var wikidataId: String? = null
        var tumblrUrl: String? = null
        var bandcampUrl: String? = null
        for (i in 0 until relations.length()) {
            val rel = relations.optJSONObject(i) ?: continue
            val type = rel.optStr("type")
            val resource = rel.optJSONObject("url")?.optStr("resource")
            if (resource == null) continue
            if (type == "wikidata" && wikidataId == null) {
                wikidataId = resource.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            }
            if (resource.contains("tumblr") && tumblrUrl == null) tumblrUrl = resource
            if (resource.contains("bandcamp") && bandcampUrl == null) bandcampUrl = resource
        }
        return ArtistRelations(mbid, wikidataId, tumblrUrl, bandcampUrl, genres)
    }

    private fun JSONObject.genres(): List<String> {
        val list = optJSONArray("genres") ?: return emptyList()
        return (0 until list.length())
            .mapNotNull(list::optJSONObject)
            .filter { it.optInt("count", 0) > 0 }
            .sortedByDescending { it.optInt("count", 0) }
            .mapNotNull { it.optStr("name") }
            .take(MAX_GENRES)
    }

    private companion object {
        const val MAX_GENRES = 5
    }
}
