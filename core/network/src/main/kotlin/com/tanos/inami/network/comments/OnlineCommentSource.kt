package com.tanos.inami.network.comments

enum class OnlineCommentService {
    YOUTUBE,
    SOUNDCLOUD,
}

data class OnlineCommentCandidate(
    val title: String,
    val uploader: String,
    val url: String,
)

data class OnlineComment(
    val author: String,
    val text: String,
    val avatarUrl: String,
    val postedAt: String,
    val streamPositionMs: Long?,
)

data class OnlineCommentsPage(
    val comments: List<OnlineComment>,
    val commentsDisabled: Boolean,
    val extractionErrors: List<String>,
    val continuation: String? = null,
)

/** Comments from one streaming service; contributed by its provider module, so the play build has none. */
interface OnlineCommentSource {
    val service: OnlineCommentService

    fun search(query: String, limit: Int): List<OnlineCommentCandidate>

    /** Pages until at least [maxComments] are held; the last page is kept whole so the continuation stays aligned. */
    fun fetchComments(url: String, maxComments: Int): OnlineCommentsPage

    fun fetchMoreComments(url: String, continuation: String, maxComments: Int): OnlineCommentsPage
}
