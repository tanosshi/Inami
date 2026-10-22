package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import android.app.RecoverableSecurityException
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.RecyclingBinRepository.ExpiredCleanupResult
import com.tanos.inami.data.RecyclingBinRepository.SystemDeleteOutcome
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.work.RecyclingBinCleanupWorker
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.Song
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RecyclingBinRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    @param:LocalBackend private val playerController: Lazy<PlayerController>,
    private val workManager: Lazy<WorkManager>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : RecyclingBinRepository {

    override fun observeRecycled(): Flow<List<Song>> =
        songDao.observeRecycled().map { rows -> rows.map { it.toSong() } }

    override suspend fun recycle(songIds: List<Long>): Boolean = withContext(ioDispatcher) {
        if (songIds.isNotEmpty()) {
            songDao.recycle(songIds, nowSec())
            playerController.get().removeRecycledSongs(songIds.toSet())
            PlaybackHaptics.playDeleteItem(context)
            true
        } else false
    }

    override suspend fun restore(songIds: List<Long>): Unit = withContext(ioDispatcher) {
        if (songIds.isNotEmpty()) songDao.restore(songIds)
    }

    override suspend fun purge(songIds: List<Long>): Unit = withContext(ioDispatcher) {
        if (songIds.isNotEmpty()) songDao.purgeRecycled(songIds)
    }

    override suspend fun deleteFromDevice(songIds: List<Long>): SystemDeleteOutcome =
        withContext(ioDispatcher) {
            val rows = songIds.mapNotNull { songDao.getById(it) }
            val deleted = mutableListOf<Long>()
            val failed = mutableListOf<Long>()
            val mediaStoreRows = mutableListOf<SongEntity>()

            for (row in rows) {
                when {
                    row.mediaUri.startsWith(MEDIA_STORE_URI_PREFIX) -> mediaStoreRows += row
                    deleteNonMediaStoreFile(row) -> {
                        songDao.purgeRecycled(listOf(row.id))
                        deleted += row.id
                    }
                    else -> failed += row.id
                }
            }

            if (deleted.isNotEmpty()) playerController.get().removeRecycledSongs(deleted.toSet())
            if (mediaStoreRows.isEmpty()) {
                return@withContext SystemDeleteOutcome.Completed(deleted, failed)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val uris = mediaStoreRows.map { Uri.parse(it.mediaUri) }
                val sender = MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
                return@withContext SystemDeleteOutcome.RequiresConsent(
                    intentSender = sender,
                    pendingIds = mediaStoreRows.map { it.id },
                    remainingIds = emptyList(),
                )
            }

            // API 26-29: delete directly; API 29 raises RecoverableSecurityException per item.
            val queue = ArrayDeque(mediaStoreRows)
            while (queue.isNotEmpty()) {
                val row = queue.removeFirst()
                try {
                    context.contentResolver.delete(Uri.parse(row.mediaUri), null, null)
                    songDao.purgeRecycled(listOf(row.id))
                    deleted += row.id
                } catch (security: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && security is RecoverableSecurityException) {
                        return@withContext SystemDeleteOutcome.RequiresConsent(
                            intentSender = security.userAction.actionIntent.intentSender,
                            pendingIds = listOf(row.id),
                            remainingIds = queue.map { it.id },
                        )
                    }
                    failed += row.id
                }
            }
            SystemDeleteOutcome.Completed(deleted, failed).also {
                if (deleted.isNotEmpty()) {
                    playerController.get().removeRecycledSongs(deleted.toSet())
                    PlaybackHaptics.playDeleteItem(context)
                }
            }
        }

    override suspend fun onDeleteConsent(songIds: List<Long>, granted: Boolean): Unit =
        withContext(ioDispatcher) {
            if (!granted || songIds.isEmpty()) return@withContext
            var purgedAny = false
            for (id in songIds) {
                val row = songDao.getById(id) ?: continue
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    // On API 29 consent grants access; the delete itself must be retried by the app.
                    runCatching { context.contentResolver.delete(Uri.parse(row.mediaUri), null, null) }
                }
                songDao.purgeRecycled(listOf(id))
                purgedAny = true
            }
            if (purgedAny) {
                playerController.get().removeRecycledSongs(songIds.toSet())
                PlaybackHaptics.playDeleteItem(context)
            }
        }

    override suspend fun emptyExpired(retentionDays: Int): ExpiredCleanupResult =
        withContext(ioDispatcher) {
            val expired = songDao.getExpired(recyclingCutoffSec(nowSec(), retentionDays))
            var purged = 0
            var pendingMediaStore = 0
            for (row in expired) {
                when {
                    // No consent prompt is possible in the background — leave MediaStore rows in the
                    // bin (a DB-only purge would resurrect the file on the next scan).
                    row.mediaUri.startsWith(MEDIA_STORE_URI_PREFIX) -> pendingMediaStore++
                    deleteNonMediaStoreFile(row) -> {
                        songDao.purgeRecycled(listOf(row.id))
                        purged++
                    }
                }
            }
            ExpiredCleanupResult(purgedCount = purged, pendingMediaStoreCount = pendingMediaStore)
        }

    /** Delete a SAF-document or file-backed song from disk. Returns true when the file is gone. */
    private fun deleteNonMediaStoreFile(row: SongEntity): Boolean {
        val uri = runCatching { Uri.parse(row.mediaUri) }.getOrNull() ?: return true
        return when (uri.scheme) {
            "content" -> {
                val result = runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                result.getOrDefault(false) || result.exceptionOrNull() is FileNotFoundException
            }
            "file" -> {
                val file = uri.path?.let(::File) ?: return true
                runCatching { file.delete() }
                !file.exists()
            }
            // Unknown scheme (e.g. online source): nothing on disk to delete.
            else -> true
        }
    }

    override fun scheduleCleanup() {
        val request = PeriodicWorkRequestBuilder<RecyclingBinCleanupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManager.get().enqueueUniquePeriodicWork(
            RecyclingBinCleanupWorker.UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L

    private companion object {
        const val MEDIA_STORE_URI_PREFIX = "content://media/"
    }
}

internal fun recyclingCutoffSec(nowSec: Long, retentionDays: Int): Long =
    nowSec - retentionDays.coerceAtLeast(0).toLong() * 86_400L
