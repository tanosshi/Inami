package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.metaEncoded

data class ArtistImage(
    val imageUrl: String?,
    val source: String?,
    val error: String?,
)

class ArtistImageFetcher(private val http: MetadataHttp) {

    fun fetch(name: String, wikidataId: String?, tumblrUrl: String?, bandcampUrl: String?): ArtistImage {
        val errors = mutableListOf<String>()

        if (!wikidataId.isNullOrBlank()) {
            val wiki = fromWikidata(name, wikidataId)
            if (wiki.imageUrl != null) return wiki
            wiki.error?.let { errors += it }
        }

        if (!tumblrUrl.isNullOrBlank()) {
            val tumblr = fromTumblr(tumblrUrl, name)
            if (tumblr.imageUrl != null) return tumblr
            tumblr.error?.let { errors += it }
        }

        if (!bandcampUrl.isNullOrBlank()) {
            val bandcamp = fromBandcamp(bandcampUrl, name)
            if (bandcamp.imageUrl != null) return bandcamp
            bandcamp.error?.let { errors += it }
        }

        return ArtistImage(null, null, errors.joinToString("; ").ifBlank { "No artist image source resolved." })
    }

    private fun fromWikidata(name: String, wikidataId: String): ArtistImage {
        val url = "https://www.wikidata.org/wiki/Special:EntityData/$wikidataId.json"
        val json = http.getJson(url, mapOf("User-Agent" to randomBrowserUserAgent()))
            ?: return ArtistImage(null, "wikimedia", "Wikidata fetch failed for $wikidataId")
        val claim = json.optJSONObject("entities")
            ?.optJSONObject(wikidataId)
            ?.optJSONObject("claims")
            ?.optJSONArray("P18")
            ?.optJSONObject(0)
            ?.optJSONObject("mainsnak")
            ?.optJSONObject("datavalue")
            ?.optStr("value")
            ?: return ArtistImage(null, "wikimedia", "No image found in Wikidata for $wikidataId")
        val imageUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/${claim.metaEncoded()}"
        return ArtistImage(imageUrl, "wikimedia", null)
    }

    private fun fromTumblr(tumblrUrl: String, name: String): ArtistImage {
        if (name.length <= 3 || name.contains("mith") || name.contains("'") || name.contains("20")) {
            return ArtistImage(null, "tumblr", "Probability of false positive too high for this name.")
        }
        val blogId = tumblrUrl.removePrefix("http://").removePrefix("https://").trimEnd('/')
        val apiUrl = "https://api.tumblr.com/v2/blog/$blogId/avatar/512"
        val finalUrl = http.finalUrl(apiUrl, mapOf("User-Agent" to randomBrowserUserAgent()))
            ?: return ArtistImage(null, "tumblr", "Tumblr fetch failed for $blogId")
        if (finalUrl.contains("v2/blog")) {
            return ArtistImage(null, "tumblr", "Tumblr response did not include image URL")
        }
        return ArtistImage(finalUrl, "tumblr", null)
    }

    private fun fromBandcamp(bandcampUrl: String, name: String): ArtistImage {
        if (name.length <= 3) {
            return ArtistImage(null, "bandcamp", "Probability of false positive too high for short name.")
        }
        val html = http.getText(bandcampUrl, mapOf("User-Agent" to randomBrowserUserAgent()))
            ?: return ArtistImage(null, "bandcamp", "Bandcamp fetch failed.")
        if (html.contains("bio-pic placeholder")) {
            return ArtistImage(null, "bandcamp", "Bandcamp page contains bio-pic placeholder.")
        }
        val match = Regex("<meta property=\"og:image\" content=\"([^\"]+)\"").find(html)?.groupValues?.getOrNull(1)
        return if (match != null) {
            ArtistImage(match, "bandcamp", null)
        } else {
            ArtistImage(null, "bandcamp", "No og:image found on Bandcamp page.")
        }
    }
}
