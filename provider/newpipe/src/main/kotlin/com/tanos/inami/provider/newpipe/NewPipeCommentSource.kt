package com.tanos.inami.provider.newpipe

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Base64
import com.tanos.inami.data.YouTubeMusicParser
import com.tanos.inami.network.comments.OnlineComment
import com.tanos.inami.network.comments.OnlineCommentCandidate
import com.tanos.inami.network.comments.OnlineCommentService
import com.tanos.inami.network.comments.OnlineCommentSource
import com.tanos.inami.network.comments.OnlineCommentsPage

/** YouTube or SoundCloud comments through NewPipe; each provider module registers the one for its service. */
class NewPipeCommentSource(
    override val service: OnlineCommentService,
    private val client: OkHttpClient,
) : OnlineCommentSource {
    override fun search(query: String, limit: Int): List<OnlineCommentCandidate> {
        NewPipeInitializer.ensureInitialized(client)
        val extractor = service.extractor.getSearchExtractor(query)
        extractor.fetchPage()
        return extractor.initialPage.items
            .asSequence()
            .filterIsInstance<StreamInfoItem>()
            .filter { it.infoType == InfoItem.InfoType.STREAM }
            .take(limit)
            .map { item ->
                OnlineCommentCandidate(
                    title = item.name.orEmpty(),
                    uploader = item.uploaderName.orEmpty(),
                    url = item.url.orEmpty(),
                )
            }
            .filter { it.url.isNotBlank() }
            .toList()
    }

    override fun fetchComments(url: String, maxComments: Int): OnlineCommentsPage {
        NewPipeInitializer.ensureInitialized(client)
        val info = CommentsInfo.getInfo(service.extractor, url)
        val errors = info.errors.map { it.message ?: it::class.java.simpleName }.toMutableList()
        val comments = info.relatedItems.mapNotNull { it.toExtractedComment() }.toMutableList()
        var nextPage = info.nextPage.takeIf { info.hasNextPage() }
        while (comments.size < maxComments && nextPage != null) {
            val page = runCatching { CommentsInfo.getMoreItems(service.extractor, url, nextPage) }
                .getOrElse { error ->
                    errors += error.message ?: error::class.java.simpleName
                    break
                }
            comments += page.items.mapNotNull { it.toExtractedComment() }
            errors += page.errors.map { it.message ?: it::class.java.simpleName }
            nextPage = page.nextPage.takeIf { page.hasNextPage() }
        }
        return OnlineCommentsPage(
            comments = comments.take(maxComments),
            commentsDisabled = info.isCommentsDisabled,
            extractionErrors = errors,
            continuation = nextPage?.toContinuation(),
        )
    }

    override fun fetchMoreComments(url: String, continuation: String, maxComments: Int): OnlineCommentsPage {
        NewPipeInitializer.ensureInitialized(client)
        val page = runCatching { CommentsInfo.getMoreItems(service.extractor, url, continuation.toPage()) }
            .getOrElse { error ->
                return OnlineCommentsPage(
                    comments = emptyList(),
                    commentsDisabled = false,
                    extractionErrors = listOf(error.message ?: error::class.java.simpleName),
                )
            }
        return OnlineCommentsPage(
            comments = page.items.mapNotNull { it.toExtractedComment() }.take(maxComments),
            commentsDisabled = false,
            extractionErrors = page.errors.map { it.message ?: it::class.java.simpleName },
            continuation = page.nextPage.takeIf { page.hasNextPage() }?.toContinuation(),
        )
    }
}

private val OnlineCommentService.extractor: StreamingService
    get() = when (this) {
        OnlineCommentService.YOUTUBE -> ServiceList.YouTube
        OnlineCommentService.SOUNDCLOUD -> ServiceList.SoundCloud
    }

@Serializable
private data class PageToken(
    val url: String? = null,
    val id: String? = null,
    val ids: List<String> = emptyList(),
    val cookies: Map<String, String> = emptyMap(),
    val body: String? = null,
)

private val pageTokenJson = Json { ignoreUnknownKeys = true }

private fun Page.toContinuation(): String {
    val token = PageToken(
        url = url,
        id = id,
        ids = ids.orEmpty(),
        cookies = cookies.orEmpty(),
        body = body?.let(Base64.getEncoder()::encodeToString),
    )
    return pageTokenJson.encodeToString(PageToken.serializer(), token)
}

private fun String.toPage(): Page {
    val token = runCatching { pageTokenJson.decodeFromString(PageToken.serializer(), this) }
        .getOrDefault(PageToken(url = this))
    return Page(
        token.url,
        token.id,
        token.ids,
        token.cookies,
        token.body?.let(Base64.getDecoder()::decode),
    )
}

private fun CommentsInfoItem.toExtractedComment(): OnlineComment? {
    val rawBody = commentText.content.trim()
    if (rawBody.isBlank()) return null
    val body = rawBody.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
        .trim()

    val positionMs = streamPosition
        .takeIf { it != CommentsInfoItem.NO_STREAM_POSITION && it >= 0 }
        ?.times(1_000L)
    val avatarUrl = uploaderAvatars.maxByOrNull { it.width }?.url?.takeIf(String::isNotBlank)
        ?: YouTubeCommentAvatars.forChannelUrl(uploaderUrl).orEmpty()
    val upscaledAvatarUrl = YouTubeMusicParser.upscaleThumbnailUrl(avatarUrl).orEmpty()
    val fullAvatarUrl = when {
        upscaledAvatarUrl.isBlank() -> ""
        upscaledAvatarUrl.startsWith("//") -> "https:$upscaledAvatarUrl"
        !upscaledAvatarUrl.startsWith("http") -> "https://$upscaledAvatarUrl"
        else -> upscaledAvatarUrl
    }

    val postedAt = uploadDate?.instant?.toString() ?: textualUploadDate.orEmpty()
    val formattedDate = try {
        if (postedAt.contains('T')) {
            val instant = java.time.Instant.parse(postedAt)
            val dateTime = java.time.LocalDateTime.ofInstant(instant, java.time.ZoneId.systemDefault())
            val month = dateTime.month.name.lowercase()
            "${dateTime.year} ${dateTime.dayOfMonth} $month"
        } else postedAt
    } catch (e: Exception) {
        postedAt
    }

    return OnlineComment(
        author = uploaderName?.trim()?.removePrefix("@").orEmpty().ifBlank { "Unknown" },
        text = body,
        avatarUrl = fullAvatarUrl,
        postedAt = formattedDate,
        streamPositionMs = positionMs,
    )
}
