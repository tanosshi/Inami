package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.data.CommunityCommentsFetchResult
import com.tanos.inami.data.CommentServiceAttempt
import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import com.tanos.inami.network.comments.OnlineComment
import com.tanos.inami.network.comments.OnlineCommentCandidate
import com.tanos.inami.network.comments.OnlineCommentService
import com.tanos.inami.network.comments.OnlineCommentSource
import com.tanos.inami.network.comments.OnlineCommentsPage
import com.tanos.inami.data.metadata.sources.ShoutboxFetchResult
import okhttp3.HttpUrl.Companion.toHttpUrl
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

internal interface OnlineCommentGateway {
    fun supports(service: OnlineCommentService): Boolean

    fun search(
        service: OnlineCommentService,
        query: String,
        limit: Int,
    ): List<OnlineCommentCandidate>

    fun fetchComments(service: OnlineCommentService, url: String, maxComments: Int): OnlineCommentsPage

    fun fetchMoreComments(
        service: OnlineCommentService,
        url: String,
        continuation: String,
        maxComments: Int,
    ): OnlineCommentsPage
}

internal class ContributedCommentGateway(sources: Collection<OnlineCommentSource>) : OnlineCommentGateway {
    private val byService = sources.associateBy { it.service }

    override fun supports(service: OnlineCommentService): Boolean = service in byService

    override fun search(
        service: OnlineCommentService,
        query: String,
        limit: Int,
    ): List<OnlineCommentCandidate> = source(service).search(query, limit)

    override fun fetchComments(service: OnlineCommentService, url: String, maxComments: Int): OnlineCommentsPage =
        source(service).fetchComments(url, maxComments)

    override fun fetchMoreComments(
        service: OnlineCommentService,
        url: String,
        continuation: String,
        maxComments: Int,
    ): OnlineCommentsPage = source(service).fetchMoreComments(url, continuation, maxComments)

    private fun source(service: OnlineCommentService): OnlineCommentSource =
        byService[service] ?: error("${service.name.lowercase()} comments aren't part of this build")
}

internal fun interface LastFmCommentGateway {
    suspend fun fetch(artist: String, title: String): ShoutboxFetchResult
}

class CommunityCommentsFetcher internal constructor(
    private val online: OnlineCommentGateway,
    private val lastFm: LastFmCommentGateway?,
    private val health: SourceHealthGate = SourceHealthGate.None,
) {
    suspend fun fetch(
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

        val configured = configuredServices(artist, title, sourceUrl, enabledOptions)
        val active = configured
            .filter { health.status(HEALTH_AREA, it.first) != SourceHealthStatus.OFF }
            .ifEmpty { configured }
            .sortedBy { if (health.status(HEALTH_AREA, it.first) == SourceHealthStatus.SLOWED) 1 else 0 }
            .mapTo(HashSet()) { it.first }
        val youtube = if (YOUTUBE_SERVICE in active) fetchYouTube(artist, title, sourceUrl) else null
        val soundCloud = if (SOUNDCLOUD_SERVICE in active) fetchSoundCloud(artist, title) else null
        val lastFm = if (LAST_FM_SERVICE in active) fetchLastFm(artist, title) else null

        val results = listOfNotNull(youtube, soundCloud, lastFm)
        reportOutcomes(results)
        val attempts = results.map { it.attempt }
        val allComments = results.flatMap { it.comments }
            .distinctBy { it.user.lowercase() to it.text.lowercase().trim() }
        rememberPending(artist, title, results)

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
            continuations = results.continuations(),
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

        val configured = configuredServices(artist, title, sourceUrl, enabledOptions)
        val providers = configured
            .filter { health.status(HEALTH_AREA, it.first) != SourceHealthStatus.OFF }
            .ifEmpty { configured }
            .sortedBy { if (health.status(HEALTH_AREA, it.first) == SourceHealthStatus.SLOWED) 1 else 0 }

        val accumulatedComments = mutableListOf<EnrichedComment>()
        val accumulatedGroups = mutableMapOf<CommentProvider, List<EnrichedComment>>()
        val accumulatedAttempts = mutableListOf<CommentServiceAttempt>()
        val accumulatedContinuations = mutableMapOf<CommentProvider, String>()
        val outcomes = java.util.Collections.synchronizedMap(mutableMapOf<String, SourceOutcome>())

        val jobs = providers.map { (service, provider) ->
            launch {
                if (health.status(HEALTH_AREA, service) == SourceHealthStatus.SLOWED) delay(COMMENT_SLOWED_HEAD_START_MS)
                val result = provider()
                if (result != null) {
                    outcomes[service] = if (result.comments.isNotEmpty()) SourceOutcome.USEFUL else SourceOutcome.EMPTY
                    synchronized(accumulatedComments) {
                        accumulatedComments.addAll(result.comments)
                        if (result.comments.isNotEmpty()) {
                            accumulatedGroups[result.provider] = result.comments
                        }
                        accumulatedAttempts.add(result.attempt)
                        result.continuation?.let { accumulatedContinuations[result.provider] = it }
                    }
                    rememberPending(artist, title, listOfNotNull(result.takeIf { it.continuation != null }))
                    send(
                        CommunityCommentsFetchResult(
                            comments = accumulatedComments.distinctBy { it.user.lowercase() to it.text.lowercase().trim() },
                            completed = true,
                            source = "Community",
                            attempts = accumulatedAttempts.toList(),
                            providerComments = accumulatedGroups.toMap(),
                            isIncremental = true,
                            continuations = accumulatedContinuations.toMap(),
                        )
                    )
                }
            }
        }
        jobs.joinAll()
        if (outcomes.isNotEmpty()) health.reportRace(HEALTH_AREA, outcomes.toMap())
    }

    private fun configuredServices(
        artist: String,
        title: String,
        sourceUrl: String?,
        enabledOptions: Set<MetadataEnricherOption>?,
    ): List<Pair<String, suspend () -> ProviderResult?>> = buildList {
        if (online.supports(OnlineCommentService.YOUTUBE) &&
            (enabledOptions == null || MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in enabledOptions)
        ) {
            add(YOUTUBE_SERVICE to { fetchYouTube(artist, title, sourceUrl) })
        }
        if (online.supports(OnlineCommentService.SOUNDCLOUD) &&
            (enabledOptions == null || MetadataEnricherOption.COMMENTS_SOUNDCLOUD in enabledOptions)
        ) {
            add(SOUNDCLOUD_SERVICE to { fetchSoundCloud(artist, title) })
        }
        if (lastFm != null && (enabledOptions == null || MetadataEnricherOption.COMMENTS_LAST_FM in enabledOptions)) {
            add(LAST_FM_SERVICE to { fetchLastFm(artist, title) })
        }
    }

    private fun reportOutcomes(results: List<ProviderResult>) {
        val outcomes = results.associate { it.service to if (it.comments.isNotEmpty()) SourceOutcome.USEFUL else SourceOutcome.EMPTY }
        if (outcomes.isNotEmpty()) health.reportRace(HEALTH_AREA, outcomes)
    }

    private fun fetchYouTube(artist: String, title: String, sourceUrl: String?): ProviderResult {
        val details = mutableListOf<String>()
        val directUrl = sourceUrl?.takeIf { it.isYouTubeUrl() }
        if (directUrl != null) {
            val direct = fetchCandidate(OnlineCommentService.YOUTUBE, directUrl, "stream URL", details, COMMENTS_PER_LOAD)
            if (direct.comments.isNotEmpty()) {
                return ProviderResult(YOUTUBE_SERVICE, direct.comments, details.successDetail(), directUrl, direct.continuation)
            }
        }

        val candidates = runCatching {
            online.search(OnlineCommentService.YOUTUBE, "$artist $title", SEARCH_RESULT_LIMIT)
        }.getOrElse { error ->
            details += "search failed: ${error.shortMessage()}"
            return ProviderResult(YOUTUBE_SERVICE, emptyList(), details.joinToString("; "))
        }
        if (candidates.isEmpty()) details += "search returned no results"

        candidates.getOrNull(0)?.let { candidate ->
            val comments = fetchCandidate(OnlineCommentService.YOUTUBE, candidate.url, "result 1", details, COMMENTS_PER_LOAD)
            if (comments.comments.isNotEmpty()) {
                return ProviderResult(YOUTUBE_SERVICE, comments.comments, details.successDetail(), candidate.url, comments.continuation)
            }
        }
        candidates.getOrNull(1)?.let { candidate ->
            val score = youtubeMatchScore(artist, title, candidate)
            if (score > MINIMUM_MATCH_SCORE) {
                val comments = fetchCandidate(OnlineCommentService.YOUTUBE, candidate.url, "result 2", details, COMMENTS_PER_LOAD)
                if (comments.comments.isNotEmpty()) {
                    return ProviderResult(YOUTUBE_SERVICE, comments.comments, details.successDetail(), candidate.url, comments.continuation)
                }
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
                val fetched = fetchCandidate(
                    OnlineCommentService.SOUNDCLOUD,
                    candidate.url,
                    "result ${index + 1}",
                    details,
                    COMMENTS_PER_LOAD,
                )
                if (fetched.comments.isNotEmpty()) {
                    return ProviderResult(
                        SOUNDCLOUD_SERVICE,
                        fetched.comments,
                        details.successDetail(),
                        candidate.url,
                        fetched.continuation,
                    )
                }
            } else {
                details += "result ${index + 1} skipped (${score.asPercent()} title match)"
            }
        }
        return ProviderResult(SOUNDCLOUD_SERVICE, emptyList(), details.ifEmpty { listOf("no comments") }.joinToString("; "))
    }

    private suspend fun fetchLastFm(artist: String, title: String): ProviderResult {
        val gateway = lastFm ?: return ProviderResult(LAST_FM_SERVICE, emptyList(), "not part of this build")
        val result = runCatching { gateway.fetch(artist, title) }
            .getOrElse { error ->
                if (error is CancellationException) throw error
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
        maxComments: Int,
    ): CandidateFetch {
        val provider = if (service == OnlineCommentService.YOUTUBE) YOUTUBE_SERVICE else SOUNDCLOUD_SERVICE
        val page = runCatching { online.fetchComments(service, url, maxComments) }
            .getOrElse { error ->
                details += "$label failed: ${error.shortMessage()}"
                return CandidateFetch(emptyList(), null)
            }
        val comments = page.comments.map { it.toEnriched(provider) }
        details += when {
            comments.isNotEmpty() -> "$label: ${comments.size} comments"
            page.commentsDisabled -> "$label: comments disabled"
            page.extractionErrors.isNotEmpty() -> "$label: ${page.extractionErrors.joinToString()}"
            else -> "$label: no comments"
        }
        return CandidateFetch(comments, page.continuation)
    }

    private data class CandidateFetch(
        val comments: List<EnrichedComment>,
        val continuation: String?,
    )

    private data class ProviderResult(
        val service: String,
        val comments: List<EnrichedComment>,
        val detail: String,
        val sourceUrl: String? = null,
        val continuation: String? = null,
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

    private data class PendingPage(val url: String, val continuation: String?)

    private data class PendingSong(
        val pages: Map<CommentProvider, PendingPage> = emptyMap(),
        val seen: Set<String> = emptySet(),
    )

    private val pendingMore = java.util.concurrent.ConcurrentHashMap<String, PendingSong>()

    private fun rememberPending(artist: String, title: String, results: List<ProviderResult>) {
        val pages = results.mapNotNull { result ->
            val url = result.sourceUrl
            val continuation = result.continuation
            if (url == null || continuation == null) null else result.provider to PendingPage(url, continuation)
        }.toMap()
        if (pages.isEmpty() && results.none { it.comments.isNotEmpty() }) return
        val commentKeys = results.flatMap { result -> result.comments.map(::commentKey) }.toSet()
        pendingMore.merge(
            key(artist, title),
            PendingSong(pages, commentKeys),
        ) { old, new -> PendingSong(new.pages.ifEmpty { old.pages }, old.seen + new.seen) }
        trimPending()
    }

    private fun trimPending() {
        if (pendingMore.size <= PENDING_SONG_LIMIT) return
        synchronized(pendingMore) {
            while (pendingMore.size > PENDING_SONG_LIMIT) {
                pendingMore.keys.firstOrNull()?.let(pendingMore::remove) ?: break
            }
        }
    }

    private fun commentKey(comment: EnrichedComment): String =
        "${comment.provider}|${comment.user.lowercase()}|${comment.text.lowercase().trim()}"

    private fun key(artist: String, title: String): String =
        "${artist.trim().lowercase()}|${title.trim().lowercase()}"

    suspend fun loadMore(
        artist: String,
        title: String,
        sourceUrl: String? = null,
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): CommunityCommentsFetchResult {
        if (artist.isBlank() || title.isBlank()) {
            return CommunityCommentsFetchResult(emptyList(), false)
        }
        val songKey = key(artist, title)
        var pending = pendingMore[songKey] ?: PendingSong()
        val configured = configuredServices(artist, title, sourceUrl, enabledOptions)
            .mapNotNullTo(HashSet()) { (label, _) -> configuredProvider(label) }

        val groups = mutableMapOf<CommentProvider, List<EnrichedComment>>()
        val continuations = mutableMapOf<CommentProvider, String>()
        val attempts = mutableListOf<CommentServiceAttempt>()
        val seen = pending.seen.toMutableSet()

        for (provider in LOAD_ORDER) {
            if (provider !in configured) continue
            val service = serviceFor(provider)
            val label = serviceForLabel(provider)
            val page = pending.pages[provider]
                ?: PendingPage(
                    url = sourceUrl?.takeIf { provider == CommentProvider.YOUTUBE && it.isYouTubeUrl() } ?: continue,
                    continuation = null,
                )
            val fresh = mutableListOf<EnrichedComment>()
            var continuation: String? = page.continuation
            var hops = 0
            while (hops < MAX_LOAD_MORE_HOPS) {
                if (hops > 0) {
                    val next = continuation ?: run {
                        attempts += CommentServiceAttempt(label, false, "no more comments")
                        break
                    }
                    continuation = next
                }
                val fetched = runCatching { fetchOne(service, page.url, continuation) }
                    .getOrElse { error ->
                        attempts += CommentServiceAttempt(label, false, "load more failed: ${error.shortMessage()}")
                        break
                    }
                fresh += fetched.comments.map { it.toEnriched(label) }.filter { commentKey(it) !in seen }
                continuation = fetched.continuation
                hops++
                if (fresh.isNotEmpty()) break
            }
            if (continuation != null) {
                continuations[provider] = continuation
                pending = pending.copy(pages = pending.pages + (provider to PendingPage(page.url, continuation)))
            } else {
                pending = pending.copy(pages = pending.pages - provider)
            }
            if (fresh.isNotEmpty()) {
                seen += fresh.map(::commentKey)
                groups[provider] = fresh
                attempts += CommentServiceAttempt(label, true, "load more: ${fresh.size} comments")
            }
        }
        if (seen.isNotEmpty()) {
            pendingMore[songKey] = pending.copy(seen = seen)
            trimPending()
        } else {
            pendingMore.remove(songKey)
        }
        val allComments = groups.values.flatten()
        return CommunityCommentsFetchResult(
            comments = allComments,
            completed = allComments.isNotEmpty(),
            source = "Community",
            attempts = attempts,
            providerComments = groups,
            isIncremental = true,
            continuations = continuations,
        )
    }

    private fun fetchOne(
        service: OnlineCommentService,
        url: String,
        continuation: String?,
    ): OnlineCommentsPage = continuation
        ?.let { online.fetchMoreComments(service, url, it, COMMENTS_PER_LOAD) }
        ?: online.fetchComments(service, url, COMMENTS_PER_LOAD)

    private fun configuredProvider(label: String): CommentProvider? = when (label) {
        YOUTUBE_SERVICE -> CommentProvider.YOUTUBE
        SOUNDCLOUD_SERVICE -> CommentProvider.SOUNDCLOUD
        else -> null
    }

    private fun List<ProviderResult>.continuations(): Map<CommentProvider, String> =
        mapNotNull { result -> result.continuation?.let { result.provider to it } }.toMap()

    private fun serviceFor(provider: CommentProvider): OnlineCommentService = when (provider) {
        CommentProvider.YOUTUBE -> OnlineCommentService.YOUTUBE
        else -> OnlineCommentService.SOUNDCLOUD
    }

    private fun serviceForLabel(provider: CommentProvider): String = when (provider) {
        CommentProvider.YOUTUBE -> YOUTUBE_SERVICE
        else -> SOUNDCLOUD_SERVICE
    }

    private fun OnlineComment.toEnriched(provider: String): EnrichedComment = EnrichedComment(
        provider = provider,
        user = author.unescapeHtml(),
        text = text.unescapeHtml(),
        profile = avatarUrl,
        date = postedAt,
        streamPositionMs = streamPositionMs,
    )

    companion object {
        const val HEALTH_AREA = "comments"
        const val COMMENT_SLOWED_HEAD_START_MS = 600L
        const val YOUTUBE_SERVICE = "YouTube"
        const val SOUNDCLOUD_SERVICE = "SoundCloud"
        const val LAST_FM_SERVICE = "Last.fm"
        const val COMMENTS_SERVICE = "Comments"
        const val MINIMUM_MATCH_SCORE = 0.70
        const val SEARCH_RESULT_LIMIT = 2
        const val COMMENTS_PER_LOAD = 50
        const val MAX_LOAD_MORE_HOPS = 5
        const val PENDING_SONG_LIMIT = 4
        val LOAD_ORDER = listOf(CommentProvider.YOUTUBE, CommentProvider.SOUNDCLOUD)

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
