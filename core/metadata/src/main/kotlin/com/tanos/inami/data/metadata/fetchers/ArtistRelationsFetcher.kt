package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.metaEncoded

data class ArtistRelations(
    val mbid: String?,
    val wikidataId: String?,
    val tumblrUrl: String?,
    val bandcampUrl: String?,
)

class ArtistRelationsFetcher(
    private val http: MetadataHttp,
    private val mbRateLimit: suspend () -> Unit,
) {
    suspend fun fetch(name: String): ArtistRelations {
        val empty = ArtistRelations(null, null, null, null)
        if (name.isBlank()) return empty
        val ua = randomBrowserUserAgent()
        mbRateLimit()
        val searchUrl = "https://musicbrainz.org/ws/2/artist?query=artist:${name.metaEncoded()}&fmt=json"
        val searchData = http.getJson(searchUrl, mapOf("User-Agent" to ua)) ?: return empty
        val mbid = searchData.optJSONArray("artists")?.optJSONObject(0)?.optStr("id") ?: return empty

        mbRateLimit()
        val relUrl = "https://musicbrainz.org/ws/2/artist/$mbid?inc=url-rels&fmt=json"
        val relData = http.getJson(relUrl, mapOf("User-Agent" to ua))
            ?: return ArtistRelations(mbid, null, null, null)
        val relations = relData.optJSONArray("relations")
            ?: return ArtistRelations(mbid, null, null, null)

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
        return ArtistRelations(mbid, wikidataId, tumblrUrl, bandcampUrl)
    }
}
