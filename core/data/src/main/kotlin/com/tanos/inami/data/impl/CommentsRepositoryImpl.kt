package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.CommentSyncBackend
import com.tanos.inami.data.CommentsRepository
import com.tanos.inami.data.internal.toModel
import com.tanos.inami.database.CommentDao
import com.tanos.inami.database.CommentEntity
import com.tanos.inami.model.TrackComment
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class CommentsRepositoryImpl @Inject constructor(
    private val dao: CommentDao,
    private val backend: CommentSyncBackend,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : CommentsRepository {

    override fun observeComments(trackId: Long): Flow<List<TrackComment>> =
        dao.commentsForTrack(trackId).map { rows -> rows.map { it.toModel() } }

    override suspend fun addComment(
        trackId: Long,
        positionMs: Long,
        author: String,
        body: String,
    ): Long = withContext(ioDispatcher) {
        dao.insert(
            CommentEntity(
                trackId = trackId,
                positionMs = positionMs,
                body = body,
                author = author,
                createdAtSec = Instant.now().epochSecond,
                remoteId = null,
                synced = false,
            ),
        )
    }

    override suspend fun deleteComment(commentId: Long) = withContext(ioDispatcher) {
        dao.delete(commentId)
    }

    override suspend fun syncNow(): Int = withContext(ioDispatcher) {
        if (!backend.isConfigured) return@withContext 0
        var pushed = 0
        for (entity in dao.unsynced()) {
            val remoteId = backend.push(entity.toModel())
            if (remoteId != null) {
                dao.markSynced(entity.id, remoteId)
                pushed++
            }
        }
        pushed
    }
}
