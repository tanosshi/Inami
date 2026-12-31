package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import com.tanos.inami.data.scan.DuplicateHiding

@Singleton
internal class RecyclingBinRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    @param:LocalBackend private val playerController: Lazy<PlayerController>,
    private val workManager: Lazy<WorkManager>,
    private val duplicates: Lazy<DuplicateHiding>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : RecyclingBinRepository {

    override fun observeRecycled(): Flow<List<Song>> =
        songDao.observeRecycled().map { rows -> rows.map { it.toSong() } }

    override suspend fun recycle(songIds: List<Long>): Boolean = withContext(ioDispatcher) {
        if (songIds.isNotEmpty()) {
            val now = nowSec()
            changingCopies(songIds) { songDao.recycle(it, now) }
            playerController.get().removeRecycledSongs(songIds.toSet())
            PlaybackHaptics.playDeleteItem(context)
            true
        } else false
    }

    override suspend fun restore(songIds: List<Long>): Unit = withContext(ioDispatcher) {
        songIds.chunked(BIND_CHUNK).forEach { songDao.restore(it) }
        duplicates.get().recheck()
    }

    override suspend fun purge(songIds: List<Long>): Unit = withContext(ioDispatcher) {
        purgeRows(songIds)
    }

    private suspend fun purgeRows(songIds: List<Long>) = changingCopies(songIds) { songDao.purgeRecycled(it) }

    /** When the visible copy of a song goes, another one that was hidden behind it takes its place. */
    private suspend fun changingCopies(songIds: List<Long>, change: suspend (List<Long>) -> Unit) {
        val chunks = songIds.chunked(BIND_CHUNK)
        val hidesCopies = chunks.any { songDao.hasHiddenCopies(it) }
        chunks.forEach { change(it) }
        if (hidesCopies) duplicates.get().recheck()
    }

    override suspend fun deleteFromDevice(songIds: List<Long>): SystemDeleteOutcome =
        withContext(ioDispatcher) {
            val rows = songIds.mapNotNull { songDao.getById(it) }
            val deleted = mutableListOf<Long>()
            val failed = mutableListOf<Long>()
            val consents = mutableListOf<MediaDeleteTarget>()

            for (row in rows) {
                when {
                    row.mediaUri.startsWith(MEDIA_STORE_URI_PREFIX) -> {
                        val uri = Uri.parse(row.mediaUri)
                        if (isMediaStoreItem(uri)) {
                            consents += MediaDeleteTarget(row.id, uri)
                        } else {
                            // The file is already gone, and a stale id makes the batch delete request
                            // fail for every song in it.
                            Log.w(TAG, "Purging stale MediaStore row: $uri")
                            purgeRows(listOf(row.id))
                            deleted += row.id
                        }
                    }
                    deleteNonMediaStoreFile(row) -> {
                        purgeRows(listOf(row.id))
                        deleted += row.id
                    }
                    else -> {
                        // The SAF tree grant is gone, so DocumentsContract cannot delete the document.
                        // The same file still has a MediaStore row, which the system can delete after consent.
                        val fallback = runCatching { Uri.parse(row.mediaUri) }
                            .getOrNull()
                            ?.takeIf { it.scheme == "content" }
                            ?.let(::resolveMediaStoreUri)
                        if (fallback != null) consents += MediaDeleteTarget(row.id, fallback) else failed += row.id
                    }
                }
            }

            if (deleted.isNotEmpty()) playerController.get().removeRecycledSongs(deleted.toSet())
            if (consents.isEmpty()) return@withContext SystemDeleteOutcome.Completed(deleted, failed)
            consents.forEach { pendingDeleteUris[it.id] = it.uri }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val batch = deleteRequestSender(consents)
                if (batch != null) {
                    return@withContext SystemDeleteOutcome.RequiresConsent(
                        intentSender = batch,
                        pendingIds = consents.map { it.id },
                        remainingIds = emptyList(),
                        deletedIds = deleted,
                        failedIds = failed,
                    )
                }
                // The system rejects the whole request for a single unowned or stale uri, so retry one
                // song at a time and drop only the ids it refuses.
                val retry = ArrayDeque(consents)
                while (retry.isNotEmpty()) {
                    val target = retry.removeFirst()
                    val sender = deleteRequestSender(listOf(target))
                    if (sender != null) {
                        return@withContext SystemDeleteOutcome.RequiresConsent(
                            intentSender = sender,
                            pendingIds = listOf(target.id),
                            remainingIds = retry.map { it.id },
                            deletedIds = deleted,
                            failedIds = failed,
                        )
                    }
                    Log.w(TAG, "System refused delete request for ${target.uri}")
                    pendingDeleteUris.remove(target.id)
                    failed += target.id
                }
                return@withContext SystemDeleteOutcome.Completed(deleted, failed)
            }

            // API 26-29: delete directly; API 29 raises RecoverableSecurityException per item.
            val queue = ArrayDeque(consents)
            while (queue.isNotEmpty()) {
                val target = queue.removeFirst()
                try {
                    if (context.contentResolver.delete(target.uri, null, null) > 0 || !isMediaStoreItem(target.uri)) {
                        purgeRows(listOf(target.id))
                        deleted += target.id
                    } else {
                        failed += target.id
                    }
                } catch (security: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && security is RecoverableSecurityException) {
                        if (deleted.isNotEmpty()) playerController.get().removeRecycledSongs(deleted.toSet())
                        return@withContext SystemDeleteOutcome.RequiresConsent(
                            intentSender = security.userAction.actionIntent.intentSender,
                            pendingIds = listOf(target.id),
                            remainingIds = queue.map { it.id },
                            deletedIds = deleted,
                            failedIds = failed,
                        )
                    }
                    failed += target.id
                }
            }
            SystemDeleteOutcome.Completed(deleted, failed).also {
                if (deleted.isNotEmpty()) {
                    playerController.get().removeRecycledSongs(deleted.toSet())
                    PlaybackHaptics.playDeleteItem(context)
                }
            }
        }

    override suspend fun onDeleteConsent(songIds: List<Long>, granted: Boolean): List<Long> =
        withContext(ioDispatcher) {
            if (!granted || songIds.isEmpty()) {
                songIds.forEach(pendingDeleteUris::remove)
                return@withContext emptyList()
            }
            val failed = mutableListOf<Long>()
            val purged = mutableSetOf<Long>()
            for (id in songIds) {
                val row = songDao.getById(id) ?: continue
                val uri = pendingDeleteUris.remove(id) ?: Uri.parse(row.mediaUri)
                // On API 29 consent grants access; the delete itself must be retried by the app.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && !deleteMediaStoreItem(uri)) {
                    failed += id
                    continue
                }
                purgeRows(listOf(id))
                purged += id
            }
            if (purged.isNotEmpty()) {
                playerController.get().removeRecycledSongs(purged)
                PlaybackHaptics.playDeleteItem(context)
            }
            failed
        }

    /** True when the file is gone, also when it was gone before. */
    private fun deleteMediaStoreItem(uri: Uri): Boolean {
        val removed = runCatching { context.contentResolver.delete(uri, null, null) }
            .onFailure { Log.w(TAG, "Couldn't delete $uri", it) }
            .getOrDefault(0)
        return removed > 0 || !isMediaStoreItem(uri)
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
                        purgeRows(listOf(row.id))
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
                val error = result.exceptionOrNull()
                if (error is SecurityException) {
                    Log.w(TAG, "SAF delete denied, folder grant missing: $uri")
                }
                result.getOrDefault(false) || error is FileNotFoundException || (error !is SecurityException && isGoneFromFolder(uri))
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

    /** Android reports a missing file in several ways. It is gone when its folder still opens and the file doesn't. */
    private fun isGoneFromFolder(uri: Uri): Boolean {
        fun opens(document: Uri) = runCatching {
            context.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                ?.use { it.moveToFirst() }
        }.getOrNull() == true
        val folder = runCatching { DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)) }
            .getOrNull() ?: return false
        return opens(folder) && !opens(uri)
    }

    private fun deleteRequestSender(targets: List<MediaDeleteTarget>): IntentSender? = runCatching {
        MediaStore.createDeleteRequest(context.contentResolver, targets.map { it.uri }).intentSender
    }.getOrNull()

    /** False only when the provider answered and the row is gone; an unknown answer keeps the row. */
    private fun isMediaStoreItem(uri: Uri): Boolean = runCatching {
        val cursor = context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)
            ?: return@runCatching true
        cursor.use { it.moveToFirst() }
    }.getOrDefault(true)

    /**
     * Maps a SAF document under primary storage back to the MediaStore row the system can delete after
     * consent, so a revoked folder grant no longer makes the file undeletable.
     */
    private fun resolveMediaStoreUri(uri: Uri): Uri? {
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        if (documentId.substringBefore(':') != "primary") return null
        val path = documentId.substringAfter(':')
        val name = path.substringAfterLast('/')
        val parent = path.substringBeforeLast('/', missingDelimiterValue = "")
        val selection: String
        val selectionArgs: Array<String>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} = ?"
            selectionArgs = arrayOf(name, if (parent.isEmpty()) "" else "$parent/")
        } else {
            selection = "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.DATA} = ?"
            selectionArgs = arrayOf(name, Environment.getExternalStorageDirectory().absolutePath + "/" + path)
        }
        return runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID),
                selection,
                selectionArgs,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon().appendPath(cursor.getLong(0).toString()).build()
            }
        }.getOrNull()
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

    /** Song row plus the exact URI a pending system consent will delete. */
    private data class MediaDeleteTarget(val id: Long, val uri: Uri)

    private val pendingDeleteUris = ConcurrentHashMap<Long, Uri>()

    private companion object {
        const val MEDIA_STORE_URI_PREFIX = "content://media/"
        const val TAG = "RecyclingBin"

        /** SQLite takes 999 values per statement before Android 12. */
        const val BIND_CHUNK = 900
    }
}

internal fun recyclingCutoffSec(nowSec: Long, retentionDays: Int): Long =
    nowSec - retentionDays.coerceAtLeast(0).toLong() * 86_400L
