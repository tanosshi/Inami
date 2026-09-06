package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.common.unescapeHtml
import okhttp3.HttpUrl.Companion.toHttpUrl

data class ShoutboxFetchResult(
    val comments: List<EnrichedComment>,
    val completed: Boolean,
    val diagnostic: String? = null,
    val notFound: Boolean = false,
)

class ShoutboxFetchException(message: String) : Exception(message)

class ShoutboxCommentsFetcher(private val http: MetadataHttp) {

    fun fetchSongComments(artist: String, song: String): List<EnrichedComment> {
        val result = fetchSongCommentsResult(artist, song)
        if (!result.completed) throw ShoutboxFetchException(result.diagnostic ?: "Last.fm shoutbox fetch failed")
        return result.comments
    }

    fun fetchSongCommentsResult(artist: String, song: String): ShoutboxFetchResult {
        if (artist.isBlank() || song.isBlank()) {
            return ShoutboxFetchResult(emptyList(), false, "artist or title was blank")
        }
        val url = shoutboxUrl(artist, song)
        val checkpoint = http.checkpoint()
        val html = http.getText(url, LAST_FM_HTML_HEADERS)
            ?: return if (http.failuresSince(checkpoint).any { it.url == url && it.statusCode == 404 }) {
                ShoutboxFetchResult(emptyList(), completed = true, diagnostic = "HTTP 404", notFound = true)
            } else {
                ShoutboxFetchResult(emptyList(), false, "Last.fm request failed")
            }
        return extractResult(html, normalizeAvatar = false)
    }

    fun fetchArtistComments(name: String): List<EnrichedComment> {
        if (name.isBlank()) return emptyList()
        val n = name.replace(Regex("\\s+"), "+")
        val url = "https://www.last.fm/music/$n/+shoutbox?sort=popular"
        val html = http.getText(url, LAST_FM_HTML_HEADERS)
            ?: throw ShoutboxFetchException("Last.fm artist shoutbox request failed")
        val result = extractResult(html, normalizeAvatar = true)
        if (!result.completed) throw ShoutboxFetchException(result.diagnostic ?: "Last.fm artist shoutbox fetch failed")
        return result.comments
    }

    internal fun extract(html: String, normalizeAvatar: Boolean): List<EnrichedComment> {
        val shoutRegex = Regex(
            "<li[^>]*class=\"[^\"]*shout-list-item[^\"]*\"[^>]*>([\\s\\S]*?)</li>",
        )
        val results = mutableListOf<EnrichedComment>()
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
            text = text.unescapeHtml()
            text = text.replace(Regex("<[^>]+>"), " ")
            text = text.lineSequence()
                .map { it.replace(Regex("[ \\t]+"), " ").trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            val date = Regex("<time[^>]+datetime=\"([^\"]+)\"")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            val formattedDate = try {
                if (date.contains('T')) {
                    val instant = java.time.Instant.parse(date)
                    val dateTime = java.time.LocalDateTime.ofInstant(instant, java.time.ZoneId.systemDefault())
                    val month = dateTime.month.name.lowercase()
                    "${dateTime.year} ${dateTime.dayOfMonth} $month"
                } else date
            } catch (e: Exception) {
                date
            }

            if (text.isBlank() || user.length < 4) continue
            results += EnrichedComment(provider = "Last.fm", user = user, text = text, profile = icon, date = formattedDate)
        }
        return results
    }

    internal fun extractResult(html: String, normalizeAvatar: Boolean): ShoutboxFetchResult {
        val comments = extract(html, normalizeAvatar)
        val itemCount = Regex("shout-list-item", RegexOption.IGNORE_CASE).findAll(html).count()
        return when {
            comments.isNotEmpty() -> ShoutboxFetchResult(comments, true)
            itemCount > 0 -> ShoutboxFetchResult(
                emptyList(),
                false,
                "Last.fm returned $itemCount shout item(s), but none could be parsed",
            )
            EMPTY_SHOUTBOX_MARKERS.any { html.contains(it, ignoreCase = true) } ->
                ShoutboxFetchResult(emptyList(), true)
            else -> ShoutboxFetchResult(
                emptyList(),
                false,
                "Last.fm response did not contain recognizable shoutbox markup",
            )
        }
    }

    private fun shoutboxUrl(artist: String, song: String): String =
        "https://www.last.fm".toHttpUrl().newBuilder()
            .addPathSegment("music")
            .addPathSegment(artist.trim())
            .addPathSegment("_")
            .addPathSegment(song.trim())
            .addPathSegment("+shoutbox")
            .addQueryParameter("sort", "popular")
            .build()
            .toString()

    private companion object {
        val LAST_FM_HTML_HEADERS = mapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36",
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Referer" to "https://www.last.fm/",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "same-origin",
            "Sec-Fetch-User" to "?1",
            "Upgrade-Insecure-Requests" to "1",
        )

        val EMPTY_SHOUTBOX_MARKERS = listOf(
            "class=\"shout-list\"",
            "class='shout-list'",
            "shoutbox-empty",
            "no shouts yet",
            "aren't any shouts",
        )
    }
}
