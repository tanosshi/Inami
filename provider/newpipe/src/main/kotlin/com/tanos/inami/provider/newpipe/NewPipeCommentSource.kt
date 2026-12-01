package com.tanos.inami.provider.newpipe

import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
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

    override fun fetchComments(url: String): OnlineCommentsPage {
        NewPipeInitializer.ensureInitialized(client)
        val info = CommentsInfo.getInfo(service.extractor, url)
        return OnlineCommentsPage(
            comments = info.relatedItems.mapNotNull { it.toExtractedComment() },
            commentsDisabled = info.isCommentsDisabled,
            extractionErrors = info.errors.map { it.message ?: it::class.java.simpleName },
        )
    }
}

private val OnlineCommentService.extractor: StreamingService
    get() = when (this) {
        OnlineCommentService.YOUTUBE -> ServiceList.YouTube
        OnlineCommentService.SOUNDCLOUD -> ServiceList.SoundCloud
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
