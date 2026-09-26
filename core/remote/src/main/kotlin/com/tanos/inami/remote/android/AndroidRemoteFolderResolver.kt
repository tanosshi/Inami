package com.tanos.inami.remote.android

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.AtomicFile
import com.tanos.inami.database.SongEntity
import com.tanos.inami.remote.host.RemoteFolderLocation
import com.tanos.inami.remote.host.RemoteFolderLocations
import com.tanos.inami.remote.host.RemoteFolderTree
import com.tanos.inami.remote.host.RemoteHostFolderResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

/** Resolves only the already-indexed songs in a bounded page. Never queries the entire device. */
@Singleton
class AndroidRemoteFolderResolver @Inject constructor(@ApplicationContext private val context: Context) : RemoteHostFolderResolver {
    override val tree: RemoteFolderTree by lazy { RemoteFolderTree(readOrCreateKey()) }
    private val replacedKey = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when a damaged key was replaced: every folder ID changed, so clients must refetch folders and songs. */
    override val keyReplaced: Flow<Unit> = replacedKey.asSharedFlow()

    override suspend fun resolve(songs: List<SongEntity>): Map<Long, RemoteFolderLocation> = withContext(Dispatchers.IO) {
        require(songs.size <= 500)
        val result = mutableMapOf<Long, RemoteFolderLocation>()
        val mediaGroups = linkedMapOf<Uri, MutableList<Pair<SongEntity, Long>>>()
        for (song in songs) {
            val uri = Uri.parse(song.mediaUri)
            if (song.isSafSourced) {
                val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                result[song.id] = RemoteFolderLocations.saf(uri.authority, documentId)
            } else if (uri.scheme == "content" && uri.authority == "media" &&
                uri.pathSegments.size == 4 && uri.pathSegments[1] == "audio" && uri.pathSegments[2] == "media") {
                val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
                if (id != null) {
                    val collection = uri.buildUpon().path(uri.pathSegments.dropLast(1).joinToString("/", prefix = "/")).build()
                    mediaGroups.getOrPut(collection) { mutableListOf() }.add(song to id)
                }
                result[song.id] = RemoteFolderLocations.unknown("media:" + uri.pathSegments.firstOrNull())
            } else result[song.id] = RemoteFolderLocations.unknown(uri.authority.orEmpty())
        }
        for ((collection, rows) in mediaGroups) {
            val byId = rows.groupBy { it.second }
            val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            val projection = if (modern) arrayOf(MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
            else arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA)
            val selection = MediaStore.MediaColumns._ID + " IN (" + byId.keys.joinToString(",") { "?" } + ")"
            // Providers can be unavailable after a permission change. Keep a safe, path-free fallback.
            try {
                context.contentResolver.query(collection, projection, selection,
                    byId.keys.map(Long::toString).toTypedArray(), null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val location = if (modern) RemoteFolderLocations.mediaStore(
                            cursor.getString(1), cursor.getString(2))
                        else RemoteFolderLocations.legacyMediaStore(cursor.getString(1))
                        byId[cursor.getLong(0)].orEmpty().forEach { (song, _) -> result[song.id] = location }
                    }
                }
            } catch (_: SecurityException) {
                // The existing library owns permission reporting; Remote does not expose provider errors.
            } catch (_: IllegalArgumentException) {
                // Some providers do not support these columns.
            }
        }
        result
    }

    private fun readOrCreateKey(): ByteArray {
        val file = AtomicFile(File(context.noBackupFilesDir, "inami_remote_folder_key"))
        val existed = file.baseFile.exists()
        val stored = if (!existed) null else try { file.openRead().use { it.readBytes() } } catch (_: IOException) { null }
        RemoteFolderTree.storedKeyOrNull(stored)?.let { return it }
        val key = ByteArray(RemoteFolderTree.KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val stream = file.startWrite()
        try { stream.write(key); file.finishWrite(stream) }
        catch (failure: Throwable) { file.failWrite(stream); throw failure }
        if (existed) replacedKey.tryEmit(Unit)
        return key
    }
}
