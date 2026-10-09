package com.tanos.inami.network.newpipe

import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import com.tanos.inami.data.YouTubeMusicParser

enum class NewPipeCommentService {
    YOUTUBE,
    SOUNDCLOUD,
}

data class NewPipeCommentCandidate(
    val title: String,
    val uploader: String,
    val url: String,
)

data class NewPipeExtractedComment(
    val author: String,
    val text: String,
    val avatarUrl: String,
    val postedAt: String,
    val streamPositionMs: Long?,
)

data class NewPipeCommentsPage(
    val comments: List<NewPipeExtractedComment>,
    val commentsDisabled: Boolean,
    val extractionErrors: List<String>,
)

class NewPipeCommentsClient(
    private val client: OkHttpClient,
) {
    fun search(
        service: NewPipeCommentService,
        query: String,
        limit: Int,
    ): List<NewPipeCommentCandidate> {
        NewPipeInitializer.ensureInitialized(client)
        val extractor = service.extractor.getSearchExtractor(query)
        extractor.fetchPage()
        return extractor.initialPage.items
            .asSequence()
            .filterIsInstance<StreamInfoItem>()
            .filter { it.infoType == InfoItem.InfoType.STREAM }
            .take(limit)
            .map { item ->
                NewPipeCommentCandidate(
                    title = item.name.orEmpty(),
                    uploader = item.uploaderName.orEmpty(),
                    url = item.url.orEmpty(),
                )
            }
            .filter { it.url.isNotBlank() }
            .toList()
    }

    fun fetchComments(
        service: NewPipeCommentService,
        url: String,
    ): NewPipeCommentsPage {
        NewPipeInitializer.ensureInitialized(client)
        val info = CommentsInfo.getInfo(service.extractor, url)
        return NewPipeCommentsPage(
            comments = info.relatedItems.mapNotNull { it.toExtractedComment() },
            commentsDisabled = info.isCommentsDisabled,
            extractionErrors = info.errors.map { it.message ?: it::class.java.simpleName },
        )
    }
}

private val NewPipeCommentService.extractor: StreamingService
    get() = when (this) {
        NewPipeCommentService.YOUTUBE -> ServiceList.YouTube
        NewPipeCommentService.SOUNDCLOUD -> ServiceList.SoundCloud
    }

private fun CommentsInfoItem.toExtractedComment(): NewPipeExtractedComment? {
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

    return NewPipeExtractedComment(
        author = uploaderName?.trim()?.removePrefix("@").orEmpty().ifBlank { "Unknown" },
        text = body,
        avatarUrl = fullAvatarUrl,
        postedAt = formattedDate,
        streamPositionMs = positionMs,
    )
}
