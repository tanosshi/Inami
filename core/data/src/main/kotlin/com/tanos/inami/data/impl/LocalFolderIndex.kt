package com.tanos.inami.data.impl

import com.tanos.inami.common.diagnostics.FakeLibrary
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.LocalFolderPaths
import com.tanos.inami.data.LocalFolderSnapshot
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongFolderSourceRow
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn

/**
 * The phone's own folders (R06). A MediaStore URI holds no path, so each song's folder comes from MediaStore (one
 * query per storage volume) or from its SAF document ID, never from URI text. Rebuilt when the library changes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class LocalFolderIndex @Inject constructor(
    @ApplicationContext private val context: Context,
    songDao: SongDao,
    @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
    @ApplicationScope applicationScope: CoroutineScope,
) {
    val snapshots: Flow<LocalFolderSnapshot> = songDao.observeFolderSources()
        .mapLatest(::build)
        .flowOn(ioDispatcher)
        .shareIn(applicationScope, SharingStarted.WhileSubscribed(KEEP_MS), replay = 1)

    private fun build(rows: List<SongFolderSourceRow>): LocalFolderSnapshot {
        val folderOf = HashMap<Long, String>(rows.size)
        // MediaStore ID -> song ID, per volume's audio collection.
        val media = LinkedHashMap<Uri, HashMap<Long, Long>>()
        for (row in rows) {
            val uri = Uri.parse(row.mediaUri)
            if (FakeLibrary.isFake(row.mediaUri)) {
                LocalFolderPaths.fromFakeLibrary(uri.pathSegments)?.let { folderOf[row.id] = it }
            } else if (row.isSafSourced) {
                val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                LocalFolderPaths.fromSafDocument(documentId)?.let { folderOf[row.id] = it }
            } else if (uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY &&
                uri.pathSegments.size == 4 && uri.pathSegments[1] == "audio" && uri.pathSegments[2] == "media") {
                val mediaId = uri.lastPathSegment?.toLongOrNull() ?: continue
                val collection = uri.buildUpon().path(uri.pathSegments.dropLast(1).joinToString("/", prefix = "/")).build()
                media.getOrPut(collection) { HashMap() }[mediaId] = row.id
            }
        }
        for ((collection, songs) in media) readFolders(collection, songs, folderOf)
        return LocalFolderSnapshot.build(folderOf)
    }

    private fun readFolders(collection: Uri, songs: Map<Long, Long>, folderOf: MutableMap<Long, String>) {
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = if (modern) {
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA)
        }
        // A revoked permission or a removed card leaves those songs without a folder instead of failing the screen.
        runCatching { context.contentResolver.query(collection, projection, null, null, null) }.getOrNull()?.use { cursor ->
            while (cursor.moveToNext()) {
                val songId = songs[cursor.getLong(0)] ?: continue
                val folder = if (modern) LocalFolderPaths.fromRelativePath(cursor.getString(1), cursor.getString(2))
                    else LocalFolderPaths.fromFilePath(cursor.getString(1))
                folder?.let { folderOf[songId] = it }
            }
        }
    }

    private companion object {
        const val KEEP_MS = 5_000L
    }
}
