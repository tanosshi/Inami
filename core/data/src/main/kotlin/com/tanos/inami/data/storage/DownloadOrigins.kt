package com.tanos.inami.data.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.tanos.inami.database.SongFileRow

/**
 * Tells which library files Inami downloaded itself: files in the chosen download folder (as SAF documents or as
 * MediaStore rows under the same relative path) and Soulseek saves in the app's own external folder.
 */
internal class DownloadOrigins(private val context: Context, downloadTreeUri: String?) {
    private val treeDocumentId: String? = downloadTreeUri?.let { tree ->
        runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(tree)) }.getOrNull()
    }
    private val relativeFolder: String? = treeDocumentId?.substringAfter(':', "")
        ?.trim('/')
        ?.takeIf(String::isNotEmpty)
        ?.lowercase()
    private val soulseekPath: String? = context.getExternalFilesDir(SOULSEEK_FOLDER)?.absolutePath

    fun downloadedIds(rows: List<SongFileRow>): Set<Long> {
        if (treeDocumentId == null && soulseekPath == null) return emptySet()
        val mediaStorePaths = if (relativeFolder != null && rows.any { it.mediaUri.startsWith(MEDIA_STORE_PREFIX) }) {
            mediaStoreRelativePaths()
        } else {
            emptyMap()
        }
        return rows.filter { row -> isDownloaded(row.mediaUri, mediaStorePaths) }.mapTo(HashSet(), SongFileRow::id)
    }

    private fun isDownloaded(mediaUri: String, mediaStorePaths: Map<Long, String>): Boolean {
        val uri = runCatching { Uri.parse(mediaUri) }.getOrNull() ?: return false
        return when {
            mediaUri.startsWith(MEDIA_STORE_PREFIX) -> {
                val id = uri.lastPathSegment?.toLongOrNull() ?: return false
                val path = mediaStorePaths[id] ?: return false
                relativeFolder != null && (path == relativeFolder || path.startsWith("$relativeFolder/")) ||
                    soulseekPath != null && path.contains(SOULSEEK_FOLDER.lowercase())
            }
            uri.scheme == "content" && treeDocumentId != null -> {
                val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return false
                documentId.startsWith("$treeDocumentId/")
            }
            uri.scheme == "file" -> {
                val path = uri.path ?: return false
                soulseekPath != null && path.startsWith(soulseekPath)
            }
            else -> false
        }
    }

    /** One cursor over every audio row: id to lower-case folder path without slashes at the ends. */
    private fun mediaStoreRelativePaths(): Map<Long, String> = runCatching {
        val column = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }
        val result = HashMap<Long, String>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID, column),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val pathIndex = cursor.getColumnIndexOrThrow(column)
            while (cursor.moveToNext()) {
                val raw = cursor.getString(pathIndex) ?: continue
                val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) raw else raw.substringBeforeLast('/')
                result[cursor.getLong(idIndex)] = folder.trim('/').lowercase().let(::stripVolumeRoot)
            }
        }
        result
    }.getOrDefault(emptyMap())

    /** Pre-Android 10 paths are absolute; keep what follows the storage root so they compare like relative paths. */
    private fun stripVolumeRoot(path: String): String {
        val marker = path.indexOf(EMULATED_ROOT)
        return if (marker < 0) path else path.substring(marker + EMULATED_ROOT.length).substringAfter('/')
    }

    private companion object {
        const val MEDIA_STORE_PREFIX = "content://media/"
        const val SOULSEEK_FOLDER = "SoulseekDownloads"
        const val EMULATED_ROOT = "storage/emulated/"
    }
}
