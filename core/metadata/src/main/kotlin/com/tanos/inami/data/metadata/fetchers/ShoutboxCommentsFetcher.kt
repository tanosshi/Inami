package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.SongComment

class ShoutboxCommentsFetcher(private val http: MetadataHttp) {

    fun fetchSongComments(artist: String, song: String): List<SongComment> {
        if (artist.isBlank() || song.isBlank()) return emptyList()
        val a = artist.replace(Regex("\\s+"), "+")
        val s = song.replace(Regex("\\s+"), "+")
        val url = "https://www.last.fm/music/$a/_/$s/+shoutbox?sort=popular"
        val html = http.getText(url, mapOf("User-Agent" to randomBrowserUserAgent())) ?: return emptyList()
        return extract(html, normalizeAvatar = false)
    }

    fun fetchArtistComments(name: String): List<SongComment> {
        if (name.isBlank()) return emptyList()
        val n = name.replace(Regex("\\s+"), "+")
        val url = "https://www.last.fm/music/$n/+shoutbox?sort=popular"
        val html = http.getText(url, mapOf("User-Agent" to randomBrowserUserAgent())) ?: return emptyList()
        return extract(html, normalizeAvatar = true)
    }

    private fun extract(html: String, normalizeAvatar: Boolean): List<SongComment> {
        val shoutRegex = Regex(
            "<li[^>]*class=\"[^\"]*shout-list-item[^\"]*\"[^>]*>([\\s\\S]*?)</li>",
        )
        val results = mutableListOf<SongComment>()
        for (match in shoutRegex.findAll(html)) {
            val block = match.groupValues[1]
            val user = Regex("class=\"link-block-target\"[^>]*>\\s*([^<]+)")
                .find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            var icon = Regex("<img[^>]+src=\"([^\"]+avatar[^\"]+)\"")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            if (normalizeAvatar && icon.isNotBlank()) {
                icon = icon.replace(Regex("avatar\\d+s"), "avatar34s")
            }
            var text = Regex("<div class=\"shout-body\">\\s*<p>\\s*([\\s\\S]*?)\\s*</p>")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            text = text.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
            text = text
                .replace("&#39;", "'")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("\\'", "'")
                .replace("&#34;", "\"")
            val date = Regex("<time[^>]+datetime=\"([^\"]+)\"")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            if (text.isBlank() || user.length < 4) continue
            results += SongComment(user = user, text = text, profile = icon, date = date)
        }
        return results
    }
}
