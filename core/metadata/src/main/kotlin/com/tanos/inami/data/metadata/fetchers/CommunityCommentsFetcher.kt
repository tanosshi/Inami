package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.data.CommunityCommentsFetchResult
import com.tanos.inami.data.CommentServiceAttempt
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.network.comments.OnlineCommentCandidate
import com.tanos.inami.network.comments.OnlineCommentService
import com.tanos.inami.network.comments.OnlineCommentSource
import com.tanos.inami.network.comments.OnlineCommentsPage
import com.tanos.inami.data.metadata.sources.ShoutboxFetchResult
import okhttp3.HttpUrl.Companion.toHttpUrl
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch

internal interface OnlineCommentGateway {
    fun supports(service: OnlineCommentService): Boolean

    fun search(
        service: OnlineCommentService,
        query: String,
        limit: Int,
    ): List<OnlineCommentCandidate>

    fun fetchComments(service: OnlineCommentService, url: String): OnlineCommentsPage
}

internal class ContributedCommentGateway(sources: Collection<OnlineCommentSource>) : OnlineCommentGateway {
    private val byService = sources.associateBy { it.service }

    override fun supports(service: OnlineCommentService): Boolean = service in byService

    override fun search(
        service: OnlineCommentService,
        query: String,
        limit: Int,
    ): List<OnlineCommentCandidate> = source(service).search(query, limit)

    override fun fetchComments(service: OnlineCommentService, url: String): OnlineCommentsPage =
        source(service).fetchComments(url)

    private fun source(service: OnlineCommentService): OnlineCommentSource =
        byService[service] ?: error("${service.name.lowercase()} comments aren't part of this build")
}

internal fun interface LastFmCommentGateway {
    fun fetch(artist: String, title: String): ShoutboxFetchResult
}

class CommunityCommentsFetcher internal constructor(
    private val online: OnlineCommentGateway,
    private val lastFm: LastFmCommentGateway?,
) {
    fun fetch(
        artist: String,
        title: String,
        sourceUrl: String? = null,
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): CommunityCommentsFetchResult {
        if (artist.isBlank() || title.isBlank()) {
            return CommunityCommentsFetchResult(
                comments = emptyList(),
                completed = false,
                attempts = listOf(CommentServiceAttempt(COMMENTS_SERVICE, false, "artist or title was blank")),
            )
        }

        val youtube = if (online.supports(OnlineCommentService.YOUTUBE) && (enabledOptions == null || MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in enabledOptions)) {
            fetchYouTube(artist, title, sourceUrl)
        } else null
        val soundCloud = if (online.supports(OnlineCommentService.SOUNDCLOUD) && (enabledOptions == null || MetadataEnricherOption.COMMENTS_SOUNDCLOUD in enabledOptions)) {
            fetchSoundCloud(artist, title)
        } else null
        val lastFm = if (this.lastFm != null && (enabledOptions == null || MetadataEnricherOption.COMMENTS_LAST_FM in enabledOptions)) {
            fetchLastFm(artist, title)
        } else null

        val results = listOfNotNull(youtube, soundCloud, lastFm)
        val attempts = results.map { it.attempt }
        val allComments = results.flatMap { it.comments }
            .distinctBy { it.user.lowercase() to it.text.lowercase().trim() }

        return CommunityCommentsFetchResult(
            comments = allComments,
            completed = allComments.isNotEmpty(),
            source = "Community",
            attempts = attempts,
            providerComments = buildMap {
                results.forEach { result ->
                    if (result.comments.isNotEmpty()) put(result.provider, result.comments)
                }
            },
        )
    }

    fun fetchIncremental(
        artist: String,
        title: String,
        sourceUrl: String? = null,
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): Flow<CommunityCommentsFetchResult> = channelFlow {
        if (artist.isBlank() || title.isBlank()) {
            send(
                CommunityCommentsFetchResult(
                    comments = emptyList(),
                    completed = false,
                    attempts = listOf(CommentServiceAttempt(COMMENTS_SERVICE, false, "artist or title was blank")),
                )
            )
            return@channelFlow
        }

        val providers = mutableListOf<suspend () -> ProviderResult?>()
        if (online.supports(OnlineCommentService.YOUTUBE) && (enabledOptions == null || MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in enabledOptions)) {
            providers.add { fetchYouTube(artist, title, sourceUrl) }
        }
        if (online.supports(OnlineCommentService.SOUNDCLOUD) && (enabledOptions == null || MetadataEnricherOption.COMMENTS_SOUNDCLOUD in enabledOptions)) {
            providers.add { fetchSoundCloud(artist, title) }
        }
        if (lastFm != null && (enabledOptions == null || MetadataEnricherOption.COMMENTS_LAST_FM in enabledOptions)) {
            providers.add { fetchLastFm(artist, title) }
        }

        val accumulatedComments = mutableListOf<EnrichedComment>()
        val accumulatedGroups = mutableMapOf<CommentProvider, List<EnrichedComment>>()
        val accumulatedAttempts = mutableListOf<CommentServiceAttempt>()

        providers.forEach { provider ->
            launch {
                val result = provider()
                if (result != null) {
                    synchronized(accumulatedComments) {
                        accumulatedComments.addAll(result.comments)
                        if (result.comments.isNotEmpty()) {
                            accumulatedGroups[result.provider] = result.comments
                        }
                        accumulatedAttempts.add(result.attempt)
                    }
                    send(
                        CommunityCommentsFetchResult(
                            comments = accumulatedComments.distinctBy { it.user.lowercase() to it.text.lowercase().trim() },
                            completed = true,
                            source = "Community",
                            attempts = accumulatedAttempts.toList(),
                            providerComments = accumulatedGroups.toMap(),
                            isIncremental = true
                        )
                    )
                }
            }
        }
    }

    private fun fetchYouTube(artist: String, title: String, sourceUrl: String?): ProviderResult {
        val details = mutableListOf<String>()
        val directUrl = sourceUrl?.takeIf { it.isYouTubeUrl() }
        if (directUrl != null) {
            val direct = fetchCandidate(OnlineCommentService.YOUTUBE, directUrl, "stream URL", details)
            if (direct.isNotEmpty()) return ProviderResult(YOUTUBE_SERVICE, direct, details.successDetail())
        }

        val candidates = runCatching {
            online.search(OnlineCommentService.YOUTUBE, "$artist $title", SEARCH_RESULT_LIMIT)
        }.getOrElse { error ->
            details += "search failed: ${error.shortMessage()}"
            return ProviderResult(YOUTUBE_SERVICE, emptyList(), details.joinToString("; "))
        }
        if (candidates.isEmpty()) details += "search returned no results"

        candidates.getOrNull(0)?.let { candidate ->
            val comments = fetchCandidate(OnlineCommentService.YOUTUBE, candidate.url, "result 1", details)
            if (comments.isNotEmpty()) return ProviderResult(YOUTUBE_SERVICE, comments, details.successDetail())
        }
        candidates.getOrNull(1)?.let { candidate ->
            val score = youtubeMatchScore(artist, title, candidate)
            if (score > MINIMUM_MATCH_SCORE) {
                val comments = fetchCandidate(OnlineCommentService.YOUTUBE, candidate.url, "result 2", details)
                if (comments.isNotEmpty()) return ProviderResult(YOUTUBE_SERVICE, comments, details.successDetail())
            } else {
                details += "result 2 skipped (${score.asPercent()} match)"
            }
        }
        return ProviderResult(YOUTUBE_SERVICE, emptyList(), details.ifEmpty { listOf("no comments") }.joinToString("; "))
    }

    private fun fetchSoundCloud(artist: String, title: String): ProviderResult {
        val details = mutableListOf<String>()
        val candidates = runCatching {
            online.search(OnlineCommentService.SOUNDCLOUD, "$artist $title", SEARCH_RESULT_LIMIT)
        }.getOrElse { error ->
            details += "search failed: ${error.shortMessage()}"
            return ProviderResult(SOUNDCLOUD_SERVICE, emptyList(), details.joinToString("; "))
        }
        if (candidates.isEmpty()) details += "search returned no results"

        candidates.take(SEARCH_RESULT_LIMIT).forEachIndexed { index, candidate ->
            val score = soundCloudTitleMatchScore(title, candidate)
            if (score > MINIMUM_MATCH_SCORE) {
                val comments = fetchCandidate(
                    OnlineCommentService.SOUNDCLOUD,
                    candidate.url,
                    "result ${index + 1}",
                    details,
                )
                if (comments.isNotEmpty()) {
                    return ProviderResult(SOUNDCLOUD_SERVICE, comments, details.successDetail())
                }
            } else {
                details += "result ${index + 1} skipped (${score.asPercent()} title match)"
            }
        }
        return ProviderResult(SOUNDCLOUD_SERVICE, emptyList(), details.ifEmpty { listOf("no comments") }.joinToString("; "))
    }

    private fun fetchLastFm(artist: String, title: String): ProviderResult {
        val gateway = lastFm ?: return ProviderResult(LAST_FM_SERVICE, emptyList(), "not part of this build")
        val result = runCatching { gateway.fetch(artist, title) }
            .getOrElse { error ->
                return ProviderResult(LAST_FM_SERVICE, emptyList(), "failed: ${error.shortMessage()}")
            }
        val detail = when {
            result.comments.isNotEmpty() -> "${result.comments.size} comments"
            result.diagnostic != null -> result.diagnostic
            else -> "no comments"
        }
        return ProviderResult(LAST_FM_SERVICE, result.comments, detail)
    }

    private fun fetchCandidate(
        service: OnlineCommentService,
        url: String,
        label: String,
        details: MutableList<String>,
    ): List<EnrichedComment> {
        val provider = if (service == OnlineCommentService.YOUTUBE) YOUTUBE_SERVICE else SOUNDCLOUD_SERVICE
        val page = runCatching { online.fetchComments(service, url) }
            .getOrElse { error ->
                details += "$label failed: ${error.shortMessage()}"
                return emptyList()
            }
        val comments = page.comments.map { comment ->
            EnrichedComment(
                provider = provider,
                user = comment.author.unescapeHtml(),
                text = comment.text.unescapeHtml(),
                profile = comment.avatarUrl,
                date = comment.postedAt,
                streamPositionMs = comment.streamPositionMs,
            )
        }
        details += when {
            comments.isNotEmpty() -> "$label: ${comments.size} comments"
            page.commentsDisabled -> "$label: comments disabled"
            page.extractionErrors.isNotEmpty() -> "$label: ${page.extractionErrors.joinToString()}"
            else -> "$label: no comments"
        }
        return comments
    }

    private data class ProviderResult(
        val service: String,
        val comments: List<EnrichedComment>,
        val detail: String,
    ) {
        val attempt: CommentServiceAttempt
            get() = CommentServiceAttempt(service, comments.isNotEmpty(), detail)

        val provider: CommentProvider
            get() = when (service) {
                YOUTUBE_SERVICE -> CommentProvider.YOUTUBE
                SOUNDCLOUD_SERVICE -> CommentProvider.SOUNDCLOUD
                else -> CommentProvider.LAST_FM
            }
    }

    companion object {
        const val YOUTUBE_SERVICE = "YouTube"
        const val SOUNDCLOUD_SERVICE = "SoundCloud"
        const val LAST_FM_SERVICE = "Last.fm"
        const val COMMENTS_SERVICE = "Comments"
        const val MINIMUM_MATCH_SCORE = 0.70
        const val SEARCH_RESULT_LIMIT = 2

        internal fun youtubeMatchScore(
            artist: String,
            title: String,
            candidate: OnlineCommentCandidate,
        ): Double = metaSimilarity(
            "$artist $title".forCommentMatch(),
            "${candidate.uploader} ${candidate.title}".forCommentMatch(),
        )

        internal fun soundCloudTitleMatchScore(
            title: String,
            candidate: OnlineCommentCandidate,
        ): Double = metaSimilarity(title.forCommentMatch(), candidate.title.forCommentMatch())
    }
}

private fun String.forCommentMatch(): String = lowercase()
    .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
    .replace(Regex("\\b(official|audio|video|lyrics?|visuali[sz]er|topic|vevo)\\b"), " ")
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
    .trim()
    .replace(Regex("\\s+"), " ")

private fun String.isYouTubeUrl(): Boolean = runCatching {
    val host = toHttpUrl().host.lowercase()
    host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
}.getOrDefault(false)

private fun Throwable.shortMessage(): String = message?.take(160) ?: javaClass.simpleName

private fun Double.asPercent(): String = "%.0f%%".format(this * 100.0)

private fun List<String>.successDetail(): String = joinToString("; ")
