package com.tanos.inami.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource

/** Where a song comes from, as its properties show it. */
data class SongOrigin(val label: String, val value: String, val copyable: Boolean = false)

/** Asks Android where the file lies, so never call it on the main thread. */
fun Song.origin(context: Context): SongOrigin {
    val link = streamSourceUrl ?: sourceUri.takeIf { it.isOnlineMediaUri() }
    return when {
        // The song's address only means something inside the app.
        streamSourceBackend == StreamSource.SERVER -> SongOrigin("Library", OwnNetwork.nameOf(link))
        link != null -> SongOrigin("Link", link, copyable = true)
        source == SongSource.REMOTE -> SongOrigin("Library", "Another device")
        else -> filePath(context, sourceUri)?.let { SongOrigin("Path", it, copyable = true) }
            ?: SongOrigin("Path", "Not available")
    }
}

/** Needs no more than access to audio. Null when the app that shared the file keeps its place to itself. */
@Suppress("DEPRECATION")
private fun filePath(context: Context, sourceUri: String): String? = runCatching {
    val uri = Uri.parse(sourceUri)
    when {
        uri.scheme == "file" -> uri.path
        uri.scheme != "content" -> null
        uri.authority == STORAGE_AUTHORITY ->
            documentPath(DocumentsContract.getDocumentId(uri), Environment.getExternalStorageDirectory().path)
        else -> context.contentResolver
            .query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }
}.getOrNull()?.takeIf(String::isNotBlank)

/** The file behind a document ID such as `primary:Music/01.mp3`, or `1A2B-3C4D:Music/01.mp3` on a memory card. */
internal fun documentPath(documentId: String, phoneStorage: String): String? {
    val volume = documentId.substringBefore(':', "").ifBlank { return null }
    val root = when (volume) {
        "primary" -> phoneStorage
        "home" -> "$phoneStorage/Documents"
        else -> "/storage/$volume"
    }
    return "$root/${documentId.substringAfter(':')}"
}

private const val STORAGE_AUTHORITY = "com.android.externalstorage.documents"
