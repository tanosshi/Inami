package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.metadata.sources.LastFmPageCommentsSource
import com.tanos.inami.data.metadata.sources.ShoutboxFetchException
import com.tanos.inami.data.metadata.sources.ShoutboxFetchResult
import okhttp3.HttpUrl.Companion.toHttpUrl
import com.tanos.inami.data.metadata.fetchers.MetadataHttp

internal class ShoutboxCommentsFetcher(
    private val browser: ShoutboxBrowser? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : LastFmPageCommentsSource {

    @Volatile
    private var browserOnlyUntilMs = 0L

    override suspend fun songComments(artist: String, title: String, http: MetadataHttp): ShoutboxFetchResult {
        if (artist.isBlank() || title.isBlank()) {
            return ShoutboxFetchResult(emptyList(), false, "artist or title was blank")
        }
        return load(shoutboxUrl(artist, title), http, normalizeAvatar = false)
    }

    override suspend fun artistComments(name: String, http: MetadataHttp): List<EnrichedComment> {
        if (name.isBlank()) return emptyList()
        val n = name.trim().replace(Regex("\\s+"), "+")
        val result = load("https://www.last.fm/music/$n/+shoutbox?sort=popular", http, normalizeAvatar = true)
        if (result.notFound) return emptyList()
        if (!result.completed) throw ShoutboxFetchException(result.diagnostic ?: "Last.fm artist shoutbox fetch failed")
        return result.comments
    }

    private suspend fun load(url: String, http: MetadataHttp, normalizeAvatar: Boolean): ShoutboxFetchResult {
        if (browser == null || clock() >= browserOnlyUntilMs) {
            fetchDirect(url, http, normalizeAvatar)?.let { return it }
            browserOnlyUntilMs = clock() + BROWSER_ONLY_MS
        }
        val reader = browser
            ?: return ShoutboxFetchResult(emptyList(), false, "Last.fm answered with a browser check")
        return when (val page = reader.read(url)) {
            is BrowserShoutbox.Shouts -> ShoutboxFetchResult(
                page.shouts.mapNotNull { shoutComment(it.user, it.text, it.avatar, it.date, normalizeAvatar) },
                completed = true,
            )
            BrowserShoutbox.NotFound ->
                ShoutboxFetchResult(emptyList(), completed = true, diagnostic = "HTTP 404", notFound = true)
            BrowserShoutbox.RateLimited ->
                ShoutboxFetchResult(emptyList(), false, "Last.fm is rate-limiting this connection; try again later")
            is BrowserShoutbox.Failed -> ShoutboxFetchResult(emptyList(), false, page.reason)
        }
    }

    private fun fetchDirect(url: String, http: MetadataHttp, normalizeAvatar: Boolean): ShoutboxFetchResult? {
        val checkpoint = http.checkpoint()
        val html = http.getText(url, LAST_FM_HTML_HEADERS)
            ?: return if (http.failuresSince(checkpoint).any { it.url == url && it.statusCode == 404 }) {
                ShoutboxFetchResult(emptyList(), completed = true, diagnostic = "HTTP 404", notFound = true)
            } else {
                ShoutboxFetchResult(emptyList(), false, "Last.fm request failed")
            }
        if (html.isBrowserCheck()) return null
        return extractResult(html, normalizeAvatar)
    }

    internal fun extract(html: String, normalizeAvatar: Boolean): List<EnrichedComment> {
        val shoutRegex = Regex(
            "<li[^>]*class=\"[^\"]*shout-list-item[^\"]*\"[^>]*>([\\s\\S]*?)</li>",
        )
        return shoutRegex.findAll(html).mapNotNull { match ->
            val block = match.groupValues[1]
            val user = Regex("class=\"link-block-target\"[^>]*>\\s*([^<]+)")
                .find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val icon = Regex("<img[^>]+src=\"([^\"]+avatar[^\"]+)\"")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            val text = Regex("<div class=\"shout-body\">\\s*<p>\\s*([\\s\\S]*?)\\s*</p>")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
                .unescapeHtml()
                .replace(Regex("<[^>]+>"), " ")
            val date = Regex("<time[^>]+datetime=\"([^\"]+)\"")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            shoutComment(user, text, icon, date, normalizeAvatar)
        }.toList()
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

    private fun shoutComment(
        user: String,
        rawText: String,
        avatar: String,
        date: String,
        normalizeAvatar: Boolean,
    ): EnrichedComment? {
        val name = user.trim()
        val text = rawText.lineSequence()
            .map { it.replace(WHITESPACE_RUN, " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        if (text.isBlank() || name.length < 4) return null
        val icon = if (normalizeAvatar && avatar.isNotBlank()) avatar.replace(AVATAR_SIZE, "avatar34s") else avatar
        return EnrichedComment(provider = "Last.fm", user = name, text = text, profile = icon, date = date)
    }

    private fun String.isBrowserCheck(): Boolean =
        contains("/_fs-ch-") || (length < BROWSER_CHECK_MAX_LENGTH && contains("<title>Client Challenge</title>"))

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
        const val BROWSER_ONLY_MS = 6 * 60 * 60 * 1000L
        const val BROWSER_CHECK_MAX_LENGTH = 20_000

        val WHITESPACE_RUN = Regex("[ \\t\\u00A0]+")
        val AVATAR_SIZE = Regex("avatar\\d+s")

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
