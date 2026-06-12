package com.tanos.inami.data

import com.tanos.inami.model.TrackComment
import kotlinx.coroutines.flow.Flow

interface CommentsRepository {
    fun observeComments(trackId: Long): Flow<List<TrackComment>>

    suspend fun addComment(trackId: Long, positionMs: Long, author: String, body: String): Long

    suspend fun deleteComment(commentId: Long)

    suspend fun syncNow(): Int
}

interface CommentSyncBackend {
    val isConfigured: Boolean

    suspend fun push(comment: TrackComment): String?

    suspend fun pull(trackId: Long): List<TrackComment>
}

class LocalOnlyCommentSync : CommentSyncBackend {
    override val isConfigured: Boolean = false

    override suspend fun push(comment: TrackComment): String? = null

    override suspend fun pull(trackId: Long): List<TrackComment> = emptyList()
}
